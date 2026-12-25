package com.henry.claudeoffice.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val OfficeWall = Color(0xFFF5E6C8)
val OfficeWallAlt = Color(0xFFEAD9B8)
val CubiclePanel = Color(0xFF8FB3D9)
val DeskWood = Color(0xFFB07B4F)
val ClaudeOrange = Color(0xFFD97757)
val Ink = Color(0xFF2B2A28)
val AlertRed = Color(0xFFC0392B)

@Composable
fun ClaudeOfficeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = ClaudeOrange,
            onPrimary = Color.White,
            surface = OfficeWall,
            background = OfficeWall,
            onBackground = Ink,
            onSurface = Ink,
        ),
        content = content,
    )
}
