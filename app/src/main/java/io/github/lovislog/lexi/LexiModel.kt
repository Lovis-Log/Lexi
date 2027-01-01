package io.github.lovislog.lexi

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface LookupState {
    data object Idle : LookupState
    data object Loading : LookupState
    data class Streaming(val preview: StreamingPreview) : LookupState
    data object ChooseSpelling : LookupState
    data class Ready(val result: LookupResult) : LookupState
    data class Failed(val message: LocalizedText, val opensSettings: Boolean) : LookupState
}

internal data class ProviderFeedback(val text: LocalizedText, val isError: Boolean = false)

internal data class ProviderFormState(
    val models: List<String> = emptyList(),
    val feedback: ProviderFeedback? = null,
    val busy: Boolean = false,
    val showPicker: Boolean = false,
)

internal class LexiModel(app: Application) : AndroidViewModel(app) {
    val backStack = mutableStateListOf<AppLocation>()
    var photoOrigin: AppLocation? = null

    private val application = app as LexiApplication
    val appUpdates by lazy { AppUpdates(application, viewModelScope) }
    private val settings = application.settings
    private val repository = application.repository
    val appearance = application.appearance.state
    fun updateAppearance(transform: (Appearance) -> Appearance) = application.appearance.update(transform)
    private val lookupTasks = application.lookupTaskManager
    val activeLookups: StateFlow<List<ActiveLookupSummary>> = lookupTasks.activeLookups
    val backgroundCompleted: SharedFlow<LookupResult> = lookupTasks.completedInBackground
    private var lookupJob: Job? = null
    private var currentLookupId: String? = null
    private val mutableReviewSession = MutableStateFlow(ReviewSession())
    val reviewSession = mutableReviewSession.asStateFlow()

    private val mutableLookup = MutableStateFlow<LookupState>(LookupState.Idle)
    val lookup = mutableLookup.asStateFlow()
    private val mutableSpelling = MutableStateFlow<SearchSpelling?>(null)
    val spelling = mutableSpelling.asStateFlow()
    private val mutableProvider = MutableStateFlow<ProviderInfo?>(null)
    val provider = mutableProvider.asStateFlow()
    private val mutableProviderKeyDraft = MutableStateFlow<String?>(null)
    val providerKeyDraft = mutableProviderKeyDraft.asStateFlow()

    private val mutableProviderForm = MutableStateFlow(ProviderFormState())
    val providerForm = mutableProviderForm.asStateFlow()
    private val mutableNotice = MutableStateFlow<LocalizedText?>(null)
    val notice = mutableNotice.asStateFlow()
    private val mutableWorking = MutableStateFlow(false)
    val working = mutableWorking.asStateFlow()
    private val mutableRefreshProgress = MutableStateFlow<Pair<Int, Int>?>(null)
    val refreshProgress = mutableRefreshProgress.asStateFlow()

    val cards = repository.cards.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val history = repository.history.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val personalSearch = combine(history, cards, ::searchPersonalEntries).flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    // Exact hits only. Never initialize the dictionary's fuzzy index on the UI thread.
    @Volatile private var localGlosses: Map<String, String> = emptyMap()
    private val searchDictionary = viewModelScope.async(Dispatchers.IO, start = CoroutineStart.LAZY) {
        val enWords = try {
            application.assets.open("search-lexicon.tsv").bufferedReader().use(SearchDictionary::readWords)
        } catch (_: IOException) {
            emptyList()
        }
        val zhWords = try {
            application.assets.open("search-lexicon-zh.tsv").bufferedReader().use(SearchDictionary::readWords)
        } catch (_: IOException) {
            emptyList()
        }
        val glossMap = HashMap<String, String>(enWords.size + zhWords.size)
        enWords.forEach { if (it.gloss.isNotBlank()) glossMap[it.text] = it.gloss }
        zhWords.forEach { if (it.gloss.isNotBlank()) glossMap[it.text] = it.gloss }
        localGlosses = glossMap
        SearchDictionary(enWords, zhWords)
    }

    private fun localGloss(input: LookupInput): String {
        val key = input.text.searchKey()
        searchDictionary.start()
        return personalSearch.value.firstOrNull { it.key == key && it.gloss.isNotBlank() }?.gloss
            ?: localGlosses[key].orEmpty()
    }

