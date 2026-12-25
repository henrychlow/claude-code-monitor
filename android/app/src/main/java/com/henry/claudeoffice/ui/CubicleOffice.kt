package com.henry.claudeoffice.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudeoffice.Session
import com.henry.claudeoffice.Snapshot
import com.henry.claudeoffice.visiblePending
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// Warm "Claude office" cubicle palette (all prefixed to avoid clashes with the space theme)
private val CubPaper = Color(0xFFFBF3E7)
private val CubInk = Color(0xFF4A3529)
private val CubMuted = Color(0xFF9A8473)
private val CubGreen = Color(0xFF4E9F63)
private val CubRed = Color(0xFFD9534F)
private val CubGrey = Color(0xFF9A8F84)
private val CubGold = Color(0xFFF2C14E)
private val CubMascot = Color(0xFFD97757)
private val CubMascotOutline = Color(0xFF9E4A2E)
private val CubMascotBelly = Color(0xFFF3B596)
private val CubCream = Color(0xFFFFF6E8)
private val CubWalls = listOf(
    Color(0xFFF6E2C7), Color(0xFFF5D8D0), Color(0xFFDCEBD4),
    Color(0xFFD7E5F0), Color(0xFFECE0F2), Color(0xFFF2E8C8),
)
private val CubWoods = listOf(
    Color(0xFFC98F5B), Color(0xFFB47C4B), Color(0xFFD4A06B), Color(0xFFA16D40),
)
private val CubFloors = listOf(Color(0xFFE8C99E), Color(0xFFDDB98D), Color(0xFFEDD6B6))
private val CubAccents = listOf(
    Color(0xFFD95D4E), Color(0xFF4C8BD9), Color(0xFF57A867), Color(0xFF9665D3), Color(0xFFE0A03A),
)

private const val CUB_W = 300f
private const val CUB_H = 200f
private const val CUB_WALL_BOTTOM = 122f
private const val CUB_DESK_TOP = 146f

data class CubicleStyle(
    val accessory: Int,
    val wallIndex: Int,
    val deskIndex: Int,
    val floorIndex: Int,
    val items: List<Int>,
    val accentIndex: Int,
)

fun cubicleCols(n: Int, portrait: Boolean): Int = when {
    n <= 1 -> 1
    portrait -> if (n <= 2) 1 else if (n <= 6) 2 else 3
    else -> if (n <= 2) 2 else 3
}

private fun cubHash(h: Int, salt: Int, mod: Int): Int {
    var x = h xor (salt * -0x61c88647)
    x = x xor (x ushr 16)
    x *= 0x45d9f3b
    x = x xor (x ushr 16)
    x *= 0x45d9f3b
    x = x xor (x ushr 16)
    return ((x % mod) + mod) % mod
}

fun cubicleStyleFor(id: String): CubicleStyle {
    val h = id.hashCode()
    val items = ArrayList<Int>(2)
    var salt = 1
    while (items.size < 2 && salt < 64) {
        val v = cubHash(h, salt, 8)
        if (v !in items) items.add(v)
        salt++
    }
    if (items.size < 2) items.add((items[0] + 1) % 8)
    return CubicleStyle(
        accessory = cubHash(h, 12, 8),
        wallIndex = cubHash(h, 13, 6),
        deskIndex = cubHash(h, 14, 4),
        floorIndex = cubHash(h, 15, 3),
        items = items,
        accentIndex = cubHash(h, 16, 5),
    )
}

private fun cubShade(c: Color, f: Float) = Color(
    (c.red * f).coerceIn(0f, 1f), (c.green * f).coerceIn(0f, 1f), (c.blue * f).coerceIn(0f, 1f), c.alpha,
)

private fun cubLighten(c: Color, f: Float) = Color(
    (c.red * f).coerceIn(0f, 1f), (c.green * f).coerceIn(0f, 1f), (c.blue * f).coerceIn(0f, 1f), c.alpha,
)

private fun cubMix(a: Color, b: Color, t: Float) = Color(
    a.red + (b.red - a.red) * t,
    a.green + (b.green - a.green) * t,
    a.blue + (b.blue - a.blue) * t,
    a.alpha + (b.alpha - a.alpha) * t,
)

