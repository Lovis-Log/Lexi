package io.github.lovislog.lexi

import android.content.ContentResolver
import android.net.Uri
import android.util.LruCache
import androidx.room.withTransaction
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString

@Serializable
internal data class SavedCard(
    val result: LookupResult,
    val savedAt: Long,
    val schedule: ReviewState,
    val archived: Boolean = false,
    val firstReviewAt: Long? = null,
    val lastCompletedAt: Long? = null,
    val note: String? = null,
) {
    val id: String get() = result.id
}

internal data class BackupImport(val added: Int, val updated: Int)

internal class LexiRepository(
    private val database: LexiDatabase,
    private val settings: ProviderSettings,
    private val resolver: ContentResolver,
    private val service: LookupService,
) {
    private val dao = database.lexiDao()
    private val maintenanceLock = Mutex()
    private val decodedResults = LruCache<String, LookupResult>(512)
    private val historyMeanings = LruCache<String, String>(512)

    private fun decodeResultCached(json: String): LookupResult? {
        val key = "${json.length}:${json.hashCode()}"
        decodedResults.get(key)?.let { return it }
        return try {
            lexiJson.decodeFromString<LookupResult>(json).also { decodedResults.put(key, it) }
        } catch (_: SerializationException) {
            null
        }
    }

    private fun CardRow.toCardSafe(): SavedCard? {
        val result = decodeResultCached(resultJson) ?: return null
        val reviewPhase = ReviewPhase.entries.firstOrNull { it.name == phase } ?: ReviewPhase.NEW
        return SavedCard(
            result, savedAt,
            ReviewState(dueAt, lastReviewAt, stability, difficulty, reviews, lapses, reviewPhase),
            archived, firstReviewAt, lastCompletedAt, note,
        )
    }

    val cards = dao.observeCards()
        .map { rows -> rows.mapNotNull { it.toCardSafe() } }
        .flowOn(Dispatchers.Default)

    val history = dao.observeHistory().map { rows ->
        rows.map { (entry, cachedResult, savedResult) ->
            val meaning = sequenceOf(cachedResult, savedResult).filterNotNull().firstNotNullOfOrNull { json ->
                val cacheKey = "${json.length}:${json.hashCode()}"
                historyMeanings.get(cacheKey)?.takeIf(String::isNotBlank)
                    ?: decodeResultCached(json)?.listMeaning?.takeIf(String::isNotBlank)?.also {
                        historyMeanings.put(cacheKey, it)
                    }
            }
            HistoryEntry(entry, meaning.orEmpty())
        }
    }.flowOn(Dispatchers.Default)

    suspend fun deleteHistory(ids: List<String>) = database.withTransaction {
        ids.chunked(900).forEach { dao.deleteHistory(it) }
    }
    suspend fun clearHistory() = dao.clearHistory()

    suspend fun lookup(input: LookupInput): LookupResult = lookupStreaming(input, onPreview = null)

    suspend fun lookupStreaming(
        input: LookupInput,
        onPreview: ((StreamingPreview) -> Unit)?,
    ): LookupResult {
        val normalized = input.normalized()
        if (!normalized.isValid()) throw LookupFailure("请输入要查询的内容。查询最多 800 字，上下文最多 1600 字。", "Enter a query of up to 800 characters and context of up to 1600 characters.")

        val existing = cached(normalized, LookupSchemaVersion)
            ?: dao.card(normalized.identity)?.toCardSafe()?.result?.takeIf { it.input == normalized }
            ?: dao.cachedAnyVersion(normalized.identity)?.let { cachedResult(it, normalized) }
        if (existing != null) {
            dao.recordHistory(HistoryRow(existing.id, normalized.text, normalized.context, System.currentTimeMillis()))
            return existing
        }
        val config = settings.config() ?: throw LookupFailure(
            "请先到设置填写模型名称和 API Key。", "Configure your model and API key in Settings.", opensSettings = true,
        )
        val explanation = if (onPreview != null) {
            service.explainStreaming(normalized, config, onPreview)
        } else {
            service.explain(normalized, config)
        }
        return remember(LookupResult(normalized, explanation))
    }

    private suspend fun remember(result: LookupResult): LookupResult {
        val encoded = withContext(Dispatchers.Default) { lexiJson.encodeToString(result) }
        database.withTransaction {
            dao.cache(CachedLookup(result.id, LookupSchemaVersion, encoded))
            dao.recordHistory(HistoryRow(result.id, result.input.text, result.input.context, System.currentTimeMillis()))
        }
        return result
    }

    private suspend fun cached(input: LookupInput, version: Int): LookupResult? =
        dao.cached(input.identity, version)?.let { cachedResult(it, input) }

    private fun cachedResult(row: CachedLookup, input: LookupInput): LookupResult? =
        decodeResultCached(row.resultJson)?.takeIf {
            val matches = if (row.version >= 5) it.input == input else it.id == input.identity
            matches && it.explanation.isValid()
        }

    private suspend fun cache(result: LookupResult) {
        val json = withContext(Dispatchers.Default) { lexiJson.encodeToString(result) }
        dao.cache(CachedLookup(result.id, LookupSchemaVersion, json))
    }

    suspend fun refreshCard(id: String): Boolean = maintenanceLock.withLock {
        val original = dao.card(id)?.toCardSafe() ?: return@withLock false
        if (original.result.explanation.analysisVersion >= LookupSchemaVersion) return@withLock false
        val input = original.result.input
        val fresh = cached(input, LookupSchemaVersion) ?: run {
            val config = settings.config() ?: throw LookupFailure(
                "请先在设置中保存 AI 接口配置。", "Save an AI endpoint configuration in Settings.", opensSettings = true,
            )
            LookupResult(input, service.explain(input, config))
        }
        val encoded = withContext(Dispatchers.Default) { lexiJson.encodeToString(fresh) }
        database.withTransaction {
            val current = dao.card(id) ?: return@withTransaction false
            val currentCard = current.toCardSafe() ?: return@withTransaction false
            if (current.savedAt != original.savedAt ||
                currentCard.result.explanation.analysisVersion >= LookupSchemaVersion) return@withTransaction false
            dao.update(current.copy(resultJson = encoded))
            dao.cache(CachedLookup(fresh.id, LookupSchemaVersion, encoded))
            true
        }
    }

    suspend fun lookupImage(base64Jpeg: String, context: String): LookupResult {
        val normalizedContext = LookupInput("", context).normalized().context
        if (normalizedContext.length > LookupInput.MaxContextLength || '\u0000' in normalizedContext) {
            throw LookupFailure("上下文过长，请精简后再试。", "Context is too long. Shorten it and try again.")
        }
        if (base64Jpeg.isBlank() || base64Jpeg.length > MaxImageBase64Length) {
            throw LookupFailure("图片过大或无效，请重新框选较小的区域。", "The image is too large or invalid. Select a smaller region.")
        }
        val config = settings.config()
            ?: throw LookupFailure("请先在设置中保存 AI 接口配置。", "Save an AI endpoint configuration in Settings.", opensSettings = true)
        return remember(service.explainImage(base64Jpeg, normalizedContext, config))
    }

    suspend fun save(result: LookupResult): Boolean {
        val encoded = withContext(Dispatchers.Default) { lexiJson.encodeToString(result) }
        return database.withTransaction {
            val existing = dao.card(result.id)
            if (existing != null) {
                val existingVersion = existing.toCardSafe()?.result?.explanation?.analysisVersion ?: 0
                if (existingVersion < result.explanation.analysisVersion) {
                    dao.update(existing.copy(resultJson = encoded))
                    return@withTransaction true
                }
                return@withTransaction false
            }
            val now = System.currentTimeMillis()
            dao.add(SavedCard(result, now, ReviewState(dueAt = now)).toRow(encoded))
            false
        }
    }

    /** Returns true only when this transaction added a new library card. */
    suspend fun saveWithNote(result: LookupResult, note: String): Boolean {
        require(note.length <= MaxCardNoteLength)
        val trimmed = note.trim().takeIf(String::isNotEmpty)
        val encoded = withContext(Dispatchers.Default) { lexiJson.encodeToString(result) }
        return database.withTransaction {
            if (dao.updateNote(result.id, trimmed) > 0) return@withTransaction false
            val now = System.currentTimeMillis()
            val card = SavedCard(result, now, ReviewState(dueAt = now), note = trimmed)
            dao.add(card.toRow(encoded)) != -1L
        }
    }

    suspend fun rate(card: SavedCard, rating: Rating, dailyLimit: Int, sameSession: Boolean): SavedCard? =
        database.withTransaction {
            val latest = dao.card(card.id)?.toCardSafe() ?: return@withTransaction null
            val now = System.currentTimeMillis()
            val day = reviewDay(now)
            val canRepeat = sameSession && day.includes(latest.schedule.lastReviewAt)
            if (latest.archived || latest.schedule != card.schedule || (latest.schedule.dueAt > now && !canRepeat)) {
                return@withTransaction null
            }
            if (!day.includes(latest.schedule.lastReviewAt)) {
                val reviewed = dao.reviewedResults(day.start, day.end)
                    .mapNotNullTo(mutableSetOf()) { decodeResultCached(it)?.reviewWordKey }
                if (reviewed.size >= dailyLimit && latest.result.reviewWordKey !in reviewed) return@withTransaction null
            }
            val updated = latest.copy(
                schedule = ReviewScheduler.rate(latest.schedule, rating, now),
                firstReviewAt = if (latest.schedule.phase == ReviewPhase.NEW) now else latest.firstReviewAt,
                lastCompletedAt = if (rating == Rating.GOOD) now else latest.lastCompletedAt,
            )
            dao.update(updated.toRow())
            updated
        }

    suspend fun setArchived(ids: List<String>, archived: Boolean): Int = database.withTransaction {
        ids.chunked(900).sumOf { dao.setArchived(it, archived) }
    }

    suspend fun deleteCards(ids: List<String>): Int = database.withTransaction {
        ids.chunked(900).sumOf { dao.deleteCards(it) }
    }

    suspend fun updateNote(id: String, note: String): Boolean {
        require(note.length <= MaxCardNoteLength)
        return dao.updateNote(id, note.trim().takeIf(String::isNotEmpty)) > 0
    }

    suspend fun export(uri: Uri): Int = withContext(Dispatchers.IO) {
        val all = dao.allCards().mapNotNull { it.toCardSafe() }
        val bytes = lexiJson.encodeToString(Backup(BackupVersion, all)).toByteArray(Charsets.UTF_8)
        if (bytes.size > BackupLimit) throw LookupFailure("词库超过当前版本可导出的大小。", "The library is too large to export.")
        resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
            ?: throw IOException("Could not open backup file")
        all.size
    }

    suspend fun exportPdf(
        uri: Uri,
        ids: List<String>,
        colorTheme: PdfColorTheme = PdfColorTheme.BLUE,
    ): Int = withContext(Dispatchers.IO) {
        val cards = loadCardsForPdf(ids)
        resolver.openOutputStream(uri, "wt")?.use { writeVocabularyPdf(it, cards, colorTheme) }
            ?: throw IOException("Could not open PDF")
        cards.size
    }

    suspend fun generatePdfPreviewFile(
        cacheDir: java.io.File,
        ids: List<String>,
        colorTheme: PdfColorTheme = PdfColorTheme.BLUE,
    ): Pair<java.io.File, Int> =
        withContext(Dispatchers.IO) {
            val cards = loadCardsForPdf(ids)
            val folder = java.io.File(cacheDir, "pdf-preview").apply { mkdirs() }
            val staleCutoff = System.currentTimeMillis() - 10 * 60_000L
            folder.listFiles()?.forEach { existing ->
                if (existing.lastModified() < staleCutoff) existing.delete()
            }
            val file = java.io.File.createTempFile("lexi-preview-", ".pdf", folder)
            try {
                file.outputStream().buffered().use { writeVocabularyPdf(it, cards, colorTheme) }
                file to cards.size
            } catch (e: Exception) {
                file.delete()
                throw e
            }
        }

    suspend fun copyPdfFile(source: java.io.File, uri: Uri) = withContext(Dispatchers.IO) {
        if (!source.exists()) throw LookupFailure("预览文件已失效，请重新生成。", "Preview file expired. Please regenerate.")
        resolver.openOutputStream(uri, "wt")?.use { out ->
            source.inputStream().buffered().use { input -> input.copyTo(out) }
        } ?: throw IOException("Could not open PDF")
    }

    private suspend fun loadCardsForPdf(ids: List<String>): List<SavedCard> {
        val cards = database.withTransaction {
            ids.distinct().chunked(900).flatMap { dao.cardsByIds(it) }
        }.sortedWith(compareByDescending<CardRow> { it.savedAt }.thenBy { it.id }).mapNotNull { it.toCardSafe() }
        if (cards.isEmpty()) throw LookupFailure("所选词卡已不存在。", "The selected cards no longer exist.")
        return cards
    }

    suspend fun restore(uri: Uri): BackupImport = withContext(Dispatchers.IO) {
        val raw = resolver.openInputStream(uri)?.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val size = stream.read(buffer)
                if (size < 0) break
                if (output.size() + size > BackupLimit) throw LookupFailure("备份文件过大。", "The backup file is too large.")
                output.write(buffer, 0, size)
            }
            output.toString(Charsets.UTF_8.name())
        } ?: throw IOException("Could not read backup file")
        val backup = try {
            lexiJson.decodeFromString<Backup>(raw)
        } catch (_: SerializationException) {
            throw LookupFailure("无法读取备份，请选择 Lexi 导出的 JSON。", "Choose a valid JSON backup exported from Lexi.")
        }
        if (backup.version != BackupVersion) throw LookupFailure("此备份版本暂不支持。", "This backup version is unsupported.")
        if (backup.cards.any { !it.isValid() } || backup.cards.distinctBy(SavedCard::id).size != backup.cards.size) {
            throw LookupFailure("备份含有无效或重复卡片，未导入。", "The backup contains invalid or duplicate cards.")
        }
        maintenanceLock.withLock {
            database.withTransaction {
                var added = 0
                var updated = 0
                for (card in backup.cards) {
                    val existing = dao.card(card.id)
                    if (existing == null) {
                        if (dao.add(card.toRow()) != -1L) added++
                    } else {
                        val current = existing.toCardSafe()?.result
                        val incoming = card.result
                        if (current == null || (incoming.input == current.input &&
                            incoming.explanation.analysisVersion > current.explanation.analysisVersion)) {
                            dao.update(existing.copy(resultJson = lexiJson.encodeToString(incoming)))
                            if (incoming.explanation.analysisVersion == LookupSchemaVersion) cache(incoming)
                            updated++
                        }
                    }
                }
                BackupImport(added, updated)
            }
        }
    }
}

private const val BackupVersion = 1
private const val BackupLimit = 20 * 1024 * 1024
private const val MaxImageBase64Length = 6 * 1024 * 1024
internal const val MaxCardNoteLength = 4_000

@Serializable
private data class Backup(val version: Int, val cards: List<SavedCard>)

private fun SavedCard.isValid(): Boolean {
    return savedAt in 1..253402300799999L &&
        result.input == result.input.normalized() &&
        result.input.isValid() && result.langGroup == result.subType.language &&
        result.explanation.isValid() && schedule.isValid() && (note?.length ?: 0) <= MaxCardNoteLength &&
        listOfNotNull(firstReviewAt, lastCompletedAt).all { schedule.lastReviewAt != null && it in 1..schedule.lastReviewAt }
}

private fun SavedCard.toRow(encodedResult: String = lexiJson.encodeToString(result)) = CardRow(
    id, encodedResult, savedAt,
    schedule.dueAt, schedule.lastReviewAt, schedule.stability, schedule.difficulty,
    schedule.reviews, schedule.lapses, schedule.phase.name, archived, firstReviewAt, lastCompletedAt, note,
)
