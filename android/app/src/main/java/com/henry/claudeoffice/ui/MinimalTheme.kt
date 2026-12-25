package com.henry.claudeoffice.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.henry.claudeoffice.AppTheme

// Neutral, quiet palette: one accent, no cartoons
private val MinBackground = Color(0xFF0F1115)
private val MinSurface = Color(0xFF171A20)
private val MinSurfaceVariant = Color(0xFF1E222A)
private val MinOnSurface = Color(0xFFE9ECF1)
private val MinMuted = Color(0xFF8B93A1)
private val MinOutline = Color(0xFF2A303A)
private val MinPrimary = Color(0xFF8AB4F8)
private val MinError = Color(0xFFE88B8B)

@Composable
fun MinimalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = MinBackground,
            onBackground = MinOnSurface,
            surface = MinSurface,
            onSurface = MinOnSurface,
            surfaceVariant = MinSurfaceVariant,
            onSurfaceVariant = MinMuted,
            outline = MinOutline,
            primary = MinPrimary,
            onPrimary = MinBackground,
            secondary = MinMuted,
            onSecondary = MinBackground,
            error = MinError,
            onError = MinBackground,
        ),
        content = content,
    )
}

@Composable
fun AppThemeWrapper(theme: AppTheme, content: @Composable () -> Unit) {
    when (theme) {
        AppTheme.MINIMAL -> MinimalTheme(content)
        else -> ClaudeOfficeTheme(content)
    }
}
