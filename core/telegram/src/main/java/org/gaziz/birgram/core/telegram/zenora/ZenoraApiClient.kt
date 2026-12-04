package org.gaziz.birgram.core.telegram.zenora

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

class ZenoraApiException(
    val httpStatus: Int,
    val apiCode: String,
    message: String
) : Exception(message)

@Singleton
class ZenoraApiClient @Inject constructor(
    private val sessionStore: ZenoraSessionStore
) {
    companion object {
        private const val BASE_URL = "https://miladalizadw.ir/telegram/"
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 20_000
    }

    fun login(username: String, password: String): JSONObject {
        val challenge = requestJson(
            path = "api/mobile_auth_challenge.php",
            method = "GET"
        )
        val csrf = challenge.optString("csrf")
        if (csrf.isBlank()) throw ZenoraApiException(500, "CSRF_TOKEN_MISSING", "CSRF token was not returned")

        return requestJson(
            path = "api/mobile_login.php",
            method = "POST",
            form = linkedMapOf(
                "username" to username,
                "password" to password,
                "csrf" to csrf
            ),
            csrfHeader = csrf
        )
    }

    fun restoreSession(): Boolean {
        if (!sessionStore.hasAuthenticatedCookie()) return false
        return try {
            getRooms()
            true
        } catch (error: ZenoraApiException) {
            if (error.httpStatus == 401 || error.apiCode == "AUTH_REQUIRED") {
                sessionStore.clear()
                false
            } else {
                throw error
            }
        }
    }

    fun getRooms(): JSONObject = requestJson(
        path = "api/rooms.php",
        method = "GET"
    )

    fun logout() {
        try {
            requestText("logout.php", "GET")
        } finally {
            sessionStore.clear()
        }
    }

    private fun requestJson(
        path: String,
        method: String,
        form: Map<String, String>? = null,
        csrfHeader: String? = null
    ): JSONObject {
        val result = requestText(path, method, form, csrfHeader)
        val json = try {
            JSONObject(result.second)
        } catch (_: Exception) {
            throw ZenoraApiException(result.first, "INVALID_JSON_RESPONSE", "ZenoraChat returned an invalid response")
        }
        if (result.first !in 200..299 || !json.optBoolean("ok", false)) {
            val code = json.optString("error").ifBlank { "HTTP_${result.first}" }
            throw ZenoraApiException(result.first, code, code)
        }
        return json
    }

    private fun requestText(
        path: String,
        method: String,
        form: Map<String, String>? = null,
        csrfHeader: String? = null
    ): Pair<Int, String> {
        val connection = (URL(BASE_URL + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "BirGram-Android/1.0")
            sessionStore.cookieHeader()?.takeIf { it.isNotBlank() }?.let {
                setRequestProperty("Cookie", it)
            }
            csrfHeader?.let {
                setRequestProperty("X-CSRF-Token", it)
            }
        }

        try {
            if (form != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                val encoded = form.entries.joinToString("&") { entry ->
                    "${URLEncoder.encode(entry.key, "UTF-8")}=${URLEncoder.encode(entry.value, "UTF-8")}"
                }
                connection.outputStream.use { it.write(encoded.toByteArray(Charsets.UTF_8)) }
            }

            val status = connection.responseCode
            val setCookies = connection.headerFields
                ?.filterKeys { it.equals("Set-Cookie", ignoreCase = true) }
                ?.values
                ?.filterNotNull()
                ?.flatten()
                .orEmpty()
            sessionStore.mergeSetCookieHeaders(setCookies)

            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val body = stream?.use(::readFully).orEmpty()
            return status to body
        } catch (error: ZenoraApiException) {
            throw error
        } catch (error: Exception) {
            throw ZenoraApiException(0, "NETWORK_ERROR", error.localizedMessage ?: "Network request failed")
        } finally {
            connection.disconnect()
        }
    }

    private fun readFully(input: InputStream): String =
        BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
            buildString {
                var line = reader.readLine()
                while (line != null) {
                    append(line)
                    line = reader.readLine()
                }
            }
        }
}
