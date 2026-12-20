package com.overlayai.app

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Client-side encrypted provider-key backup.
 * Only ciphertext, IV and the signed-in user's id are sent to Supabase.
 * The recovery code is never uploaded.
 */
object SupabaseKeyVault {
    private val providers = listOf("DeepSeek", "Qwen", "OpenRouter", "ChatGPT", "Claude", "Gemini")

    private fun encode(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun decode(value: String): ByteArray =
        Base64.decode(value, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun encryptionKey(code: String): SecretKeySpec {
        val raw = decode(code.trim())
        require(raw.size == 32) { "Неверный код восстановления. Проверь, что вставлен весь код." }
        return SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(raw), "AES")
    }

    private fun encrypt(values: Map<String, String>, code: String): Pair<String, String> {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val payload = JSONObject()
        values.forEach { (name, value) -> if (name in providers && value.isNotBlank()) payload.put(name, value) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey(code), GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal(payload.toString().toByteArray(Charsets.UTF_8))
        return encode(iv) to encode(ciphertext)
    }

    private fun decrypt(ivText: String, ciphertextText: String, code: String): Map<String, String> {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, encryptionKey(code), GCMParameterSpec(128, decode(ivText)))
        val json = JSONObject(String(cipher.doFinal(decode(ciphertextText)), Charsets.UTF_8))
        return providers.mapNotNull { name ->
            json.optString(name).takeIf { it.isNotBlank() }?.let { name to it }
        }.toMap()
    }

    private fun encoded(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun request(
        context: Context,
        path: String,
        method: String,
        body: String? = null,
        prefer: String? = null
    ): Pair<Int, String> {
        fun send(): Pair<Int, String> {
            val token = context.getSharedPreferences("overlayai", Context.MODE_PRIVATE)
                .getString("supabase_access_token", null)
                ?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Сначала войди в аккаунт OverlayAI.")
            val connection = (URL(BuildConfig.SUPABASE_URL.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15000
                readTimeout = 20000
                setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                if (prefer != null) setRequestProperty("Prefer", prefer)
            }
            return try {
                if (body != null) connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                code to (stream?.bufferedReader()?.use { it.readText() } ?: "")
            } finally {
                connection.disconnect()
            }
        }

        var result = send()
        if (result.first == 401 && SupabaseAuth.refreshSession(context)) result = send()
        return result
    }

    private fun currentUserId(context: Context): String {
        val (status, body) = request(context, "/auth/v1/user", "GET")
        if (status !in 200..299) throw IllegalStateException("Не удалось проверить аккаунт Supabase ($status). Войди в аккаунт заново.")
        return JSONObject(body).optString("id").takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Не удалось определить аккаунт.")
    }

    private fun upload(context: Context, code: String, values: Map<String, String>) {
        require(values.isNotEmpty()) { "Сначала сохрани хотя бы один API-ключ." }
        val userId = currentUserId(context)
        val (iv, ciphertext) = encrypt(values, code)
        val body = JSONObject()
            .put("user_id", userId)
            .put("iv", iv)
            .put("ciphertext", ciphertext)
            .put("updated_at", java.time.Instant.now().toString())
            .toString()
        val (status, response) = request(
            context,
            "/rest/v1/provider_key_vault?on_conflict=user_id",
            "POST",
            body,
            "resolution=merge-duplicates,return=minimal"
        )
        if (status !in 200..299) {
            val detail = runCatching { JSONObject(response).optString("message") }.getOrNull().orEmpty()
            throw IllegalStateException(detail.ifBlank { "Не удалось сохранить зашифрованную копию ($status). Проверь SQL-настройку Supabase." })
        }
    }

    fun createBackup(context: Context): String {
        val values = ProviderKeys.exportAll(context)
        require(values.isNotEmpty()) { "Сначала сохрани хотя бы один API-ключ." }
        val code = encode(ByteArray(32).also { SecureRandom().nextBytes(it) })
        upload(context, code, values)
        ProviderKeys.saveRecoveryCode(context, code)
        return code
    }

    fun syncExisting(context: Context): Boolean {
        val code = ProviderKeys.getRecoveryCode(context) ?: return false
        val values = ProviderKeys.exportAll(context)
        val userId = currentUserId(context)
        if (values.isEmpty()) {
            val (status, body) = request(
                context,
                "/rest/v1/provider_key_vault?user_id=eq.${encoded(userId)}",
                "DELETE"
            )
            if (status !in 200..299) throw IllegalStateException("Не удалось обновить облачную копию ($status).")
        } else {
            upload(context, code, values)
        }
        return true
    }

    fun restore(context: Context, code: String): Int {
        val userId = currentUserId(context)
        val path = "/rest/v1/provider_key_vault?select=iv,ciphertext&user_id=eq.${encoded(userId)}&limit=1"
        val (status, body) = request(context, path, "GET")
        if (status !in 200..299) throw IllegalStateException("Не удалось получить облачную копию ($status). Проверь SQL-настройку Supabase.")
        val rows = org.json.JSONArray(body)
        if (rows.length() == 0) throw IllegalStateException("Облачная копия не найдена для этого аккаунта.")
        val row = rows.getJSONObject(0)
        val values = try {
            decrypt(row.getString("iv"), row.getString("ciphertext"), code)
        } catch (_: Exception) {
            throw IllegalStateException("Код восстановления неверный или копия повреждена.")
        }
        if (values.isEmpty()) throw IllegalStateException("В облачной копии нет API-ключей.")
        ProviderKeys.replaceAll(context, values)
        ProviderKeys.saveRecoveryCode(context, code.trim())
        return values.size
    }
}
