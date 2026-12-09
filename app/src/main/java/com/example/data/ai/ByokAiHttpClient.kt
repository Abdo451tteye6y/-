package com.example.data.ai

import android.util.Base64
import android.util.Log
import com.example.data.model.AiModelOption
import com.example.data.model.AiProviderType
import com.example.data.model.AssistantAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private const val BYOK_TAG = "ByokAiHttpClient"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

data class InlineBinaryAttachment(
    val bytes: ByteArray,
    val mimeType: String
)

data class ByokChatTurn(
    val isFromUser: Boolean,
    val text: String,
    val inlineParts: List<InlineBinaryAttachment> = emptyList()
)

class ByokAiHttpClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun streamChat(
        modelOption: AiModelOption,
        systemInstruction: String,
        turns: List<ByokChatTurn>,
        userQuestion: String
    ): Flow<String> = when (modelOption.providerType) {
        AiProviderType.GOOGLE_GEMINI -> streamGeminiChat(
            modelOption = modelOption,
            systemInstruction = systemInstruction,
            turns = turns,
            userQuestion = userQuestion
        )
        AiProviderType.OPENAI_COMPATIBLE -> streamOpenAiChat(
            modelOption = modelOption,
            systemInstruction = systemInstruction,
            turns = turns,
            userQuestion = userQuestion
        )
        AiProviderType.FIREBASE_BUILTIN -> error("Built-in model routed directly via Firebase AI")
    }

    suspend fun generateJson(
        modelOption: AiModelOption,
        systemInstruction: String,
        jsonFormatGuide: String,
        promptText: String,
        inlineParts: List<InlineBinaryAttachment> = emptyList()
    ): String = withContext(Dispatchers.IO) {
        when (modelOption.providerType) {
            AiProviderType.GOOGLE_GEMINI -> generateGeminiJson(
                modelOption = modelOption,
                systemInstruction = systemInstruction,
                jsonFormatGuide = jsonFormatGuide,
                promptText = promptText,
                inlineParts = inlineParts
            )
            AiProviderType.OPENAI_COMPATIBLE -> generateOpenAiJson(
                modelOption = modelOption,
                systemInstruction = systemInstruction,
                jsonFormatGuide = jsonFormatGuide,
                promptText = promptText,
                inlineParts = inlineParts
            )
            AiProviderType.FIREBASE_BUILTIN -> error("Built-in model routed directly via Firebase AI")
        }
    }

    suspend fun runAssistantToolsChat(
        modelOption: AiModelOption,
        systemInstruction: String,
        turns: List<ByokChatTurn>,
        userContentText: String,
        inlineParts: List<InlineBinaryAttachment>,
        onExecuteTool: suspend (name: String, args: JSONObject) -> ToolExecutionResult
    ): AssistantChatReply = withContext(Dispatchers.IO) {
        when (modelOption.providerType) {
            AiProviderType.GOOGLE_GEMINI -> runGeminiToolsLoop(
                modelOption = modelOption,
                systemInstruction = systemInstruction,
                turns = turns,
                userContentText = userContentText,
                inlineParts = inlineParts,
                onExecuteTool = onExecuteTool
            )
            AiProviderType.OPENAI_COMPATIBLE -> runOpenAiToolsLoop(
                modelOption = modelOption,
                systemInstruction = systemInstruction,
                turns = turns,
                userContentText = userContentText,
                inlineParts = inlineParts,
                onExecuteTool = onExecuteTool
            )
            AiProviderType.FIREBASE_BUILTIN -> error("Built-in model routed directly via Firebase AI")
        }
    }

    // region Google Gemini REST API

    private fun buildGeminiUrl(modelOption: AiModelOption, method: String): String {
        val cleanBase = modelOption.baseUrl.trim().trimEnd('/')
            .ifBlank { AiProviderType.GOOGLE_GEMINI.defaultBaseUrl }
            .removeSuffix("/models")
        val cleanModel = modelOption.modelId.trim().removePrefix("models/")
        val encodedModel = URLEncoder.encode(cleanModel, "UTF-8").replace("+", "%20")
        return "$cleanBase/models/$encodedModel:$method"
    }

    private fun buildGeminiContents(
        turns: List<ByokChatTurn>,
        finalUserText: String,
        finalInlineParts: List<InlineBinaryAttachment> = emptyList()
    ): JSONArray {
        val contents = JSONArray()
        turns.forEach { turn ->
            contents.put(
                JSONObject().apply {
                    put("role", if (turn.isFromUser) "user" else "model")
                    put("parts", buildGeminiParts(turn.text, turn.inlineParts))
                }
            )
        }
        if (finalUserText.isNotBlank() || finalInlineParts.isNotEmpty()) {
            contents.put(
                JSONObject().apply {
                    put("role", "user")
                    put("parts", buildGeminiParts(finalUserText, finalInlineParts))
                }
            )
        }
        return contents
    }

    private fun buildGeminiParts(
        text: String,
        inlineParts: List<InlineBinaryAttachment>
    ): JSONArray {
        val parts = JSONArray()
        inlineParts.forEach { part ->
            parts.put(
                JSONObject().apply {
                    put(
                        "inlineData",
                        JSONObject().apply {
                            put("mimeType", part.mimeType)
                            put("data", Base64.encodeToString(part.bytes, Base64.NO_WRAP))
                        }
                    )
                }
            )
        }
        if (text.isNotBlank()) {
            parts.put(JSONObject().apply { put("text", text) })
        }
        return parts
    }

    private fun streamGeminiChat(
        modelOption: AiModelOption,
        systemInstruction: String,
        turns: List<ByokChatTurn>,
        userQuestion: String
    ): Flow<String> = flow {
        val url = buildGeminiUrl(modelOption, "streamGenerateContent?alt=sse")
        val payload = JSONObject().apply {
            if (systemInstruction.isNotBlank()) {
                put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                )
            }
            put("contents", buildGeminiContents(turns, userQuestion))
        }
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", modelOption.apiKey.trim())
            .addHeader("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val accumulated = StringBuilder()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw mapProviderHttpError(response.code, response.body?.string().orEmpty(), modelOption)
            }
            val source = response.body?.source() ?: throw IOException("استجابة فارغة من خادم Gemini")
            while (!source.exhausted()) {
                currentCoroutineContext().ensureActive()
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                if (data.isEmpty() || data == "[DONE]") continue
                val delta = extractGeminiTextFromPayload(data)
                if (delta.isNotEmpty()) {
                    accumulated.append(delta)
                    emit(accumulated.toString())
                }
            }
        }
        if (accumulated.isBlank()) {
            throw IllegalStateException("لم يُرجع النموذج أي نص.")
        }
    }.flowOn(Dispatchers.IO)

    private fun generateGeminiJson(
        modelOption: AiModelOption,
        systemInstruction: String,
        jsonFormatGuide: String,
        promptText: String,
        inlineParts: List<InlineBinaryAttachment>
    ): String {
        val url = buildGeminiUrl(modelOption, "generateContent")
        val fullInstruction = buildString {
            append(systemInstruction)
            if (jsonFormatGuide.isNotBlank()) {
                append("\n\nأعد النتيجة بصيغة JSON صالحة فقط بدون أي نص خارجي أو علامات Markdown:\n")
                append(jsonFormatGuide)
            }
        }
        val payload = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", fullInstruction)))
            )
            put("contents", buildGeminiContents(emptyList(), promptText, inlineParts))
            put(
                "generationConfig",
                JSONObject().apply {
                    put("responseMimeType", "application/json")
                }
            )
        }
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", modelOption.apiKey.trim())
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw mapProviderHttpError(response.code, rawBody, modelOption)
            }
            val text = extractGeminiTextFromPayload(rawBody)
            return extractJsonObjectString(text)
        }
    }

    private suspend fun runGeminiToolsLoop(
        modelOption: AiModelOption,
        systemInstruction: String,
        turns: List<ByokChatTurn>,
        userContentText: String,
        inlineParts: List<InlineBinaryAttachment>,
        onExecuteTool: suspend (name: String, args: JSONObject) -> ToolExecutionResult
    ): AssistantChatReply {
        val url = buildGeminiUrl(modelOption, "generateContent")
        val contents = buildGeminiContents(turns, userContentText, inlineParts)
        val toolsArray = JSONArray().put(
            JSONObject().put("functionDeclarations", buildGeminiFunctionDeclarations())
        )
        val executedActions = mutableListOf<AssistantAction>()
        var finalReplyText = ""

        for (round in 0 until 5) {
            val payload = JSONObject().apply {
                put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                )
                put("contents", contents)
                put("tools", toolsArray)
            }
            val request = Request.Builder()
                .url(url)
                .addHeader("x-goog-api-key", modelOption.apiKey.trim())
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val responseJson = client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw mapProviderHttpError(response.code, rawBody, modelOption)
                }
                JSONObject(rawBody)
            }

            val candidate = responseJson.optJSONArray("candidates")?.optJSONObject(0)
            val modelContent = candidate?.optJSONObject("content") ?: break
            contents.put(modelContent)

            val parts = modelContent.optJSONArray("parts") ?: JSONArray()
            val functionCalls = mutableListOf<Pair<String, JSONObject>>()
            val textBuffer = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                val callObj = part.optJSONObject("functionCall")
                if (callObj != null) {
                    val name = callObj.optString("name").trim()
                    val args = callObj.optJSONObject("args") ?: JSONObject()
                    if (name.isNotEmpty()) functionCalls.add(name to args)
                } else {
                    val t = part.optString("text")
                    if (t.isNotEmpty()) textBuffer.append(t)
                }
            }

            if (functionCalls.isEmpty()) {
                finalReplyText = textBuffer.toString().trim()
                break
            }

            val responseParts = JSONArray()
            for ((fnName, argsObj) in functionCalls) {
                val exec = onExecuteTool(fnName, argsObj)
                exec.action?.let { executedActions.add(it) }
                val fnResponseJson = runCatching { JSONObject(exec.responseJson.toString()) }
                    .getOrDefault(JSONObject())
                responseParts.put(
                    JSONObject().put(
                        "functionResponse",
                        JSONObject().apply {
                            put("name", fnName)
                            put("response", fnResponseJson)
                        }
                    )
                )
            }
            contents.put(
                JSONObject().apply {
                    put("role", "user")
                    put("parts", responseParts)
                }
            )
        }

        val resolved = finalReplyText.ifBlank {
            if (executedActions.isNotEmpty()) {
                executedActions.joinToString("\n") { "• ${it.summary}" }
            } else {
                "تمت معالجة طلبك."
            }
        }
        return AssistantChatReply(
            text = resolved,
            actions = executedActions.distinctBy { "${it.type}_${it.summary}" }
        )
    }

    private fun extractGeminiTextFromPayload(rawJson: String): String {
        val root = JSONObject(rawJson)
        val candidates = root.optJSONArray("candidates") ?: return ""
        val sb = StringBuilder()
        for (c in 0 until candidates.length()) {
            val parts = candidates.optJSONObject(c)
                ?.optJSONObject("content")
                ?.optJSONArray("parts") ?: continue
            for (p in 0 until parts.length()) {
                val partObj = parts.optJSONObject(p) ?: continue
                if (partObj.optBoolean("thought", false)) continue
                val t = partObj.optString("text")
                if (t.isNotEmpty()) sb.append(t)
            }
        }
        return sb.toString()
    }

    // endregion

    // region OpenAI-Compatible API

    private fun buildOpenAiCompletionsUrl(modelOption: AiModelOption): String {
        val cleanBase = modelOption.baseUrl.trim().trimEnd('/')
            .ifBlank { AiProviderType.OPENAI_COMPATIBLE.defaultBaseUrl }
        return if (cleanBase.endsWith("/chat/completions")) {
            cleanBase
        } else {
            "$cleanBase/chat/completions"
        }
    }

    private fun validateOpenAiBinaryParts(inlineParts: List<InlineBinaryAttachment>) {
        inlineParts.forEach { part ->
            when {
                part.mimeType.equals("application/pdf", ignoreCase = true) -> {
                    throw IllegalStateException(
                        "قراءة ملفات PDF مباشرةً تتطلب نموذجاً متعدد الوسائط مثل Google Gemini أو نموذج رفيق المدمج."
                    )
                }
                part.mimeType.startsWith("image/", ignoreCase = true) -> Unit
                part.mimeType.startsWith("audio/", ignoreCase = true) -> Unit
                else -> {
                    throw IllegalStateException(
                        "هذا النوع من المرفقات (${part.mimeType}) مدعوم عبر نماذج Google Gemini أو نموذج رفيق المدمج."
                    )
                }
            }
        }
    }

    private fun buildOpenAiUserContent(
        text: String,
        inlineParts: List<InlineBinaryAttachment>,
        allowDropUnsupportedPdfIfHasText: Boolean
    ): Any {
        val filteredParts = if (allowDropUnsupportedPdfIfHasText && text.isNotBlank()) {
            inlineParts.filterNot { it.mimeType.equals("application/pdf", ignoreCase = true) }
        } else {
            validateOpenAiBinaryParts(inlineParts)
            inlineParts
        }
        if (filteredParts.isEmpty()) {
            return text
        }
        val contentArr = JSONArray()
        if (text.isNotBlank()) {
            contentArr.put(
                JSONObject().apply {
                    put("type", "text")
                    put("text", text)
                }
            )
        }
        filteredParts.forEach { part ->
            val b64 = Base64.encodeToString(part.bytes, Base64.NO_WRAP)
            when {
                part.mimeType.startsWith("image/", ignoreCase = true) -> {
                    contentArr.put(
                        JSONObject().apply {
                            put("type", "image_url")
                            put(
                                "image_url",
                                JSONObject().put("url", "data:${part.mimeType};base64,$b64")
                            )
                        }
                    )
                }
                part.mimeType.startsWith("audio/", ignoreCase = true) -> {
                    val format = when {
                        part.mimeType.contains("wav") -> "wav"
                        part.mimeType.contains("mp3") || part.mimeType.contains("mpeg") -> "mp3"
                        part.mimeType.contains("ogg") -> "ogg"
                        else -> "mp3"
                    }
                    contentArr.put(
                        JSONObject().apply {
                            put("type", "input_audio")
                            put(
                                "input_audio",
                                JSONObject().apply {
                                    put("data", b64)
                                    put("format", format)
                                }
                            )
                        }
                    )
                }
            }
        }
        return contentArr
    }

    private fun buildOpenAiMessages(
        systemInstruction: String,
        turns: List<ByokChatTurn>,
        finalUserText: String,
        finalInlineParts: List<InlineBinaryAttachment> = emptyList(),
        allowDropPdfWhenHasText: Boolean = false
    ): JSONArray {
        val messages = JSONArray()
        if (systemInstruction.isNotBlank()) {
            messages.put(
                JSONObject().apply {
                    put("role", "system")
                    put("content", systemInstruction)
                }
            )
        }
        turns.forEach { turn ->
            messages.put(
                JSONObject().apply {
                    put("role", if (turn.isFromUser) "user" else "assistant")
                    put(
                        "content",
                        buildOpenAiUserContent(
                            text = turn.text,
                            inlineParts = turn.inlineParts,
                            allowDropUnsupportedPdfIfHasText = allowDropPdfWhenHasText
                        )
                    )
                }
            )
        }
        if (finalUserText.isNotBlank() || finalInlineParts.isNotEmpty()) {
            messages.put(
                JSONObject().apply {
                    put("role", "user")
                    put(
                        "content",
                        buildOpenAiUserContent(
                            text = finalUserText,
                            inlineParts = finalInlineParts,
                            allowDropUnsupportedPdfIfHasText = allowDropPdfWhenHasText
                        )
                    )
                }
            )
        }
        return messages
    }

    private fun streamOpenAiChat(
        modelOption: AiModelOption,
        systemInstruction: String,
        turns: List<ByokChatTurn>,
        userQuestion: String
    ): Flow<String> = flow {
        val url = buildOpenAiCompletionsUrl(modelOption)
        val messages = buildOpenAiMessages(
            systemInstruction = systemInstruction,
            turns = turns,
            finalUserText = userQuestion,
            allowDropPdfWhenHasText = true
        )
        val payload = JSONObject().apply {
            put("model", modelOption.modelId.trim())
            put("messages", messages)
            put("stream", true)
        }
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer ${modelOption.apiKey.trim()}")
            .addHeader("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val accumulated = StringBuilder()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw mapProviderHttpError(response.code, response.body?.string().orEmpty(), modelOption)
            }
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            val source = response.body?.source() ?: throw IOException("استجابة فارغة من خادم النموذج")

            // Handle non-streaming JSON fallback gracefully if a proxy ignores stream=true
            if (!contentType.contains("event-stream") && contentType.contains("json")) {
                val raw = source.readUtf8()
                val text = extractOpenAiTextFromPayload(raw)
                if (text.isNotBlank()) {
                    emit(text)
                    return@flow
                }
            }

            while (!source.exhausted()) {
                currentCoroutineContext().ensureActive()
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                if (data.isEmpty() || data == "[DONE]") continue
                val chunkJson = runCatching { JSONObject(data) }.getOrNull() ?: continue
                val delta = chunkJson.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("delta")
                    ?.optString("content")
                    .orEmpty()
                if (delta.isNotEmpty()) {
                    accumulated.append(delta)
                    emit(stripThinkingTags(accumulated.toString()))
                }
            }
        }
        if (accumulated.isBlank()) {
            throw IllegalStateException("لم يُرجع النموذج إجابة.")
        }
    }.flowOn(Dispatchers.IO)

    private fun generateOpenAiJson(
        modelOption: AiModelOption,
        systemInstruction: String,
        jsonFormatGuide: String,
        promptText: String,
        inlineParts: List<InlineBinaryAttachment>
    ): String {
        val url = buildOpenAiCompletionsUrl(modelOption)
        val allowDropPdf = promptText.isNotBlank() && !promptText.contains("اقرأ هذا المنهج الدراسي المرفق")
        val fullInstruction = buildString {
            append(systemInstruction)
            append("\n\nأعد الإجابة بصيغة JSON object صالحة فقط بدون أي شروحات إضافية أو علامات Markdown.")
            if (jsonFormatGuide.isNotBlank()) {
                append("\nالبنية المطلوبة للـ JSON:\n")
                append(jsonFormatGuide)
            }
        }
        val messages = buildOpenAiMessages(
            systemInstruction = fullInstruction,
            turns = emptyList(),
            finalUserText = promptText,
            finalInlineParts = inlineParts,
            allowDropPdfWhenHasText = allowDropPdf
        )

        val responseText = executeOpenAiJsonRequest(
            url = url,
            modelOption = modelOption,
            messages = messages,
            includeResponseFormat = true
        )
        return extractJsonObjectString(responseText)
    }

    private fun executeOpenAiJsonRequest(
        url: String,
        modelOption: AiModelOption,
        messages: JSONArray,
        includeResponseFormat: Boolean
    ): String {
        val payload = JSONObject().apply {
            put("model", modelOption.modelId.trim())
            put("messages", messages)
            put("stream", false)
            if (includeResponseFormat) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer ${modelOption.apiKey.trim()}")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                if (includeResponseFormat && response.code in listOf(400, 422) &&
                    rawBody.contains("response_format", ignoreCase = true)
                ) {
                    return executeOpenAiJsonRequest(url, modelOption, messages, includeResponseFormat = false)
                }
                if (rawBody.contains("input_audio", ignoreCase = true)) {
                    throw IllegalStateException(
                        "هذا النموذج لا يدعم التفريغ الصوتي المباشر. يرجى اختيار Google Gemini أو نموذج رفيق المدمج."
                    )
                }
                throw mapProviderHttpError(response.code, rawBody, modelOption)
            }
            return extractOpenAiTextFromPayload(rawBody)
        }
    }

    private suspend fun runOpenAiToolsLoop(
        modelOption: AiModelOption,
        systemInstruction: String,
        turns: List<ByokChatTurn>,
        userContentText: String,
        inlineParts: List<InlineBinaryAttachment>,
        onExecuteTool: suspend (name: String, args: JSONObject) -> ToolExecutionResult
    ): AssistantChatReply {
        val url = buildOpenAiCompletionsUrl(modelOption)
        val allowDropPdf = userContentText.isNotBlank()
        val messages = buildOpenAiMessages(
            systemInstruction = systemInstruction,
            turns = turns,
            finalUserText = userContentText,
            finalInlineParts = inlineParts,
            allowDropPdfWhenHasText = allowDropPdf
        )
        val toolsArray = buildOpenAiToolsArray()
        val executedActions = mutableListOf<AssistantAction>()
        var finalReplyText = ""
        var useTools = true

        for (round in 0 until 5) {
            val payload = JSONObject().apply {
                put("model", modelOption.modelId.trim())
                put("messages", messages)
                put("stream", false)
                if (useTools) {
                    put("tools", toolsArray)
                }
            }
            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer ${modelOption.apiKey.trim()}")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val (statusCode, rawBody) = client.newCall(request).execute().use { resp ->
                resp.code to resp.body?.string().orEmpty()
            }

            if (statusCode !in 200..299) {
                if (useTools && statusCode in listOf(400, 404, 422) &&
                    (rawBody.contains("tool", ignoreCase = true) || rawBody.contains("function", ignoreCase = true))
                ) {
                    Log.w(BYOK_TAG, "Provider does not support OpenAI tools, falling back to plain completion")
                    useTools = false
                    continue
                }
                throw mapProviderHttpError(statusCode, rawBody, modelOption)
            }

            val root = JSONObject(rawBody)
            val messageObj = root.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message") ?: break
            messages.put(messageObj)

            val toolCalls = messageObj.optJSONArray("tool_calls")
            if (toolCalls == null || toolCalls.length() == 0) {
                finalReplyText = stripThinkingTags(messageObj.optString("content").trim())
                break
            }

            for (i in 0 until toolCalls.length()) {
                val tc = toolCalls.optJSONObject(i) ?: continue
                val tcId = tc.optString("id").ifBlank { "call_$i" }
                val fnObj = tc.optJSONObject("function") ?: continue
                val fnName = fnObj.optString("name").trim()
                val argsString = fnObj.optString("arguments").ifBlank { "{}" }
                val argsObj = runCatching { JSONObject(extractJsonObjectString(argsString)) }
                    .getOrDefault(JSONObject())
                val exec = onExecuteTool(fnName, argsObj)
                exec.action?.let { executedActions.add(it) }
                messages.put(
                    JSONObject().apply {
                        put("role", "tool")
                        put("tool_call_id", tcId)
                        put("content", exec.responseJson.toString())
                    }
                )
            }
        }

        val resolved = finalReplyText.ifBlank {
            if (executedActions.isNotEmpty()) {
                executedActions.joinToString("\n") { "• ${it.summary}" }
            } else {
                "تمت معالجة طلبك."
            }
        }
        return AssistantChatReply(
            text = resolved,
            actions = executedActions.distinctBy { "${it.type}_${it.summary}" }
        )
    }

    private fun extractOpenAiTextFromPayload(rawJson: String): String {
        val root = JSONObject(rawJson)
        val content = root.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content")
            .orEmpty()
        return stripThinkingTags(content.trim())
    }

    // endregion

    // region Helpers & Tool Declarations

    private fun stripThinkingTags(raw: String): String {
        return raw.replace(Regex("(?s)<think>.*?</think>"), "").trim()
    }

    private fun extractJsonObjectString(raw: String): String {
        val cleaned = stripThinkingTags(raw)
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val firstBrace = cleaned.indexOf('{')
        val lastBrace = cleaned.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            return cleaned.substring(firstBrace, lastBrace + 1)
        }
        return cleaned
    }

    private fun mapProviderHttpError(
        code: Int,
        body: String,
        modelOption: AiModelOption
    ): IllegalStateException {
        val apiMessage = runCatching {
            val root = JSONObject(body)
            root.optJSONObject("error")?.optString("message").orEmpty()
                .ifBlank { root.optString("message") }
        }.getOrDefault("")
        val shortDetail = apiMessage.take(140)
        val msg = when (code) {
            401, 403 -> "مفتاح API للنموذج «${modelOption.displayName}» غير صالح أو مرفوض ($code)."
            404 -> "تعذر العثور على النموذج «${modelOption.modelId}» أو رابط الأساس غير صحيح (404)."
            429 -> "تم تجاوز حد الطلبات أو الرصيد للنموذج «${modelOption.displayName}» (429)."
            else -> "فشل الاتصال بالنموذج «${modelOption.displayName}» ($code)${if (shortDetail.isNotBlank()) ": $shortDetail" else ""}"
        }
        Log.w(BYOK_TAG, "BYOK error [$code] ${modelOption.modelId}: $shortDetail")
        return IllegalStateException(msg)
    }

    private fun buildGeminiFunctionDeclarations(): JSONArray {
        val arr = JSONArray()
        toolSchemasSpec().forEach { spec ->
            arr.put(
                JSONObject().apply {
                    put("name", spec.first)
                    put("description", spec.second)
                    put("parameters", spec.third)
                }
            )
        }
        return arr
    }

    private fun buildOpenAiToolsArray(): JSONArray {
        val arr = JSONArray()
        toolSchemasSpec().forEach { spec ->
            val lowerParams = convertSchemaToLowerCaseTypes(spec.third)
            arr.put(
                JSONObject().apply {
                    put("type", "function")
                    put(
                        "function",
                        JSONObject().apply {
                            put("name", spec.first)
                            put("description", spec.second)
                            put("parameters", lowerParams)
                        }
                    )
                }
            )
        }
        return arr
    }

    private fun convertSchemaToLowerCaseTypes(obj: JSONObject): JSONObject {
        val copy = JSONObject(obj.toString())
        val type = copy.optString("type")
        if (type.isNotEmpty()) {
            copy.put("type", type.lowercase())
        }
        copy.optJSONObject("properties")?.let { props ->
            val keys = props.keys().asSequence().toList()
            keys.forEach { k ->
                props.optJSONObject(k)?.let { child ->
                    props.put(k, convertSchemaToLowerCaseTypes(child))
                }
            }
        }
        copy.optJSONObject("items")?.let { items ->
            copy.put("items", convertSchemaToLowerCaseTypes(items))
        }
        return copy
    }

    private fun toolSchemasSpec(): List<Triple<String, String, JSONObject>> {
        val saveTimetableSchema = JSONObject(
            """
            {
              "type": "OBJECT",
              "properties": {
                "sessions": {
                  "type": "ARRAY",
                  "description": "قائمة المحاضرات أو الجلسات المستخرجة من الجدول",
                  "items": {
                    "type": "OBJECT",
                    "properties": {
                      "title": { "type": "STRING" },
                      "courseName": { "type": "STRING" },
                      "dayOfWeek": { "type": "INTEGER" },
                      "startTime": { "type": "STRING" },
                      "endTime": { "type": "STRING" },
                      "room": { "type": "STRING" },
                      "lecturer": { "type": "STRING" },
                      "sessionType": { "type": "STRING", "enum": ["LECTURE", "STUDY", "EXAM_PREP"] },
                      "notes": { "type": "STRING" }
                    },
                    "required": ["title", "dayOfWeek", "startTime"]
                  }
                }
              },
              "required": ["sessions"]
            }
            """.trimIndent()
        )
        val addNewsSchema = JSONObject(
            """
            {
              "type": "OBJECT",
              "properties": {
                "institutionName": { "type": "STRING" },
                "feedUrl": { "type": "STRING" },
                "alertKeywords": { "type": "ARRAY", "items": { "type": "STRING" } }
              },
              "required": ["institutionName"]
            }
            """.trimIndent()
        )
        val saveLectureSchema = JSONObject(
            """
            {
              "type": "OBJECT",
              "properties": {
                "title": { "type": "STRING" },
                "courseName": { "type": "STRING" },
                "summary": { "type": "STRING" },
                "keyPoints": { "type": "ARRAY", "items": { "type": "STRING" } },
                "transcript": { "type": "STRING" }
              },
              "required": ["title", "summary"]
            }
            """.trimIndent()
        )
        val savePdfSchema = JSONObject(
            """
            {
              "type": "OBJECT",
              "properties": {
                "title": { "type": "STRING" },
                "summary": { "type": "STRING" }
              },
              "required": ["title"]
            }
            """.trimIndent()
        )
        val createTaskSchema = JSONObject(
            """
            {
              "type": "OBJECT",
              "properties": {
                "title": { "type": "STRING" },
                "courseName": { "type": "STRING" },
                "dayOfWeek": { "type": "INTEGER" },
                "startTime": { "type": "STRING" },
                "endTime": { "type": "STRING" },
                "room": { "type": "STRING" },
                "lecturer": { "type": "STRING" },
                "sessionType": { "type": "STRING", "enum": ["LECTURE", "STUDY", "EXAM_PREP"] },
                "notes": { "type": "STRING" }
              },
              "required": ["title", "dayOfWeek"]
            }
            """.trimIndent()
        )

        return listOf(
            Triple(
                AssistantToolsConfig.TOOL_SAVE_TIMETABLE,
                "يستخرج جدول المحاضرات أو جدول المذاكرة من نص أو صورة أو ملف PDF ويحفظ المواعيد مباشرة في جدول الطالب (StudyPlanner).",
                saveTimetableSchema
            ),
            Triple(
                AssistantToolsConfig.TOOL_ADD_NEWS_SOURCE,
                "يضيف جامعة أو معهد أو رابط موقع/صفحة جامعية إلى قسم أخبار الجامعة (CampusNews) ويجلب آخر الأخبار فوراً.",
                addNewsSchema
            ),
            Triple(
                AssistantToolsConfig.TOOL_SAVE_LECTURE,
                "يحفظ ملخص محاضرة أو شرح نصي منسق في قسم المحاضرات (Lectures).",
                saveLectureSchema
            ),
            Triple(
                AssistantToolsConfig.TOOL_SAVE_PDF,
                "يحفظ ملف PDF المرفق حالياً في مكتبة المناهج (PDFs) مع عنوان وملخص منظم.",
                savePdfSchema
            ),
            Triple(
                AssistantToolsConfig.TOOL_CREATE_STUDY_TASK,
                "يضيف مهمة مذاكرة واحدة أو موعد اختبار أو جلسة مراجعة محددة إلى الجدول الدراسي (StudyPlanner).",
                createTaskSchema
            )
        )
    }

    // endregion
}
