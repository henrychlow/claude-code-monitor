package com.henry.claudeoffice.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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

@Composable
fun SkeldMap(sessions: List<Session>, onPickRoom: (String, List<Session>) -> Unit) {
    val density = LocalDensity.current
    val mapWPx = with(density) { MAP_W.dp.toPx() }
    val mapHPx = with(density) { MAP_H.dp.toPx() }
    var zoom by remember { mutableFloatStateOf(0.5f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var inited by remember { mutableStateOf(false) }
    val placed = remember(sessions) { crewPlacements(sessions) }
    val measurer = rememberTextMeasurer()

    val trans = rememberInfiniteTransition(label = "skeld")
    val phase by trans.animateFloat(0f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "phase")
    val scroll by trans.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "scroll")

    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().background(SpaceDark)) {
        val vw = with(density) { maxWidth.toPx() }
        val vh = with(density) { maxHeight.toPx() }
        LaunchedEffect(vw, vh, mapWPx, mapHPx) {
            if (!inited && vw > 0f && vh > 0f) {
                val z = (min(vw / mapWPx, vh / mapHPx) * 0.97f).coerceIn(0.15f, 1f)
                zoom = z
                pan = clampPan(Offset((vw - mapWPx * z) / 2f, (vh - mapHPx * z) / 2f), z, vw, vh, mapWPx, mapHPx)
                inited = true
            }
        }

        Canvas(Modifier.matchParentSize()) { drawSpace(scroll) }

        Box(
            Modifier.size(MAP_W.dp, MAP_H.dp).graphicsLayer {
                translationX = pan.x
                translationY = pan.y
                scaleX = zoom
                scaleY = zoom
                transformOrigin = TransformOrigin(0f, 0f)
            },
        ) {
            Canvas(Modifier.fillMaxSize()) { drawShip(placed, phase, scroll, measurer) }
        }

        Box(
            Modifier.matchParentSize()
                .pointerInput(vw, vh, mapWPx, mapHPx) {
                    detectTransformGestures { centroid, panChange, zoomChange, _ ->
                        val oldZoom = zoom
                        val newZoom = (oldZoom * zoomChange).coerceIn(0.15f, 3.5f)
                        val mapPoint = Offset((centroid.x - pan.x) / oldZoom, (centroid.y - pan.y) / oldZoom)
                        val p = Offset(
                            centroid.x - mapPoint.x * newZoom + panChange.x,
                            centroid.y - mapPoint.y * newZoom + panChange.y,
                        )
                        zoom = newZoom
                        pan = clampPan(p, newZoom, vw, vh, mapWPx, mapHPx)
                    }
                }
                .pointerInput(placed, zoom, pan) {
                    detectTapGestures { pos ->
                        val mx = (pos.x - pan.x) / zoom / density.density
                        val my = (pos.y - pan.y) / zoom / density.density
                        val room = ROOMS.firstOrNull { it.contains(mx, my) } ?: return@detectTapGestures
                        val inRoom = placed.filter { it.room.id == room.id }.map { it.session }
                        if (inRoom.isNotEmpty()) onPickRoom(room.label, inRoom)
                    }
                },
        )
    }
}