    suspend fun basicExampleWords(): Set<String> = searchDictionary.await().basicWords

    suspend fun suggest(text: String, personal: List<SearchSuggestion>): List<SearchSuggestion> =
        withContext(Dispatchers.Default) { searchDictionary.await().suggestions(text, personal) }

    fun deleteHistory(ids: List<String>) = action { repository.deleteHistory(ids) }
    fun clearHistory() = action { repository.clearHistory() }

    fun loadProvider() = action {
        mutableProvider.value = settings.info()
    }

    suspend fun loadSavedApiKey(): String? = settings.readSavedKeyOrNull()

    fun editProviderKey(value: String) {
        mutableProviderKeyDraft.value = value
        clearProviderFeedback(clearModels = true)
    }

    fun setModelPicker(visible: Boolean) {
        mutableProviderForm.value = mutableProviderForm.value.copy(showPicker = visible)
    }

    fun search(text: String, context: String) = attachLookup(LookupInput(text, context))

    fun attachLookup(input: LookupInput) = performLookup { observeLookup(input) }

    private suspend fun observeLookup(input: LookupInput): LookupState {
        currentLookupId = input.identity
        val state = lookupTasks.startOrAttach(input, localGloss(input))
        val terminal = state.first {
            mutableLookup.value = it
            it !is LookupState.Streaming && it != LookupState.Loading
        }
        currentLookupId = null
        return terminal
    }

    fun searchFromHome(input: LookupInput) = performLookup {
        val hint = input.localSpellingKey()?.let { key ->
            withContext(Dispatchers.Default) {
                val saved = cards.value.any {
                    it.result.input.text.searchKey() == key && it.result.explanation.answerEn.searchKey() == key
                }
                if (saved) null else searchDictionary.await().spelling(input)
            }
        }
        mutableSpelling.value = hint
        if (hint != null && !hint.automatic) {
            LookupState.ChooseSpelling
        } else {
            observeLookup(hint?.corrected ?: input)
        }
    }

    fun searchImage(base64Jpeg: String, context: String) = performLookup {
        LookupState.Ready(repository.lookupImage(base64Jpeg, context))
    }

    private fun performLookup(request: suspend () -> LookupState) {
        detachLookup()
        mutableSpelling.value = null
        mutableLookup.value = LookupState.Loading
        lookupJob = viewModelScope.launch {
            mutableLookup.value = try {
                request()
            } catch (failure: Exception) {
                LookupState.Failed(failure.localizedFailure(), (failure as? LookupFailure)?.opensSettings == true)
            }
        }
    }

    fun detachLookup() {
        lookupJob?.cancel()
        lookupJob = null
        currentLookupId = null
    }

    fun cancelLookup(id: String) {
        lookupTasks.cancel(id)
        if (id == currentLookupId) clearLookup()
    }

    fun cancelCurrentLookup() {
        currentLookupId?.let(lookupTasks::cancel)
        clearLookup()
    }

    fun cancelAllLookups() {
        lookupTasks.cancelAll()
        if (lookupJob?.isActive == true) clearLookup()
    }

    fun clearLookup() = restoreLookup(LookupState.Idle)

    fun restoreLookup(state: LookupState, spelling: SearchSpelling? = null) {
        detachLookup()
        mutableSpelling.value = spelling
        mutableLookup.value = state.takeUnless { it is LookupState.Loading || it is LookupState.Streaming } ?: LookupState.Idle
    }

    fun save(result: LookupResult) = action {
        val updated = repository.save(result)
        mutableNotice.value = if (updated) LocalizedText("已更新词条解析", "Entry updated")
        else LocalizedText("已加入词库", "Added to library")
    }

    fun saveWithNote(result: LookupResult, note: String) = action {
        val added = repository.saveWithNote(result, note)
        mutableNotice.value = when {
            note.isBlank() -> LocalizedText("已删除备注", "Note deleted")
            added -> LocalizedText("已保存批注并加入词库", "Note saved and added to library")
            else -> LocalizedText("已保存批注", "Note saved")
        }
    }

