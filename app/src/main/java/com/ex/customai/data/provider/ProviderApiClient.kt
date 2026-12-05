package com.ex.customai.data.provider

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class ChatAttachment(
    val fileName: String,
    val mimeType: String,
    val base64Data: String,
)

data class ChatTurn(
    val role: String,
    val content: String,
    val attachments: List<ChatAttachment> = emptyList(),
)

sealed interface ProviderApiResult {
    data class Success(val message: String) : ProviderApiResult
    data class Failure(val message: String) : ProviderApiResult
}

/** Lightweight provider checks and model discovery for known API conventions. */
class ProviderApiClient(
    private val connectTimeoutMillis: Int = 0,
    private val readTimeoutMillis: Int = 0,
) {
    suspend fun testConnection(provider: ProviderConfig): ProviderApiResult = withContext(Dispatchers.IO) {
        runCatching {
            when (provider.template) {
                "OpenAI", "OpenAI Compatible API" -> {
                    val endpoint = provider.modelsEndpoint.ifBlank { "/v1/models" }
                    val response = request(provider, endpoint, "GET")
                    if (response.code in 200..299) {
                        ProviderApiResult.Success("API connection succeeded (HTTP ${response.code}).")
                    } else {
                        failureFor(response.code, response.body)
                    }
                }
                "Anthropic Compatible API" -> {
                    val endpoint = provider.modelsEndpoint.ifBlank { "/v1/models" }
                    val response = request(provider, endpoint, "GET", extraHeaders = mapOf("anthropic-version" to "2023-06-01"))
                    if (response.code in 200..299) {
                        ProviderApiResult.Success("API connection succeeded (HTTP ${response.code}).")
                    } else failureFor(response.code, response.body)
                }
                "Google Gemini" -> {
                    val endpoint = provider.modelsEndpoint.ifBlank { "/v1beta/models" }
                    val response = request(provider, endpoint, "GET", queryApiKey = true)
                    if (response.code in 200..299) {
                        ProviderApiResult.Success("Gemini API connection succeeded (HTTP ${response.code}).")
                    } else failureFor(response.code, response.body)
                }
                else -> {
                    val endpoint = provider.modelsEndpoint.ifBlank {
                        return@withContext ProviderApiResult.Failure(
                            "This custom REST API has no configured test endpoint. Enter a models endpoint to test the connection.",
                        )
                    }
                    val response = request(provider, endpoint, "GET")
                    if (response.code in 200..299) ProviderApiResult.Success("Endpoint responded (HTTP ${response.code}).")
                    else failureFor(response.code, response.body)
                }
            }
        }.getOrElse { error ->
            ProviderApiResult.Failure(error.toUserMessage())
        }
    }

    suspend fun sendChat(
        provider: ProviderConfig,
        conversation: List<ChatTurn>,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(provider.modelId.isNotBlank()) { "Choose a model for this provider before chatting." }
            require(conversation.isNotEmpty()) { "Enter a message first." }
            val response = when (provider.template) {
                "Google Gemini" -> {
                    val endpoint = provider.chatEndpoint
                        .replace("{model}", provider.modelId)
                        .replace("{action}", "generateContent")
                        .ifBlank { "/v1beta/models/${provider.modelId}:generateContent" }
                    val body = JSONObject().put(
                        "contents",
                        JSONArray().apply {
                            conversation.forEach { turn ->
                                put(
                                    JSONObject()
                                        .put("role", if (turn.role == "assistant") "model" else "user")
                                        .put("parts", geminiParts(turn)),
                                )
                            }
                        },
                    )
                    request(provider, endpoint, "POST", queryApiKey = true, requestBody = body)
                }
                "Anthropic Compatible API" -> {
                    val messages = JSONArray().apply {
                        conversation.filter { it.role != "system" }.forEach { turn ->
                            put(
                                JSONObject()
                                    .put("role", turn.role)
                                    .put("content", anthropicContent(turn)),
                            )
                        }
                    }
                    val body = JSONObject()
                        .put("model", provider.modelId)
                        .put("max_tokens", 1024)
                        .put("messages", messages)
                    request(
                        provider,
                        provider.chatEndpoint,
                        "POST",
                        extraHeaders = mapOf("anthropic-version" to "2023-06-01"),
                        requestBody = body,
                    )
                }
                else -> {
                    val messages = JSONArray().apply {
                        conversation.forEach { turn ->
                            put(
                                JSONObject()
                                    .put("role", turn.role)
                                    .put("content", openAiContent(turn)),
                            )
                        }
                    }
                    val body = JSONObject()
                        .put("model", provider.modelId)
                        .put("messages", messages)
                    request(provider, provider.chatEndpoint, "POST", requestBody = body)
                }
            }
            if (response.code !in 200..299) throw IOException(errorMessage(response.code, response.body))
            parseChatResponse(provider.template, response.body)
        }
    }

    private fun geminiParts(turn: ChatTurn): JSONArray = JSONArray().apply {
        if (turn.content.isNotBlank()) put(JSONObject().put("text", turn.content))
        turn.attachments.forEach { attachment ->
            put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", attachment.mimeType)
                        .put("data", attachment.base64Data),
                ),
            )
        }
    }

    private fun anthropicContent(turn: ChatTurn): Any {
        if (turn.attachments.isEmpty()) return turn.content
        return JSONArray().apply {
            if (turn.content.isNotBlank()) put(JSONObject().put("type", "text").put("text", turn.content))
            turn.attachments.forEach { attachment ->
                if (attachment.mimeType.startsWith("image/")) {
                    put(
                        JSONObject()
                            .put("type", "image")
                            .put("source", JSONObject()
                                .put("type", "base64")
                                .put("media_type", attachment.mimeType)
                                .put("data", attachment.base64Data)),
                    )
                }
            }
        }
    }

    private fun openAiContent(turn: ChatTurn): Any {
        if (turn.attachments.isEmpty()) return turn.content
        return JSONArray().apply {
            if (turn.content.isNotBlank()) put(JSONObject().put("type", "text").put("text", turn.content))
            turn.attachments.filter { it.mimeType.startsWith("image/") }.forEach { attachment ->
                put(
                    JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", "data:${attachment.mimeType};base64,${attachment.base64Data}")),
                )
            }
        }
    }

    private fun parseChatResponse(template: String, body: String): String {
        val trimmedBody = body.trim()
        if (trimmedBody.isEmpty()) throw IOException("Provider returned empty response.")

        val text = runCatching {
            val json = JSONObject(trimmedBody)
            when (template) {
                "Google Gemini" -> json.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.let { parts ->
                        buildString {
                            for (index in 0 until parts.length()) {
                                append(parts.optJSONObject(index)?.optString("text").orEmpty())
                            }
                        }
                    }
                "Anthropic Compatible API" -> json.optJSONArray("content")
                    ?.let { blocks ->
                        buildString {
                            for (index in 0 until blocks.length()) {
                                append(blocks.optJSONObject(index)?.optString("text").orEmpty())
                            }
                        }
                    }?.ifBlank { json.optString("completion") }
                else -> json.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.let { choice ->
                        choice.optJSONObject("message")?.optString("content")
                            ?: choice.optString("text")
                    }
            }?.takeIf { it.isNotBlank() }
                ?: json.optString("response")
                ?: json.optString("text")
                ?: json.optString("output")
                ?: json.optString("content")
                ?: json.optString("message")
        }.getOrNull()?.trim().orEmpty()

        if (text.isNotBlank()) return text

        if (!trimmedBody.startsWith("{") && !trimmedBody.startsWith("[")) {
            return trimmedBody
        }

        throw IOException("Provider response did not contain assistant text or recognized format.")
    }

    suspend fun fetchModels(provider: ProviderConfig): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val endpoint = provider.modelsEndpoint.ifBlank {
                when (provider.template) {
                    "OpenAI", "OpenAI Compatible API", "Anthropic Compatible API" -> "/v1/models"
                    "Google Gemini" -> "/v1beta/models"
                    else -> throw IllegalArgumentException("Set a models endpoint for this custom REST provider.")
                }
            }
            val response = when (provider.template) {
                "Google Gemini" -> request(provider, endpoint, "GET", queryApiKey = true)
                "Anthropic Compatible API" -> request(
                    provider,
                    endpoint,
                    "GET",
                    extraHeaders = mapOf("anthropic-version" to "2023-06-01"),
                )
                else -> request(provider, endpoint, "GET")
            }
            if (response.code !in 200..299) {
                throw IOException(errorMessage(response.code, response.body))
            }
            parseModelIds(provider.template, response.body)
        }
    }

    private fun request(
        provider: ProviderConfig,
        endpoint: String,
        method: String,
        extraHeaders: Map<String, String> = emptyMap(),
        queryApiKey: Boolean = false,
        requestBody: JSONObject? = null,
    ): HttpResult {
        val url = buildUrl(provider, endpoint, provider.apiKey.takeIf { queryApiKey })
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            if (provider.apiKey.isNotBlank() && !queryApiKey) {
                when (provider.template) {
                    "Anthropic Compatible API" -> setRequestProperty("x-api-key", provider.apiKey)
                    else -> setRequestProperty("Authorization", "Bearer ${provider.apiKey}")
                }
            }
            if (requestBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            extraHeaders.forEach { (name, value) -> setRequestProperty(name, value) }
        }
        if (requestBody != null) {
            connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(requestBody.toString()) }
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText().take(MAX_RESPONSE_CHARS) }.orEmpty()
            return HttpResult(code, body)
        } finally {
            connection.disconnect()
        }
    }

    private fun buildUrl(provider: ProviderConfig, endpoint: String, apiKeyQuery: String?): String {
        val cleanBase = provider.baseUrl.trim().trimEnd('/')
        require(cleanBase.startsWith("https://", ignoreCase = true)) {
            "Base URL must use HTTPS."
        }
        val cleanEndpoint = endpoint.trim()
        require(cleanEndpoint.isNotBlank() && !cleanEndpoint.startsWith("//") && !cleanEndpoint.contains('\\')) {
            "Endpoint must be a non-empty path."
        }
        val base = URL(cleanBase)
        require(base.protocol.equals("https", ignoreCase = true)) { "Provider endpoints must use HTTPS." }
        val url = if (cleanEndpoint.startsWith("http://") || cleanEndpoint.startsWith("https://")) {
            cleanEndpoint
        } else {
            val endpointParts = cleanEndpoint.substringBefore('?').trimStart('/').split('/').filter(String::isNotBlank)
            val baseParts = base.path.trim('/').split('/').filter(String::isNotBlank)
            val overlap = (minOf(baseParts.size, endpointParts.size) downTo 1).firstOrNull { count ->
                baseParts.takeLast(count) == endpointParts.take(count)
            } ?: 0
            val remainingEndpoint = endpointParts.drop(overlap).joinToString("/")
            val rawPath = buildString {
                append(base.path.trimEnd('/'))
                if (remainingEndpoint.isNotBlank()) append('/').append(remainingEndpoint)
            }.ifBlank { "/" }
            val path = rawPath
                .replace("{model}", URLEncoder.encode(provider.modelId, Charsets.UTF_8.name()))
                .replace("{action}", "generateContent")
            val query = cleanEndpoint.substringAfter('?', "").takeIf { cleanEndpoint.contains('?') }
            URL(base.protocol, base.host, base.port, path + query?.let { "?$it" }.orEmpty()).toString()
        }
        val uri = URL(url)
        require(uri.host.isNotBlank() && uri.userInfo == null) { "Endpoint URL is invalid." }
        require(uri.protocol == base.protocol && uri.host.equals(base.host, ignoreCase = true) && uri.port == base.port) {
            "Endpoint must use the same host as the API Base URL."
        }
        if (apiKeyQuery.isNullOrBlank()) return url
        val separator = if (uri.query == null) "?" else "&"
        return url + separator + "key=" + URLEncoder.encode(apiKeyQuery, Charsets.UTF_8.name())
    }

    private fun parseModelIds(template: String, body: String): List<String> {
        val json = JSONObject(body)
        val array: JSONArray = when (template) {
            "Google Gemini" -> json.optJSONArray("models")
            else -> json.optJSONArray("data") ?: json.optJSONArray("models")
        } ?: throw IOException("The response did not contain a recognized models array.")

        val models = buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = when (template) {
                    "Google Gemini" -> item.optString("name").removePrefix("models/")
                    else -> item.optString("id").ifBlank { item.optString("name") }
                }.trim()
                if (id.isNotBlank()) add(id)
            }
        }.distinct().sorted()
        if (models.isEmpty()) throw IOException("The provider returned no model IDs.")
        return models
    }

    private fun failureFor(code: Int, body: String): ProviderApiResult.Failure =
        ProviderApiResult.Failure(errorMessage(code, body))

    private fun errorMessage(code: Int, body: String): String {
        val detail = runCatching {
            val json = JSONObject(body)
            json.optJSONObject("error")?.optString("message")
                ?: json.optString("message")
                ?: json.optString("error")
        }.getOrNull()?.takeIf { it.isNotBlank() }
        return when (code) {
            401, 403 -> "Authentication failed (HTTP $code). Check the API key and permissions."
            404 -> "Endpoint not found (HTTP 404). Verify the base URL and endpoint path."
            429 -> "Rate limited (HTTP 429). Wait briefly or check your provider quota."
            in 500..599 -> "Provider server error (HTTP $code). Try again later."
            else -> "Request failed (HTTP $code).${detail?.let { " $it" }.orEmpty()}"
        }
    }

    private fun Throwable.toUserMessage(): String = when (this) {
        is java.net.SocketTimeoutException -> "Request timed out. Check the URL and try again."
        is java.net.UnknownHostException -> "Could not reach the host. Check the Base URL and internet connection."
        is javax.net.ssl.SSLException -> "Secure connection failed. Check HTTPS configuration and certificate validity."
        is IOException -> message ?: "Network request failed."
        else -> message ?: "Could not test this provider."
    }

    private data class HttpResult(val code: Int, val body: String)

    private companion object {
        const val MAX_RESPONSE_CHARS = 1_000_000
    }
}
