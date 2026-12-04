package org.gaziz.birgram.core.telegram.impl

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ZenoraApiClient @Inject constructor(
    @ApplicationContext context: Context
) {
    companion object {
        const val BASE_URL = "https://miladalizadw.ir/telegram/api/"
        private const val PREFS = "zenora_api_session"
        private const val COOKIE_KEY = "cookies"
        private const val CSRF_KEY = "csrf"
        private const val KEY_ALIAS = "zenora_api_cookie_key"
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private var csrfToken: String
        get() = prefs.getString(CSRF_KEY, "") ?: ""
        set(value) { prefs.edit().putString(CSRF_KEY, value).apply() }

    private var cookieHeader: String
        get() = decrypt(prefs.getString(COOKIE_KEY, "") ?: "")
        set(value) { prefs.edit().putString(COOKIE_KEY, encrypt(value)).apply() }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build()
            )
            generateKey()
        }
    }

    private fun encrypt(value: String): String {
        if (value.isEmpty()) return ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        if (value.isEmpty()) return ""
        return try {
            val payload = Base64.decode(value, Base64.NO_WRAP)
            val iv = payload.copyOfRange(0, 12)
            val encrypted = payload.copyOfRange(12, payload.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Throwable) {
            ""
        }
    }

    @Synchronized
    private fun request(
        path: String,
        method: String = "GET",
        form: Map<String, String> = emptyMap()
    ): JSONObject {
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
                    URLEncoder.encode(it.key, "UTF-8") + "=" +
                        URLEncoder.encode(it.value, "UTF-8")
                }
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }

            val cookies = connection.headerFields
                .filterKeys { key -> key?.equals("Set-Cookie", ignoreCase = true) == true }
                .values.flatten()
                .mapNotNull { it.substringBefore(';').takeIf(String::isNotBlank) }
            if (cookies.isNotEmpty()) {
                val existing = cookieHeader.split(";")
                    .map { it.trim() }
                    .filter { it.contains("=") }
                    .associate { it.substringBefore("=") to it.substringAfter("=") }
                    .toMutableMap()
                cookies.forEach { existing[it.substringBefore("=")] = it.substringAfter("=") }
                cookieHeader = existing.entries.joinToString("; ") { "${it.key}=${it.value}" }
            }

            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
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
        return request(
            "mobile_login.php",
            "POST",
            mapOf("username" to username, "password" to password)
        )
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