    fun removeSaved(result: LookupResult) = action {
        if (repository.deleteCards(listOf(result.id)) > 0) {
            mutableNotice.value = LocalizedText("已移出词库", "Removed from library")
        }
    }

    fun syncReviewSession(day: ReviewDay, active: Set<String>, due: List<SavedCard>) {
        mutableReviewSession.value = mutableReviewSession.value.sync(day, active, due)
    }

    fun focusReviewCard(id: String) {
        mutableReviewSession.value = mutableReviewSession.value.focus(id)
    }

    fun rate(card: SavedCard, rating: Rating) = action {
        val session = mutableReviewSession.value
        val entry = session.sessionQueue.firstOrNull { it.id == card.id } ?: return@action
        val updated = repository.rate(card, rating, appearance.value.dailyLimit, entry.requeueCount > 0)
            ?: return@action
        val current = mutableReviewSession.value
        if (current.dayStart == session.dayStart) {
            mutableReviewSession.value = current.rated(card.id, updated.schedule.reviews, rating)
        }
    }

    fun setPaused(ids: List<String>, paused: Boolean) = action {
        val count = repository.setArchived(ids, paused)
        mutableNotice.value = if (paused) LocalizedText("已暂停 $count 张卡片的复习", "Paused $count cards")
        else LocalizedText("已恢复 $count 张卡片的复习", "Resumed $count cards")
    }

    fun deleteCards(ids: List<String>) = action {
        val count = repository.deleteCards(ids)
        mutableNotice.value = LocalizedText("已删除 $count 张卡片", "Deleted $count cards")
    }

    fun saveCardNote(id: String, note: String) = action {
        if (repository.updateNote(id, note)) {
            mutableNotice.value = if (note.isBlank()) LocalizedText("已删除备注", "Note deleted")
                else LocalizedText("已保存备注", "Note saved")
        }
    }

    fun refreshCards(ids: List<String>) = action {
        val selected = ids.distinct()
        if (selected.isEmpty()) return@action
        var updated = 0
        var failed = 0
        try {
            for ((index, id) in selected.withIndex()) {
                mutableRefreshProgress.value = (index + 1) to selected.size
                try {
                    if (repository.refreshCard(id)) updated++
                } catch (failure: LookupFailure) {
                    if (selected.size == 1 || (failure.opensSettings && updated == 0)) throw failure
                    failed++
                } catch (failure: IOException) {
                    if (selected.size == 1) throw failure
                    failed++
                }
            }
            mutableNotice.value = if (failed > 0) LocalizedText(
                "已更新 $updated 张，$failed 张更新失败，原解析已保留。",
                "Updated $updated cards. $failed failed and kept their original analyses.",
            ) else LocalizedText("已更新 $updated 张卡片的解析", "Updated $updated card analyses")
        } finally {
            mutableRefreshProgress.value = null
        }
    }

    fun fetchModels(base: String, key: String, openPicker: Boolean = false) =
        providerAction(LocalizedText("正在获取模型…", "Fetching models…")) {
            val models = application.lookupService.listModels(settings.draft(base, "", key))
            mutableProviderForm.value = ProviderFormState(
                models = models,
                feedback = ProviderFeedback(LocalizedText("已获取 ${models.size} 个模型。", "Found ${models.size} models.")),
                busy = true,
                showPicker = openPicker,
            )
        }

    fun saveProvider(base: String, model: String, key: String, reasoning: ReasoningEffort) =
        providerAction(LocalizedText("正在测试模型的 JSON 响应…", "Testing the model’s JSON response…")) {
            val candidate = settings.draft(base, model, key, reasoning)
            if (candidate.model.isBlank()) throw LookupFailure("请先选择模型。", "Choose a model first.")
            application.lookupService.verifyProvider(candidate)
            mutableProvider.value = settings.save(candidate)
            mutableProviderKeyDraft.value = null
            reportProvider(LocalizedText("模型连接成功，配置已保存。", "The model responded successfully. Settings saved."))
        }

    fun clearProviderFeedback(clearModels: Boolean = false) {
        val form = mutableProviderForm.value
        if (form.busy) return
        mutableProviderForm.value = form.copy(
            models = if (clearModels) emptyList() else form.models,
            showPicker = form.showPicker && !clearModels,
            feedback = null,
        )
    }

