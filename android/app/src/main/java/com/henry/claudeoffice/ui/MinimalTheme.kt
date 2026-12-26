package com.henry.claudeoffice.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Liquid Glass colour scheme: deep dark base, translucent glass surfaces, soft blue/violet accents.
@Composable
fun MinimalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = GlassBg,
            onBackground = GlassText,
            surface = Color(0xFF101522),
            onSurface = GlassText,
            surfaceVariant = Color(0xFF171D2C),
            onSurfaceVariant = GlassMuted,
            outline = Color(0x33FFFFFF),
            primary = GlassAccent,
            onPrimary = Color(0xFF08101F),
            secondary = GlassAccent2,
            onSecondary = Color(0xFF08101F),
            tertiary = GlassTeal,
            error = GlassDanger,
            onError = Color(0xFF1A0808),
        ),
        content = content,
    )
}
