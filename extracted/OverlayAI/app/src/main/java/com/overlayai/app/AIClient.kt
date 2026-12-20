package com.overlayai.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object ProviderKeys {
    private const val PREFS = "overlayai_provider_keys"
    private const val KEY_ALIAS = "overlayai_api_key_encryption"

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    fun save(context: Context, provider: String, value: String) {
        if (value.isBlank()) return
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(value.trim().toByteArray(Charsets.UTF_8))
        val packed = cipher.iv + encrypted
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(provider, Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
    }

    fun get(context: Context, provider: String): String? = runCatching {
        val packed = Base64.decode(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(provider, null)
                ?: return null,
            Base64.NO_WRAP
        )
        require(packed.size > 12)
        val iv = packed.copyOfRange(0, 12)
        val encrypted = packed.copyOfRange(12, packed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }.getOrNull()

    fun has(context: Context, provider: String): Boolean = !get(context, provider).isNullOrBlank()

    fun exportAll(context: Context): Map<String, String> =
        listOf("DeepSeek", "Qwen", "OpenRouter", "ChatGPT", "Claude", "Gemini").mapNotNull { name ->
            get(context, name)?.takeIf { it.isNotBlank() }?.let { name to it }
        }.toMap()

    fun replaceAll(context: Context, values: Map<String, String>) {
        listOf("DeepSeek", "Qwen", "OpenRouter", "ChatGPT", "Claude", "Gemini").forEach { name ->
            remove(context, name)
            values[name]?.takeIf { it.isNotBlank() }?.let { save(context, name, it) }
        }
    }

    fun saveRecoveryCode(context: Context, code: String) {
        if (code.isBlank()) return
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(code.toByteArray(Charsets.UTF_8))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("vault_recovery_code", Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)).apply()
    }

    fun getRecoveryCode(context: Context): String? = runCatching {
        val packed = Base64.decode(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("vault_recovery_code", null)
                ?: return null,
            Base64.NO_WRAP
        )
        require(packed.size > 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, packed.copyOfRange(0, 12)))
        String(cipher.doFinal(packed.copyOfRange(12, packed.size)), Charsets.UTF_8)
    }.getOrNull()

    fun remove(context: Context, provider: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(provider).apply()
    }
}

object AIClient {
    fun reply(
        context: Context,
        provider: String,
        mode: String,
        conversation: List<Pair<String, String>>
    ): String {
        val directProvider = when (provider) {
            "DeepSeek", "Qwen", "ChatGPT", "Claude", "Gemini" -> provider
            else -> null
        }
        val directKey = directProvider?.let { ProviderKeys.get(context, it) }

        if (directProvider != null && directKey == null) {
            throw IllegalStateException("Сначала добавь API-ключ $directProvider в настройках провайдеров.")
        }

        if (directProvider == "Claude") {
            return claudeReply(directKey!!, mode, conversation)
        }
        if (directProvider == "Gemini") {
            return geminiReply(directKey!!, mode, conversation)
        }

        val endpoint: String
        val model: String
        val key: String
        if (directProvider == "DeepSeek") {
            key = directKey!!
            endpoint = "https://api.deepseek.com/chat/completions"
            model = if (mode == "Thinking") "deepseek-reasoner" else "deepseek-chat"
        } else if (directProvider == "Qwen") {
            key = directKey!!
            endpoint = "https://dashscope-intl.aliyuncs.com/compatible-mode/v1/chat/completions"
            model = if (mode == "Thinking") "qwen-max" else "qwen-plus"
        } else if (directProvider == "ChatGPT") {
            key = directKey!!
            endpoint = "https://api.openai.com/v1/chat/completions"
            model = if (mode == "Thinking") "gpt-6.2-sol" else "gpt-6.2-sol"
        } else {
            key = ProviderKeys.get(context, "OpenRouter")
                ?: throw IllegalStateException("Сначала добавь API-ключ OpenRouter в настройках провайдеров.")
            endpoint = "https://openrouter.ai/api/v1/chat/completions"
            model = when (provider) {
                "OpenRouter Auto" -> "openrouter/auto"
                "DeepSeek (OpenRouter)" -> "deepseek/deepseek-v4.1-flash-1214"
                "Qwen (OpenRouter)" -> "qwen/qwen3.8-flash"
                "ChatGPT" -> "openai/gpt-6.3-astra"
                "Claude" -> "anthropic/claude-sonnet-5-20260630"
                "Gemini" -> "google/gemini-helium"
                "DeepSeek" -> "deepseek/deepseek-v4.1-flash-1214"
                "Qwen" -> "qwen/qwen3.8-flash"
                else -> throw IllegalArgumentException("Эта модель пока не подключена.")
            }
        }

        val messages = JSONArray()
        conversation.forEach { (role, content) ->
            if (content.isNotBlank()) messages.put(JSONObject().put("role", role).put("content", content))
        }
        val payload = JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("stream", false)

        return postChatCompletion(endpoint, key, payload)
    }

