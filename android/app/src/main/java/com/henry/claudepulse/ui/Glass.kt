package com.henry.claudepulse.ui

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring as springSpec
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Liquid Glass palette: deep dark base, translucent white glass, soft blue/violet accents
val GlassBg = Color(0xFF070A12)
val GlassAccent = Color(0xFF7FB3FF)
val GlassAccent2 = Color(0xFFB69CFF)
val GlassTeal = Color(0xFF6EE7D8)
val GlassDanger = Color(0xFFFF9C9C)
val GlassText = Color(0xFFF1F4FA)
val GlassMuted = Color(0xFF9AA6BD)

// Layout grid: line 1 = screen gutter, line 2 = card content line (gutter + card padding), line 3 = trailing gutter
val Gutter = 20.dp
val CardPad = 16.dp
val ItemGap = 12.dp

// Motion grammar: calm, decelerating arrivals; exits faster than entrances.
val GlassEase = CubicBezierEasing(0.2f, 0f, 0f, 1f)
val GlassExitEase = CubicBezierEasing(0.4f, 0f, 1f, 1f)
const val GlassQuickMs = 140
const val GlassStandardMs = 260
const val GlassEnterMs = 400

/** True when the system "Remove animations" / animator scale 0 setting is on. */
@Composable
fun rememberReducedMotion(): Boolean {
    val ctx = LocalContext.current
    return remember(ctx) {
        try {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        } catch (_: Exception) {
            false
        }
    }
}

/** Slow drifting aurora light behind every screen. */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier) {
    val reduced = rememberReducedMotion()
    val trans = rememberInfiniteTransition(label = "aurora")
    val t by trans.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(20000, easing = LinearEasing), RepeatMode.Restart),
        label = "auroraT",
    )
    Canvas(modifier) {
        drawRect(GlassBg)
        val w = size.width
        val h = size.height
        fun blob(cx: Float, cy: Float, r: Float, c: Color) {
            val center = Offset(cx, cy)
            drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), center = center, radius = r), radius = r, center = center)
        }
        val a = (if (reduced) 0f else t) * 2f * PI.toFloat()
        blob(w * (0.22f + 0.12f * sin(a)), h * (0.18f + 0.06f * cos(a)), w * 0.78f, Color(0x665B7CFF))
        blob(w * (0.86f + 0.10f * cos(a + 1.3f)), h * (0.36f + 0.08f * sin(a + 0.7f)), w * 0.68f, Color(0x548E6BFF))
        blob(w * (0.40f + 0.10f * sin(a + 2.1f)), h * (0.86f + 0.06f * cos(a + 1.8f)), w * 0.72f, Color(0x4A2DD4BF))
        drawRect(Brush.verticalGradient(listOf(Color(0x33000000), Color(0x00000000), Color(0x66000000))))
    }
}

@Composable
fun rememberPressScale(enabled: Boolean = true): Pair<MutableInteractionSource, Float> {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled) 0.965f else 1f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 650f),
        label = "pressScale",
    )
    return src to scale
}

