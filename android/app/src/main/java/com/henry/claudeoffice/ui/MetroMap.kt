package com.henry.claudeoffice.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudeoffice.Session
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private const val METRO_BG = 0xFF070D1F
private const val METRO_INK = 0xFF0B1530
private const val METRO_EDGE = 0xFF03060F
private const val METRO_WINDOW = 0xFF9AD5F5
private const val METRO_SIGNAL = 0xFF3DDC84
private const val METRO_AMBER = 0xFFF5B942

private fun metroIsInterchange(st: MrtStation): Boolean = st.lines.size >= 2
private fun metroNodeR(st: MrtStation): Float = if (metroIsInterchange(st)) 28f else 16f
private fun metroPillH(st: MrtStation): Float = if (metroIsInterchange(st)) 44f else 34f
private fun metroPillTop(st: MrtStation): Float = st.y + metroNodeR(st) + if (metroIsInterchange(st)) 16f else 14f
private fun metroBadgeW(st: MrtStation): Float = if (metroIsInterchange(st)) 40f else 36f

@Composable
fun MetroMap(
    sessions: List<Session>,
    state: MapViewState,
    focusStation: MrtStation?,
    onStationTap: (MrtStation, List<Session>) -> Unit,
    onFocusSettled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val densityF = density.density
    val mapWPx = with(density) { METRO_W.dp.toPx() }
    val mapHPx = with(density) { METRO_H.dp.toPx() }
    val placed = remember(sessions) { metroPlacements(sessions) }
    val measurer = rememberTextMeasurer()
    var savedView by remember { mutableStateOf<Pair<Float, Offset>?>(null) }

    val trans = rememberInfiniteTransition(label = "metro")
    val phase by trans.animateFloat(0f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "phase")
    val scroll by trans.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "scroll")

    BoxWithConstraints(modifier.fillMaxSize().clipToBounds().background(Color(METRO_BG))) {
        val vw = with(density) { maxWidth.toPx() }
        val vh = with(density) { maxHeight.toPx() }

        LaunchedEffect(vw, vh, mapWPx, mapHPx) {
            if (!state.inited && vw > 0f && vh > 0f) {
                val z = (max(vw / mapWPx, vh / mapHPx) * 0.94f).coerceIn(0.15f, 3.5f)
                state.zoom = z
                val pan = Offset(
                    vw / 2f - (METRO_W / 2f) * z * densityF,
                    vh / 2f - (METRO_H / 2f) * z * densityF,
                )
                state.pan = clampMetroPan(pan, z, vw, vh, mapWPx, mapHPx)
                state.inited = true
            }
        }

        LaunchedEffect(focusStation, vw, vh) {
            if (vw <= 0f || vh <= 0f) return@LaunchedEffect
            if (focusStation != null) {
                if (savedView == null) savedView = state.zoom to state.pan
                val targetZ = ((vw * 1.1f) / (METRO_ZONE_W * densityF)).coerceIn(0.2f, 3.5f)
                val targetP = clampMetroPan(
                    Offset(vw / 2f - focusStation.x * targetZ * densityF, vh * 0.42f - focusStation.y * targetZ * densityF),
                    targetZ, vw, vh, mapWPx, mapHPx,
                )
                animateMetroView(state, targetZ, targetP)
                onFocusSettled()
            } else if (savedView != null) {
                val (sz, sp) = savedView!!
                animateMetroView(state, sz, sp)
                savedView = null
            }
        }

        Canvas(Modifier.matchParentSize()) { drawMetroBackdrop() }

        val showNames = state.zoom * densityF >= 0.55f
        Box(
            Modifier.size(METRO_W.dp, METRO_H.dp).graphicsLayer {
                translationX = state.pan.x
                translationY = state.pan.y
                scaleX = state.zoom
                scaleY = state.zoom
                transformOrigin = TransformOrigin(0f, 0f)
            },
        ) {
            Canvas(Modifier.fillMaxSize()) { drawMetroNetwork(placed, phase, scroll, measurer, showNames) }
        }

        if (focusStation == null) {
            Box(
                Modifier.matchParentSize()
                    .pointerInput(vw, vh, mapWPx, mapHPx) {
                        detectTransformGestures { centroid, panChange, zoomChange, _ ->
                            val oldZoom = state.zoom
                            val newZoom = (oldZoom * zoomChange).coerceIn(0.15f, 3.5f)
                            val mapPoint = Offset((centroid.x - state.pan.x) / oldZoom, (centroid.y - state.pan.y) / oldZoom)
                            val p = Offset(
                                centroid.x - mapPoint.x * newZoom + panChange.x,
                                centroid.y - mapPoint.y * newZoom + panChange.y,
                            )
                            state.zoom = newZoom
                            state.pan = clampMetroPan(p, newZoom, vw, vh, mapWPx, mapHPx)
                        }
                    }
                    .pointerInput(placed, vw, vh) {
                        detectTapGestures { pos ->
                            val mx = (pos.x - state.pan.x) / state.zoom / densityF
                            val my = (pos.y - state.pan.y) / state.zoom / densityF
                            val station = MRT_STATIONS.firstOrNull { metroHit(it, mx, my) } ?: return@detectTapGestures
                            val here = placed.filter { it.station.id == station.id }.map { it.session }
                            if (here.isNotEmpty()) onStationTap(station, here)
                        }
                    },
            )
        }
    }
}

