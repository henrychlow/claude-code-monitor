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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Pan/zoom survives navigation between the office, settings, archive and sessions.
class MapViewState {
    var zoom by mutableFloatStateOf(0.5f)
    var pan by mutableStateOf(Offset.Zero)
    var inited by mutableStateOf(false)
}

@Composable
fun SkeldMap(
    sessions: List<Session>,
    state: MapViewState,
    focusRoom: RoomDef?,
    onRoomTap: (RoomDef, List<Session>) -> Unit,
    onFocusSettled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val densityF = density.density
    val mapWPx = with(density) { MAP_W.dp.toPx() }
    val mapHPx = with(density) { MAP_H.dp.toPx() }
    val placed = remember(sessions) { crewPlacements(sessions) }
    val measurer = rememberTextMeasurer()
    var savedView by remember { mutableStateOf<Pair<Float, Offset>?>(null) }

    val trans = rememberInfiniteTransition(label = "skeld")
    val phase by trans.animateFloat(0f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "phase")
    val scroll by trans.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "scroll")

    BoxWithConstraints(modifier.fillMaxSize().clipToBounds().background(SpaceDark)) {
        val vw = with(density) { maxWidth.toPx() }
        val vh = with(density) { maxHeight.toPx() }

        LaunchedEffect(vw, vh, mapWPx, mapHPx) {
            if (!state.inited && vw > 0f && vh > 0f) {
                // cover the taller/width dimension so the ship starts readable, centred on the Cafeteria
                val z = (max(vw / mapWPx, vh / mapHPx) * 0.94f).coerceIn(0.15f, 3.5f)
                state.zoom = z
                val pan = Offset(
                    vw / 2f - CAFETERIA.cx * z * densityF,
                    vh * 0.45f - CAFETERIA.cy * z * densityF,
                )
                state.pan = clampPan(pan, z, vw, vh, mapWPx, mapHPx)
                state.inited = true
            }
        }

        LaunchedEffect(focusRoom, vw, vh) {
            if (vw <= 0f || vh <= 0f) return@LaunchedEffect
            if (focusRoom != null) {
                if (savedView == null) savedView = state.zoom to state.pan
                val targetZ = max(
                    (vw * 1.12f) / (focusRoom.w * densityF),
                    (vh * 0.50f) / (focusRoom.h * densityF),
                ).coerceIn(0.2f, 3.5f)
                val targetP = clampPan(
                    Offset(vw / 2f - focusRoom.cx * targetZ * densityF, vh * 0.42f - focusRoom.cy * targetZ * densityF),
                    targetZ, vw, vh, mapWPx, mapHPx,
                )
                animateView(state, targetZ, targetP)
                onFocusSettled()
            } else if (savedView != null) {
                val (sz, sp) = savedView!!
                animateView(state, sz, sp)
                savedView = null
            }
        }

        Canvas(Modifier.matchParentSize()) { drawSpace(scroll) }

        val showNames = CAFETERIA.w * state.zoom * densityF >= vw * 0.72f
        Box(
            Modifier.size(MAP_W.dp, MAP_H.dp).graphicsLayer {
                translationX = state.pan.x
                translationY = state.pan.y
                scaleX = state.zoom
                scaleY = state.zoom
                transformOrigin = TransformOrigin(0f, 0f)
            },
        ) {
            Canvas(Modifier.fillMaxSize()) { drawShip(placed, phase, scroll, measurer, showNames) }
        }

        if (focusRoom == null) {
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
                            state.pan = clampPan(p, newZoom, vw, vh, mapWPx, mapHPx)
                        }
                    }
                    .pointerInput(placed, vw, vh) {
                        detectTapGestures { pos ->
                            val mx = (pos.x - state.pan.x) / state.zoom / densityF
                            val my = (pos.y - state.pan.y) / state.zoom / densityF
                            val room = ROOMS.firstOrNull { it.contains(mx, my) } ?: return@detectTapGestures
                            val inRoom = placed.filter { it.room.id == room.id }.map { it.session }
                            if (inRoom.isNotEmpty()) onRoomTap(room, inRoom)
                        }
                    },
            )
        }
    }
}

private suspend fun animateView(state: MapViewState, targetZ: Float, targetP: Offset) {
    val startZ = state.zoom
    val startP = state.pan
    animate(0f, 1f, animationSpec = tween(420, easing = FastOutSlowInEasing)) { t, _ ->
        state.zoom = startZ + (targetZ - startZ) * t
        state.pan = Offset(startP.x + (targetP.x - startP.x) * t, startP.y + (targetP.y - startP.y) * t)
    }
}