/** Frosted translucent panel with a specular rim; optional press/click with spring scale. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    strong: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reduced = rememberReducedMotion()
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (onClick != null && pressed && !reduced) 0.975f else 1f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 620f),
        label = "glassScale",
    )
    val rim = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = if (strong) 0.55f else 0.36f),
            Color.White.copy(alpha = 0.06f),
            Color.White.copy(alpha = 0.05f),
            Color.White.copy(alpha = if (strong) 0.30f else 0.16f),
        ),
    )
    val fill = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = if (strong) 0.17f else 0.115f),
            Color.White.copy(alpha = if (strong) 0.07f else 0.045f),
        ),
    )
    Box(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(fill, shape)
            .border(1.dp, rim, shape)
            .then(if (onClick != null) Modifier.clickable(interactionSource = src, indication = null, role = Role.Button, onClick = onClick) else Modifier),
    ) {
        // top specular highlight
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(1.dp)
                .background(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.38f), Color.Transparent))),
        )
        Column(Modifier.padding(contentPadding), content = content)
    }
}

enum class GlassButtonStyle { Primary, Secondary, Danger }

/** Pill-ish liquid glass button with gradient body, rim light and spring press animation. */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: GlassButtonStyle = GlassButtonStyle.Primary,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
) {
    val reduced = rememberReducedMotion()
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled && !reduced) 0.94f else 1f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 750f),
        label = "btnPress",
    )
    val glow by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled && !reduced) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(160),
        label = "btnGlow",
    )
    val shape = RoundedCornerShape(18.dp)
    val bg: Brush = when (style) {
        GlassButtonStyle.Primary -> Brush.linearGradient(
            listOf(
                GlassAccent.copy(alpha = if (enabled) 0.95f else 0.32f),
                GlassAccent2.copy(alpha = if (enabled) 0.88f else 0.28f),
            ),
        )
        GlassButtonStyle.Secondary -> Brush.verticalGradient(
            listOf(Color.White.copy(alpha = if (pressed) 0.18f else 0.12f), Color.White.copy(alpha = 0.05f)),
        )
        GlassButtonStyle.Danger -> Brush.verticalGradient(
            listOf(GlassDanger.copy(alpha = if (pressed) 0.32f else 0.22f), GlassDanger.copy(alpha = 0.08f)),
        )
    }
    val fg = when (style) {
        GlassButtonStyle.Primary -> Color(0xFF08101F).copy(alpha = if (enabled) 1f else 0.55f)
        GlassButtonStyle.Secondary -> GlassText.copy(alpha = if (enabled) 0.95f else 0.4f)
        GlassButtonStyle.Danger -> GlassDanger.copy(alpha = if (enabled) 1f else 0.45f)
    }
    val rimColor = when (style) {
        GlassButtonStyle.Primary -> Color.White.copy(alpha = 0.55f)
        GlassButtonStyle.Secondary -> Color.White.copy(alpha = 0.38f)
        GlassButtonStyle.Danger -> GlassDanger.copy(alpha = 0.65f)
    }
    Box(
        modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, Brush.linearGradient(listOf(rimColor, Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.20f))), shape)
            .then(if (style == GlassButtonStyle.Primary && enabled) Modifier.background(Color.White.copy(alpha = 0.10f * glow), shape) else Modifier)
            .then(if (enabled) Modifier.clickable(interactionSource = src, indication = null, role = Role.Button, onClick = onClick) else Modifier)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Compact text-only liquid glass action (Back, Show/Hide, Expand all...). */
@Composable
fun GlassTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = GlassMuted,
    fontSize: TextUnit = 12.sp,
    enabled: Boolean = true,
) {
    val reduced = rememberReducedMotion()
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled && !reduced) 0.93f else 1f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 700f),
        label = "textPress",
    )
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .then(if (pressed && enabled && !reduced) Modifier.background(Color.White.copy(alpha = 0.08f), shape) else Modifier)
            .then(if (enabled) Modifier.clickable(interactionSource = src, indication = null, role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = color.copy(alpha = if (enabled) color.alpha else 0.4f), fontSize = fontSize, fontWeight = FontWeight.Medium)
    }
}

/** Glass-styled input colors; wrap the field in a GlassSurface for the frosted backdrop. */
@Composable
fun glassFieldColors(): TextFieldColors {
    val cs = MaterialTheme.colorScheme
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = GlassText,
        unfocusedTextColor = GlassText,
        focusedBorderColor = GlassAccent.copy(alpha = 0.9f),
        unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
        focusedLabelColor = GlassMuted,
        unfocusedLabelColor = GlassMuted,
        cursorColor = GlassAccent,
        focusedContainerColor = Color.White.copy(alpha = 0.07f),
        unfocusedContainerColor = Color.White.copy(alpha = 0.055f),
        focusedPlaceholderColor = GlassMuted,
        unfocusedPlaceholderColor = GlassMuted,
        errorBorderColor = cs.error,
    )
}

/** Animated gradient bar with a slow moving specular sheen (slider-like). */
@Composable
fun LiquidProgress(fraction: Float, modifier: Modifier = Modifier, height: Dp = 6.dp) {
    val reduced = rememberReducedMotion()
    val animatedF by androidx.compose.animation.core.animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.78f, stiffness = 110f),
        label = "liquidProgress",
    )
    val f = if (reduced) fraction.coerceIn(0f, 1f) else animatedF
    val trans = rememberInfiniteTransition(label = "sheen")
    val sh by trans.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart),
        label = "sheenT",
    )
    Canvas(modifier.fillMaxWidth().height(height)) {
        val h = size.height
        val r = CornerRadius(h / 2f, h / 2f)
        drawRoundRect(Color.White.copy(alpha = 0.10f), size = size, cornerRadius = r)
        if (f > 0.002f) {
            val w = size.width * f
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(GlassAccent, GlassAccent2)),
                size = Size(w, h),
                cornerRadius = r,
            )
            if (reduced) return@Canvas
            val sweepX = -size.width * 0.25f + sh * size.width * 1.5f
            clipRect(0f, 0f, w, h) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                        startX = sweepX - 36.dp.toPx(),
                        endX = sweepX + 36.dp.toPx(),
                    ),
                    topLeft = Offset(0f, 0f),
                    size = Size(w, h),
                )
            }
        }
    }
}