private suspend fun animateMetroView(state: MapViewState, targetZ: Float, targetP: Offset) {
    val startZ = state.zoom
    val startP = state.pan
    animate(0f, 1f, animationSpec = tween(420, easing = FastOutSlowInEasing)) { t, _ ->
        state.zoom = startZ + (targetZ - startZ) * t
        state.pan = Offset(startP.x + (targetP.x - startP.x) * t, startP.y + (targetP.y - startP.y) * t)
    }
}

private fun clampMetroPan(p: Offset, z: Float, vw: Float, vh: Float, mw: Float, mh: Float): Offset {
    val cw = mw * z
    val ch = mh * z
    // overscroll margin lets the map be dragged past its edges on every side
    val margin = min(vw, vh) * 0.30f
    fun axis(v: Float, view: Float, content: Float): Float {
        val base = (view - content) / 2f
        val minV = if (content <= view) base else (view - content)
        val maxV = if (content <= view) base else 0f
        return v.coerceIn(minV - margin, maxV + margin)
    }
    return Offset(axis(p.x, vw, cw), axis(p.y, vh, ch))
}

private fun metroHit(st: MrtStation, mx: Float, my: Float): Boolean {
    val dx = mx - st.x
    val dy = my - st.y
    if (st.isDepot) return abs(dx) <= 120f && dy >= -86f && dy <= 84f
    if (dx * dx + dy * dy <= 70f * 70f) return true
    val pillTop = metroPillTop(st)
    val pillH = metroPillH(st)
    val pillW = 10f + st.lines.size.coerceAtLeast(1) * (metroBadgeW(st) + 5f) + 2f + st.name.length * (if (metroIsInterchange(st)) 10.4f else 9.3f) + 14f
    return mx >= st.x - pillW / 2f && mx <= st.x + pillW / 2f && my >= pillTop && my <= pillTop + pillH
}

private fun DrawScope.drawMetroBackdrop() {
    drawRect(Color(METRO_BG))
    val step = 56f * density
    val r = 1.3f * density
    val dot = Color(0xFF182544)
    var y = step * 0.5f
    while (y < size.height) {
        var x = step * 0.5f
        while (x < size.width) {
            drawCircle(dot, r, Offset(x, y))
            x += step
        }
        y += step
    }
}

private fun DrawScope.drawMetroNetwork(
    placed: List<PlacedTrain>,
    phase: Float,
    scroll: Float,
    measurer: TextMeasurer,
    showNames: Boolean,
) {
    val k = size.width / METRO_W
    val lh = fontScale * density
    scale(k, k, pivot = Offset.Zero) {
        for ((aId, bId) in MRT_EDGES) {
            val a = MRT_STATIONS.firstOrNull { it.id == aId } ?: continue
            val b = MRT_STATIONS.firstOrNull { it.id == bId } ?: continue
            val lines = MRT_LINES.filter { it.code in a.lines && it.code in b.lines }
            if (lines.isEmpty()) continue
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
            val nx = -dy / len
            val ny = dx / len
            lines.forEachIndexed { i, line ->
                val off = if (lines.size == 1) 0f else (i - (lines.size - 1) / 2f) * 22f
                val p1 = Offset(a.x + nx * off, a.y + ny * off)
                val p2 = Offset(b.x + nx * off, b.y + ny * off)
                drawLine(Color(METRO_EDGE), p1, p2, strokeWidth = 28f, cap = StrokeCap.Round)
                drawLine(line.color, p1, p2, strokeWidth = 16f, cap = StrokeCap.Round)
            }
        }
        for (st in MRT_STATIONS) {
            if (st.isDepot) drawMetroDepot(st, measurer, lh) else drawMetroStation(st, measurer, lh)
        }
        for (p in placed) drawMetroTrain(p, phase, scroll, measurer, lh)
        if (showNames) {
            for (p in placed) drawMetroTrainLabel(p, measurer, lh)
        }
    }
}

