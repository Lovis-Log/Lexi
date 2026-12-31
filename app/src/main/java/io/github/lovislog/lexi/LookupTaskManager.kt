package io.github.lovislog.lexi

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal data class ActiveLookupSummary(
    val id: String,
    val input: LookupInput,
    val state: LookupState,
    val startedAt: Long,
)

internal class LookupTaskManager(
    private val scope: CoroutineScope,
    private val lookup: suspend (LookupInput, (StreamingPreview) -> Unit) -> LookupResult,
) {
    private class Task(val id: String, val input: LookupInput, val gloss: String) {
        val startedAt = System.currentTimeMillis()
        val state = MutableStateFlow<LookupState>(
            if (gloss.isBlank()) LookupState.Loading
            else LookupState.Streaming(StreamingPreview(input.text, localGloss = gloss)),
        )
        val flow = state.asStateFlow()
        lateinit var job: Job
    }

    // A single monitor keeps registration, removal and the published list consistent.
    // Waiting for a permit, networking and Room operations all happen outside it.
    private val tasks = linkedMapOf<String, Task>()
    private val permits = Semaphore(permits = 4)
    private val active = MutableStateFlow<List<ActiveLookupSummary>>(emptyList())
    private val completed = MutableSharedFlow<LookupResult>(extraBufferCapacity = 4)
    val activeLookups: StateFlow<List<ActiveLookupSummary>> = active.asStateFlow()
    val completedInBackground: SharedFlow<LookupResult> = completed.asSharedFlow()

    fun stateFor(id: String): StateFlow<LookupState>? = synchronized(tasks) { tasks[id]?.flow }

    fun startOrAttach(input: LookupInput, localGloss: String = ""): StateFlow<LookupState> {
        val normalized = input.normalized()
        val id = normalized.identity
        val task = synchronized(tasks) {
            tasks[id]?.let { return it.flow }
            val newTask = Task(id, normalized, localGloss)
            newTask.job = scope.launch(start = CoroutineStart.LAZY) { runLookup(newTask) }
            tasks[id] = newTask
            publish()
            newTask
        }
        // Also clean up a queued task if its parent scope was cancelled before the body ran.
        task.job.invokeOnCompletion { if (it != null) finish(task, LookupState.Idle) }
        task.job.start()
        return task.flow
    }

    private suspend fun runLookup(task: Task) {
        val result = try {
            permits.withPermit {
                lookup(task.input) { preview ->
                    synchronized(tasks) {
                        if (tasks[task.id] === task) {
                            val phaseChanged = task.state.value !is LookupState.Streaming
                            task.state.value = LookupState.Streaming(preview.copy(localGloss = task.gloss))
                            // Publish global activeLookups only on lifecycle transitions, not every 75ms token frame.
                            if (phaseChanged) publish()
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            finish(task, LookupState.Failed(failure.localizedFailure(), (failure as? LookupFailure)?.opensSettings == true))
            return
        }
        if (finish(task, LookupState.Ready(result))) completed.emit(result)
    }

    // Check subscribers before publishing Ready, since terminal collectors detach immediately.
    private fun finish(task: Task, state: LookupState): Boolean = synchronized(tasks) {
        if (tasks[task.id] !== task) return false
        tasks.remove(task.id)
        val detached = task.state.subscriptionCount.value == 0
        publish()
        task.state.value = state
        detached
    }

    fun cancel(id: String) {
        val task = synchronized(tasks) { tasks[id] } ?: return
        finish(task, LookupState.Idle)
        task.job.cancel()
    }

    fun cancelAll() {
        val pending = synchronized(tasks) {
            val snapshot = tasks.values.toList()
            tasks.clear()
            publish()
            snapshot
        }
        pending.forEach {
            it.state.value = LookupState.Idle
            it.job.cancel()
        }
    }

    private fun publish() {
        active.value = tasks.values.map { ActiveLookupSummary(it.id, it.input, it.state.value, it.startedAt) }
    }
}
