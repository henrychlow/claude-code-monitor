package com.henry.claudeoffice.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Among Us palette
val SpaceDark = Color(0xFF060A18)
val SpaceNavy = Color(0xFF0C1430)
val PanelDark = Color(0xFF151C30)
val PanelLight = Color(0xFF1F2942)
val PanelBorder = Color(0xFF2E3A57)
val InkLight = Color(0xFFE6EDF7)
val Muted = Color(0xFF9AA7BD)
val AlertRed = Color(0xFFC51111)
val CrewCyan = Color(0xFF38FEDC)
val CrewGreen = Color(0xFF117F2D)
val FloorSteel = Color(0xFFB7C3D2)
val WallSteel = Color(0xFF5B6878)
val Visor = Color(0xFF9AD5F5)

// red, blue, green, pink, orange, yellow, black, white, purple, brown, cyan, lime
val CrewColors = listOf(
    Color(0xFFC51111), Color(0xFF132ED1), Color(0xFF117F2D), Color(0xFFED54BA),
    Color(0xFFEF7D0D), Color(0xFFF5F557), Color(0xFF3F474E), Color(0xFFD6E0F0),
    Color(0xFF6B2FBB), Color(0xFF71491E), Color(0xFF38FEDC), Color(0xFF50EF39),
)

fun crewColorFor(id: String): Color {
    val h = id.hashCode()
    var x = h xor (h ushr 16)
    x *= 0x45d9f3b
    x = x xor (x ushr 16)
    return CrewColors[((x % CrewColors.size) + CrewColors.size) % CrewColors.size]
}

@Composable
fun ClaudeOfficeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = CrewCyan,
            onPrimary = SpaceDark,
            background = SpaceDark,
            onBackground = InkLight,
            surface = PanelDark,
            onSurface = InkLight,
            surfaceVariant = PanelLight,
            onSurfaceVariant = InkLight,
            secondary = AlertRed,
            onSecondary = Color.White,
        ),
        content = content,
    )
}
