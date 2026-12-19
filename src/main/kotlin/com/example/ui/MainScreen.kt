package com.example.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ManualAppBlockScreen
import com.example.ui.screens.NewInstallAppBlockScreen
import com.example.ui.screens.RememberProtectionScreen
import com.example.ui.theme.BgDark
import com.example.ui.theme.TextPrimary

@Composable
fun MainScreen(viewModel: MainViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    LaunchedEffect(Unit) { viewModel.syncInstalledApps() }

    Box(
        modifier = Modifier.fillMaxSize().background(BgDark),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().fillMaxHeight().background(BgDark)
        ) {
            Crossfade(
                targetState = uiState.currentScreen,
                animationSpec = tween(150),
                label = "ScreenNavigation"
            ) { screen ->
                when (screen) {
                    ScreenDestination.TABS -> HomeScreen(uiState = uiState, viewModel = viewModel)
                    ScreenDestination.MANUAL_APP_BLOCK -> ManualAppBlockScreen(uiState = uiState, viewModel = viewModel)
                    ScreenDestination.NEW_INSTALL_APP_BLOCK -> NewInstallAppBlockScreen(uiState = uiState, viewModel = viewModel)
                    ScreenDestination.REMEMBER_PROTECTION -> RememberProtectionScreen(uiState = uiState, viewModel = viewModel)
                    else -> ComingSoon(screen.name) { viewModel.navigateBack() }
                }
            }
        }
    }
}

@Composable
private fun ComingSoon(name: String, onBack: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("$name - coming in the next step", color = TextPrimary)
        Button(onClick = onBack, modifier = Modifier.padding(top = 16.dp)) { Text("Back") }
    }
}
