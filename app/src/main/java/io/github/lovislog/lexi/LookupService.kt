package io.github.lovislog.lexi

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal const val DefaultBaseUrl = "https://api.deepseek.com"
internal const val LookupSchemaVersion = 9

internal open class LookupFailure(
    message: String,
    val english: String = "The operation could not be completed. Please try again.",
    val opensSettings: Boolean = false,
) : Exception(message)

internal enum class ProviderProtocol { OPENAI_COMPATIBLE, GEMINI_NATIVE }

private val GeminiActionPathPattern = Regex("/models/[^/]+:(?:stream)?generateContent$", RegexOption.IGNORE_CASE)

internal fun providerProtocol(baseUrl: String): ProviderProtocol {
    val url = baseUrl.trim().toHttpUrlOrNull() ?: return ProviderProtocol.OPENAI_COMPATIBLE
    val path = url.encodedPath.trimEnd('/').lowercase()
    if ("/openai" in path) return ProviderProtocol.OPENAI_COMPATIBLE
    if (url.host.equals("generativelanguage.googleapis.com", ignoreCase = true)) {
        return ProviderProtocol.GEMINI_NATIVE
    }
    if (path.endsWith(":generatecontent") || path.endsWith(":streamgeneratecontent")) {
        return ProviderProtocol.GEMINI_NATIVE
    }
    return ProviderProtocol.OPENAI_COMPATIBLE
}

internal fun providerRoot(baseUrl: String): HttpUrl? = baseUrl.trim().toHttpUrlOrNull()
    ?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty() &&
            it.query == null && it.fragment == null
    }
    ?.let { url ->
        if (providerProtocol(baseUrl) == ProviderProtocol.GEMINI_NATIVE) {
            val trimmed = url.encodedPath.trimEnd('/')
            val withoutAction = trimmed.replace(GeminiActionPathPattern, "")
            val clean = withoutAction.removeSuffix("/models")
            val prefix = if (clean.isEmpty()) "/v1beta" else clean
            url.newBuilder().encodedPath("$prefix/").build()
        } else {
            val path = url.encodedPath.trimEnd('/').removeSuffix("/chat/completions").removeSuffix("/models")
            val prefix = if (path.isEmpty() && url.host == "api.openai.com") "/v1" else path
            url.newBuilder().encodedPath("$prefix/").build()
        }
    }

internal fun endpoint(baseUrl: String): HttpUrl? {
    val root = providerRoot(baseUrl) ?: return null
    return if (providerProtocol(baseUrl) == ProviderProtocol.GEMINI_NATIVE) {
        root.newBuilder().addPathSegment("models").build()
    } else {
        root.newBuilder().addPathSegments("chat/completions").build()
    }
}

internal fun modelsEndpoint(baseUrl: String): HttpUrl? {
    val root = providerRoot(baseUrl) ?: return null
    return if (providerProtocol(baseUrl) == ProviderProtocol.GEMINI_NATIVE) {
        root.newBuilder().addPathSegment("models").addQueryParameter("pageSize", "100").build()
    } else {
        root.newBuilder().addPathSegment("models").build()
    }
}

internal fun geminiGenerateEndpoint(baseUrl: String, model: String, stream: Boolean): HttpUrl? {
    val root = providerRoot(baseUrl) ?: return null
    val modelName = model.trim().removePrefix("models/")
    if (modelName.isEmpty() || '/' in modelName || '?' in modelName || '#' in modelName || ".." in modelName) {
        return null
    }
    val action = if (stream) "streamGenerateContent" else "generateContent"
    val builder = root.newBuilder().addPathSegment("models").addPathSegment("$modelName:$action")
    if (stream) builder.addQueryParameter("alt", "sse")
    return builder.build()
}

