package com.island.dynamic.tools.hub

import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.data.local.db.AiChatDao
import com.island.dynamic.data.local.db.AiUsageLogEntity
import com.island.dynamic.data.local.db.ChatHistoryEntity
import com.island.dynamic.data.local.security.SecureKeyStore
import com.island.dynamic.data.repository.SettingsRepository
import com.island.dynamic.domain.model.AiEffortLevel
import com.island.dynamic.domain.model.AiProviderType
import com.island.dynamic.domain.model.AiUsageSummary
import com.island.dynamic.domain.model.ChatMessageUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AiAssistantEngine @Inject constructor(
    private val aiChatDao: AiChatDao,
    private val settingsRepository: SettingsRepository,
    private val keyStore: SecureKeyStore,
    private val crashLogger: CrashLogger
) {
    private val _isStreaming = MutableStateFlow(false)
    val isStreaming: StateFlow<Boolean> = _isStreaming.asStateFlow()

    private val _streamingPartialText = MutableStateFlow("")
    val streamingPartialText: StateFlow<String> = _streamingPartialText.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    val chatFlow: Flow<List<ChatMessageUi>> = aiChatDao.observeChat().map { list ->
        list.map {
            ChatMessageUi(
                id = it.id,
                role = it.role,
                content = it.content,
                model = it.model,
                timestampMs = it.timestampMs
            )
        }
    }

    val usageSummariesFlow: Flow<List<AiUsageSummary>> = combine(
        settingsRepository.settingsFlow,
        aiChatDao.observeUsageSince(System.currentTimeMillis() - 7L * 86_400_000L)
    ) { settings, logs ->
        val dayStart = System.currentTimeMillis() - 86_400_000L
        val enabledSet = settings.aiUsageEnabledProviders.toSet()
        listOf(
            "CLAUDE" to "Claude",
            "CHATGPT" to "ChatGPT",
            "GEMINI" to "Gemini",
            "CURSOR" to "Cursor",
            "OPENROUTER" to "OpenRouter",
            "DEEPSEEK" to "DeepSeek",
            "GROQ" to "Groq"
        ).map { (id, label) ->
            val matchingLogs = logs.filter { it.providerId.equals(id, true) }
            val todayTok = matchingLogs.filter { it.timestampMs >= dayStart }.sumOf { it.tokensUsed }
            val weekTok = matchingLogs.sumOf { it.tokensUsed }
            val todayUsd = matchingLogs.filter { it.timestampMs >= dayStart }.sumOf { it.estimatedCostUsd }
            val weekUsd = matchingLogs.sumOf { it.estimatedCostUsd }
            val hasKey = keyStore.getAiApiKey(id).isNotBlank() ||
                (id == "CHATGPT" && keyStore.getAiApiKey(AiProviderType.OPENAI_COMPATIBLE.name).isNotBlank()) ||
                (id == settings.aiProvider.name && keyStore.getAiApiKey(settings.aiProvider.name).isNotBlank())
            val note = when {
                id == "CURSOR" -> "Desktop Cursor IDE session limits aren't exposed via public mobile API"
                !hasKey && weekTok == 0L -> "Needs API key in Settings → AI"
                id == "CLAUDE" && weekTok == 0L -> "Tracked from Ask calls; Anthropic billing API requires org admin key"
                else -> if (hasKey) "API key configured • local + live tracking" else "Local Ask usage tracked"
            }
            AiUsageSummary(
                providerId = id,
                displayName = label,
                enabled = id in enabledSet,
                todayTokens = todayTok,
                sevenDaysTokens = weekTok,
                todayCostUsd = todayUsd,
                sevenDaysCostUsd = weekUsd,
                note = note
            )
        }
    }

    fun hasActiveApiKey(): Boolean {
        val prov = runCatching { settingsRepository.getCurrentSnapshotOrDefault().aiProvider }.getOrNull()
            ?: AiProviderType.OPENAI_COMPATIBLE
        return keyStore.getAiApiKey(prov.name).isNotBlank() ||
            prov == AiProviderType.CUSTOM && settingsRepository.getCurrentSnapshotOrDefault().aiBaseUrl.contains("127.0.0.1")
    }

    suspend fun sendPrompt(prompt: String): Result<String> = withContext(Dispatchers.IO) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Empty prompt"))
        val settings = settingsRepository.getCurrent()
        val provider = settings.aiProvider
        val apiKey = keyStore.getAiApiKey(provider.name)
        val baseUrl = settings.aiBaseUrl.trim().trimEnd('/')
        val model = settings.aiModel.trim().ifBlank { provider.defaultModel }

        if (apiKey.isBlank() && !baseUrl.contains("127.0.0.1") && !baseUrl.contains("localhost")) {
            val msg = "No API key configured for ${provider.displayName}. Open Settings → AI to add one."
            _lastError.value = msg
            return@withContext Result.failure(IllegalStateException(msg))
        }

        _lastError.value = null
        _streamingPartialText.value = ""
        _isStreaming.value = true

        aiChatDao.insertMessage(
            ChatHistoryEntity(role = "user", content = trimmed, providerId = provider.name, model = model)
        )

        val effortInstruction = when (settings.aiEffort) {
            AiEffortLevel.OFF -> ""
            AiEffortLevel.LOW -> "Respond concisely and directly."
            AiEffortLevel.MEDIUM -> "Respond clearly with structured points."
            AiEffortLevel.HIGH -> "Think step by step and give a thorough, accurate answer."
            AiEffortLevel.VERY_HIGH -> "Analyze deeply, check edge cases, and provide a comprehensive answer."
        }

        val res = runCatching {
            val fullText = when (provider) {
                AiProviderType.CLAUDE -> streamAnthropic(baseUrl, apiKey, model, effortInstruction, trimmed)
                AiProviderType.GEMINI -> streamGemini(baseUrl, apiKey, model, effortInstruction, trimmed)
                else -> streamOpenAiCompatible(baseUrl, apiKey, model, effortInstruction, trimmed)
            }
            aiChatDao.insertMessage(
                ChatHistoryEntity(role = "assistant", content = fullText, providerId = provider.name, model = model)
            )
            val estTokens = ((trimmed.length + fullText.length) / 4L).coerceAtLeast(10L)
            val usageProvider = if (provider == AiProviderType.OPENAI_COMPATIBLE) "CHATGPT" else provider.name
            aiChatDao.insertUsage(
                AiUsageLogEntity(
                    providerId = usageProvider,
                    tokensUsed = estTokens,
                    estimatedCostUsd = estTokens * 0.000002
                )
            )
            fullText
        }.onFailure { t ->
            crashLogger.logError("AskAI", "Streaming failed (${provider.name})", t)
            _lastError.value = t.message ?: "Request failed"
        }

        _isStreaming.value = false
        _streamingPartialText.value = ""
        res
    }

    suspend fun clearChat() {
        aiChatDao.clearChat()
    }

    private fun streamOpenAiCompatible(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemHint: String,
        userPrompt: String
    ): String {
        val url = URL("$baseUrl/chat/completions")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Accept", "text/event-stream")
        }
        val messages = JSONArray().apply {
            if (systemHint.isNotBlank()) {
                put(JSONObject().put("role", "system").put("content", systemHint))
            }
            put(JSONObject().put("role", "user").put("content", userPrompt))
        }
        val body = JSONObject()
            .put("model", model)
            .put("stream", true)
            .put("messages", messages)

        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        if (code !in 200..299) {
            val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            throw IllegalStateException("HTTP $code: ${err.take(180)}")
        }

        val acc = StringBuilder()
        BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                if (!line.startsWith("data:")) continue
                val payload = line.removePrefix("data:").trim()
                if (payload == "[DONE]" || payload.isEmpty()) continue
                val json = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                val choices = json.optJSONArray("choices") ?: continue
                if (choices.length() > 0) {
                    val delta = choices.getJSONObject(0).optJSONObject("delta")
                    val piece = delta?.optString("content", "").orEmpty()
                    if (piece.isNotEmpty()) {
                        acc.append(piece)
                        _streamingPartialText.value = acc.toString()
                    }
                }
            }
        }
        conn.disconnect()
        return acc.toString().ifBlank { "(Empty response)" }
    }

    private fun streamAnthropic(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemHint: String,
        userPrompt: String
    ): String {
        val url = URL("$baseUrl/messages")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-api-key", apiKey)
            setRequestProperty("anthropic-version", "2023-06-01")
        }
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", 2048)
            .put("stream", true)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", userPrompt)))
        if (systemHint.isNotBlank()) body.put("system", systemHint)

        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        if (conn.responseCode !in 200..299) {
            val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            throw IllegalStateException("Claude HTTP ${conn.responseCode}: ${err.take(180)}")
        }

        val acc = StringBuilder()
        BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                if (!line.startsWith("data:")) continue
                val payload = line.removePrefix("data:").trim()
                val json = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                if (json.optString("type") == "content_block_delta") {
                    val piece = json.optJSONObject("delta")?.optString("text", "").orEmpty()
                    if (piece.isNotEmpty()) {
                        acc.append(piece)
                        _streamingPartialText.value = acc.toString()
                    }
                }
            }
        }
        conn.disconnect()
        return acc.toString().ifBlank { "(Empty response)" }
    }

    private fun streamGemini(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemHint: String,
        userPrompt: String
    ): String {
        val url = URL("$baseUrl/models/$model:streamGenerateContent?alt=sse&key=$apiKey")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        val fullPrompt = if (systemHint.isNotBlank()) "$systemHint\n\n$userPrompt" else userPrompt
        val body = JSONObject().put(
            "contents",
            JSONArray().put(
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", fullPrompt))
                )
            )
        )
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        if (conn.responseCode !in 200..299) {
            val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            throw IllegalStateException("Gemini HTTP ${conn.responseCode}: ${err.take(180)}")
        }

        val acc = StringBuilder()
        BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                if (!line.startsWith("data:")) continue
                val payload = line.removePrefix("data:").trim()
                val json = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                val cands = json.optJSONArray("candidates") ?: continue
                if (cands.length() > 0) {
                    val parts = cands.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: continue
                    for (i in 0 until parts.length()) {
                        val txt = parts.getJSONObject(i).optString("text", "")
                        if (txt.isNotEmpty()) {
                            acc.append(txt)
                            _streamingPartialText.value = acc.toString()
                        }
                    }
                }
            }
        }
        conn.disconnect()
        return acc.toString().ifBlank { "(Empty response)" }
    }

    /**
     * Live credit/usage check for providers exposing public balance APIs (OpenRouter, DeepSeek).
     */
    suspend fun fetchLiveProviderCreditNote(providerId: String): String? = withContext(Dispatchers.IO) {
        val key = keyStore.getAiApiKey(providerId)
        if (key.isBlank()) return@withContext null
        runCatching {
            when (providerId) {
                "OPENROUTER" -> {
                    val conn = (URL("https://openrouter.ai/api/v1/auth/key").openConnection() as HttpURLConnection).apply {
                        setRequestProperty("Authorization", "Bearer $key")
                        connectTimeout = 10_000
                    }
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val data = JSONObject(body).optJSONObject("data")
                    val usage = data?.optDouble("usage", 0.0) ?: 0.0
                    String.format(java.util.Locale.US, "OpenRouter total spend: $%.4f", usage)
                }
                "DEEPSEEK" -> {
                    val conn = (URL("https://api.deepseek.com/user/balance").openConnection() as HttpURLConnection).apply {
                        setRequestProperty("Authorization", "Bearer $key")
                        connectTimeout = 10_000
                    }
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val infos = JSONObject(body).optJSONArray("balance_infos")
                    if (infos != null && infos.length() > 0) {
                        val bal = infos.getJSONObject(0).optString("total_balance", "0")
                        val cur = infos.getJSONObject(0).optString("currency", "USD")
                        "DeepSeek balance: $bal $cur"
                    } else null
                }
                else -> null
            }
        }.getOrNull()
    }

    /**
     * Optional Whisper-compatible cloud transcription for Recorder voice clips.
     */
    suspend fun transcribeAudioFile(audioFile: File): Result<String> = withContext(Dispatchers.IO) {
        val settings = settingsRepository.getCurrent()
        val prov = settings.aiProvider
        val key = keyStore.getAiApiKey(prov.name).ifBlank { keyStore.getAiApiKey("GROQ") }
        val baseUrl = when {
            prov == AiProviderType.GROQ || prov == AiProviderType.OPENAI_COMPATIBLE -> settings.aiBaseUrl.trimEnd('/')
            keyStore.getAiApiKey("GROQ").isNotBlank() -> AiProviderType.GROQ.defaultBaseUrl
            else -> AiProviderType.OPENAI_COMPATIBLE.defaultBaseUrl
        }
        val model = if (baseUrl.contains("groq.com")) "whisper-large-v3-turbo" else "whisper-1"
        if (key.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Add an OpenAI or Groq API key in Settings → AI for Whisper transcription."))
        }
        runCatching {
            val boundary = "----IslandBoundary${UUID.randomUUID()}"
            val conn = (URL("$baseUrl/audio/transcriptions").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }
            DataOutputStream(conn.outputStream).use { dos ->
                dos.writeBytes("--$boundary\r\n")
                dos.writeBytes("Content-Disposition: form-data; name=\"model\"\r\n\r\n$model\r\n")
                dos.writeBytes("--$boundary\r\n")
                dos.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"${audioFile.name}\"\r\n")
                dos.writeBytes("Content-Type: audio/mp4\r\n\r\n")
                audioFile.inputStream().use { it.copyTo(dos) }
                dos.writeBytes("\r\n--$boundary--\r\n")
                dos.flush()
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException("HTTP $code: ${err.take(150)}")
            }
            val text = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optString("text", "")
            conn.disconnect()
            text.ifBlank { "(No speech recognized)" }
        }
    }
}