private fun clampPan(p: Offset, z: Float, vw: Float, vh: Float, mw: Float, mh: Float): Offset {
    val cw = mw * z
    val ch = mh * z
    // overscroll margin lets you keep dragging the map past its edges (e.g. pull it down when its top is at the top)
    val margin = min(vw, vh) * 0.30f
    fun axis(v: Float, view: Float, content: Float): Float {
        val base = (view - content) / 2f
        val minV = if (content <= view) base else (view - content)
        val maxV = if (content <= view) base else 0f
        return v.coerceIn(minV - margin, maxV + margin)
    }
    return Offset(axis(p.x, vw, cw), axis(p.y, vh, ch))
}

private fun DrawScope.drawSpace(scroll: Float) {
    drawRect(SpaceDark)
    val neb1 = Offset(size.width * 0.22f, size.height * 0.22f)
    drawCircle(
        Brush.radialGradient(listOf(Color(0x4023386B), Color(0x00000000)), center = neb1, radius = size.width * 0.6f),
        radius = size.width * 0.6f,
        center = neb1,
    )
    val neb2 = Offset(size.width * 0.82f, size.height * 0.72f)
    drawCircle(
        Brush.radialGradient(listOf(Color(0x333B1E5E), Color(0x00000000)), center = neb2, radius = size.width * 0.55f),
        radius = size.width * 0.55f,
        center = neb2,
    )
    val rnd = Random(1337)
    val twoPi = 2f * PI.toFloat()
    for (i in 0 until 150) {
        val sx = rnd.nextFloat() * size.width
        val sy = rnd.nextFloat() * size.height
        val r = (0.6f + rnd.nextFloat() * 1.7f) * density
        val base = rnd.nextFloat()
        val tw = 0.35f + 0.65f * abs(sin(scroll * twoPi + i * 1.7f))
        drawCircle(Color.White.copy(alpha = (0.2f + 0.7f * base) * tw), radius = r, center = Offset(sx, sy))
    }
}

private fun DrawScope.drawShip(placed: List<PlacedCrew>, phase: Float, scroll: Float, measurer: TextMeasurer, showNames: Boolean) {
    val k = size.width / MAP_W
    val fs = fontScale
    scale(k, k, pivot = Offset.Zero) {
        // corridors
        for (c in CORRIDORS) {
            val a = Offset(c[0], c[1])
            val b = Offset(c[2], c[3])
            drawLine(WallSteel, a, b, strokeWidth = 84f, cap = StrokeCap.Round)
            drawLine(FloorSteel, a, b, strokeWidth = 60f, cap = StrokeCap.Round)
        }
        // rooms
        for (room in ROOMS) {
            drawRoundRect(WallSteel, Offset(room.x, room.y), Size(room.w, room.h), CornerRadius(30f, 30f))
            drawRoundRect(FloorSteel, Offset(room.x + 10f, room.y + 10f), Size(room.w - 20f, room.h - 20f), CornerRadius(22f, 22f))
            drawRoundRect(Color(0x14000000), Offset(room.x + 10f, room.y + 10f), Size(room.w - 20f, room.h - 20f), CornerRadius(22f, 22f), style = Stroke(3f))
            drawRoomProps(room, phase, scroll)
            val label = measurer.measure(
                room.label,
                TextStyle(
                    color = Color.White,
                    fontSize = (19f / fs).sp,
                    fontWeight = FontWeight.ExtraBold,
                    shadow = Shadow(Color(0xE6000000), Offset(0f, 2f), 5f),
                ),
            )
            drawText(label, topLeft = Offset(room.cx - label.size.width / 2f, room.y + 14f))
        }
        // crewmates
        for (p in placed) {
            drawCrewmate(p.x, p.y, crewColorFor(p.session.id), p.session.status, phase, scroll, fs, measurer)
        }
        // labels under crewmates only once zoomed in enough that the Cafeteria spans >= ~70% of the screen width
        if (showNames) {
            for (p in placed) {
                val rawTitle = p.session.title.ifBlank { p.session.project.ifBlank { "session" } }
                val titleText = if (rawTitle.length > 16) rawTitle.take(15) + "…" else rawTitle
                val title = measurer.measure(
                    titleText,
                    TextStyle(color = Color.White, fontSize = (14f / fs).sp, fontWeight = FontWeight.Bold, shadow = Shadow(Color.Black, Offset(0f, 1.5f), 4f)),
                )
                drawText(title, topLeft = Offset(p.x - title.size.width / 2f, p.y + 14f))
                val rawPath = prettyPath(p.session.cwd)
                val pathText = if (rawPath.length > 24) rawPath.take(23) + "…" else rawPath
                val path = measurer.measure(
                    pathText,
                    TextStyle(color = Color(0xFFC9D5E8), fontSize = (11f / fs).sp, shadow = Shadow(Color.Black, Offset(0f, 1.5f), 3f)),
                )
                drawText(path, topLeft = Offset(p.x - path.size.width / 2f, p.y + 31f))
            }
        }
    }
}

