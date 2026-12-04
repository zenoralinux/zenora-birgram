package org.gaziz.birgram

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.compose.rememberNavController
import org.gaziz.birgram.core.ui.theme.BirGramTheme

@Composable
fun App() {
    val navController = rememberNavController()
    val settingsViewModel = hiltViewModel<SettingsViewModel>()
    val isDarkTheme by settingsViewModel.isDarkTheme.collectAsState()
    var onlineMode by rememberSaveable { mutableStateOf(false) }

    BirGramTheme(isDarkTheme) {
        if (onlineMode) {
            Navigation(navController)
        } else {
            OfflineDemoScreen(
                isDarkTheme = isDarkTheme,
                onThemeChange = settingsViewModel::switchIsDark,
                onConnectTelegram = { onlineMode = true }
            )
        }
    }
}