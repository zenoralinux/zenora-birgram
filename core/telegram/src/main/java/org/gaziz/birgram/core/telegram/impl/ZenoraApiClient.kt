package org.gaziz.birgram.core.telegram.impl

import android.content.Context
import android.content.SharedPreferences\nimport android.security.keystore.KeyGenParameterSpec\nimport android.security.keystore.KeyProperties\nimport android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder\nimport java.security.KeyStore\nimport javax.crypto.Cipher\nimport javax.crypto.KeyGenerator\nimport javax.crypto.SecretKey\nimport javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Small cookie-backed client for the ZenoraChat mobile API.
 * The PHP session and zenorachat_auth cookie are persisted between app launches;
 * passwords are never persisted.
 */
@Singleton
class ZenoraApiClient @Inject constructor(
    @ApplicationContext context: Context
) {
    companion object {
        const val BASE_URL = "https://miladalizadw.ir/telegram/api/"
        private const val PREFS = "zenora_api_session"
        private const val COOKIE_KEY = "cookies"
        private const val CSRF_KEY = "csrf"\n        private const val KEY_ALIAS = "zenora_api_cookie_key"
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private var csrfToken: String
        get() = prefs.getString(CSRF_KEY, "") ?: ""
        set(value) { prefs.edit().putString(CSRF_KEY, value).apply() }

    private var cookieHeader: String
        get() = prefs.getString(COOKIE_KEY, "") ?: ""
        set(value) { prefs.edit().putString(COOKIE_KEY, value).apply() }

    @Synchronized
    private fun request(path: String, method: String = "GET", form: Map<String, String> = emptyMap()): JSONObject {
        val connection = (URL(BASE_URL + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Requested-With", "XMLHttpRequest")
            cookieHeader.takeIf { it.isNotBlank() }?.let { setRequestProperty("Cookie", it) }
            if (method == "POST") {
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                if (csrfToken.isNotBlank()) setRequestProperty("X-CSRF-TOKEN", csrfToken)
                doOutput = true
            }
        }
        try {
            if (method == "POST") {
                val body = form.entries.joinToString("&") {
                    URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
                }
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val headers = connection.headerFields
            val cookies = headers.filterKeys { it != null && it.equals("Set-Cookie", true) }
                .values.flatten().mapNotNull { it.substringBefore(';').takeIf(String::isNotBlank) }
            if (cookies.isNotEmpty()) {
                val existing = cookieHeader.split(";").map { it.trim() }.filter { it.contains("=") }
                    .associate { it.substringBefore("=") to it.substringAfter("=") }.toMutableMap()
                cookies.forEach { existing[it.substringBefore("=")] = it.substringAfter("=") }
                cookieHeader = existing.entries.joinToString("; ") { "${it.key}=${it.value}" }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use(BufferedReader::readText).orEmpty()
            val json = if (raw.isBlank()) JSONObject() else JSONObject(raw)
            if (json.has("csrf")) csrfToken = json.optString("csrf")
            if (status !in 200..299 || !json.optBoolean("ok", status in 200..299)) {
                val code = json.optString("error").ifBlank { "HTTP_$status" }
                throw IllegalStateException(messageFor(code))
            }
            return json
        } finally {
            connection.disconnect()
        }
    }

    fun hasSession(): Boolean = cookieHeader.contains("zenorachat_auth=")

    @Synchronized
    fun login(username: String, password: String): JSONObject {
        request("mobile_auth_challenge.php")
        return request("mobile_login.php", "POST", mapOf("username" to username, "password" to password))
    }

    fun rooms(): JSONObject = request("rooms.php")

    @Synchronized
    fun clearSession() {
        cookieHeader = ""
        csrfToken = ""
    }

    private fun messageFor(code: String): String = when (code) {
        "INVALID_CREDENTIALS" -> "نام کاربری یا رمز عبور اشتباه است."
        "CREDENTIALS_REQUIRED" -> "نام کاربری و رمز عبور را وارد کنید."
        "CSRF_INVALID" -> "نشست ورود منقضی شده است؛ دوباره تلاش کنید."
        "UNAUTHORIZED", "AUTH_REQUIRED" -> "نشست شما منقضی شده است؛ دوباره وارد شوید."
        else -> code
    }
}