internal class LookupService(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(55, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build(),
) {
    private val compatibility = ConcurrentHashMap<Pair<HttpUrl, String>, ChatOptions>()
    private val reasoningClient by lazy {
        client.newBuilder().callTimeout(180, TimeUnit.SECONDS).readTimeout(150, TimeUnit.SECONDS).build()
    }

    suspend fun listModels(config: ProviderConfig): List<String> {
        val protocol = providerProtocol(config.baseUrl)
        val url = modelsEndpoint(config.baseUrl) ?: throw LookupFailure("请输入有效的 HTTPS 接口地址。", "Enter a valid HTTPS endpoint.")
        val request = authenticated(url, config, protocol).get().build()
        val response = try {
            execute(request, config.apiKey, 4 * 1024 * 1024L)
        } catch (failure: ProviderFailure) {
            if (failure.status in setOf(404, 405, 501)) {
                throw LookupFailure("模型列表不可用（HTTP ${failure.status}），可以手动填写 Model。", "Model listing is unavailable (HTTP ${failure.status}). You can enter the model ID manually.")
            }
            throw failure
        }
        val models = try {
            if (protocol == ProviderProtocol.GEMINI_NATIVE) {
                parseGeminiModels(response)
            } else {
                parseOpenAiModels(response)
            }
        } catch (_: SerializationException) {
            throw LookupFailure("接口返回的模型列表格式不正确，可以手动填写 Model。", "The model list was invalid. You can enter the model ID manually.")
        }
        if (models.isEmpty()) throw LookupFailure("接口没有返回模型，可以手动填写 Model。", "The endpoint returned no models. You can enter the model ID manually.")
        return models
    }

    private fun parseOpenAiModels(response: String): List<String> =
        lexiJson.decodeFromString<ModelList>(response).data.mapNotNull { entry ->
            entry.id?.trim()?.takeIf { value -> value.isNotEmpty() && value.length <= 150 }
        }.distinct().sorted()

    private fun parseGeminiModels(response: String): List<String> {
        val root = lexiJson.parseToJsonElement(response) as? JsonObject
            ?: throw SerializationException("Expected JSON object")
        if ("models" in root) {
            return lexiJson.decodeFromString<GeminiModelList>(response).models
                .filter { entry ->
                    entry.supportedGenerationMethods == null ||
                        "generateContent" in entry.supportedGenerationMethods
                }
                .mapNotNull { entry ->
                    entry.name?.trim()?.removePrefix("models/")
                        ?.takeIf { value -> value.isNotEmpty() && value.length <= 150 }
                }
                .distinct()
                .sorted()
        }
        return parseOpenAiModels(response)
    }



    suspend fun verifyProvider(config: ProviderConfig) {
        val prompt = """这是模型连接测试。只返回一个 JSON 对象，例如 {"ok":true}。"""
        val user = JsonPrimitive("返回 JSON 格式的连接确认。")
        completeValidated(config, prompt, user) { json ->
            lexiJson.parseToJsonElement(json) as? JsonObject ?: throw AnalysisFormatFailure("JSON")
        }
    }

    suspend fun explain(input: LookupInput, config: ProviderConfig): Explanation {
        val user = AnalysisRequest(input.text, input.context.takeIf(String::isNotBlank))
        return completeValidated(config, input.systemPrompt, JsonPrimitive(lexiJson.encodeToString(user))) {
            input.decodeAnalysis(it)
        }
    }

    suspend fun explainStreaming(
        input: LookupInput,
        config: ProviderConfig,
        onPreview: (StreamingPreview) -> Unit,
    ): Explanation {
        val user = AnalysisRequest(input.text, input.context.takeIf(String::isNotBlank))
        return completeValidated(
            config = config,
            prompt = input.systemPrompt,
            user = JsonPrimitive(lexiJson.encodeToString(user)),
            streamingQuery = input.text,
            onPreview = onPreview,
        ) { input.decodeAnalysis(it) }
    }

    private suspend fun <T> completeValidated(
        config: ProviderConfig,
        prompt: String,
        user: JsonElement,
        streamingQuery: String? = null,
        onPreview: ((StreamingPreview) -> Unit)? = null,
        validate: (String) -> T,
    ): T {
        suspend fun request(instructions: String): T {
            val content = complete(config, instructions, user, streamingQuery, onPreview)
            return withContext(Dispatchers.Default) {
                try {
                    validate(content)
                } catch (_: SerializationException) {
                    throw AnalysisFormatFailure("JSON")
                }
            }
        }
        return try {
            request(prompt)
        } catch (failure: AnalysisFormatFailure) {
            val retry = "\n上次输出未通过校验。请检查 ${failure.field} 并按模板返回完整 JSON。"
            request(prompt + retry)
        }
    }

    suspend fun explainImage(base64Jpeg: String, context: String, config: ProviderConfig): LookupResult {
        val content = JsonArray(listOf(
            buildJsonObject {
                put("type", "text")
                put("text", lexiJson.encodeToString(AnalysisRequest("", context.takeIf(String::isNotBlank))))
            },
            buildJsonObject {
                put("type", "image_url")
                put("image_url", buildJsonObject { put("url", "data:image/jpeg;base64,$base64Jpeg") })
            },
        ))
        return completeValidated(config, visionSystemPrompt, content) { decodeVisionAnalysis(it, context) }
    }

    private suspend fun complete(
        config: ProviderConfig,
        prompt: String,
        user: JsonElement,
        streamingQuery: String? = null,
        onPreview: ((StreamingPreview) -> Unit)? = null,
    ): String {
        if (providerProtocol(config.baseUrl) == ProviderProtocol.GEMINI_NATIVE) {
            return completeGemini(config, prompt, user, streamingQuery, onPreview)
        }
        val url = endpoint(config.baseUrl) ?: throw LookupFailure("请输入有效的 HTTPS 接口地址。", "Enter a valid HTTPS endpoint.")
        val profile = url to config.model
        var options = compatibility[profile] ?: ChatOptions(completionTokens = url.host == "api.openai.com")
        while (true) {
            try {
                val content = requestContent(config, url, options, prompt, user, streamingQuery, onPreview)
                compatibility[profile] = options
                return content
            } catch (failure: ProviderFailure) {
                options = when {
                    !options.completionTokens && failure.rejects("max_tokens") ->
                        options.copy(completionTokens = true)
                    options.temperature && failure.rejects("temperature") ->
                        options.copy(temperature = false)
                    options.streaming && streamingQuery != null && failure.rejects("stream") ->
                        options.copy(streaming = false)
                    options.thinkingConfig && failure.rejects("thinking", "reasoning", "reasoning_effort") ->
                        options.copy(thinkingConfig = false)
                    else -> throw failure
                }
            }
        }
    }

    private suspend fun completeGemini(
        config: ProviderConfig,
        prompt: String,
        user: JsonElement,
        streamingQuery: String? = null,
        onPreview: ((StreamingPreview) -> Unit)? = null,
    ): String {
        val identity = endpoint(config.baseUrl) ?: throw LookupFailure("请输入有效的 HTTPS 接口地址。", "Enter a valid HTTPS endpoint.")
        val profile = identity to config.model
        var options = compatibility[profile] ?: ChatOptions()
        while (true) {
            try {
                val content = requestGeminiContent(config, options, prompt, user, streamingQuery, onPreview)
                compatibility[profile] = options
                return content
            } catch (failure: ProviderFailure) {
                options = when {
                    options.temperature && failure.rejects("temperature") ->
                        options.copy(temperature = false)
                    options.thinkingConfig && failure.rejects("thinking", "thinkingConfig", "thinkingBudget", "thinkingLevel") ->
                        options.copy(thinkingConfig = false)
                    options.streaming && streamingQuery != null &&
                        (failure.status in setOf(404, 405) || failure.rejects("stream", "alt")) ->
                        options.copy(streaming = false)
                    else -> throw failure
                }
            }
        }
    }

    private suspend fun requestGeminiContent(
        config: ProviderConfig,
        options: ChatOptions,
        prompt: String,
        user: JsonElement,
        streamingQuery: String? = null,
        onPreview: ((StreamingPreview) -> Unit)? = null,
    ): String {
        val efforts = reasoningOptions(config.baseUrl, config.model)
        val effort = config.reasoning.takeIf { it in efforts } ?: ReasoningEffort.DEFAULT
        val thinking = efforts.isNotEmpty() && effort != ReasoningEffort.OFF
        val useStream = streamingQuery != null && onPreview != null && options.streaming
        val url = geminiGenerateEndpoint(config.baseUrl, config.model, useStream)
            ?: throw LookupFailure("请输入有效的 HTTPS 接口地址和模型名称。", "Enter a valid HTTPS endpoint and model ID.")
        val tokens = when {
            effort == ReasoningEffort.MAX -> 65_536
            thinking -> 32_768
            else -> 8_192
        }
        val thinkingConfig = if (options.thinkingConfig && effort != ReasoningEffort.DEFAULT) {
            if (isGemini3Model(config.model)) {
                GeminiThinkingConfig(thinkingLevel = effort.value)
            } else {
                val budget = when (effort) {
                    ReasoningEffort.OFF -> 0
                    ReasoningEffort.MINIMAL, ReasoningEffort.LOW -> 1024
                    ReasoningEffort.MEDIUM -> 4096
                    ReasoningEffort.HIGH -> 16384
                    ReasoningEffort.MAX -> 24576
                    ReasoningEffort.DEFAULT -> null
                }
                budget?.let { GeminiThinkingConfig(thinkingBudget = it) }
            }
        } else null
        val body = GeminiGenerateRequest(
            systemInstruction = GeminiContent(parts = listOf(GeminiPart(text = prompt))),
            contents = listOf(GeminiContent(role = "user", parts = geminiUserParts(user))),
            generationConfig = GeminiGenerationConfig(
                responseMimeType = "application/json",
                temperature = if (options.temperature && !thinking) 0.4 else null,
                maxOutputTokens = tokens,
                thinkingConfig = thinkingConfig,
            ),
        )
        val builder = authenticated(url, config, ProviderProtocol.GEMINI_NATIVE)
        if (useStream) builder.header("Accept", "text/event-stream, application/json")
        val request = builder
            .post(lexiJson.encodeToString(body).toRequestBody("application/json".toMediaType()))
            .build()
        val http = if (thinking) reasoningClient else client
        val limit = if (thinking) 2 * 1024 * 1024L else 256 * 1024L
        if (useStream) {
            return executeGeminiStream(request, config.apiKey, limit, http, streamingQuery, onPreview)
        }
        val response = execute(request, config.apiKey, limit, http)
        return withContext(Dispatchers.Default) { decodeGeminiJson(response) }
    }

    private fun geminiUserParts(user: JsonElement): List<GeminiPart> = when (user) {
        is JsonPrimitive -> listOf(GeminiPart(text = user.content))
        is JsonArray -> user.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                "text" -> obj["text"]?.jsonPrimitive?.contentOrNull?.let { GeminiPart(text = it) }
                "image_url" -> {
                    val dataUrl = obj["image_url"]?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val marker = ";base64,"
                    val index = dataUrl.indexOf(marker)
                    if (dataUrl.startsWith("data:") && index > 5) {
                        val mime = dataUrl.substring(5, index).ifBlank { "image/jpeg" }
                        val data = dataUrl.substring(index + marker.length)
                        GeminiPart(inlineData = GeminiInlineData(mimeType = mime, data = data))
                    } else null
                }
                else -> null
            }
        }
        else -> listOf(GeminiPart(text = user.toString()))
    }

    private fun decodeGeminiJson(response: String): String = decodeResponse {
        val parsed = lexiJson.decodeFromString<GeminiGenerateResponse>(response)
        val candidate = parsed.candidates.firstOrNull()
            ?: throw LookupFailure("AI 没有返回答案，可以重试。", "The model returned no answer. Try again.")
        if (candidate.finishReason == "MAX_TOKENS") {
            throw LookupFailure("AI 输出被截断，可以重试或换一个模型。", "The answer was cut off. Try again or select another model.")
        }
        if (candidate.finishReason != null && candidate.finishReason != "STOP") {
            throw LookupFailure("AI 没有返回完整答案，可以重试。", "The model returned an incomplete answer. Try again.")
        }
        val content = candidate.content?.parts.orEmpty()
            .filter { it.thought != true }
            .mapNotNull { it.text }
            .joinToString("")
            .trim()
        if (content.isEmpty()) throw AnalysisFormatFailure("JSON")
        JsonFence.matchEntire(content)?.groupValues?.get(1) ?: content
    }

    private suspend fun executeGeminiStream(
        request: Request,
        key: String,
        limit: Long,
        http: OkHttpClient,
        query: String,
        onPreview: (StreamingPreview) -> Unit,
    ): String = try {
        receiveGeminiStream(request, key, limit, http, query, onPreview)
    } catch (_: IOException) {
        throw LookupFailure("连接超时或网络不可用，请检查接口地址后重试。", "The network is unavailable or the request timed out. Check the endpoint and try again.")
    }

    private suspend fun receiveGeminiStream(
        request: Request,
        key: String,
        limit: Long,
        http: OkHttpClient,
        query: String,
        onPreview: (StreamingPreview) -> Unit,
    ): String = suspendCancellableCoroutine { continuation ->
        val call = http.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    try {
                        val source = res.body?.source()
                        if (!res.isSuccessful) {
                            val error = if (source != null && !source.request(16 * 1024L + 1)) source.readUtf8() else ""
                            throw providerFailure(res.code, error, key)
                        }
                        if (source == null) throw LookupFailure("AI 返回为空，可以重试。", "The model returned an empty response. Try again.")
                        val contentType = res.header("Content-Type").orEmpty().lowercase()
                        if (!contentType.contains("text/event-stream")) {
                            if (source.request(limit + 1)) {
                                throw LookupFailure("AI 返回内容过长，可以重试。", "The response was too large. Try again.")
                            }
                            continuation.resume(decodeGeminiJson(source.readUtf8()))
                            return
                        }
                        val content = readGeminiSseContent(source, limit, query, onPreview)
                        continuation.resume(content)
                    } catch (failure: LookupFailure) {
                        continuation.resumeWithException(failure)
                    } catch (failure: IOException) {
                        continuation.resumeWithException(failure)
                    }
                }
            }
        })
    }

    private fun readGeminiSseContent(
        source: BufferedSource,
        limit: Long,
        query: String,
        onPreview: (StreamingPreview) -> Unit,
    ): String {
        val accumulated = StringBuilder(1024)
        var finishReason: String? = null
        var sawThinking = false
        var lastPreviewNanos: Long? = null
        var totalChars = 0L
        while (true) {
            val line = source.readUtf8Line() ?: break
            val trimmed = line.trim()
            if (trimmed.isEmpty() || !trimmed.startsWith("data:")) continue
            val payload = trimmed.removePrefix("data:").trim()
            if (payload == "[DONE]" || payload.isEmpty()) continue
            totalChars += payload.length
            if (totalChars > limit * 4) {
                throw LookupFailure("AI 返回内容过长，可以重试。", "The response was too large. Try again.")
            }
            val chunk = try {
                lexiJson.decodeFromString<GeminiGenerateResponse>(payload)
            } catch (_: SerializationException) {
                continue
            }
            val candidate = chunk.candidates.firstOrNull() ?: continue
            candidate.finishReason?.takeIf(String::isNotBlank)?.let { finishReason = it }
            for (part in candidate.content?.parts.orEmpty()) {
                if (part.thought == true) {
                    if (accumulated.isEmpty() && !sawThinking) {
                        sawThinking = true
                        onPreview(StreamingPreview(query = query, thinking = true))
                    }
                    continue
                }
                val text = part.text
                if (!text.isNullOrEmpty()) {
                    accumulated.append(text)
                    if (accumulated.length > limit) {
                        throw LookupFailure("AI 返回内容过长，可以重试。", "The response was too large. Try again.")
                    }
                    val now = System.nanoTime()
                    val previous = lastPreviewNanos
                    if (previous == null || now - previous >= 45_000_000L) {
                        val preview = extractStreamingPreview(accumulated.toString(), query, thinking = false)
                        if (preview.hasContent) {
                            lastPreviewNanos = now
                            onPreview(preview)
                        }
                    }
                }
            }
        }
        if (finishReason == "MAX_TOKENS") {
            throw LookupFailure("AI 输出被截断，可以重试或换一个模型。", "The answer was cut off. Try again or select another model.")
        }
        if (finishReason != null && finishReason != "STOP") {
            throw LookupFailure("AI 没有返回完整答案，可以重试。", "The model returned an incomplete answer. Try again.")
        }
        val content = accumulated.toString().trim()
        if (content.isEmpty()) throw AnalysisFormatFailure("JSON")
        return JsonFence.matchEntire(content)?.groupValues?.get(1) ?: content
    }

    private suspend fun requestContent(
        config: ProviderConfig,
        url: HttpUrl,
        options: ChatOptions,
        prompt: String,
        user: JsonElement,
        streamingQuery: String? = null,
        onPreview: ((StreamingPreview) -> Unit)? = null,
    ): String {
        val efforts = reasoningOptions(config.baseUrl, config.model)
        val effort = config.reasoning.takeIf { it in efforts } ?: ReasoningEffort.DEFAULT
        val thinking = efforts.isNotEmpty() && effort != ReasoningEffort.OFF
        val useStream = streamingQuery != null && onPreview != null && options.streaming
        val tokens = when {
            effort == ReasoningEffort.MAX -> 65_536
            thinking -> 32_768
            else -> 8_192
        }
        val body = ChatRequest(
            model = config.model,
            messages = listOf(Message("system", JsonPrimitive(prompt)), Message("user", user)),
            response_format = Format("json_object"),
            temperature = if (options.temperature && !thinking) 0.4 else null,
            max_tokens = tokens.takeUnless { options.completionTokens },
            max_completion_tokens = tokens.takeIf { options.completionTokens },
            thinking = if (options.thinkingConfig && effort == ReasoningEffort.OFF) Format("disabled") else null,
            reasoning_effort = if (options.thinkingConfig) effort.value.takeUnless { effort == ReasoningEffort.OFF } else null,
            stream = true.takeIf { useStream },
        )
        val builder = authenticated(url, config, ProviderProtocol.OPENAI_COMPATIBLE)
        if (useStream) builder.header("Accept", "text/event-stream, application/json")
        val request = builder
            .post(lexiJson.encodeToString(body).toRequestBody("application/json".toMediaType()))
            .build()
        val http = if (thinking) reasoningClient else client
        val limit = if (thinking) 2 * 1024 * 1024L else 256 * 1024L
        if (useStream) {
            return executeStream(request, config.apiKey, limit, http, streamingQuery, onPreview)
        }
        val response = execute(request, config.apiKey, limit, http)
        return withContext(Dispatchers.Default) { decodeChatJson(response) }
    }

    private fun decodeChatJson(response: String): String = decodeResponse {
        val choice = lexiJson.decodeFromString<ChatResponse>(response).choices.firstOrNull()
            ?: throw LookupFailure("AI 没有返回答案，可以重试。", "The model returned no answer. Try again.")
        if (choice.finish_reason == "length") {
            throw LookupFailure("AI 输出被截断，可以重试或换一个模型。", "The answer was cut off. Try again or select another model.")
        }
        val content = choice.message.content?.trim()
        if (choice.finish_reason != null && choice.finish_reason != "stop") {
            throw LookupFailure("AI 没有返回完整答案，可以重试。", "The model returned an incomplete answer. Try again.")
        }
        if (content.isNullOrEmpty()) throw AnalysisFormatFailure("JSON")
        JsonFence.matchEntire(content)?.groupValues?.get(1) ?: content
    }

    private suspend fun executeStream(
        request: Request,
        key: String,
        limit: Long,
        http: OkHttpClient,
        query: String,
        onPreview: (StreamingPreview) -> Unit,
    ): String = try {
        receiveStream(request, key, limit, http, query, onPreview)
    } catch (_: IOException) {
        throw LookupFailure("连接超时或网络不可用，请检查接口地址后重试。", "The network is unavailable or the request timed out. Check the endpoint and try again.")
    }

    private suspend fun receiveStream(
        request: Request,
        key: String,
        limit: Long,
        http: OkHttpClient,
        query: String,
        onPreview: (StreamingPreview) -> Unit,
    ): String = suspendCancellableCoroutine { continuation ->
        val call = http.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    try {
                        val source = res.body?.source()
                        if (!res.isSuccessful) {
                            val error = if (source != null && !source.request(16 * 1024L + 1)) source.readUtf8() else ""
                            throw providerFailure(res.code, error, key)
                        }
                        if (source == null) throw LookupFailure("AI 返回为空，可以重试。", "The model returned an empty response. Try again.")
                        val contentType = res.header("Content-Type").orEmpty().lowercase()
                        if (!contentType.contains("text/event-stream")) {
                            if (source.request(limit + 1)) {
                                throw LookupFailure("AI 返回内容过长，可以重试。", "The response was too large. Try again.")
                            }
                            continuation.resume(decodeChatJson(source.readUtf8()))
                            return
                        }
                        val content = readSseContent(source, limit, query, onPreview)
                        continuation.resume(content)
                    } catch (failure: LookupFailure) {
                        continuation.resumeWithException(failure)
                    } catch (failure: IOException) {
                        continuation.resumeWithException(failure)
                    }
                }
            }
        })
    }

    private fun readSseContent(
        source: BufferedSource,
        limit: Long,
        query: String,
        onPreview: (StreamingPreview) -> Unit,
    ): String {
        val accumulated = StringBuilder(1024)
        var finishReason: String? = null
        var sawThinking = false
        var lastPreviewNanos: Long? = null
        var totalChars = 0L
        while (true) {
            val line = source.readUtf8Line() ?: break
            val trimmed = line.trim()
            if (trimmed.isEmpty() || !trimmed.startsWith("data:")) continue
            val payload = trimmed.removePrefix("data:").trim()
            if (payload == "[DONE]") break
            totalChars += payload.length
            if (totalChars > limit * 4) {
                throw LookupFailure("AI 返回内容过长，可以重试。", "The response was too large. Try again.")
            }
            val chunk = try {
                lexiJson.decodeFromString<StreamChunk>(payload)
            } catch (_: SerializationException) {
                continue
            }
            val choice = chunk.choices.firstOrNull() ?: continue
            choice.finish_reason?.takeIf(String::isNotBlank)?.let { finishReason = it }
            val delta = choice.delta
            val reasoning = delta?.reasoning_content
            val text = delta?.content
            if (!reasoning.isNullOrEmpty() && accumulated.isEmpty() && !sawThinking) {
                sawThinking = true
                onPreview(StreamingPreview(query = query, thinking = true))
            }
            if (!text.isNullOrEmpty()) {
                accumulated.append(text)
                if (accumulated.length > limit) {
                    throw LookupFailure("AI 返回内容过长，可以重试。", "The response was too large. Try again.")
                }
                val now = System.nanoTime()
                val previous = lastPreviewNanos
                if (previous == null || now - previous >= 45_000_000L) {
                    val preview = extractStreamingPreview(accumulated.toString(), query, thinking = false)
                    if (preview.hasContent) {
                        lastPreviewNanos = now
                        onPreview(preview)
                    }
                }
            }
        }
        if (finishReason == "length") {
            throw LookupFailure("AI 输出被截断，可以重试或换一个模型。", "The answer was cut off. Try again or select another model.")
        }
        if (finishReason != null && finishReason != "stop") {
            throw LookupFailure("AI 没有返回完整答案，可以重试。", "The model returned an incomplete answer. Try again.")
        }
        val content = accumulated.toString().trim()
        if (content.isEmpty()) throw AnalysisFormatFailure("JSON")
        return JsonFence.matchEntire(content)?.groupValues?.get(1) ?: content
    }

    private inline fun <T> decodeResponse(block: () -> T): T = try {
        block()
    } catch (_: SerializationException) {
        throw LookupFailure("AI 返回格式不正确，可以重试。", "The answer had an invalid format. Try again.")
    }

    private fun authenticated(
        url: HttpUrl,
        config: ProviderConfig,
        protocol: ProviderProtocol = ProviderProtocol.OPENAI_COMPATIBLE,
    ): Request.Builder = Request.Builder()
        .url(url)
        .apply {
            if (protocol == ProviderProtocol.GEMINI_NATIVE) {
                header("x-goog-api-key", config.apiKey)
            } else {
                header("Authorization", "Bearer ${config.apiKey}")
            }
        }
        .header("Accept", "application/json")

    private suspend fun execute(request: Request, key: String, limit: Long, http: OkHttpClient = client): String =
        try {
            receive(request, key, limit, http)
        } catch (_: IOException) {
            throw LookupFailure("连接超时或网络不可用，请检查接口地址后重试。", "The network is unavailable or the request timed out. Check the endpoint and try again.")
        }

    private suspend fun receive(request: Request, key: String, limit: Long, http: OkHttpClient): String = suspendCancellableCoroutine { continuation ->
        val call = http.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        val source = it.body?.source()
                        if (!it.isSuccessful) {
                            val error = if (source != null && !source.request(16 * 1024L + 1)) source.readUtf8() else ""
                            throw providerFailure(it.code, error, key)
                        }
                        if (source == null) throw LookupFailure("AI 返回为空，可以重试。", "The model returned an empty response. Try again.")
                        if (source.request(limit + 1)) {
                            throw LookupFailure("AI 返回内容过长，可以重试。", "The response was too large. Try again.")
                        }
                        continuation.resume(source.readUtf8())
                    } catch (failure: LookupFailure) {
                        continuation.resumeWithException(failure)
                    } catch (failure: IOException) {
                        continuation.resumeWithException(failure)
                    }
                }
            }
        })
    }
}

