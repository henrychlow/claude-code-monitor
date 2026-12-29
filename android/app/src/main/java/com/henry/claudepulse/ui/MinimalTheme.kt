package com.henry.claudepulse.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

// Liquid Glass colour scheme: deep dark base, translucent glass surfaces, soft blue/violet accents.
@Composable
fun MinimalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = GlassBg,
            onBackground = GlassText,
            surface = GlassPanel,
            onSurface = GlassText,
            surfaceVariant = GlassPanelRaised,
            onSurfaceVariant = GlassMuted,
            outline = GlassRim,
            primary = GlassAccent,
            onPrimary = GlassOnAccent,
            secondary = GlassAccent2,
            onSecondary = GlassOnAccent,
            tertiary = GlassTeal,
            error = GlassDanger,
            onError = GlassOnDanger,
        ),
        content = content,
    )
}