    private fun reportProvider(text: LocalizedText, isError: Boolean = false) {
        mutableProviderForm.value = mutableProviderForm.value.copy(feedback = ProviderFeedback(text, isError))
    }

    private fun providerAction(start: LocalizedText, block: suspend () -> Unit) {
        if (mutableProviderForm.value.busy) return
        mutableProviderForm.value = mutableProviderForm.value.copy(busy = true, feedback = ProviderFeedback(start))
        viewModelScope.launch {
            try {
                block()
            } catch (failure: Exception) {
                reportProvider(failure.localizedFailure(), isError = true)
            } finally {
                mutableProviderForm.value = mutableProviderForm.value.copy(busy = false)
            }
        }
    }

    fun export(uri: Uri) = action {
        val count = repository.export(uri)
        mutableNotice.value = LocalizedText("已导出 $count 张卡片", "Exported $count cards")
    }

    private var pendingPdfIds: List<String> = emptyList()
    private var pendingPdfFile: java.io.File? = null
    private var pendingPdfCount: Int = 0
    private var pendingPdfColorTheme: PdfColorTheme = PdfColorTheme.BLUE

    suspend fun generatePdfPreview(
        ids: List<String>,
        colorTheme: PdfColorTheme = appearance.value.accent.toPdfColorTheme(),
    ): Pair<java.io.File, Int> =
        repository.generatePdfPreviewFile(application.cacheDir, ids, colorTheme)

    fun preparePdfExport(
        ids: List<String>,
        previewFile: java.io.File? = null,
        cardCount: Int = ids.size,
        colorTheme: PdfColorTheme = appearance.value.accent.toPdfColorTheme(),
    ) {
        pendingPdfIds = ids
        pendingPdfFile = previewFile
        pendingPdfCount = cardCount
        pendingPdfColorTheme = colorTheme
    }

    fun finishPdfExport(uri: Uri?): Boolean {
        val ids = pendingPdfIds
        val file = pendingPdfFile
        val count = pendingPdfCount
        val theme = pendingPdfColorTheme
        pendingPdfIds = emptyList()
        pendingPdfFile = null
        pendingPdfCount = 0
        if (uri == null) return false
        if (file != null && file.exists()) {
            exportPreviewedPdf(file, count, uri)
            return true
        }
        if (ids.isEmpty()) {
            showNotice(LocalizedText("请重新选择要导出的词卡。", "Select the cards to export again."))
            return false
        }
        exportPdf(uri, ids, theme)
        return true
    }

    private fun exportPreviewedPdf(source: java.io.File, count: Int, uri: Uri) = action {
        try {
            repository.copyPdfFile(source, uri)
            mutableNotice.value = LocalizedText("已导出 $count 张卡片至 PDF", "Exported $count cards to PDF")
        } finally {
            source.delete()
        }
    }

    private fun exportPdf(uri: Uri, ids: List<String>, colorTheme: PdfColorTheme) = action {
        val count = repository.exportPdf(uri, ids, colorTheme)
        mutableNotice.value = LocalizedText("已导出 $count 张卡片至 PDF", "Exported $count cards to PDF")
    }

    fun restore(uri: Uri) = action {
        val imported = repository.restore(uri)
        mutableNotice.value = LocalizedText(
            "已新增 ${imported.added} 张，更新 ${imported.updated} 张卡片解析",
            "Imported ${imported.added} new cards and updated ${imported.updated} analyses",
        )
    }

    fun clearNotice() {
        mutableNotice.value = null
    }

    fun showNotice(message: LocalizedText) {
        mutableNotice.value = message
    }

    private fun action(block: suspend () -> Unit) {
        if (mutableWorking.value) return
        mutableWorking.value = true
        viewModelScope.launch {
            try {
                block()
            } catch (failure: Exception) {
                mutableNotice.value = failure.localizedFailure()
            } finally {
                mutableWorking.value = false
            }
        }
    }
}

internal fun Exception.localizedFailure(): LocalizedText = when (this) {
    is CancellationException -> throw this
    is LookupFailure -> LocalizedText(message ?: "操作未完成，请重试。", english)
    else -> LocalizedText("操作未完成，请重试。", "The operation could not be completed. Please try again.")
}
