package org.gaziz.birgram.core.telegram.impl

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.gaziz.birgram.core.telegram.api.AuthService
import org.gaziz.birgram.core.telegram.api.ErrorService
import org.gaziz.birgram.core.telegram.api.model.ResponseData
import org.gaziz.birgram.core.telegram.api.model.auth.AuthPasswordInfo
import org.gaziz.birgram.core.telegram.api.model.auth.AuthState
import org.gaziz.birgram.core.telegram.zenora.ZenoraApiClient
import org.gaziz.birgram.core.telegram.zenora.ZenoraApiException
import javax.inject.Inject

class AuthServiceImpl @Inject constructor(
    private val apiClient: ZenoraApiClient,
    private val errorService: ErrorService
) : AuthService {
    companion object {
        const val DEFAULT_CODE_LENGTH = 5
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateLock = Any()
    private var pendingUsername: String = ""

    override var onLoggingOut: () -> Unit = {}

    @Volatile
    private var currentState: AuthState? = null

    private val mutableAuthState = kotlinx.coroutines.flow.MutableStateFlow<AuthState?>(null)
    override val authState: kotlinx.coroutines.flow.StateFlow<AuthState?> = mutableAuthState

    override fun getDefaultCodeLength(): Int = DEFAULT_CODE_LENGTH

    override fun setAuthState(state: AuthState) {
        synchronized(stateLock) {
            currentState = state
            mutableAuthState.value = state
        }
        if (state is AuthState.LoggingOut || state is AuthState.Closed) {
            CoroutineScope(Dispatchers.Main).launch { onLoggingOut() }
        }
    }

    // TDLib initialization is intentionally bypassed for ZenoraChat accounts.
    override fun setParameters(
        databasePath: String,
        appVersion: String,
        onError: (String) -> Unit
    ) = Unit

    override fun loadAuthState() {
        scope.launch {
            try {
                setAuthState(if (apiClient.restoreSession()) AuthState.Ready else AuthState.WaitPhoneNumber)
                errorService.setError(null)
            } catch (error: Exception) {
                errorService.setError(
                    ResponseData.Error(
                        (error as? ZenoraApiException)?.httpStatus ?: 0,
                        "اتصال به سرور زنورا چت برقرار نشد. اتصال اینترنت را بررسی و دوباره تلاش کنید."
                    )
                )
                setAuthState(AuthState.WaitPhoneNumber)
            }
        }
    }

    override fun setPhoneNumber(phoneNumber: String) {
        val username = phoneNumber.trim()
        if (username.isBlank()) {
            errorService.setError(ResponseData.Error(400, "نام کاربری را وارد کنید."))
            return
        }
        pendingUsername = username
        errorService.setError(null)
        setAuthState(AuthState.WaitPassword(AuthPasswordInfo("")))
    }

    override fun checkCode(code: String) = Unit

    override fun resendCode(isUser: Boolean) = Unit

    override fun checkPassword(password: String) {
        val username = pendingUsername
        if (username.isBlank()) {
            setAuthState(AuthState.WaitPhoneNumber)
            return
        }
        scope.launch {
            try {
                apiClient.login(username, password)
                pendingUsername = ""
                errorService.setError(null)
                setAuthState(AuthState.Ready)
            } catch (error: Exception) {
                val apiError = error as? ZenoraApiException
                val message = when (apiError?.apiCode) {
                    "INVALID_CREDENTIALS" -> "نام کاربری یا رمز عبور اشتباه است."
                    "CREDENTIALS_REQUIRED" -> "نام کاربری و رمز عبور را وارد کنید."
                    "AUTH_REQUIRED", "CSRF_INVALID" -> "نشست ورود منقضی شد. دوباره تلاش کنید."
                    else -> if (apiError?.apiCode == "NETWORK_ERROR") {
                        "ارتباط با سرور برقرار نشد. اتصال اینترنت را بررسی کنید."
                    } else {
                        "ورود انجام نشد. اطلاعات حساب را بررسی و دوباره تلاش کنید."
                    }
                }
                errorService.setError(ResponseData.Error(apiError?.httpStatus ?: 0, message))
            }
        }
    }

    override fun restartAuth() {
        pendingUsername = ""
        errorService.setError(null)
        setAuthState(AuthState.WaitPhoneNumber)
    }

    override fun logOut(onOk: () -> Unit) {
        scope.launch {
            try {
                apiClient.logout()
            } catch (_: Exception) {
                // Local credentials are cleared by ZenoraApiClient even when offline.
            }
            pendingUsername = ""
            setAuthState(AuthState.Closed)
            CoroutineScope(Dispatchers.Main).launch { onOk() }
        }
    }
}