private fun DrawScope.drawRoomProps(room: RoomDef, phase: Float, scroll: Float) {
    val cx = room.cx
    val cy = room.cy
    if (room.id == "cafeteria") {
        val ty = cy + 30f
        drawCircle(Color(0xFF8E9AA8), 66f, Offset(cx, ty))
        drawCircle(Color(0xFFB7C3D2), 54f, Offset(cx, ty))
        drawCircle(AlertRed, 16f, Offset(cx, ty))
        drawCircle(Color.White.copy(alpha = 0.6f), 16f, Offset(cx, ty), style = Stroke(2.5f))
        drawRoundRect(Color(0xFF3B5BDB), Offset(room.x + room.w - 74f, room.y + 44f), Size(46f, 68f), CornerRadius(6f, 6f))
        drawRoundRect(Color(0xFF9AD5F5), Offset(room.x + room.w - 67f, room.y + 52f), Size(32f, 32f), CornerRadius(4f, 4f))
        drawRoundRect(Color(0xFFD9A45B), Offset(room.x + 28f, room.y + 48f), Size(58f, 26f), CornerRadius(5f, 5f))
        return
    }
    scale(1.2f, 1.2f, pivot = Offset(cx, cy)) {
        when (room.id) {
            "medbay" -> {
                for (i in 0 until 2) {
                    drawRoundRect(Color(0xFFE8EEF7), Offset(room.x + 24f, room.y + 54f + i * 48f), Size(70f, 30f), CornerRadius(5f, 5f))
                    drawRoundRect(Color(0xFF9AD5F5), Offset(room.x + 28f, room.y + 58f + i * 48f), Size(20f, 22f), CornerRadius(4f, 4f))
                }
                drawArc(CrewCyan, startAngle = 300f, sweepAngle = 120f, useCenter = false, topLeft = Offset(room.x + 100f, room.y + 66f), size = Size(60f, 68f), style = Stroke(6f, cap = StrokeCap.Round))
            }
            "upper_engine", "lower_engine" -> {
                val ey = cy + 28f
                drawRoundRect(Color(0xFF3A3F4B), Offset(room.x + 20f, ey - 12f), Size(room.w - 40f, 38f), CornerRadius(10f, 10f))
                drawCircle(Color(0xFF3A3F4B), 38f, Offset(cx, ey + 8f))
                drawCircle(Color(0xFF5D6678), 27f, Offset(cx, ey + 8f))
                drawCircle(CrewCyan.copy(alpha = 0.35f + 0.35f * phase), 17f, Offset(cx, ey + 8f))
            }
            "reactor" -> {
                val ry = cy + 20f
                drawCircle(Color(0xFF2B3346), 50f, Offset(cx, ry))
                drawCircle(AlertRed.copy(alpha = 0.5f), 38f, Offset(cx, ry))
                drawCircle(CrewCyan.copy(alpha = 0.45f + 0.45f * phase), 24f, Offset(cx, ry))
                drawCircle(Color.White.copy(alpha = 0.5f), 50f, Offset(cx, ry), style = Stroke(4f))
            }
            "security" -> {
                val ty = cy + 10f
                drawRoundRect(Color(0xFF3A3F4B), Offset(cx - 52f, ty + 28f), Size(104f, 22f), CornerRadius(4f, 4f))
                for (i in 0 until 3) {
                    val mx = cx - 48f + i * 34f
                    drawRoundRect(Color(0xFF23262E), Offset(mx, ty - 2f), Size(28f, 22f), CornerRadius(3f, 3f))
                    drawCircle(CrewCyan.copy(alpha = 0.5f + 0.5f * scroll), 3.5f, Offset(mx + 14f, ty + 9f))
                }
            }
            "electrical" -> {
                drawRoundRect(Color(0xFF4B505C), Offset(cx - 50f, cy - 12f), Size(40f, 54f), CornerRadius(4f, 4f))
                drawRoundRect(Color(0xFF4B505C), Offset(cx + 10f, cy - 12f), Size(40f, 54f), CornerRadius(4f, 4f))
                drawLine(Color(0xFFF2C94C), Offset(cx - 42f, cy - 2f), Offset(cx - 20f, cy + 8f), strokeWidth = 3.5f)
                drawLine(AlertRed, Offset(cx + 20f, cy - 4f), Offset(cx + 42f, cy + 8f), strokeWidth = 3.5f)
                drawLine(CrewCyan, Offset(cx + 20f, cy + 18f), Offset(cx + 42f, cy + 26f), strokeWidth = 3.5f)
            }
            "storage" -> {
                val cols = listOf(Color(0xFFB07B4F), Color(0xFF8A949F), Color(0xFF9A6A45))
                for (i in 0 until 3) {
                    val bx = room.x + 30f + i * 66f
                    drawRoundRect(cols[i], Offset(bx, cy + 6f), Size(50f, 40f), CornerRadius(5f, 5f))
                    drawLine(Color(0x55000000), Offset(bx, cy + 16f), Offset(bx + 50f, cy + 16f), strokeWidth = 2.5f)
                }
            }
            "admin" -> {
                drawRoundRect(Color(0xFF3A3F4B), Offset(cx - 52f, cy + 6f), Size(104f, 42f), CornerRadius(6f, 6f))
                drawRoundRect(Color(0xFF9AD5F5).copy(alpha = 0.7f), Offset(cx - 40f, cy + 14f), Size(80f, 26f), CornerRadius(3f, 3f))
            }
            "o2" -> {
                drawRoundRect(Color(0xFF4BAE8A), Offset(cx - 4f, cy + 14f), Size(9f, 38f), CornerRadius(3f, 3f))
                drawCircle(Color(0xFF3B9C74), 30f, Offset(cx, cy + 2f))
                drawCircle(Color(0xFF5CC79A), 18f, Offset(cx - 14f, cy - 4f))
                drawCircle(Color(0xFF5CC79A), 16f, Offset(cx + 16f, cy))
                drawRoundRect(Color(0xFFD6E0F0), Offset(room.x + 18f, cy + 10f), Size(22f, 38f), CornerRadius(9f, 9f))
            }
            "navigation" -> {
                drawRoundRect(Color(0xFF23324F), Offset(cx - 52f, room.y + 50f), Size(104f, 38f), CornerRadius(6f, 6f))
                drawRoundRect(Color(0xFF3A3F4B), Offset(cx - 62f, cy + 26f), Size(42f, 48f), CornerRadius(5f, 5f))
                drawRoundRect(Color(0xFF3A3F4B), Offset(cx + 20f, cy + 26f), Size(42f, 48f), CornerRadius(5f, 5f))
                drawCircle(CrewCyan.copy(alpha = 0.8f), 4.5f, Offset(cx - 41f, cy + 42f))
                drawCircle(CrewCyan.copy(alpha = 0.8f), 4.5f, Offset(cx + 41f, cy + 42f))
            }
            "weapons" -> {
                for (sgn in listOf(-1f, 1f)) {
                    val wx = cx + sgn * 58f
                    drawRoundRect(Color(0xFF3A3F4B), Offset(wx - 14f, room.y + 56f), Size(28f, 38f), CornerRadius(6f, 6f))
                    drawLine(Color(0xFF3A3F4B), Offset(wx, room.y + 60f), Offset(wx + sgn * 30f, room.y + 36f), strokeWidth = 8f, cap = StrokeCap.Round)
                }
                drawRoundRect(Color(0xFF2B3346), Offset(cx - 32f, room.y + room.h - 40f), Size(64f, 26f), CornerRadius(6f, 6f))
                drawCircle(AlertRed.copy(alpha = 0.8f), 6f, Offset(cx, room.y + room.h - 27f))
            }
            "shields" -> {
                drawArc(CrewCyan.copy(alpha = 0.5f + 0.4f * phase), startAngle = 200f, sweepAngle = 140f, useCenter = false, topLeft = Offset(cx - 50f, cy + 8f), size = Size(100f, 80f), style = Stroke(8f, cap = StrokeCap.Round))
                drawRoundRect(Color(0xFF3A3F4B), Offset(cx - 46f, cy + 44f), Size(92f, 24f), CornerRadius(5f, 5f))
            }
            "communications" -> {
                drawRoundRect(Color(0xFF3A3F4B), Offset(cx - 42f, cy + 18f), Size(84f, 28f), CornerRadius(5f, 5f))
                drawLine(Color(0xFF3A3F4B), Offset(cx + 30f, cy + 20f), Offset(cx + 48f, cy - 22f), strokeWidth = 6f, cap = StrokeCap.Round)
                drawCircle(AlertRed, 6f, Offset(cx + 48f, cy - 24f))
            }
        }
    }
}