private fun clampPan(p: Offset, z: Float, vw: Float, vh: Float, mw: Float, mh: Float): Offset {
    val cw = mw * z
    val ch = mh * z
    val minX = min(vw - cw, 0f)
    val maxX = max(vw - cw, 0f)
    val minY = min(vh - ch, 0f)
    val maxY = max(vh - ch, 0f)
    return Offset(p.x.coerceIn(minX, maxX), p.y.coerceIn(minY, maxY))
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

private fun DrawScope.drawShip(placed: List<PlacedCrew>, phase: Float, scroll: Float, measurer: TextMeasurer) {
    val k = size.width / MAP_W
    val fs = fontScale
    scale(k, k, pivot = Offset.Zero) {
        // corridors
        for (c in CORRIDORS) {
            val a = Offset(c[0], c[1])
            val b = Offset(c[2], c[3])
            drawLine(WallSteel, a, b, strokeWidth = 80f, cap = StrokeCap.Round)
            drawLine(FloorSteel, a, b, strokeWidth = 58f, cap = StrokeCap.Round)
        }
        // rooms
        for (room in ROOMS) {
            drawRoundRect(WallSteel, Offset(room.x, room.y), Size(room.w, room.h), CornerRadius(28f, 28f))
            drawRoundRect(FloorSteel, Offset(room.x + 9f, room.y + 9f), Size(room.w - 18f, room.h - 18f), CornerRadius(20f, 20f))
            drawRoundRect(Color(0x14000000), Offset(room.x + 9f, room.y + 9f), Size(room.w - 18f, room.h - 18f), CornerRadius(20f, 20f), style = Stroke(3f))
            drawRoomProps(room, phase, scroll)
            val labelSize = if (room.label.length > 10) 12f else 17f
            val label = measurer.measure(
                room.label,
                TextStyle(
                    color = Color.White,
                    fontSize = (labelSize / fs).sp,
                    fontWeight = FontWeight.ExtraBold,
                    shadow = Shadow(Color(0xE6000000), Offset(0f, 2f), 5f),
                ),
            )
            drawText(label, topLeft = Offset(room.cx - label.size.width / 2f, room.y + 13f))
        }
        // crewmates
        for (p in placed) {
            drawCrewmate(p.x, p.y, crewColorFor(p.session.id), p.session.status, phase, scroll, fs, measurer)
        }
        // labels under crewmates
        for (p in placed) {
            val title = measurer.measure(
                p.session.title.ifBlank { p.session.project.ifBlank { "session" } }.take(24),
                TextStyle(color = Color.White, fontSize = (15f / fs).sp, fontWeight = FontWeight.Bold, shadow = Shadow(Color.Black, Offset(0f, 1.5f), 4f)),
            )
            drawText(title, topLeft = Offset(p.x - title.size.width / 2f, p.y + 14f))
            val path = measurer.measure(
                prettyPath(p.session.cwd),
                TextStyle(color = Color(0xFFC9D5E8), fontSize = (11f / fs).sp, shadow = Shadow(Color.Black, Offset(0f, 1.5f), 3f)),
            )
            drawText(path, topLeft = Offset(p.x - path.size.width / 2f, p.y + 31f))
        }
    }
}

private fun DrawScope.drawRoomProps(room: RoomDef, phase: Float, scroll: Float) {
    val cx = room.cx
    val cy = room.cy
    when (room.id) {
        "cafeteria" -> {
            // emergency table
            drawCircle(Color(0xFF8E9AA8), 48f, Offset(cx, cy + 26f))
            drawCircle(Color(0xFFB7C3D2), 39f, Offset(cx, cy + 26f))
            drawCircle(AlertRed, 12f, Offset(cx, cy + 26f))
            drawCircle(Color.White.copy(alpha = 0.6f), 12f, Offset(cx, cy + 26f), style = Stroke(2f))
            // vending machine
            drawRoundRect(Color(0xFF3B5BDB), Offset(room.x + room.w - 56f, room.y + 36f), Size(36f, 54f), CornerRadius(5f, 5f))
            drawRoundRect(Color(0xFF9AD5F5), Offset(room.x + room.w - 51f, room.y + 42f), Size(26f, 26f), CornerRadius(3f, 3f))
            // food counter
            drawRoundRect(Color(0xFFD9A45B), Offset(room.x + 22f, room.y + 44f), Size(46f, 22f), CornerRadius(4f, 4f))
        }
        "medbay" -> {
            for (i in 0 until 2) {
                drawRoundRect(Color(0xFFE8EEF7), Offset(room.x + 20f, room.y + 46f + i * 44f), Size(62f, 28f), CornerRadius(5f, 5f))
                drawRoundRect(Color(0xFF9AD5F5), Offset(room.x + 24f, room.y + 50f + i * 44f), Size(18f, 20f), CornerRadius(4f, 4f))
            }
            drawArc(CrewCyan, startAngle = 300f, sweepAngle = 120f, useCenter = false, topLeft = Offset(room.x + 88f, room.y + 56f), size = Size(56f, 62f), style = Stroke(6f, cap = StrokeCap.Round))
        }
        "upper_engine", "lower_engine" -> {
            val ey = cy + 22f
            drawRoundRect(Color(0xFF3A3F4B), Offset(room.x + 14f, ey - 10f), Size(room.w - 28f, 34f), CornerRadius(10f, 10f))
            drawCircle(Color(0xFF3A3F4B), 34f, Offset(cx, ey + 7f))
            drawCircle(Color(0xFF5D6678), 24f, Offset(cx, ey + 7f))
            drawCircle(CrewCyan.copy(alpha = 0.35f + 0.35f * phase), 15f, Offset(cx, ey + 7f))
        }
        "reactor" -> {
            val ry = cy + 14f
            drawCircle(Color(0xFF2B3346), 44f, Offset(cx, ry))
            drawCircle(AlertRed.copy(alpha = 0.5f), 34f, Offset(cx, ry))
            drawCircle(CrewCyan.copy(alpha = 0.45f + 0.45f * phase), 22f, Offset(cx, ry))
            drawCircle(Color.White.copy(alpha = 0.5f), 44f, Offset(cx, ry), style = Stroke(4f))
        }
        "security" -> {
            val ty = cy + 8f
            drawRoundRect(Color(0xFF3A3F4B), Offset(cx - 48f, ty + 26f), Size(96f, 20f), CornerRadius(4f, 4f))
            for (i in 0 until 3) {
                val mx = cx - 44f + i * 31f
                drawRoundRect(Color(0xFF23262E), Offset(mx, ty - 2f), Size(26f, 20f), CornerRadius(3f, 3f))
                drawCircle(CrewCyan.copy(alpha = 0.5f + 0.5f * scroll), 3f, Offset(mx + 13f, ty + 8f))
            }
        }
        "electrical" -> {
            drawRoundRect(Color(0xFF4B505C), Offset(cx - 46f, cy - 12f), Size(36f, 50f), CornerRadius(4f, 4f))
            drawRoundRect(Color(0xFF4B505C), Offset(cx + 10f, cy - 12f), Size(36f, 50f), CornerRadius(4f, 4f))
            drawLine(Color(0xFFF2C94C), Offset(cx - 38f, cy - 2f), Offset(cx - 18f, cy + 6f), strokeWidth = 3f)
            drawLine(AlertRed, Offset(cx + 18f, cy - 4f), Offset(cx + 38f, cy + 8f), strokeWidth = 3f)
            drawLine(CrewCyan, Offset(cx + 18f, cy + 16f), Offset(cx + 38f, cy + 24f), strokeWidth = 3f)
        }
        "storage" -> {
            val cols = listOf(Color(0xFFB07B4F), Color(0xFF8A949F), Color(0xFF9A6A45))
            for (i in 0 until 3) {
                val bx = room.x + 26f + i * 54f
                drawRoundRect(cols[i], Offset(bx, cy + 4f), Size(42f, 34f), CornerRadius(4f, 4f))
                drawLine(Color(0x55000000), Offset(bx, cy + 12f), Offset(bx + 42f, cy + 12f), strokeWidth = 2f)
            }
        }
        "admin" -> {
            drawRoundRect(Color(0xFF3A3F4B), Offset(cx - 46f, cy + 4f), Size(92f, 36f), CornerRadius(6f, 6f))
            drawRoundRect(Color(0xFF9AD5F5).copy(alpha = 0.7f), Offset(cx - 36f, cy + 11f), Size(72f, 22f), CornerRadius(3f, 3f))
        }
        "o2" -> {
            drawRoundRect(Color(0xFF4BAE8A), Offset(cx - 4f, cy + 12f), Size(8f, 32f), CornerRadius(3f, 3f))
            drawCircle(Color(0xFF3B9C74), 26f, Offset(cx, cy + 2f))
            drawCircle(Color(0xFF5CC79A), 16f, Offset(cx - 12f, cy - 4f))
            drawCircle(Color(0xFF5CC79A), 14f, Offset(cx + 14f, cy))
            drawRoundRect(Color(0xFFD6E0F0), Offset(room.x + 16f, cy + 8f), Size(20f, 34f), CornerRadius(8f, 8f))
        }
        "navigation" -> {
            drawRoundRect(Color(0xFF23324F), Offset(cx - 46f, room.y + 44f), Size(92f, 34f), CornerRadius(6f, 6f))
            drawRoundRect(Color(0xFF3A3F4B), Offset(cx - 56f, cy + 24f), Size(36f, 42f), CornerRadius(5f, 5f))
            drawRoundRect(Color(0xFF3A3F4B), Offset(cx + 20f, cy + 24f), Size(36f, 42f), CornerRadius(5f, 5f))
            drawCircle(CrewCyan.copy(alpha = 0.8f), 4f, Offset(cx - 38f, cy + 38f))
            drawCircle(CrewCyan.copy(alpha = 0.8f), 4f, Offset(cx + 38f, cy + 38f))
        }
        "weapons" -> {
            for (sgn in listOf(-1f, 1f)) {
                val wx = cx + sgn * 52f
                drawRoundRect(Color(0xFF3A3F4B), Offset(wx - 12f, room.y + 50f), Size(24f, 34f), CornerRadius(6f, 6f))
                drawLine(Color(0xFF3A3F4B), Offset(wx, room.y + 54f), Offset(wx + sgn * 26f, room.y + 34f), strokeWidth = 7f, cap = StrokeCap.Round)
            }
            drawRoundRect(Color(0xFF2B3346), Offset(cx - 28f, room.y + room.h - 34f), Size(56f, 22f), CornerRadius(6f, 6f))
            drawCircle(AlertRed.copy(alpha = 0.8f), 5f, Offset(cx, room.y + room.h - 23f))
        }
        "shields" -> {
            drawArc(CrewCyan.copy(alpha = 0.5f + 0.4f * phase), startAngle = 200f, sweepAngle = 140f, useCenter = false, topLeft = Offset(cx - 44f, cy + 6f), size = Size(88f, 70f), style = Stroke(7f, cap = StrokeCap.Round))
            drawRoundRect(Color(0xFF3A3F4B), Offset(cx - 40f, cy + 38f), Size(80f, 20f), CornerRadius(5f, 5f))
        }
        "communications" -> {
            drawRoundRect(Color(0xFF3A3F4B), Offset(cx - 36f, cy + 16f), Size(72f, 24f), CornerRadius(5f, 5f))
            drawLine(Color(0xFF3A3F4B), Offset(cx + 26f, cy + 18f), Offset(cx + 42f, cy - 18f), strokeWidth = 5f, cap = StrokeCap.Round)
            drawCircle(AlertRed, 5f, Offset(cx + 42f, cy - 20f))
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

    // shadow
    drawOval(Color(0x66000000), Offset(x - 23f, y - 5f), Size(46f, 10f))
    // backpack
    drawRoundRect(dark, Offset(x + 13f, yy - 50f), Size(14f, 27f), CornerRadius(5f, 5f))
    // legs
    drawRoundRect(dark, Offset(x - 17f, yy - 15f), Size(14f, 15f), CornerRadius(5f, 5f))
    drawRoundRect(dark, Offset(x + 3f, yy - 15f), Size(14f, 15f), CornerRadius(5f, 5f))
    // body
    drawRoundRect(color, Offset(x - 21f, yy - 60f), Size(42f, 52f), CornerRadius(19f, 19f))
    drawRoundRect(Color(0x22000000), Offset(x - 21f, yy - 32f), Size(42f, 24f), CornerRadius(12f, 12f))
    drawRoundRect(Color(0x44000000), Offset(x - 21f, yy - 60f), Size(42f, 52f), CornerRadius(19f, 19f), style = Stroke(1.5f))
    // visor
    drawRoundRect(Visor, Offset(x - 15f, yy - 50f), Size(26f, 16f), CornerRadius(8f, 8f))
    drawRoundRect(Color(0xFFD9F0FC), Offset(x - 11f, yy - 47f), Size(12f, 5f), CornerRadius(3f, 3f))
    drawRoundRect(Color(0x44000000), Offset(x - 15f, yy - 50f), Size(26f, 16f), CornerRadius(8f, 8f), style = Stroke(1.2f))

    when {
        waiting -> {
            val by = yy - 90f - abs(sin(phase * PI.toFloat())) * 4f
            drawCircle(AlertRed, 13f, Offset(x, by))
            drawCircle(Color.White, 13f, Offset(x, by), style = Stroke(2f))
            val t = measurer.measure("!", TextStyle(color = Color.White, fontSize = (20f / fs).sp, fontWeight = FontWeight.Bold))
            drawText(t, topLeft = Offset(x - t.size.width / 2f, by - t.size.height / 2f))
        }
        working -> {
            val bw = 42f
            val bh = 6f
            val bx = x - bw / 2f
            val by = yy - 78f
            drawRoundRect(Color(0xDD000000), Offset(bx - 2f, by - 2f), Size(bw + 4f, bh + 4f), CornerRadius(4f, 4f))
            drawRoundRect(CrewCyan, Offset(bx, by), Size(bw * (0.2f + 0.8f * scroll), bh), CornerRadius(3f, 3f))
        }
        else -> {
            val zt = (scroll + 0.2f) % 1f
            val zt2 = (scroll + 0.7f) % 1f
            for ((t, tx) in listOf(zt to x + 20f, zt2 to x + 32f)) {
                val z = measurer.measure(
                    if (t < 0.5f) "z" else "Z",
                    TextStyle(color = Color.White.copy(alpha = (1f - t).coerceIn(0f, 1f) * 0.85f), fontSize = ((13f + 6f * t) / fs).sp, fontWeight = FontWeight.Bold),
                )
                drawText(z, topLeft = Offset(tx, yy - 70f - t * 22f))
            }
        }
    }
}
