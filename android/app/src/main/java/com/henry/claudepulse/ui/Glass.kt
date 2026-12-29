package com.henry.claudepulse.ui

import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Liquid Glass palette: deep dark base, translucent white glass, soft blue/violet accents.
val GlassBg = Color(0xFF070A12)
val GlassPanel = Color(0xFF101522)
val GlassPanelRaised = Color(0xFF171D2C)
val GlassAccent = Color(0xFF7FB3FF)
val GlassAccent2 = Color(0xFFB69CFF)
val GlassTeal = Color(0xFF6EE7D8)
val GlassDanger = Color(0xFFFF9C9C)
val GlassText = Color(0xFFF1F4FA)
val GlassMuted = Color(0xFF9AA6BD)
val GlassOnAccent = Color(0xFF08101F)
val GlassOnDanger = Color(0xFF1A0808)
val GlassWarm = Color(0xFFFFD98A)
val GlassRim = Color(0x33FFFFFF)

// Glass surface tokens
val GlassDarkTop = Color(0xB8101726)
val GlassDarkBottom = Color(0x8F101726)
val GlassDivider = Color(0x24FFFFFF)
val GlassScrimTop = Color(0xD9080C16)
val GlassScrimMid = Color(0x59080C16)
val GlassSheetTintTop = Color(0x4D0B101C)
val GlassSheetTintBottom = Color(0x660B101C)
val GlassSheetLegacyTop = Color(0x8C0B101C)
val GlassSheetLegacyBottom = Color(0xA80B101C)

// Aurora light-field tokens (large soft radial blobs over Midnight Ink)
private val AuroraBlue = Color(0x665B7CFF)
private val AuroraViolet = Color(0x548E6BFF)
private val AuroraMint = Color(0x4A2DD4BF)
private val AuroraSky = Color(0x3D7FB3FF)
private val AuroraMagenta = Color(0x33C06BFF)
private val AuroraWarm = Color(0x26FFD98A)
private val AuroraShadeTop = Color(0x33000000)
private val AuroraShadeBottom = Color(0x66000000)

// Layout grid: line 1 = screen gutter, line 2 = card content line (gutter + card padding), line 3 = trailing gutter
val Gutter = 20.dp
val CardPad = 16.dp
val ItemGap = 12.dp
val ContentMaxWidth = 720.dp
val SheetCorner = 36.dp

fun sessionStatusLabel(status: String): String = when (status) {
    "working" -> "Working"
    "waiting" -> "Needs you"
    else -> "Idle"
}

fun sessionStatusColor(status: String): Color = when (status) {
    "working" -> GlassAccent
    "waiting" -> GlassDanger
    else -> GlassMuted
}

// Motion grammar: calm, decelerating arrivals; exits faster than entrances.
val GlassEase = CubicBezierEasing(0.2f, 0f, 0f, 1f)
val GlassExitEase = CubicBezierEasing(0.4f, 0f, 1f, 1f)
const val GlassQuickMs = 140
const val GlassStandardMs = 260
const val GlassEnterMs = 400
const val GlassExitMs = 180
const val GlassStaggerStepMs = 40
const val GlassStaggerMaxSteps = 5

val GlassTabularNums = TextStyle(fontFeatureSettings = "tnum")

private fun readReducedMotion(context: Context): Boolean =
    try {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    } catch (_: Exception) {
        false
    }

/** True when the system "Remove animations" / animator scale 0 setting is on; updates live. */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    val state = remember(context) { mutableStateOf(readReducedMotion(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                state.value = readReducedMotion(context)
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer,
            )
        }
        onDispose {
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }
    return state.value
}

/** One-line, bounded error copy for UI surfaces. */
fun Throwable.shortMessage(fallback: String = "Something went wrong"): String {
    val first = message?.trim()?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    if (first.isEmpty()) return fallback
    return if (first.length > 160) first.take(157).trimEnd() + "…" else first
}