private fun DrawScope.drawCrewmate(
    x: Float,
    y: Float,
    color: Color,
    status: String,
    phase: Float,
    scroll: Float,
    fs: Float,
    measurer: TextMeasurer,
) {
    val working = status == "working"
    val waiting = status == "waiting"
    val bob = when {
        working -> sin(phase * 2f * PI.toFloat()) * 1.6f
        waiting -> -abs(sin(phase * PI.toFloat())) * 10f
        else -> sin(phase * PI.toFloat()) * 1.2f
    }
    val yy = y + bob
    val dark = Color(color.red * 0.72f, color.green * 0.72f, color.blue * 0.72f, 1f)

    drawOval(Color(0x66000000), Offset(x - 24f, y - 6f), Size(48f, 11f))
    drawRoundRect(dark, Offset(x + 13f, yy - 52f), Size(15f, 28f), CornerRadius(5f, 5f))
    drawRoundRect(dark, Offset(x - 18f, yy - 16f), Size(15f, 16f), CornerRadius(5f, 5f))
    drawRoundRect(dark, Offset(x + 3f, yy - 16f), Size(15f, 16f), CornerRadius(5f, 5f))
    drawRoundRect(color, Offset(x - 22f, yy - 62f), Size(44f, 54f), CornerRadius(20f, 20f))
    drawRoundRect(Color(0x22000000), Offset(x - 22f, yy - 33f), Size(44f, 25f), CornerRadius(12f, 12f))
    drawRoundRect(Color(0x44000000), Offset(x - 22f, yy - 62f), Size(44f, 54f), CornerRadius(20f, 20f), style = Stroke(1.5f))
    drawRoundRect(Visor, Offset(x - 16f, yy - 52f), Size(27f, 17f), CornerRadius(8f, 8f))
    drawRoundRect(Color(0xFFD9F0FC), Offset(x - 12f, yy - 49f), Size(13f, 5f), CornerRadius(3f, 3f))
    drawRoundRect(Color(0x44000000), Offset(x - 16f, yy - 52f), Size(27f, 17f), CornerRadius(8f, 8f), style = Stroke(1.2f))

    when {
        waiting -> {
            val by = yy - 94f - abs(sin(phase * PI.toFloat())) * 4f
            drawCircle(AlertRed, 14f, Offset(x, by))
            drawCircle(Color.White, 14f, Offset(x, by), style = Stroke(2f))
            val t = measurer.measure("!", TextStyle(color = Color.White, fontSize = (21f / fs).sp, fontWeight = FontWeight.Bold))
            drawText(t, topLeft = Offset(x - t.size.width / 2f, by - t.size.height / 2f))
        }
        working -> {
            val bw = 44f
            val bh = 7f
            val bx = x - bw / 2f
            val by = yy - 82f
            drawRoundRect(Color(0xDD000000), Offset(bx - 2f, by - 2f), Size(bw + 4f, bh + 4f), CornerRadius(4f, 4f))
            drawRoundRect(CrewCyan, Offset(bx, by), Size(bw * (0.2f + 0.8f * scroll), bh), CornerRadius(3f, 3f))
        }
        else -> {
            val zt = (scroll + 0.2f) % 1f
            val zt2 = (scroll + 0.7f) % 1f
            for ((t, tx) in listOf(zt to x + 20f, zt2 to x + 33f)) {
                val z = measurer.measure(
                    if (t < 0.5f) "z" else "Z",
                    TextStyle(color = Color.White.copy(alpha = (1f - t).coerceIn(0f, 1f) * 0.85f), fontSize = ((13f + 6f * t) / fs).sp, fontWeight = FontWeight.Bold),
                )
                drawText(z, topLeft = Offset(tx, yy - 72f - t * 22f))
            }
        }
    }
}