private data class ChatOptions(
    val completionTokens: Boolean = false,
    val temperature: Boolean = true,
    val streaming: Boolean = true,
    val thinkingConfig: Boolean = true,
)

private val JsonFence = Regex("```(?:json)?\\s*([\\s\\S]*?)\\s*```", RegexOption.IGNORE_CASE)
private val CredentialPattern = Regex("(?i)\\b(?:Bearer\\s+|sk[-_]|AIza)[A-Za-z0-9_.*-]+")

private class ProviderFailure(
    val status: Int,
    private val detail: String,
    message: String,
    english: String,
) : LookupFailure(message, english, opensSettings = status in setOf(400, 401, 403, 404, 422)) {
    fun rejects(vararg names: String): Boolean {
        if (status != 400 && status != 422) return false
        val lower = detail.lowercase()
        return names.any { it in lower } && listOf(
            "not support", "unsupported", "not allowed", "only the default", "unknown", "unrecognized", "unexpected",
            "not implemented", "不支持", "未知参数",
        ).any { it in lower }
    }
}

private fun providerFailure(status: Int, body: String, key: String): ProviderFailure {
    val root = try {
        lexiJson.parseToJsonElement(body) as? JsonObject
    } catch (_: SerializationException) {
        null
    }
    val error = root?.get("error")
    val details = (error as? JsonObject) ?: root
    val reason = listOf("code", "param", "message").mapNotNull { field ->
        (details?.get(field) as? JsonPrimitive)?.contentOrNull
    }.ifEmpty { listOfNotNull((error as? JsonPrimitive)?.contentOrNull) }.joinToString(" · ")
    val redacted = reason.replace(key, "[密钥已隐藏]").replace(CredentialPattern, "[密钥已隐藏]")
        .replace(Regex("[\\p{Cntrl}\\p{Cf}]"), " ").trim()
    val summary = when (status) {
        400, 422 -> "接口拒绝了请求，请检查设置中的模型和接口地址"
        401 -> "API Key 无效或已过期，请检查设置"
        403 -> "接口拒绝访问，请检查 API Key 的权限"
        402 -> "供应商账户余额不足"
        404 -> "接口或模型不存在，请检查设置"
        429 -> "接口已限流或额度用尽"
        else -> "AI 接口请求失败"
    }
    val message = "$summary（HTTP $status）" + if (redacted.isEmpty()) "。" else "\n${redacted.take(220)}"
    val english = when (status) {
        400, 422 -> "The provider rejected the request. Check your model and endpoint"
        401 -> "The API key is invalid or expired"
        403 -> "Access denied. Check your API key permissions"
        402 -> "The provider account has insufficient credit"
        404 -> "The endpoint or model could not be found"
        429 -> "The provider rate limit or quota has been reached"
        else -> "The AI request failed"
    }
    return ProviderFailure(status, redacted, message, "$english (HTTP $status)." +
        if (redacted.isEmpty()) "" else "\n${redacted.take(220)}")
}