/** Top-bar scrim: stronger frosted gradient behind headers so titles stay legible over bright aurora areas. */
@Composable
fun HeaderScrim(modifier: Modifier = Modifier) {
    val brush = remember { Brush.verticalGradient(0f to GlassScrimTop, 0.55f to GlassScrimMid, 1f to Color.Transparent) }
    Canvas(modifier) { drawRect(brush) }
}

/**
 * Explicit API-gated frosted backdrop blur (for layers that hold a copy of the real background, e.g. the glass sheet).
 * API 31+: RenderEffect via graphicsLayer; API < 31: no-op (callers fall back to a heavier translucent tint).
 * Skips effect in Compose Preview.
 */
@Composable
fun Modifier.frostedBackdropBlur(radius: Dp): Modifier {
    if (LocalInspectionMode.current || Build.VERSION.SDK_INT < 31) return this
    val px = with(LocalDensity.current) { radius.toPx() }
    return this.graphicsLayer {
        renderEffect = android.graphics.RenderEffect.createBlurEffect(
            px, px, android.graphics.Shader.TileMode.CLAMP,
        ).asComposeRenderEffect()
    }
}

// AGSL edge refraction: samples the backdrop copy closer to the centre near the edges, bending light like liquid glass.
private const val AGSL_EDGE_REFRACTION = """
uniform shader content;
uniform float2 uSize;
uniform float uStrength;
half4 main(float2 coord) {
    float2 c = uSize * 0.5;
    float2 d = coord - c;
    float2 n = d / max(uSize * 0.5, float2(1.0, 1.0));
    float edge = smoothstep(0.78, 1.0, max(abs(n.x), abs(n.y)));
    float2 samplePos = c + d * (1.0 - uStrength * edge);
    return content.eval(samplePos);
}
"""

/** API 33+ AGSL runtime-shader edge refraction for a backdrop layer; no-op below 33 and in Preview. */
@Composable
fun Modifier.edgeRefraction(strength: Float = 0.04f): Modifier {
    if (LocalInspectionMode.current || Build.VERSION.SDK_INT < 33) return this
    val shader = remember(strength) {
        runCatching {
            android.graphics.RuntimeShader(AGSL_EDGE_REFRACTION).apply { setFloatUniform("uStrength", strength) }
        }.getOrNull()
    } ?: return this
    return this.graphicsLayer {
        runCatching {
            shader.setFloatUniform("uSize", floatArrayOf(size.width, size.height))
            renderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        }
    }
}

/** Slow drifting aurora light behind every screen. Static when animations are off or disabled. */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier, animated: Boolean = true) {
    val reduced = rememberReducedMotion()
    val inspection = LocalInspectionMode.current
    val animate = animated && !reduced && !inspection
    val t = if (animate) {
        val trans = rememberInfiniteTransition(label = "aurora")
        val v by trans.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(20_000, easing = LinearEasing), RepeatMode.Restart),
            label = "auroraT",
        )
        v
    } else {
        0f
    }
    Canvas(modifier) {
        drawRect(GlassBg)
        val w = size.width
        val h = size.height
        fun blob(cx: Float, cy: Float, r: Float, c: Color) {
            val center = Offset(cx, cy)
            drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), center = center, radius = r), radius = r, center = center)
        }
        val a = t * 2f * PI.toFloat()
        // low-frequency ambient light field: large soft blobs give glass surfaces tonal variation to refract
        blob(w * (0.22f + 0.12f * sin(a)), h * (0.18f + 0.06f * cos(a)), w * 0.80f, AuroraBlue)
        blob(w * (0.86f + 0.10f * cos(a + 1.3f)), h * (0.36f + 0.08f * sin(a + 0.7f)), w * 0.68f, AuroraViolet)
        blob(w * (0.40f + 0.10f * sin(a + 2.1f)), h * (0.86f + 0.06f * cos(a + 1.8f)), w * 0.72f, AuroraMint)
        blob(w * (0.76f + 0.08f * sin(a + 2.9f)), h * (0.74f + 0.05f * cos(a + 0.4f)), w * 0.58f, AuroraSky)
        blob(w * (0.10f + 0.06f * cos(a + 1.9f)), h * (0.62f + 0.05f * sin(a + 2.6f)), w * 0.52f, AuroraMagenta)
        blob(w * (0.55f + 0.12f * sin(a + 0.9f)), h * (0.06f + 0.03f * cos(a + 1.1f)), w * 0.46f, AuroraWarm)
        drawRect(Brush.verticalGradient(0f to AuroraShadeTop, 0.5f to Color.Transparent, 1f to AuroraShadeBottom))
    }
}

