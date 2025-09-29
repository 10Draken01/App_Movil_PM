package com.draken.app_movil_pm.core.components.atoms

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import com.draken.app_movil_pm.core.navigation.presentation.viewmodel.SharedDataViewModel
import java.util.UUID

@Composable
fun ScreenshotProtection(
    sharedViewModel: SharedDataViewModel,
    enabled: Boolean = true
) {
    val screenId = remember { UUID.randomUUID().toString() }

    DisposableEffect(enabled) {
        if (enabled) {
            sharedViewModel.enableScreenshotProtection(screenId)
        }

        onDispose {
            sharedViewModel.disableScreenshotProtection(screenId)
        }
    }
}