private fun DrawScope.drawMetroStation(st: MrtStation, measurer: TextMeasurer, lh: Float) {
    val inter = metroIsInterchange(st)
    val r = metroNodeR(st)
    val c = Offset(st.x, st.y)
    val main = st.lines.mapNotNull { code -> MRT_LINES.firstOrNull { it.code == code }?.color }.firstOrNull() ?: Color.White
    if (inter) {
        drawCircle(Color(METRO_EDGE), r + 4f, c)
        drawCircle(Color.White, r, c)
        drawCircle(Color(METRO_INK), r - 6f, c)
        drawCircle(Color.White, r - 12f, c)
        drawCircle(main, r - 18f, c)
    } else {
        drawCircle(Color(METRO_EDGE), r + 3f, c)
        drawCircle(Color.White, r, c)
        drawCircle(main, r - 6f, c)
        drawCircle(Color(METRO_INK), r - 11f, c)
    }

    val pillH = metroPillH(st)
    val pillTop = metroPillTop(st)
    val badgeW = metroBadgeW(st)
    val badgeH = if (inter) 26f else 22f
    val name = measurer.measure(
        st.name,
        TextStyle(color = Color(METRO_INK), fontSize = ((if (inter) 18f else 16f) / lh).sp, fontWeight = FontWeight.Bold),
    )
    val codes = st.code.split("/")
    val badges = st.lines.size.coerceAtLeast(1)
    val pillW = 10f + badges * (badgeW + 5f) + 2f + name.size.width + 14f
    val pillLeft = st.x - pillW / 2f
    drawRoundRect(Color(0x66000000), Offset(pillLeft, pillTop + 3f), Size(pillW, pillH), CornerRadius(pillH / 2f, pillH / 2f))
    drawRoundRect(Color.White, Offset(pillLeft, pillTop), Size(pillW, pillH), CornerRadius(pillH / 2f, pillH / 2f))
    drawRoundRect(Color(0xFFCBD5E8), Offset(pillLeft, pillTop), Size(pillW, pillH), CornerRadius(pillH / 2f, pillH / 2f), style = Stroke(1.2f))
    var bx = pillLeft + 8f
    val badgeTop = pillTop + (pillH - badgeH) / 2f
    st.lines.forEachIndexed { i, code ->
        val col = MRT_LINES.firstOrNull { it.code == code }?.color ?: Color(METRO_INK)
        drawRoundRect(col, Offset(bx, badgeTop), Size(badgeW, badgeH), CornerRadius(6f, 6f))
        val badge = measurer.measure(
            codes.getOrElse(i) { code },
            TextStyle(color = contrastText(col), fontSize = ((if (inter) 12f else 11f) / lh).sp, fontWeight = FontWeight.ExtraBold),
        )
        drawText(badge, topLeft = Offset(bx + (badgeW - badge.size.width) / 2f, badgeTop + (badgeH - badge.size.height) / 2f))
        bx += badgeW + 5f
    }
    drawText(name, topLeft = Offset(bx + 2f, pillTop + (pillH - name.size.height) / 2f))
}