@Composable
fun PulsingDot(color: Color, pulse: Boolean, size: Int = 7, animated: Boolean = true) {
    val reduced = rememberReducedMotion()
    val alpha = if (pulse && animated && !reduced) {
        val trans = rememberInfiniteTransition(label = "dot")
        val a by trans.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
            label = "pulse",
        )
        a
    } else {
        1f
    }
    Box(Modifier.size(size.dp).background(color.copy(alpha = alpha), CircleShape))
}

/** Frosted translucent panel with a clipped specular rim; optional press/click with spring scale + focus ring. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    strong: Boolean = false,
    dark: Boolean = false,
    bright: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reduced = rememberReducedMotion()
    val src = remember { MutableInteractionSource() }
    val pressedState = src.collectIsPressedAsState()
    val focusedState = src.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (onClick != null && pressedState.value && !reduced) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 620f),
        label = "glassScale",
    )
    val interaction = if (onClick != null) {
        Modifier
            .clickable(
                interactionSource = src,
                indication = null,
                role = Role.Button,
                onClickLabel = onClickLabel,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {}
    } else {
        Modifier
    }
    Box(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .drawWithCache {
                val outline = shape.createOutline(size, layoutDirection, this)
                val shapePath = Path().apply {
                    when (outline) {
                        is Outline.Rounded -> addRoundRect(outline.roundRect)
                        is Outline.Generic -> addPath(outline.path)
                        is Outline.Rectangle -> addRect(outline.rect)
                        else -> addRect(Rect(0f, 0f, size.width, size.height))
                    }
                }
                val fillBrush = when {
                    dark -> Brush.verticalGradient(listOf(GlassDarkTop, GlassDarkBottom), startY = 0f, endY = size.height)
                    bright -> Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.11f)),
                        startY = 0f, endY = size.height,
                    )
                    strong -> Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.17f), Color.White.copy(alpha = 0.07f)),
                        startY = 0f, endY = size.height,
                    )
                    else -> Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.115f), Color.White.copy(alpha = 0.045f)),
                        startY = 0f, endY = size.height,
                    )
                }
                // directional specular rim; brighter (and faintly chromatic) for the refractive prompt pill
                val borderBrush = if (bright) {
                    Brush.linearGradient(
                        0f to Color.White.copy(alpha = 0.66f),
                        0.35f to GlassAccent2.copy(alpha = 0.34f),
                        0.7f to GlassAccent.copy(alpha = 0.22f),
                        1f to Color.White.copy(alpha = 0.42f),
                        start = Offset(0f, 0f), end = Offset(size.width, size.height),
                    )
                } else {
                    Brush.linearGradient(
                        0f to Color.White.copy(alpha = if (strong) 0.52f else 0.36f),
                        0.35f to Color.White.copy(alpha = 0.07f),
                        0.72f to Color.White.copy(alpha = 0.05f),
                        1f to Color.White.copy(alpha = if (strong) 0.28f else 0.16f),
                        start = Offset(0f, 0f), end = Offset(size.width, size.height),
                    )
                }
                val specular = Brush.horizontalGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = if (bright) 0.55f else 0.40f), Color.Transparent),
                    startX = 0f, endX = size.width,
                )
                val borderWidth = 0.9.dp.toPx()
                val hairline = 1.dp.toPx()
                onDrawBehind {
                    // Read interaction state in the draw phase so wash/focus redraw reliably.
                    val pressed = pressedState.value
                    val focused = focusedState.value
                    drawPath(shapePath, fillBrush)
                    if (dark) {
                        // extra inner top highlight on dark translucent surfaces
                        drawRect(
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.10f), Color.Transparent),
                                startY = 0f, endY = 28.dp.toPx(),
                            ),
                            topLeft = Offset(0f, 0f), size = Size(size.width, 28.dp.toPx()),
                        )
                    }
                    if (onClick != null && pressed) {
                        drawPath(shapePath, Color.White.copy(alpha = 0.05f))
                    }
                    drawPath(shapePath, borderBrush, style = Stroke(borderWidth))
                    // clipped specular edge highlight along the top (no thick full frame)
                    drawRect(specular, topLeft = Offset(0f, 0f), size = Size(size.width, hairline))
                    if (onClick != null && focused) {
                        drawPath(shapePath, GlassAccent, style = Stroke(2.5.dp.toPx()))
                    }
                }
            }
            .then(interaction),
    ) {
        Column(Modifier.padding(contentPadding), content = content)
    }
}

enum class GlassButtonStyle { Primary, Secondary, Danger }

/** Pill-ish liquid glass button with gradient body, rim light, press spring and keyboard focus ring. */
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
    val focused by src.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduced) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 750f),
        label = "btnPress",
    )
    val glow by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduced) 1f else 0f,
        animationSpec = tween(GlassQuickMs, easing = GlassEase),
        label = "btnGlow",
    )
    val shape = RoundedCornerShape(18.dp)
    val bg: Brush = when {
        !enabled -> Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.025f)),
        )
        style == GlassButtonStyle.Primary -> Brush.linearGradient(listOf(GlassAccent.copy(alpha = 0.95f), GlassAccent2.copy(alpha = 0.88f)))
        style == GlassButtonStyle.Secondary -> Brush.verticalGradient(
            listOf(Color.White.copy(alpha = if (pressed) 0.18f else 0.12f), Color.White.copy(alpha = 0.05f)),
        )
        else -> Brush.verticalGradient(
            listOf(GlassDanger.copy(alpha = if (pressed) 0.32f else 0.22f), GlassDanger.copy(alpha = 0.08f)),
        )
    }
    val fg = when {
        !enabled -> GlassMuted.copy(alpha = 0.55f)
        style == GlassButtonStyle.Primary -> GlassOnAccent
        style == GlassButtonStyle.Secondary -> GlassText.copy(alpha = 0.95f)
        else -> GlassDanger
    }
    val rimColor = when {
        !enabled -> Color.White.copy(alpha = 0.12f)
        style == GlassButtonStyle.Primary -> Color.White.copy(alpha = 0.55f)
        style == GlassButtonStyle.Secondary -> Color.White.copy(alpha = 0.38f)
        else -> GlassDanger.copy(alpha = 0.65f)
    }
    val focusColor = if (style == GlassButtonStyle.Primary) Color.White.copy(alpha = 0.9f) else GlassAccent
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
            .then(if (focused && enabled) Modifier.border(2.dp, focusColor, shape) else Modifier)
            .then(
                if (enabled) {
                    Modifier.clickable(
                        interactionSource = src,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier.semantics(mergeDescendants = true) {
                        role = Role.Button
                        disabled()
                    }
                },
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = fg,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** Compact text-only liquid glass action (Back, Show/Hide, Expand all, queue remove...). */
@Composable
fun GlassTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = GlassMuted,
    fontSize: TextUnit = 12.sp,
    enabled: Boolean = true,
    contentDescription: String? = null,
) {
    val reduced = rememberReducedMotion()
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val focused by src.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduced) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 700f),
        label = "textPress",
    )
    val shape = RoundedCornerShape(10.dp)
    val descModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    Box(
        modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .then(if (pressed && enabled) Modifier.background(Color.White.copy(alpha = 0.08f), shape) else Modifier)
            .then(if (focused && enabled) Modifier.border(2.dp, GlassAccent, shape) else Modifier)
            .then(
                if (enabled) {
                    Modifier.clickable(
                        interactionSource = src,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier.semantics(mergeDescendants = true) {
                        role = Role.Button
                        disabled()
                    }
                },
            )
            .then(descModifier)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = color.copy(alpha = if (enabled) color.alpha else 0.4f),
            fontSize = fontSize,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = if (contentDescription != null) Modifier.clearAndSetSemantics {} else Modifier,
        )
    }
}

