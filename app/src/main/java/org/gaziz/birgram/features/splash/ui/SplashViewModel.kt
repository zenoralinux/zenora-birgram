package org.gaziz.birgram.features.splash.ui

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import org.gaziz.birgram.core.telegram.api.AuthService
import org.gaziz.birgram.core.telegram.api.model.auth.AuthState
import javax.inject.Inject

@HiltViewModel
class SplashViewModel @Inject constructor(
    private val authService: AuthService
) : ViewModel() {
    fun initApplication(
        onNonReady: () -> Unit,
        isForce: Boolean = false
    ) {
        authService.onLoggingOut = onNonReady
    }

    val authState = authService.authState

    fun loadState() {
        authService.loadAuthState()
    }
}