@Serializable
private data class ModelList(val data: List<ModelEntry>)

@Serializable
private data class ModelEntry(val id: String? = null)

@Serializable
private data class ChatRequest(
    val model: String,
    val messages: List<Message>,
    val response_format: Format,
    val temperature: Double? = null,
    val max_tokens: Int? = null,
    val max_completion_tokens: Int? = null,
    val thinking: Format? = null,
    val reasoning_effort: String? = null,
    val stream: Boolean? = null,
)

@Serializable
private data class Format(val type: String)

@Serializable
private data class Message(val role: String, val content: JsonElement)

@Serializable
private data class ChatResponse(val choices: List<Choice>)

@Serializable
private data class Choice(val message: Reply, val finish_reason: String? = null)

@Serializable
private data class Reply(val content: String? = null)

@Serializable
private data class StreamChunk(val choices: List<StreamChoice> = emptyList())

@Serializable
private data class StreamChoice(val delta: StreamDelta? = null, val finish_reason: String? = null)

@Serializable
private data class StreamDelta(
    val content: String? = null,
    val reasoning_content: String? = null,
)

@Serializable
private data class GeminiModelList(val models: List<GeminiModelEntry> = emptyList())

@Serializable
private data class GeminiModelEntry(
    val name: String? = null,
    val supportedGenerationMethods: List<String>? = null,
)

@Serializable
private data class GeminiGenerateRequest(
    val systemInstruction: GeminiContent? = null,
    val contents: List<GeminiContent>,
    val generationConfig: GeminiGenerationConfig,
)

@Serializable
private data class GeminiContent(
    val role: String? = null,
    val parts: List<GeminiPart> = emptyList(),
)

@Serializable
private data class GeminiPart(
    val text: String? = null,
    val thought: Boolean? = null,
    val inlineData: GeminiInlineData? = null,
)

@Serializable
private data class GeminiInlineData(
    val mimeType: String,
    val data: String,
)

@Serializable
private data class GeminiGenerationConfig(
    val responseMimeType: String? = null,
    val temperature: Double? = null,
    val maxOutputTokens: Int? = null,
    val thinkingConfig: GeminiThinkingConfig? = null,
)

@Serializable
private data class GeminiThinkingConfig(
    val thinkingBudget: Int? = null,
    val thinkingLevel: String? = null,
)

@Serializable
private data class GeminiGenerateResponse(
    val candidates: List<GeminiCandidate> = emptyList(),
)

@Serializable
private data class GeminiCandidate(
    val content: GeminiContent? = null,
    val finishReason: String? = null,
)