/** Calm glass message for empty / loading / error states. */
@Composable
fun GlassStateView(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    dotColor: Color? = null,
    animateDot: Boolean = true,
    actionLabel: String? = null,
    actionStyle: GlassButtonStyle = GlassButtonStyle.Secondary,
    onAction: (() -> Unit)? = null,
) {
    GlassSurface(
        shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(CardPad),
        modifier = modifier,
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (dotColor != null) {
                PulsingDot(dotColor, pulse = animateDot, size = 10, animated = animateDot)
                Spacer(Modifier.height(14.dp))
            }
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = GlassText, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(body, fontSize = 13.sp, color = GlassMuted, textAlign = TextAlign.Center, lineHeight = 19.sp)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(16.dp))
                GlassButton(actionLabel, onAction, style = actionStyle)
            }
        }
    }
}

/** Glass-styled input colors; wrap the field in a GlassSurface for the frosted backdrop. */
@Composable
fun glassFieldColors(): TextFieldColors {
    val cs = MaterialTheme.colorScheme
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = GlassText,
        unfocusedTextColor = GlassText,
        disabledTextColor = GlassMuted.copy(alpha = 0.6f),
        errorTextColor = GlassText,
        focusedBorderColor = GlassAccent.copy(alpha = 0.9f),
        unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
        disabledBorderColor = Color.White.copy(alpha = 0.08f),
        errorBorderColor = cs.error,
        focusedLabelColor = GlassMuted,
        unfocusedLabelColor = GlassMuted,
        disabledLabelColor = GlassMuted.copy(alpha = 0.5f),
        errorLabelColor = cs.error,
        cursorColor = GlassAccent,
        errorCursorColor = cs.error,
        focusedContainerColor = Color.White.copy(alpha = 0.07f),
        unfocusedContainerColor = Color.White.copy(alpha = 0.055f),
        disabledContainerColor = Color.White.copy(alpha = 0.03f),
        errorContainerColor = Color.White.copy(alpha = 0.055f),
        focusedPlaceholderColor = GlassMuted,
        unfocusedPlaceholderColor = GlassMuted,
        disabledPlaceholderColor = GlassMuted.copy(alpha = 0.5f),
        errorPlaceholderColor = GlassMuted,
    )
}

/** Animated gradient bar with a slow moving specular sheen (slider-like). */
@Composable
fun LiquidProgress(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    animated: Boolean = true,
) {
    val reduced = rememberReducedMotion()
    val target = fraction.coerceIn(0f, 1f)
    val f = if (reduced || !animated) {
        target
    } else {
        val animatedF by animateFloatAsState(
            targetValue = target,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 110f),
            label = "liquidProgress",
        )
        animatedF
    }
    val showSheen = !reduced && animated && f > 0.002f
    val sh = if (showSheen) {
        val trans = rememberInfiniteTransition(label = "sheen")
        val v by trans.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart),
            label = "sheenT",
        )
        v
    } else {
        0f
    }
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
            if (!showSheen) return@Canvas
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