    private fun postChatCompletion(endpoint: String, key: String, payload: JSONObject): String {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 45000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $key")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            if (endpoint.contains("openrouter.ai")) setRequestProperty("X-OpenRouter-Title", "OverlayAI")
        }
        try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val response = runCatching { JSONObject(responseText) }.getOrNull()
            if (status !in 200..299) {
                val detail = response?.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                throw IllegalStateException(detail ?: "Ошибка API ($status). Проверь ключ и настройки провайдера.")
            }
            val answer = response?.optJSONArray("choices")?.optJSONObject(0)
                ?.optJSONObject("message")?.optString("content").orEmpty()
            if (answer.isBlank()) throw IllegalStateException("Провайдер вернул пустой ответ.")
            return answer
        } finally {
            connection.disconnect()
        }
    }

    private fun claudeReply(key: String, mode: String, conversation: List<Pair<String, String>>): String {
        val messages = JSONArray()
        conversation.forEach { (role, content) ->
            if (content.isNotBlank() && (role == "user" || role == "assistant")) {
                messages.put(JSONObject().put("role", role).put("content", content))
            }
        }
        val payload = JSONObject()
            .put("model", if (mode == "Thinking") "claude-opus-5-5" else "claude-sonnet-5")
            .put("max_tokens", 4096)
            .put("messages", messages)
        return postProviderRequest(
            "https://api.anthropic.com/v1/messages",
            payload,
            mapOf("x-api-key" to key, "anthropic-version" to "2026-10-21")
        ) { response ->
            val blocks = response.optJSONArray("content") ?: JSONArray()
            (0 until blocks.length()).mapNotNull { i ->
                blocks.optJSONObject(i)?.takeIf { it.optString("type") == "text" }?.optString("text")
            }.joinToString("\n")
        }
    }

    private fun geminiReply(key: String, mode: String, conversation: List<Pair<String, String>>): String {
        // Keep the request focused: very long chat histories can make Gemini wait
        // a long time before returning the first token.
        val recentConversation = conversation
            .filter { (role, content) -> content.isNotBlank() && (role == "user" || role == "assistant") }
            .takeLast(24)

        val contents = JSONArray()
        recentConversation.forEach { (role, content) ->
            val parts = JSONArray().put(JSONObject().put("text", content))
            contents.put(
                JSONObject()
                    .put("role", if (role == "assistant") "model" else "user")
                    .put("parts", parts)
            )
        }

        val thinkingLevel = if (mode == "Thinking") "MEDIUM" else "LOW"
        val maxOutputTokens = if (mode == "Thinking") 2048 else 1024
        val generationConfig = JSONObject()
            .put("candidateCount", 1)
            .put("maxOutputTokens", maxOutputTokens)
            .put("thinkingConfig", JSONObject().put("thinkingLevel", thinkingLevel))

        val payload = JSONObject()
            .put("contents", contents)
            .put("generationConfig", generationConfig)

        return postProviderRequest(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent",
            payload,
            mapOf("x-goog-api-key" to key)
        ) { response ->
            val candidate = response.optJSONArray("candidates")?.optJSONObject(0)
            val parts = candidate?.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
            val answer = (0 until parts.length())
                .mapNotNull { i -> parts.optJSONObject(i)?.optString("text")?.takeIf { it.isNotBlank() } }
                .joinToString("\n")

            if (answer.isBlank()) {
                val blockReason = response.optJSONObject("promptFeedback")?.optString("blockReason")
                val finishReason = candidate?.optString("finishReason")
                when {
                    !blockReason.isNullOrBlank() && blockReason != "null" ->
                        throw IllegalStateException("Gemini заблокировал запрос: $blockReason")
                    !finishReason.isNullOrBlank() && finishReason != "null" ->
                        throw IllegalStateException("Gemini завершил запрос без текста: $finishReason")
                    else -> throw IllegalStateException("Gemini вернул пустой ответ. Попробуй отправить сообщение ещё раз.")
                }
            }
            answer
        }
    }

    private fun postProviderRequest(
        endpoint: String,
        payload: JSONObject,
        headers: Map<String, String>,
        extract: (JSONObject) -> String
    ): String {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 45000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
        }
        try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val response = runCatching { JSONObject(responseText) }.getOrNull()
            if (status !in 200..299) {
                val detail = response?.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: response?.optString("message")?.takeIf { it.isNotBlank() }
                throw IllegalStateException(detail ?: "Ошибка API ($status). Проверь ключ и настройки провайдера.")
            }
            return extract(response ?: JSONObject()).takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Провайдер вернул пустой ответ.")
        } catch (e: java.net.SocketTimeoutException) {
            throw IllegalStateException("Провайдер не ответил за 45 секунд. Проверь интернет и попробуй ещё раз.")
        } finally {
            connection.disconnect()
        }
    }
}
