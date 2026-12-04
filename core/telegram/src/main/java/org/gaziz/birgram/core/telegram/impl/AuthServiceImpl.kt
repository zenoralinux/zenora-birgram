package org.gaziz.birgram.core.telegram.impl

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.gaziz.birgram.core.telegram.api.AuthService
import org.gaziz.birgram.core.telegram.api.ErrorService
import org.gaziz.birgram.core.telegram.api.model.ResponseData
import org.gaziz.birgram.core.telegram.api.model.auth.AuthPasswordInfo
import org.gaziz.birgram.core.telegram.api.model.auth.AuthState
import javax.inject.Inject

class AuthServiceImpl @Inject constructor(
    private val api: ZenoraApiClient,
    private val errorService: ErrorService
) : AuthService {
    companion object { const val DEFAULT_CODE_LENGTH = 5 }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _authState = MutableStateFlow<AuthState?>(null)
    override val authState: StateFlow<AuthState?> = _authState.asStateFlow()
    private var pendingUsername: String = ""

    override var onLoggingOut: () -> Unit = {}

    override fun getDefaultCodeLength(): Int = DEFAULT_CODE_LENGTH
    override fun setAuthState(state: AuthState) { _authState.value = state }

    override fun setParameters(databasePath: String, appVersion: String, onError: (String) -> Unit) {
        // TDLib initialization is intentionally bypassed for the Zenora backend.
        loadAuthState()
    }

    override fun loadAuthState() {
        scope.launch {
            if (!api.hasSession()) {
                _authState.value = AuthState.WaitPhoneNumber
                return@launch
            }
            try {
                api.rooms()
                errorService.setError(null)
                _authState.value = AuthState.Ready
            } catch (error: Throwable) {
                // Preserve the encrypted cookie on transient network failures;
                // a fresh login can replace an expired server-side session.
                errorService.setError(ResponseData.Error(503, error.message ?: "اتصال به زنورا برقرار نشد."))
                _authState.value = AuthState.WaitPhoneNumber
            }
        }
    }

    override fun setPhoneNumber(phoneNumber: String) {
        pendingUsername = phoneNumber.trim()
        if (pendingUsername.isBlank()) {
            errorService.setError(ResponseData.Error(400, "نام کاربری را وارد کنید."))
            return
        }
        errorService.setError(null)
        _authState.value = AuthState.WaitPassword(AuthPasswordInfo("رمز عبور حساب زنورا"))
    }

    override fun checkCode(code: String) {
        // Kept for interface compatibility; ZenoraChat does not use SMS codes.
        errorService.setError(ResponseData.Error(400, "ورود زنورا با نام کاربری و رمز عبور انجام می‌شود."))
    }

    override fun resendCode(isUser: Boolean) {
        errorService.setError(ResponseData.Error(400, "ورود زنورا نیازی به کد پیامکی ندارد."))
    }

    override fun checkPassword(password: String) {
        val username = pendingUsername
        if (username.isBlank() || password.isBlank()) {
            errorService.setError(ResponseData.Error(400, "نام کاربری و رمز عبور را وارد کنید."))
            return
        }
        scope.launch {
            try {
                api.login(username, password)
                pendingUsername = ""
                errorService.setError(null)
                _authState.value = AuthState.Ready
            } catch (error: Throwable) {
                errorService.setError(ResponseData.Error(401, error.message ?: "ورود ناموفق بود."))
                _authState.value = AuthState.WaitPassword(AuthPasswordInfo("رمز عبور حساب زنورا"))
            }
        }
    }

    override fun restartAuth() {
        pendingUsername = ""
        errorService.setError(null)
        _authState.value = AuthState.WaitPhoneNumber
    }

    override fun logOut(onOk: () -> Unit) {
        api.clearSession()
        _authState.value = AuthState.WaitPhoneNumber
        onLoggingOut()
        onOk()
    }
}