private fun DrawScope.drawMetroDepot(st: MrtStation, measurer: TextMeasurer, lh: Float) {
    val w = 224f
    val h = 116f
    val left = st.x - w / 2f
    val top = st.y - 78f
    drawRoundRect(Color(0xFF0A1630), Offset(left, top), Size(w, h), CornerRadius(18f, 18f))
    for (j in 0..2) {
        val ry = top + 30f + j * 28f
        drawLine(Color(0xFF243252), Offset(left + 16f, ry), Offset(left + w - 16f, ry), strokeWidth = 3f, cap = StrokeCap.Round)
    }
    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
    drawRoundRect(Color(METRO_AMBER).copy(alpha = 0.8f), Offset(left, top), Size(w, h), CornerRadius(18f, 18f), style = Stroke(2.5f, pathEffect = dash))

    val label = measurer.measure(st.name, TextStyle(color = Color(METRO_AMBER), fontSize = (13f / lh).sp, fontWeight = FontWeight.ExtraBold))
    val code = measurer.measure(st.code, TextStyle(color = Color(METRO_INK), fontSize = (10f / lh).sp, fontWeight = FontWeight.ExtraBold))
    val pillH = 32f
    val pillW = 8f + 40f + 6f + label.size.width + 14f
    val pillTop = st.y + 44f
    val pillLeft = st.x - pillW / 2f
    drawRoundRect(Color(0x66000000), Offset(pillLeft, pillTop + 3f), Size(pillW, pillH), CornerRadius(pillH / 2f, pillH / 2f))
    drawRoundRect(Color(0xFF0C1830), Offset(pillLeft, pillTop), Size(pillW, pillH), CornerRadius(pillH / 2f, pillH / 2f))
    drawRoundRect(Color(METRO_AMBER), Offset(pillLeft, pillTop), Size(pillW, pillH), CornerRadius(pillH / 2f, pillH / 2f), style = Stroke(1.8f))
    drawRoundRect(Color(METRO_AMBER), Offset(pillLeft + 7f, pillTop + 6f), Size(40f, 20f), CornerRadius(5f, 5f))
    drawText(code, topLeft = Offset(pillLeft + 7f + (40f - code.size.width) / 2f, pillTop + 6f + (20f - code.size.height) / 2f))
    drawText(label, topLeft = Offset(pillLeft + 7f + 40f + 7f, pillTop + (pillH - label.size.height) / 2f))
}