@Composable
fun CubicleOfficeScreen(
    snapshot: Snapshot?,
    connection: String,
    onOpen: (String) -> Unit,
    onArchive: () -> Unit,
    onSettings: () -> Unit,
) {
    val sessions = snapshot?.sessions.orEmpty()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000)
        }
    }
    Column(Modifier.fillMaxSize().background(CubPaper)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (connection != "live") {
                Text(
                    connection,
                    color = CubRed,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.background(Color.White.copy(alpha = 0.82f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = onArchive,
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.background(Color.White.copy(alpha = 0.80f), RoundedCornerShape(14.dp)),
            ) { Text("Archive", fontSize = 12.sp, color = CubInk) }
            Spacer(Modifier.width(6.dp))
            IconButton(
                onClick = onSettings,
                modifier = Modifier.size(40.dp).background(Color.White.copy(alpha = 0.80f), CircleShape),
            ) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = CubInk, modifier = Modifier.size(20.dp))
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).navigationBarsPadding()) {
            if (sessions.isEmpty()) {
                Text(
                    "No sessions working right now",
                    color = CubMuted,
                    fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.Center)
                        .background(Color.White.copy(alpha = 0.78f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            } else {
                val portrait = maxWidth < maxHeight
                val cols = cubicleCols(sessions.size, portrait)
                val rows = (sessions.size + cols - 1) / cols
                Column(Modifier.fillMaxSize()) {
                    var idx = 0
                    repeat(rows) {
                        val rowCount = min(cols, sessions.size - idx)
                        Row(Modifier.fillMaxWidth().weight(1f)) {
                            repeat(rowCount) {
                                val s = sessions[idx++]
                                CubicleCell(s, now, Modifier.weight(1f).fillMaxHeight()) { onOpen(s.id) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CubicleCell(session: Session, now: Long, modifier: Modifier, onClick: () -> Unit) {
    val style = remember(session.id) { cubicleStyleFor(session.id) }
    val status = session.status
    val waiting = status == "waiting"
    val trans = rememberInfiniteTransition(label = "cubicle")
    val phase by trans.animateFloat(0f, 1f, infiniteRepeatable(tween(if (waiting) 520 else 760), RepeatMode.Reverse), label = "phase")
    val scroll by trans.animateFloat(0f, 1f, infiniteRepeatable(tween(1700, easing = LinearEasing), RepeatMode.Restart), label = "scroll")
    val slow by trans.animateFloat(0f, 1f, infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart), label = "slow")
    val blink by trans.animateFloat(0f, 1f, infiniteRepeatable(tween(4300, easing = LinearEasing), RepeatMode.Restart), label = "blink")
    val measurer = rememberTextMeasurer()

    BoxWithConstraints(modifier.clipToBounds()) {
        val small = maxWidth < 150.dp
        Box(Modifier.fillMaxSize().clickable(onClick = onClick)) {
            Canvas(Modifier.matchParentSize()) {
                drawCubicle(style, status, phase, scroll, slow, blink, measurer)
            }
            Column(
                Modifier.align(Alignment.TopStart)
                    .padding(if (small) 5.dp else 7.dp)
                    .fillMaxWidth(0.68f)
                    .background(Color.White.copy(alpha = 0.84f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 7.dp, vertical = 4.dp),
            ) {
                Text(
                    session.title.ifBlank { session.project.ifBlank { "session" } },
                    color = CubInk,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (small) 10.sp else 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    prettyPath(session.cwd),
                    color = CubMuted,
                    fontSize = if (small) 8.sp else 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(if (small) 4.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val statusColor = when (status) {
                    "working" -> CubGreen
                    "waiting" -> CubRed
                    else -> CubGrey
                }
                Text(
                    when (status) {
                        "working" -> "working"
                        "waiting" -> "needs you"
                        else -> "idle"
                    },
                    color = Color.White,
                    fontSize = if (small) 8.sp else 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.background(statusColor, RoundedCornerShape(10.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
                Spacer(Modifier.weight(1f))
                val pend = visiblePending(session.pending).size
                val base = parseIso(session.turnStartedAt) ?: parseIso(session.lastActivity)
                val elapsed = base?.let { formatElapsed(now - it) }.orEmpty()
                val meta = buildList {
                    if (pend > 0) add("$pend pending")
                    if (elapsed.isNotEmpty()) add(elapsed)
                    add("${compact(session.usage.input + session.usage.output)} tok")
                }.joinToString(" · ")
                Text(
                    meta,
                    color = if (pend > 0) CubRed else CubInk,
                    fontSize = if (small) 8.sp else 10.sp,
                    fontWeight = if (pend > 0) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp)
                        .background(Color.White.copy(alpha = 0.84f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

private fun DrawScope.drawCubicle(
    style: CubicleStyle,
    status: String,
    phase: Float,
    scroll: Float,
    slow: Float,
    blinkRaw: Float,
    measurer: TextMeasurer,
) {
    // Uniform scale that fits the 300x200 scene; backdrop extends to fill any cell shape.
    val s = min(size.width / CUB_W, size.height / CUB_H)
    val ox = (size.width - CUB_W * s) / 2f
    val oy = size.height - CUB_H * s
    drawCubicleBackdrop(style, s, ox, oy)
    translate(ox, oy) {
        scale(s, s, Offset.Zero) {
            drawCubicleProps(style, status, phase, scroll, slow, blinkRaw, measurer)
        }
    }
}

private fun DrawScope.drawCubicleBackdrop(style: CubicleStyle, s: Float, ox: Float, oy: Float) {
    val wall = CubWalls[style.wallIndex]
    val wood = CubWoods[style.deskIndex]
    val floor = CubFloors[style.floorIndex]
    val wallBottom = oy + CUB_WALL_BOTTOM * s

    drawRect(wall)
    // striped wallpaper across the whole wall
    val step = 24f * s
    val phaseX = ((ox + 14f * s) % step + step) % step
    var sx = phaseX - step
    while (sx < size.width) {
        drawRect(Color.White.copy(alpha = 0.20f), Offset(sx, 0f), Size(10f * s, (wallBottom - 5f * s).coerceAtLeast(0f)))
        sx += step
    }
    drawRect(Color.Black.copy(alpha = 0.05f), Offset(0f, 8f * s), Size(size.width, 4f * s))

    // floor strip with planks
    drawRect(floor, Offset(0f, wallBottom), Size(size.width, (size.height - wallBottom).coerceAtLeast(0f)))
    val plank = cubShade(floor, 0.88f)
    val plankLines = listOf(140f, 158f, 176f, 194f)
    for ((i, ly) in plankLines.withIndex()) {
        val y = oy + ly * s
        drawLine(plank, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.4f * s)
        val top = oy + (ly - 18f) * s
        val jStep = 80f * s
        var jx = ((ox + i * 40f * s) % jStep + jStep) % jStep - jStep
        while (jx < size.width) {
            drawLine(plank, Offset(jx, top), Offset(jx, y), strokeWidth = 1.2f * s)
            jx += jStep
        }
    }
    drawRect(cubShade(wood, 0.90f), Offset(0f, wallBottom - 5f * s), Size(size.width, 5f * s))
    drawRect(cubShade(wood, 0.78f), Offset(0f, 0f), Size(size.width, 8f * s))
    drawRect(cubLighten(wood, 1.1f).copy(alpha = 0.5f), Offset(0f, 1.2f * s), Size(size.width, 1.4f * s))

    // cubicle side partitions
    val panel = Color(0xFFD8CCBC)
    val panelEdge = cubShade(panel, 0.80f)
    val pw = 12f * s
    val pTop = 6f * s
    val pBot = size.height - 8f * s
    drawRoundRect(panel, Offset(-3f * s, pTop), Size(pw, pBot - pTop), CornerRadius(4f * s, 4f * s))
    drawRoundRect(panel, Offset(size.width - pw + 3f * s, pTop), Size(pw, pBot - pTop), CornerRadius(4f * s, 4f * s))
    drawRect(panelEdge, Offset(pw - 4f * s, pTop + 4f * s), Size(2.5f * s, (pBot - pTop - 8f * s).coerceAtLeast(0f)))
    drawRect(panelEdge, Offset(size.width - pw + 1.5f * s, pTop + 4f * s), Size(2.5f * s, (pBot - pTop - 8f * s).coerceAtLeast(0f)))
    drawRoundRect(cubShade(wood, 0.82f), Offset(-3f * s, 2f * s), Size(pw + 4f * s, 8f * s), CornerRadius(3f * s, 3f * s))
    drawRoundRect(cubShade(wood, 0.82f), Offset(size.width - pw - 1f * s, 2f * s), Size(pw + 4f * s, 8f * s), CornerRadius(3f * s, 3f * s))
}

private fun DrawScope.drawCubicleProps(
    style: CubicleStyle,
    status: String,
    phase: Float,
    scroll: Float,
    slow: Float,
    blinkRaw: Float,
    measurer: TextMeasurer,
) {
    val working = status == "working"
    val waiting = status == "waiting"
    val idle = !working && !waiting
    val accent = CubAccents[style.accentIndex]
    val wood = CubWoods[style.deskIndex]

    // wall items: framed picture (7) and sticky notes (4)
    for (it in style.items) {
        when (it) {
            4 -> drawCubSticky(252f, 66f, accent)
            7 -> drawCubPicture(206f, 64f, wood)
        }
    }
    drawCubDesk(style)
    var slot = 0
    for (it in style.items) {
        if (it == 4 || it == 7) continue
        drawCubDeskItem(it, if (slot == 0) 38f else 74f, CUB_DESK_TOP, accent, idle, slow, style)
        slot++
    }
    drawCubMonitor(status, phase, scroll, slow)
    drawCubKeyboard()
    drawCubMascot(style, status, phase, slow, blinkRaw, accent, measurer)
}

private fun DrawScope.drawCubDesk(style: CubicleStyle) {
    val wood = CubWoods[style.deskIndex]
    // office chair back behind the mascot
    val chair = Color(0xFF7F93A8)
    drawRoundRect(chair, Offset(116f, 72f), Size(68f, 82f), CornerRadius(24f, 24f))
    drawRoundRect(cubLighten(chair, 1.16f), Offset(124f, 80f), Size(52f, 56f), CornerRadius(18f, 18f))
    drawRoundRect(chair, Offset(116f, 72f), Size(68f, 82f), CornerRadius(24f, 24f), style = Stroke(2f))

    // desk front panel + drawer
    drawRoundRect(cubShade(wood, 0.84f), Offset(12f, 152f), Size(276f, 36f), CornerRadius(4f, 4f))
    drawRoundRect(cubShade(wood, 0.62f), Offset(12f, 152f), Size(276f, 36f), CornerRadius(4f, 4f), style = Stroke(1.6f))
    drawRoundRect(cubShade(wood, 0.94f), Offset(28f, 158f), Size(60f, 24f), CornerRadius(3f, 3f))
    drawRoundRect(cubShade(wood, 0.62f), Offset(28f, 158f), Size(60f, 24f), CornerRadius(3f, 3f), style = Stroke(1.2f))
    drawRoundRect(cubShade(wood, 0.55f), Offset(50f, 168f), Size(16f, 4f), CornerRadius(2f, 2f))

    // desk top lip
    drawRoundRect(wood, Offset(2f, CUB_DESK_TOP), Size(296f, 11f), CornerRadius(4f, 4f))
    drawRect(cubLighten(wood, 1.18f).copy(alpha = 0.65f), Offset(6f, CUB_DESK_TOP + 1.5f), Size(288f, 2f))
    drawRoundRect(cubShade(wood, 0.60f), Offset(2f, CUB_DESK_TOP), Size(296f, 11f), CornerRadius(4f, 4f), style = Stroke(1.5f))
}

private fun DrawScope.drawCubMonitor(status: String, phase: Float, scroll: Float, slow: Float) {
    val working = status == "working"
    val waiting = status == "waiting"
    if (working) {
        // screen glow spill
        val g = 0.12f + 0.14f * phase
        drawRoundRect(Color(0xFF9AD5F5).copy(alpha = g * 0.7f), Offset(181f, 60f), Size(118f, 90f), CornerRadius(26f, 26f))
        drawRoundRect(Color(0xFF9AD5F5).copy(alpha = g), Offset(193f, 73f), Size(94f, 66f), CornerRadius(16f, 16f))
    }
    // stand + base
    drawRoundRect(Color(0xFF4A4440), Offset(232f, 130f), Size(16f, 17f), CornerRadius(2f, 2f))
    drawOval(Color(0xFF4A4440), Offset(217f, 143f), Size(46f, 7f))
    drawOval(Color(0xFF5E5853), Offset(221f, 144f), Size(38f, 3f))
    // bezel
    drawRoundRect(Color(0xFF3B3632), Offset(202f, 82f), Size(76f, 50f), CornerRadius(6f, 6f))
    drawRoundRect(Color(0xFF55504A), Offset(202f, 82f), Size(76f, 50f), CornerRadius(6f, 6f), style = Stroke(1.2f))

    val sl = 206f
    val st = 86f
    val sw = 68f
    val sh = 40f
    when {
        working -> {
            clipRect(sl, st, sl + sw, st + sh) {
                drawRect(Color(0xFF272C42), Offset(sl, st), Size(sw, sh))
                val indents = floatArrayOf(2f, 8f, 8f, 13f, 8f, 4f, 10f, 2f)
                val widths = floatArrayOf(28f, 40f, 20f, 34f, 30f, 44f, 22f, 36f)
                val colors = listOf(Color(0xFFE8A05C), Color(0xFF9AD5F5), Color(0xFF8FD08F), Color(0xFFE6E1D6), Color(0xFFD79AE8))
                val span = 48f
                for (i in 0 until 8) {
                    val y = st + ((i * 6f + scroll * span) % span) - 5f
                    val w = widths[i] * (0.72f + 0.28f * phase)
                    drawRoundRect(colors[(i + i / 2) % colors.size], Offset(sl + indents[i], y), Size(w, 2.6f), CornerRadius(1.3f, 1.3f))
                }
            }
        }
        waiting -> {
            val pulse = 0.7f + 0.3f * phase
            drawRect(cubMix(Color(0xFFE9A83A), Color(0xFFFFD77C), phase), Offset(sl, st), Size(sw, sh))
            val bar = Color(0xFF4A3529).copy(alpha = pulse)
            drawRoundRect(bar, Offset(sl + sw / 2f - 3.5f, st + 6f), Size(7f, 17f), CornerRadius(3.5f, 3.5f))
            drawCircle(bar, 4f, Offset(sl + sw / 2f, st + 31f))
        }
        else -> {
            drawRect(Color(0xFF262B3A), Offset(sl, st), Size(sw, sh))
            val dots = listOf(Color(0xFF8AB8E8), Color(0xFFE8B77A), Color(0xFF9CD6A0), Color(0xFFD5A3E8), Color(0xFFE0E0D6))
            for (i in 0 until 5) {
                val dx = sl + 5f + ((i * 17f + slow * 58f) % (sw - 12f))
                val dy = st + 6f + ((i * 9f + (1f - slow) * 28f) % (sh - 12f))
                drawCircle(dots[i].copy(alpha = 0.75f), 2.2f, Offset(dx, dy))
            }
        }
    }
    drawRoundRect(Color(0xFF6B655E), Offset(sl, st), Size(sw, sh), CornerRadius(3f, 3f), style = Stroke(1.2f))
    drawCircle(Color(0xFF7ED68A), 1.6f, Offset(266f, 131f))
}

private fun DrawScope.drawCubKeyboard() {
    drawOval(Color(0x33000000), Offset(108f, 154f), Size(78f, 7f))
    drawRoundRect(Color(0xFFE9DFD0), Offset(112f, 148f), Size(70f, 9f), CornerRadius(3f, 3f))
    drawRoundRect(Color(0xFF9C8A78), Offset(112f, 148f), Size(70f, 9f), CornerRadius(3f, 3f), style = Stroke(1.3f))
    for (r in 0..1) for (c in 0..5) {
        drawRoundRect(Color(0xFFC9BBA8), Offset(116f + c * 10.6f, 150f + r * 3.2f), Size(8f, 2.2f), CornerRadius(0.8f, 0.8f))
    }
    // mouse
    drawOval(Color(0x33000000), Offset(187f, 154f), Size(14f, 5f))
    drawOval(Color(0xFFE9DFD0), Offset(188f, 149f), Size(11f, 8f))
    drawOval(Color(0xFF9C8A78), Offset(188f, 149f), Size(11f, 8f), style = Stroke(1.2f))
    drawLine(Color(0xFF9C8A78), Offset(193.5f, 149.5f), Offset(193.5f, 152f), strokeWidth = 1f)
}

private fun DrawScope.drawCubSticky(cx: Float, cy: Float, accent: Color) {
    val notes = listOf(
        Triple(Color(0xFFF6E27A), -7f, Offset(cx - 11f, cy - 12f)),
        Triple(accent, 5f, Offset(cx - 1f, cy - 7f)),
        Triple(Color(0xFFF4B8C4), 2f, Offset(cx - 9f, cy + 1f)),
    )
    for ((c, deg, p) in notes) {
        rotate(deg, pivot = Offset(p.x + 6.5f, p.y + 6.5f)) {
            drawRoundRect(c, p, Size(13f, 13f), CornerRadius(1.5f, 1.5f))
            drawRoundRect(cubShade(c, 0.72f), p, Size(13f, 13f), CornerRadius(1.5f, 1.5f), style = Stroke(0.9f))
            for (i in 0..1) {
                drawLine(cubShade(c, 0.60f), Offset(p.x + 3f, p.y + 4.5f + i * 3.5f), Offset(p.x + 10f, p.y + 4.5f + i * 3.5f), strokeWidth = 1f)
            }
        }
    }
    drawCircle(CubRed, 2.2f, Offset(cx + 4f, cy - 12f))
}

private fun DrawScope.drawCubPicture(cx: Float, cy: Float, wood: Color) {
    val l = cx - 19f
    val t = cy - 20f
    val w = 38f
    val h = 34f
    drawLine(Color(0xFF8A7A6A), Offset(cx, t - 6f), Offset(l + 4f, t), strokeWidth = 1.2f)
    drawLine(Color(0xFF8A7A6A), Offset(cx, t - 6f), Offset(l + w - 4f, t), strokeWidth = 1.2f)
    drawCircle(Color(0xFF6B5A4A), 2f, Offset(cx, t - 6f))
    drawRoundRect(cubShade(wood, 0.82f), Offset(l, t), Size(w, h), CornerRadius(3f, 3f))
    drawRoundRect(cubShade(wood, 0.60f), Offset(l, t), Size(w, h), CornerRadius(3f, 3f), style = Stroke(1.5f))
    val il = l + 4f
    val it0 = t + 4f
    val iw = w - 8f
    val ih = h - 8f
    clipRect(il, it0, il + iw, it0 + ih) {
        drawRect(Color(0xFFBEE0F2), Offset(il, it0), Size(iw, ih))
        drawCircle(Color(0xFFF6D76B), 4.5f, Offset(il + iw - 7f, it0 + 7f))
        drawOval(Color(0xFF86BE83), Offset(il - 4f, it0 + ih - 11f), Size(iw + 8f, 16f))
        drawOval(Color(0xFF6AA56B), Offset(il + iw * 0.45f, it0 + ih - 8f), Size(iw * 0.7f, 12f))
    }
    drawRoundRect(Color(0x66FFFFFF), Offset(il, it0), Size(iw, 2.5f), CornerRadius(1.2f, 1.2f))
}

private fun DrawScope.drawCubDeskItem(
    kind: Int,
    cx: Float,
    baseY: Float,
    accent: Color,
    idle: Boolean,
    slow: Float,
    style: CubicleStyle,
) {
    when (kind) {
        0 -> { // desk lamp
            drawOval(Color(0xFF5A4A3E), Offset(cx - 9f, baseY - 6f), Size(18f, 6f))
            drawLine(Color(0xFF5A4A3E), Offset(cx, baseY - 5f), Offset(cx, baseY - 28f), strokeWidth = 2.4f, cap = StrokeCap.Round)
            drawCircle(Color(0x55FFE08A), 13f, Offset(cx, baseY - 22f))
            val shade = Path().apply {
                moveTo(cx - 10f, baseY - 40f); lineTo(cx + 10f, baseY - 40f)
                lineTo(cx + 15f, baseY - 25f); lineTo(cx - 15f, baseY - 25f); close()
            }
            drawPath(shade, CubGold)
            drawPath(shade, Color(0xFF8A6A3E), style = Stroke(1.6f))
            drawOval(Color(0xAAFFF2C4), Offset(cx - 11f, baseY - 27f), Size(22f, 4f))
        }
        1 -> { // potted plant
            rotate(-28f, pivot = Offset(cx - 2f, baseY - 12f)) {
                drawOval(Color(0xFF5C9E5A), Offset(cx - 15f, baseY - 30f), Size(10f, 18f))
            }
            rotate(28f, pivot = Offset(cx + 2f, baseY - 12f)) {
                drawOval(Color(0xFF6BB567), Offset(cx + 5f, baseY - 30f), Size(10f, 18f))
            }
            drawOval(Color(0xFF4F9252), Offset(cx - 5f, baseY - 34f), Size(10f, 22f))
            val pot = Path().apply {
                moveTo(cx - 8f, baseY - 11f); lineTo(cx + 8f, baseY - 11f)
                lineTo(cx + 6f, baseY); lineTo(cx - 6f, baseY); close()
            }
            drawPath(pot, Color(0xFFC9744A))
            drawPath(pot, Color(0xFF8A4A2C), style = Stroke(1.5f))
            drawRoundRect(Color(0xFFD98A5C), Offset(cx - 9f, baseY - 13f), Size(18f, 4f), CornerRadius(2f, 2f))
        }
        2 -> { // steaming mug
            val steamColor = Color(0xFFD9CFC4).copy(alpha = if (idle) 0.85f else 0.45f)
            for (i in 0..1) {
                val sx = cx - 3f + i * 6f
                val wob = sin(slow * 2f * PI.toFloat() + i * 1.7f) * 2.2f
                val p = Path().apply {
                    moveTo(sx, baseY - 22f)
                    cubicTo(sx + wob, baseY - 26f, sx - wob, baseY - 30f, sx + wob, baseY - 34f)
                }
                drawPath(p, steamColor, style = Stroke(1.8f, cap = StrokeCap.Round))
            }
            drawArc(CubInk, -70f, 160f, false, Offset(cx + 4f, baseY - 18f), Size(10f, 10f), style = Stroke(2f))
            drawRoundRect(CubCream, Offset(cx - 8f, baseY - 17f), Size(16f, 17f), CornerRadius(3f, 3f))
            drawRect(accent, Offset(cx - 7f, baseY - 10f), Size(14f, 4f))
            drawRoundRect(CubInk, Offset(cx - 8f, baseY - 17f), Size(16f, 17f), CornerRadius(3f, 3f), style = Stroke(1.5f))
        }
        3 -> { // stack of books
            val cols = listOf(CubAccents[(style.accentIndex + 2) % CubAccents.size], accent, CubCream)
            var y = baseY
            for (i in 0..2) {
                val w = 22f - i * 2f
                val x = cx - w / 2f + if (i == 1) 1.5f else 0f
                drawRoundRect(cols[i], Offset(x, y - 5f), Size(w, 5f), CornerRadius(1.5f, 1.5f))
                drawRoundRect(CubInk.copy(alpha = 0.55f), Offset(x, y - 5f), Size(w, 5f), CornerRadius(1.5f, 1.5f), style = Stroke(1f))
                drawLine(CubInk.copy(alpha = 0.30f), Offset(x + 4f, y - 2.5f), Offset(x + w - 4f, y - 2.5f), strokeWidth = 0.8f)
                y -= 5f
            }
        }
        5 -> { // sleeping cat
            val fur = Color(0xFFE2A566)
            val dark = Color(0xFF8A5A32)
            drawArc(dark, 180f, -150f, false, Offset(cx - 18f, baseY - 14f), Size(14f, 12f), style = Stroke(2.4f, cap = StrokeCap.Round))
            drawOval(fur, Offset(cx - 12f, baseY - 11f), Size(24f, 11f))
            drawOval(dark, Offset(cx - 12f, baseY - 11f), Size(24f, 11f), style = Stroke(1.5f))
            drawPath(Path().apply { moveTo(cx + 4f, baseY - 15f); lineTo(cx + 5f, baseY - 20f); lineTo(cx + 9f, baseY - 16f); close() }, fur)
            drawPath(Path().apply { moveTo(cx + 9.5f, baseY - 16f); lineTo(cx + 13f, baseY - 20f); lineTo(cx + 14.5f, baseY - 15f); close() }, fur)
            drawCircle(fur, 6.5f, Offset(cx + 9f, baseY - 10f))
            drawCircle(dark, 6.5f, Offset(cx + 9f, baseY - 10f), style = Stroke(1.5f))
            drawArc(dark, 190f, 160f, false, Offset(cx + 5.5f, baseY - 12.5f), Size(4f, 3.5f), style = Stroke(1.1f))
            drawArc(dark, 190f, 160f, false, Offset(cx + 10.5f, baseY - 12.5f), Size(4f, 3.5f), style = Stroke(1.1f))
            drawCircle(Color(0xFFE07A7A), 1f, Offset(cx + 9.8f, baseY - 9.5f))
        }
        6 -> { // rubber duck
            val yellow = Color(0xFFF7D154)
            val out = Color(0xFF9C7A2A)
            drawOval(yellow, Offset(cx - 8f, baseY - 10f), Size(17f, 10f))
            drawOval(out, Offset(cx - 8f, baseY - 10f), Size(17f, 10f), style = Stroke(1.4f))
            drawCircle(yellow, 5.5f, Offset(cx + 6f, baseY - 15f))
            drawCircle(out, 5.5f, Offset(cx + 6f, baseY - 15f), style = Stroke(1.4f))
            drawPath(Path().apply { moveTo(cx + 10f, baseY - 16f); lineTo(cx + 16f, baseY - 14.5f); lineTo(cx + 10f, baseY - 12.5f); close() }, Color(0xFFE8873A))
            drawCircle(Color(0xFF3B2A22), 1.1f, Offset(cx + 7.5f, baseY - 16.5f))
            drawArc(out, 200f, 140f, false, Offset(cx - 5f, baseY - 9f), Size(9f, 6f), style = Stroke(1.2f))
        }
    }
}

private fun DrawScope.drawCubMascot(
    style: CubicleStyle,
    status: String,
    phase: Float,
    slow: Float,
    blinkRaw: Float,
    accent: Color,
    measurer: TextMeasurer,
) {
    val working = status == "working"
    val waiting = status == "waiting"
    val idle = !working && !waiting
    val bob = when {
        working -> sin(phase * 2f * PI.toFloat()) * 2.2f
        waiting -> -abs(sin(phase * PI.toFloat())) * 7f
        else -> sin(phase * PI.toFloat()) * 1.4f
    }
    val cy = bob
    val outline = CubMascotOutline
    val lookX = if (working) 1.7f else 0f
    val eyesClosed = idle || blinkRaw in 0.945f..0.972f

    // waiting speech bubble
    if (waiting) {
        val pop = 0.86f + 0.14f * phase
        val bx = 86f
        val by0 = 64f + cy * 0.4f - abs(sin(phase * PI.toFloat())) * 2f
        drawOval(Color(0x22000000), Offset(bx + 2f, by0 + 28f), Size(36f, 7f))
        drawRoundRect(Color.White, Offset(bx, by0), Size(38f, 27f), CornerRadius(12f, 12f))
        drawPath(Path().apply { moveTo(bx + 29f, by0 + 23f); lineTo(bx + 42f, by0 + 36f); lineTo(bx + 20f, by0 + 26f); close() }, Color.White)
        drawRoundRect(Color(0xFFC9B6A4), Offset(bx, by0), Size(38f, 27f), CornerRadius(12f, 12f), style = Stroke(1.6f))
        val ex = bx + 19f
        val ey = by0 + 6.5f
        drawRoundRect(CubRed.copy(alpha = pop), Offset(ex - 2.6f, ey), Size(5.2f, 10.5f), CornerRadius(2.6f, 2.6f))
        drawCircle(CubRed.copy(alpha = pop), 3.1f, Offset(ex, ey + 15f))
    }

    // feet peeking over the desk edge
    drawRoundRect(outline, Offset(133f, 139f + cy), Size(13f, 9f), CornerRadius(4f, 4f))
    drawRoundRect(outline, Offset(154f, 139f + cy), Size(13f, 9f), CornerRadius(4f, 4f))
    drawRoundRect(CubMascot, Offset(134f, 140f + cy), Size(11f, 7f), CornerRadius(3.5f, 3.5f))
    drawRoundRect(CubMascot, Offset(155f, 140f + cy), Size(11f, 7f), CornerRadius(3.5f, 3.5f))

    // ear nubs
    drawCircle(outline, 8.6f, Offset(133f, 94f + cy))
    drawCircle(outline, 8.6f, Offset(167f, 94f + cy))
    drawCircle(CubMascot, 6.8f, Offset(133f, 94f + cy))
    drawCircle(CubMascot, 6.8f, Offset(167f, 94f + cy))

    // body
    drawRoundRect(outline, Offset(122.5f, 91f + cy), Size(55f, 55f), CornerRadius(25f, 25f))
    drawRoundRect(CubMascot, Offset(124.5f, 93f + cy), Size(51f, 51f), CornerRadius(23f, 23f))
    drawOval(Color(0x22FFFFFF), Offset(131f, 98f + cy), Size(16f, 9f))
    drawOval(CubMascotBelly, Offset(136f, 126f + cy), Size(28f, 17f))

    // head accessories (drawn before the face)
    when (style.accessory) {
        1 -> { // beanie
            drawArc(accent, 180f, 180f, true, Offset(129f, 82f + cy), Size(42f, 30f))
            drawArc(cubShade(accent, 0.7f), 180f, 180f, true, Offset(129f, 82f + cy), Size(42f, 30f), style = Stroke(1.8f))
            drawRoundRect(cubLighten(accent, 1.22f), Offset(127f, 93f + cy), Size(46f, 7f), CornerRadius(3.5f, 3.5f))
            drawRoundRect(cubShade(accent, 0.68f), Offset(127f, 93f + cy), Size(46f, 7f), CornerRadius(3.5f, 3.5f), style = Stroke(1.4f))
            drawCircle(CubCream, 4.2f, Offset(150f, 80f + cy))
        }
        2 -> { // headphones
            drawArc(CubInk, 190f, 160f, false, Offset(129f, 80f + cy), Size(42f, 42f), style = Stroke(4f, cap = StrokeCap.Round))
            drawArc(accent, 190f, 160f, false, Offset(129f, 80f + cy), Size(42f, 42f), style = Stroke(2.2f, cap = StrokeCap.Round))
            drawRoundRect(accent, Offset(121f, 100f + cy), Size(11f, 17f), CornerRadius(5f, 5f))
            drawRoundRect(accent, Offset(168f, 100f + cy), Size(11f, 17f), CornerRadius(5f, 5f))
            drawRoundRect(CubInk, Offset(121f, 100f + cy), Size(11f, 17f), CornerRadius(5f, 5f), style = Stroke(1.6f))
            drawRoundRect(CubInk, Offset(168f, 100f + cy), Size(11f, 17f), CornerRadius(5f, 5f), style = Stroke(1.6f))
        }
        5 -> { // baseball cap
            drawArc(accent, 180f, 180f, true, Offset(129f, 84f + cy), Size(42f, 26f))
            drawArc(cubShade(accent, 0.7f), 180f, 180f, true, Offset(129f, 84f + cy), Size(42f, 26f), style = Stroke(1.8f))
            drawRoundRect(cubShade(accent, 0.82f), Offset(166f, 93f + cy), Size(22f, 6f), CornerRadius(3f, 3f))
            drawRoundRect(cubShade(accent, 0.55f), Offset(166f, 93f + cy), Size(22f, 6f), CornerRadius(3f, 3f), style = Stroke(1.3f))
            drawCircle(cubLighten(accent, 1.3f), 2.6f, Offset(150f, 85f + cy))
            drawLine(cubShade(accent, 0.6f), Offset(150f, 85f + cy), Offset(150f, 97f + cy), strokeWidth = 1.2f)
        }
        6 -> { // flower
            val fx = 174f
            val fy = 92f + cy
            drawLine(Color(0xFF5C9E5A), Offset(fx - 2f, fy + 6f), Offset(fx - 1f, fy + 10f), strokeWidth = 2f, cap = StrokeCap.Round)
            for (a in 0 until 5) {
                val ang = a * (2f * PI.toFloat() / 5f) - PI.toFloat() / 2f
                drawCircle(accent, 3.8f, Offset(fx + cos(ang) * 4.6f, fy + sin(ang) * 4.6f))
            }
            drawCircle(CubGold, 3f, Offset(fx, fy))
        }
        7 -> { // crown
            val crown = Path().apply {
                moveTo(131f, 94f + cy); lineTo(128f, 79f + cy); lineTo(139.5f, 86f + cy)
                lineTo(150f, 75f + cy); lineTo(160.5f, 86f + cy); lineTo(172f, 79f + cy); lineTo(169f, 94f + cy); close()
            }
            drawPath(crown, CubGold)
            drawPath(crown, Color(0xFF9A7420), style = Stroke(1.8f))
            drawCircle(accent, 2.4f, Offset(150f, 86f + cy))
            drawCircle(CubCream, 1.6f, Offset(139f, 89f + cy))
            drawCircle(CubCream, 1.6f, Offset(161f, 89f + cy))
        }
    }

    // face
    val pupil = Color(0xFF3B2A22)
    for (ex in listOf(141f, 159f)) {
        val ey = 111f + cy
        if (eyesClosed) {
            drawArc(pupil, 190f, 160f, false, Offset(ex - 5f, ey - 3.5f), Size(10f, 8f), style = Stroke(1.9f, cap = StrokeCap.Round))
        } else {
            drawCircle(Color.White, 6f, Offset(ex, ey))
            drawCircle(Color(0x33000000), 6f, Offset(ex, ey), style = Stroke(0.9f))
            drawCircle(pupil, 2.8f, Offset(ex + lookX, ey + 0.4f))
            drawCircle(Color.White, 1.05f, Offset(ex + lookX - 0.9f, ey - 0.8f))
        }
    }
    when {
        waiting -> drawOval(pupil, Offset(146.5f, 119.5f + cy), Size(7f, 6.5f))
        working -> drawArc(pupil, 25f, 130f, false, Offset(145.5f, 118f + cy), Size(9f, 6f), style = Stroke(1.8f, cap = StrokeCap.Round))
        else -> drawArc(pupil, 30f, 120f, false, Offset(146f, 119f + cy), Size(8f, 5f), style = Stroke(1.7f, cap = StrokeCap.Round))
    }

    // face/neck accessories
    when (style.accessory) {
        0 -> { // glasses
            val gy = 111f + cy
            drawCircle(pupil, 7.4f, Offset(141f, gy), style = Stroke(2f))
            drawCircle(pupil, 7.4f, Offset(159f, gy), style = Stroke(2f))
            drawLine(pupil, Offset(148.4f, gy), Offset(151.6f, gy), strokeWidth = 2f)
            drawLine(pupil, Offset(133.6f, gy - 1f), Offset(126f, gy - 3f), strokeWidth = 1.8f)
            drawLine(pupil, Offset(166.4f, gy - 1f), Offset(174f, gy - 3f), strokeWidth = 1.8f)
            drawCircle(Color.White.copy(alpha = 0.25f), 5f, Offset(139f, gy - 2f))
        }
        3 -> { // bow tie
            val by = 130f + cy
            drawPath(Path().apply { moveTo(150f, by); lineTo(137f, by - 6.5f); lineTo(137f, by + 6.5f); close() }, accent)
            drawPath(Path().apply { moveTo(150f, by); lineTo(163f, by - 6.5f); lineTo(163f, by + 6.5f); close() }, accent)
            drawCircle(cubShade(accent, 0.72f), 3.2f, Offset(150f, by))
            drawCircle(CubInk, 1.2f, Offset(150f, by))
        }
        4 -> { // scarf
            val sy = 126f + cy
            drawRoundRect(accent, Offset(123f, sy), Size(54f, 9f), CornerRadius(4.5f, 4.5f))
            drawRoundRect(cubShade(accent, 0.62f), Offset(123f, sy), Size(54f, 9f), CornerRadius(4.5f, 4.5f), style = Stroke(1.5f))
            drawRoundRect(accent, Offset(128f, sy + 5f), Size(11f, 22f), CornerRadius(4f, 4f))
            drawRoundRect(cubShade(accent, 0.62f), Offset(128f, sy + 5f), Size(11f, 22f), CornerRadius(4f, 4f), style = Stroke(1.5f))
            for (i in 0..1) drawLine(cubLighten(accent, 1.35f), Offset(131f, sy + 10f + i * 4f), Offset(136f, sy + 10f + i * 4f), strokeWidth = 1.4f)
            for (i in 0..2) drawLine(cubShade(accent, 0.55f), Offset(133f + i * 15f, sy + 1f), Offset(133f + i * 15f, sy + 8f), strokeWidth = 1.2f)
        }
    }

    // arms
    val shoulderL = Offset(129f, 124f + cy)
    val shoulderR = Offset(171f, 124f + cy)
    fun arm(from: Offset, to: Offset) {
        drawLine(outline, from, to, strokeWidth = 9.5f, cap = StrokeCap.Round)
        drawLine(CubMascot, from, to, strokeWidth = 6.5f, cap = StrokeCap.Round)
        drawCircle(outline, 5.2f, to)
        drawCircle(CubMascot, 4f, to)
    }
    when {
        working -> {
            val tap = sin(phase * 2f * PI.toFloat())
            arm(shoulderL, Offset(134f, 150f + tap * 2.4f))
            arm(shoulderR, Offset(166f, 150f - tap * 2.4f))
        }
        waiting -> {
            arm(shoulderL, Offset(134f, 150f))
            val wave = -30f + sin(phase * 2f * PI.toFloat()) * 26f
            rotate(wave, pivot = shoulderR) {
                arm(shoulderR, Offset(188f, 100f + cy))
            }
        }
        else -> {
            arm(shoulderL, Offset(134f, 150f))
            arm(shoulderR, Offset(166f, 150f))
        }
    }

    // idle floating Z z
    if (idle) {
        for (i in 0..1) {
            val t = (slow + i * 0.45f) % 1f
            val txt = measurer.measure(
                if (t < 0.5f) "z" else "Z",
                TextStyle(
                    color = CubInk.copy(alpha = ((1f - t) * 0.75f).coerceIn(0f, 1f)),
                    fontSize = ((13f + 7f * t) / density).sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            drawText(txt, topLeft = Offset(168f + i * 12f + t * 8f, 88f - t * 36f))
        }
    }
}


