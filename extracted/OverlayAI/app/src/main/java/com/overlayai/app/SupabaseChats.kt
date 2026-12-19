package com.overlayai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

/**
 * Cloud synchronization for chat text and metadata.
 * Supabase RLS checks ownership for every request using the current user's JWT.
 */
object SupabaseChats {
    private fun encoded(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun request(
        path: String,
        method: String,
        accessToken: String,
        body: String? = null,
        prefer: String? = null
    ): Pair<Int, String> {
        val connection = (URL(BuildConfig.SUPABASE_URL.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
            setRequestProperty("Authorization", "Bearer $accessToken")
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

    fun sync(context: Context, localChats: List<ChatItem>, deletedIds: Set<String> = emptySet()): List<ChatItem>? {
        val prefs = context.getSharedPreferences("overlayai", Context.MODE_PRIVATE)
        val token = prefs.getString("supabase_access_token", null)?.takeIf { it.isNotBlank() } ?: return null
        if (BuildConfig.SUPABASE_URL.isBlank() || BuildConfig.SUPABASE_ANON_KEY.isBlank()) return null

        return try {
            val (userCode, userBody) = request("/auth/v1/user", "GET", token)
            if (userCode !in 200..299) return null
            val userId = JSONObject(userBody).optString("id")
            if (userId.isBlank()) return null

            // Only explicit local deletions are sent; an empty local list never clears the cloud.
            deletedIds.forEach { id ->
                val path = "/rest/v1/chats?id=eq.${encoded(id)}&user_id=eq.${encoded(userId)}"
                val (deleteCode, _) = request(path, "DELETE", token)
                if (deleteCode !in 200..299) return null
            }

            val query = "/rest/v1/chats?select=id,title,messages,pinned,created_at,updated_at&user_id=eq.${encoded(userId)}&order=created_at.desc"
            val (readCode, readBody) = request(query, "GET", token)
            if (readCode !in 200..299) return null

            val remote = JSONArray(readBody)
            val mergedById = LinkedHashMap<String, ChatItem>()
            for (i in 0 until remote.length()) {
                val row = remote.getJSONObject(i)
                val messagesJson = row.optJSONArray("messages") ?: JSONArray()
                val messages = (0 until messagesJson.length()).map { messagesJson.optString(it) }
                    .filter { it.startsWith("U|") }
                val created = row.optLong("created_at", System.currentTimeMillis())
                val updated = runCatching { Instant.parse(row.optString("updated_at")).toEpochMilli() }
                    .getOrDefault(created)
                val item = ChatItem(
                    id = row.getString("id"),
                    messages = messages,
                    title = row.optString("title", ""),
                    pinned = row.optBoolean("pinned", false),
                    createdAt = created,
                    updatedAt = updated
                )
                mergedById[item.id] = item
            }

            localChats.forEach { local ->
                val remoteItem = mergedById[local.id]
                if (remoteItem == null || local.updatedAt >= remoteItem.updatedAt) mergedById[local.id] = local
            }
            val merged = mergedById.values.sortedByDescending { it.createdAt }

            if (merged.isNotEmpty()) {
                val payload = JSONArray()
                merged.forEach { chat ->
                    // Device-local attachment URIs cannot be opened after reinstall, so don't upload them.
                    val cloudMessages = chat.messages.map { it.substringBefore("\n\n[Files:") }
                    payload.put(
                        JSONObject()
                            .put("id", chat.id)
                            .put("user_id", userId)
                            .put("title", chat.title)
                            .put("messages", JSONArray(cloudMessages))
                            .put("pinned", chat.pinned)
                            .put("created_at", chat.createdAt)
                            .put("updated_at", Instant.ofEpochMilli(chat.updatedAt).toString())
                    )
                }
                val (writeCode, _) = request(
                    "/rest/v1/chats?on_conflict=id",
                    "POST",
                    token,
                    payload.toString(),
                    "resolution=merge-duplicates,return=minimal"
                )
                if (writeCode !in 200..299) return null
            }
            merged
        } catch (_: Exception) {
            null
        }
    }
}
