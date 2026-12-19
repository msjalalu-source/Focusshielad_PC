package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AppRepository
import com.example.enforce.RememberTargets
import com.example.ui.InlineUnlockTimer
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.components.StandardCardSurface
import com.example.ui.components.SubScreenTopBar
import com.example.ui.components.standardSwitchColors
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun RememberProtectionScreen(
    uiState: MainUiState,
    viewModel: MainViewModel
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "remember_top_bar") {
            SubScreenTopBar(
                title = "Remember Protection",
                onBack = { viewModel.navigateBack() },
                backTestTag = "back_button_remember_protection",
                subtitle = "Locks Windows tools that could remove protection",
                subtitleColor = CyanAccent
            )
        }
        items(RememberTargets.all, key = { it.id }) { t ->
            val enabled = uiState.settingsMap["${AppRepository.KEY_REMEMBER_TARGET_ENABLED_PREFIX}${t.id}"] == "true"
            val pending = uiState.unlockRequests.find {
                it.targetType == "REMEMBER_TARGET_DISABLE" && it.targetKey == t.id
            }
            StandardCardSurface(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(t.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            Text(t.description, fontSize = 12.sp, color = TextSecondary)
                        }
                        Switch(
                            checked = enabled,
                            onCheckedChange = { viewModel.toggleRememberTarget(t.id, enabled) },
                            colors = standardSwitchColors(),
                            modifier = Modifier.testTag("toggle_remember_${t.id}")
                        )
                    }
                    if (pending != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        InlineUnlockTimer(
                            unlockAtTime = pending.unlockAtTime,
                            onCancel = { viewModel.cancelUnlockRequest(pending.id) },
                            onTimerExpired = { viewModel.checkAndProcessUnlockRequests() }
                        )
                    }
                }
            }
        }
        item(key = "remember_bottom_space") { Spacer(modifier = Modifier.height(24.dp)) }
    }
}