private fun DrawScope.drawMetroTrain(p: PlacedTrain, phase: Float, scroll: Float, measurer: TextMeasurer, lh: Float) {
    val color = crewColorFor(p.session.id)
    val working = p.session.status == "working"
    val waiting = p.session.status == "waiting"
    val x = p.x + if (working) sin(phase * 2f * PI.toFloat()) * 2.4f else 0f
    val y = p.y
    val dark = Color(color.red * 0.68f, color.green * 0.68f, color.blue * 0.68f, 1f)

    // rail + sleepers + shadow
    drawLine(Color(0xFF2A3550), Offset(x - 40f, y + 17f), Offset(x + 40f, y + 17f), strokeWidth = 3.5f, cap = StrokeCap.Round)
    for (i in -3..3) drawLine(Color(0xFF1C2742), Offset(x + i * 11f, y + 14f), Offset(x + i * 11f, y + 20f), strokeWidth = 2f)
    drawOval(Color(0x66000000), Offset(x - 30f, y + 10f), Size(60f, 9f))

    // wheels
    for (wx in listOf(x - 18f, x + 18f)) {
        drawCircle(Color(0xFF1B2338), 4.5f, Offset(wx, y + 14f))
        drawCircle(Color(0xFF8A97B0), 1.8f, Offset(wx, y + 14f))
    }

    // body
    drawRoundRect(dark, Offset(x - 33f, y - 13f), Size(66f, 29f), CornerRadius(10f, 10f))
    drawRoundRect(color, Offset(x - 32f, y - 15f), Size(64f, 28f), CornerRadius(10f, 10f))
    drawRoundRect(Color(0x33000000), Offset(x - 32f, y + 4f), Size(64f, 9f), CornerRadius(4.5f, 4.5f))
    drawRoundRect(Color(0x55000000), Offset(x - 32f, y - 15f), Size(64f, 28f), CornerRadius(10f, 10f), style = Stroke(1.5f))
    // windows
    for (wx in listOf(x - 27f, x - 11f, x + 5f)) {
        drawRoundRect(Color(METRO_WINDOW), Offset(wx, y - 10f), Size(13f, 10f), CornerRadius(3f, 3f))
    }
    drawRoundRect(Color(0xFFD9F0FC), Offset(x - 25f, y - 8f), Size(6f, 3f), CornerRadius(1.5f, 1.5f))
    // door
    drawRoundRect(dark, Offset(x - 30f, y - 1f), Size(11f, 10f), CornerRadius(2.5f, 2.5f))
    // headlights (front right) and tail light
    drawCircle(Color(0xFFFFF3B0), 3.2f, Offset(x + 28f, y - 5f))
    drawCircle(Color(0xFFFFF3B0), 3.2f, Offset(x + 28f, y + 5f))
    drawCircle(Color(0xFFFF6B5A), 2.4f, Offset(x - 29f, y - 3f))

    when {
        working -> {
            for (j in 0..2) {
                val ly = y - 10f + j * 9f
                val len = 12f + 12f * ((scroll + j * 0.37f) % 1f)
                val lx = x - 38f - len
                drawLine(Color.White.copy(alpha = 0.35f), Offset(lx, ly), Offset(x - 38f, ly), strokeWidth = 2.5f, cap = StrokeCap.Round)
            }
            drawCircle(Color(METRO_SIGNAL).copy(alpha = 0.25f), 8f, Offset(x + 36f, y - 34f))
            drawCircle(Color(METRO_SIGNAL), 4.5f, Offset(x + 36f, y - 34f))
            val bw = 52f
            val bh = 6f
            val bx = x - bw / 2f
            val by = y - 36f
            drawRoundRect(Color(0xDD03060F), Offset(bx - 3f, by - 3f), Size(bw + 6f, bh + 6f), CornerRadius(6f, 6f))
            drawRoundRect(CrewCyan, Offset(bx, by), Size(bw * (0.2f + 0.8f * scroll), bh), CornerRadius(3f, 3f))
        }
        waiting -> {
            drawRoundRect(Color(METRO_AMBER).copy(alpha = 0.55f + 0.45f * phase), Offset(x - 27f, y + 0f), Size(6f, 6f), CornerRadius(1.5f, 1.5f))
            val by = y - 38f - abs(sin(phase * PI.toFloat())) * 3f
            val s = 1f + 0.08f * phase
            drawCircle(AlertRed, 13f * s, Offset(x, by))
            drawCircle(Color.White, 13f * s, Offset(x, by), style = Stroke(2f))
            val t = measurer.measure("!", TextStyle(color = Color.White, fontSize = (18f / lh).sp, fontWeight = FontWeight.Bold))
            drawText(t, topLeft = Offset(x - t.size.width / 2f, by - t.size.height / 2f))
        }
        else -> {
            val zt = (scroll + 0.2f) % 1f
            val zt2 = (scroll + 0.7f) % 1f
            for ((t, tx) in listOf(zt to x + 22f, zt2 to x + 35f)) {
                val z = measurer.measure(
                    if (t < 0.5f) "z" else "Z",
                    TextStyle(color = Color.White.copy(alpha = (1f - t).coerceIn(0f, 1f) * 0.85f), fontSize = ((13f + 6f * t) / lh).sp, fontWeight = FontWeight.Bold),
                )
                drawText(z, topLeft = Offset(tx, y - 28f - t * 24f))
            }
        }
    }
}

private fun DrawScope.drawMetroTrainLabel(p: PlacedTrain, measurer: TextMeasurer, lh: Float) {
    val rawTitle = p.session.title.ifBlank { p.session.project.ifBlank { "session" } }
    val titleText = if (rawTitle.length > 16) rawTitle.take(15) + "…" else rawTitle
    val title = measurer.measure(
        titleText,
        TextStyle(color = Color.White, fontSize = (14f / lh).sp, fontWeight = FontWeight.Bold, shadow = Shadow(Color.Black, Offset(0f, 1.5f), 4f)),
    )
    drawText(title, topLeft = Offset(p.x - title.size.width / 2f, p.y + 17f))
    val rawPath = prettyPath(p.session.cwd)
    val pathText = if (rawPath.length > 24) rawPath.take(23) + "…" else rawPath
    val path = measurer.measure(
        pathText,
        TextStyle(color = Color(0xFFC9D5E8), fontSize = (11f / lh).sp, shadow = Shadow(Color.Black, Offset(0f, 1.5f), 3f)),
    )
    drawText(path, topLeft = Offset(p.x - path.size.width / 2f, p.y + 34f))
}
