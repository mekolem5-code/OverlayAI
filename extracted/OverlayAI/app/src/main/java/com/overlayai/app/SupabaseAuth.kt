package com.overlayai.app

import android.content.Context
import android.net.Uri
import android.content.Intent
import android.util.Base64
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class SupabaseAuthResult(val signedIn: Boolean, val message: String, val email: String = "")

object SupabaseAuth {
    private fun configError(): String? =
        if (BuildConfig.SUPABASE_URL.isBlank() || BuildConfig.SUPABASE_ANON_KEY.isBlank())
            "Supabase configuration is missing from this build. Check GitHub Actions secrets."
        else null

    private fun request(path: String, body: JSONObject, bearer: String? = null): Pair<Int, JSONObject> {
        val connection = (URL(BuildConfig.SUPABASE_URL.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 15000
            doOutput = true
            setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
            setRequestProperty("Content-Type", "application/json")
            if (!bearer.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $bearer")
        }
        return try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to (if (text.isBlank()) JSONObject() else JSONObject(text))
        } finally {
            connection.disconnect()
        }
    }

    private fun errorMessage(json: JSONObject): String =
        json.optString("msg").ifBlank {
            json.optString("message").ifBlank {
                json.optString("error_description").ifBlank {
                    json.optString("error").ifBlank { "The authentication request failed." }
                }
            }
        }

    private fun saveSession(context: Context, json: JSONObject, fallbackEmail: String) {
        val email = json.optJSONObject("user")?.optString("email").orEmpty().ifBlank { fallbackEmail }
        context.getSharedPreferences("overlayai", Context.MODE_PRIVATE).edit()
            .putString("supabase_access_token", json.optString("access_token"))
            .putString("supabase_refresh_token", json.optString("refresh_token"))
            .putString("auth_email", email)
            .apply()
    }

    fun signUp(context: Context, email: String, password: String): SupabaseAuthResult {
        configError()?.let { return SupabaseAuthResult(false, it) }
        return try {
            val redirectUrl = Uri.encode("overlayai://auth-callback")
            val (code, json) = request("/auth/v1/signup?redirect_to=$redirectUrl", JSONObject().put("email", email).put("password", password))
            if (code !in 200..299) return SupabaseAuthResult(false, errorMessage(json))
            if (json.optString("access_token").isNotBlank()) {
                saveSession(context, json, email)
                SupabaseAuthResult(true, "Account created. You are signed in.", email)
            } else {
                context.getSharedPreferences("overlayai", Context.MODE_PRIVATE).edit().putString("auth_email", email).apply()
                SupabaseAuthResult(false, "Registration sent. Check your email for the confirmation link, then return here and sign in.")
            }
        } catch (e: Exception) {
            SupabaseAuthResult(false, e.message ?: "Could not connect to Supabase. Check your internet connection.")
        }
    }

    fun startGoogleSignIn(context: Context): Boolean {
        if (configError() != null) return false
        return try {
            val random = ByteArray(64).also { SecureRandom().nextBytes(it) }
            val verifier = Base64.encodeToString(random, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            val challengeBytes = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
            val challenge = Base64.encodeToString(challengeBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            context.getSharedPreferences("overlayai", Context.MODE_PRIVATE).edit()
                .putString("oauth_pkce_verifier", verifier).apply()
            val redirect = "overlayai://auth-callback"
            val url = BuildConfig.SUPABASE_URL.trimEnd() + "/auth/v1/authorize" +
                "?provider=google&redirect_to=" + URLEncoder.encode(redirect, "UTF-8") +
                "&code_challenge=" + URLEncoder.encode(challenge, "UTF-8") +
                "&code_challenge_method=s256"
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun handleAuthCallback(context: Context, uri: Uri?, onFinished: (Boolean) -> Unit) {
        if (uri == null || uri.scheme != "overlayai" || uri.host != "auth-callback") return
        Thread {
            val prefs = context.getSharedPreferences("overlayai", Context.MODE_PRIVATE)
            try {
                val fragmentParams = Uri.parse("https://overlayai.invalid/?${uri.fragment.orEmpty()}")
                val accessToken = fragmentParams.getQueryParameter("access_token").orEmpty()
                val refreshToken = fragmentParams.getQueryParameter("refresh_token").orEmpty()
                if (accessToken.isNotBlank() && refreshToken.isNotBlank()) {
                    prefs.edit()
                        .putString("supabase_access_token", accessToken)
                        .putString("supabase_refresh_token", refreshToken)
                        .putString("auth_email", fragmentParams.getQueryParameter("email").orEmpty())
                        .apply()
                    onFinished(true)
                    return@Thread
                }

                val authCode = uri.getQueryParameter("code").orEmpty()
                val verifier = prefs.getString("oauth_pkce_verifier", null).orEmpty()
                if (authCode.isBlank() || verifier.isBlank()) {
                    onFinished(false)
                    return@Thread
                }
                val (status, json) = request(
                    "/auth/v1/token?grant_type=pkce",
                    JSONObject().put("auth_code", authCode).put("code_verifier", verifier)
                )
                if (status in 200..299 && json.optString("access_token").isNotBlank()) {
                    saveSession(context, json, "")
                    prefs.edit().remove("oauth_pkce_verifier").apply()
                    onFinished(true)
                } else {
                    onFinished(false)
                }
            } catch (_: Exception) {
                onFinished(false)
            }
        }.start()
    }

    fun signIn(context: Context, email: String, password: String): SupabaseAuthResult {
        configError()?.let { return SupabaseAuthResult(false, it) }
        return try {
            val (code, json) = request("/auth/v1/token?grant_type=password", JSONObject().put("email", email).put("password", password))
            if (code !in 200..299) return SupabaseAuthResult(false, errorMessage(json))
            saveSession(context, json, email)
            SupabaseAuthResult(true, "Signed in successfully.", email)
        } catch (e: Exception) {
            SupabaseAuthResult(false, e.message ?: "Could not connect to Supabase. Check your internet connection.")
        }
    }

    fun refreshSession(context: Context): Boolean {
        val prefs = context.getSharedPreferences("overlayai", Context.MODE_PRIVATE)
        val refreshToken = prefs.getString("supabase_refresh_token", null) ?: return false
        if (configError() != null) return false
        return try {
            val (code, json) = request("/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", refreshToken))
            if (code !in 200..299 || json.optString("access_token").isBlank()) {
                prefs.edit().remove("supabase_access_token").remove("supabase_refresh_token").remove("auth_email").apply()
                false
            } else {
                saveSession(context, json, prefs.getString("auth_email", "").orEmpty())
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    fun signOut(context: Context) {
        val prefs = context.getSharedPreferences("overlayai", Context.MODE_PRIVATE)
        val accessToken = prefs.getString("supabase_access_token", null)
        if (!accessToken.isNullOrBlank() && configError() == null) runCatching { request("/auth/v1/logout", JSONObject(), accessToken) }
        prefs.edit().remove("supabase_access_token").remove("supabase_refresh_token").remove("auth_email").apply()
    }
}
