package com.henry.claudepulse.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

private fun glassStyle(size: TextUnit, weight: FontWeight, lineHeight: TextUnit) = TextStyle(
    fontFamily = FontFamily.Default,
    fontSize = size,
    fontWeight = weight,
    lineHeight = lineHeight,
)

val GlassTypography = Typography(
    displaySmall = glassStyle(22.sp, FontWeight.SemiBold, 26.sp),
    headlineSmall = glassStyle(20.sp, FontWeight.SemiBold, 24.sp),
    titleLarge = glassStyle(18.sp, FontWeight.SemiBold, 22.sp),
    titleMedium = glassStyle(16.sp, FontWeight.SemiBold, 21.sp),
    titleSmall = glassStyle(14.sp, FontWeight.SemiBold, 20.sp),
    bodyLarge = glassStyle(13.sp, FontWeight.Normal, 19.sp),
    bodyMedium = glassStyle(12.sp, FontWeight.Normal, 17.sp),
    bodySmall = glassStyle(11.sp, FontWeight.Normal, 15.sp),
    labelLarge = glassStyle(12.sp, FontWeight.Medium, 16.sp),
    labelMedium = glassStyle(12.sp, FontWeight.Medium, 16.sp),
    labelSmall = glassStyle(11.sp, FontWeight.Medium, 15.sp),
)

val GlassMonoCode = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 12.sp,
    fontWeight = FontWeight.Normal,
    lineHeight = 18.sp,
)

val GlassMonoSmall = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 11.sp,
    fontWeight = FontWeight.Normal,
    lineHeight = 16.sp,
)

fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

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
        typography = GlassTypography,
        content = content,
    )
}
