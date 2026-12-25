package com.henry.claudeoffice.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.henry.claudeoffice.Session
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

const val OFFICE_ACCESSORY_COUNT = 8
const val OFFICE_ITEM_COUNT = 8

data class OfficeStyle(
    val accessory: Int,
    val wallIndex: Int,
    val deskIndex: Int,
    val floorIndex: Int,
    val items: List<Int>,
    val accent: Int,
)

fun styleFor(id: String): OfficeStyle {
    val h = id.hashCode()
    fun pick(salt: Int, n: Int): Int {
        var x = h * 31 + salt * 7919
        x = x xor (x ushr 16)
        return ((x % n) + n) % n
    }
    val i1 = pick(2, OFFICE_ITEM_COUNT)
    var i2 = pick(3, OFFICE_ITEM_COUNT)
    if (i2 == i1) i2 = (i2 + 1) % OFFICE_ITEM_COUNT
    return OfficeStyle(
        accessory = pick(1, OFFICE_ACCESSORY_COUNT),
        wallIndex = pick(4, WALLS.size),
        deskIndex = pick(5, DESKS.size),
        floorIndex = pick(6, FLOORS.size),
        items = listOf(i1, i2),
        accent = pick(7, ACCENTS.size),
    )
}

private val WALLS = listOf(
    Color(0xFFF6E7C8), Color(0xFFE9DDF3), Color(0xFFDCEBF3),
    Color(0xFFE3EFD8), Color(0xFFF8DFDB), Color(0xFFEDE8D5),
)
private val DESKS = listOf(Color(0xFFB07B4F), Color(0xFF9A6A45), Color(0xFF8C5B3D), Color(0xFFC08A5A))
private val FLOORS = listOf(Color(0xFFD9C4A3), Color(0xFFCDB692), Color(0xFFE0CEB2))
private val ACCENTS = listOf(
    Color(0xFF5B8DEF), Color(0xFFE06C75), Color(0xFF4BAE8A),
    Color(0xFFF0A44B), Color(0xFF9B6FD0),
)

private val BlobOrange = Color(0xFFD97757)
private val BlobShade = Color(0xFFC4623F)
private val BlobBelly = Color(0xFFF2A98E)
private val EyeWhite = Color(0xFFFFFBF2)
private val InkDark = Color(0xFF2B2A28)
private val Partition = Color(0xFF7E9BBF)
private val ScreenDark = Color(0xFF23262E)
private val Gold = Color(0xFFE8B93E)

@Composable
fun CubicleScene(session: Session, style: OfficeStyle, modifier: Modifier = Modifier) {
    val working = session.status == "working"
    val waiting = session.status == "waiting"
    val trans = rememberInfiniteTransition(label = "scene")
    val phase by trans.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(if (waiting) 320 else 900), RepeatMode.Reverse),
        label = "phase",
    )
    val cycle by trans.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "cycle",
    )
    val scroll by trans.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "scroll",
    )
    val measurer = rememberTextMeasurer()

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val u = min(w, h)
        val wall = WALLS[style.wallIndex]
        val deskColor = DESKS[style.deskIndex]
        val floorColor = FLOORS[style.floorIndex]
        val accent = ACCENTS[style.accent]

        // ---- room ----
        drawRect(wall)
        val stripe = u * 0.09f
        var sx = 0f
        while (sx < w) {
            drawRect(Color(0x0A000000), Offset(sx, 0f), Size(stripe, h * 0.80f))
            sx += stripe * 2
        }
        val floorTop = h * 0.80f
        drawRect(floorColor, Offset(0f, floorTop), Size(w, h - floorTop))
        drawRect(Color(0x22000000), Offset(0f, floorTop), Size(w, u * 0.012f))
        // cubicle side partitions + top trim
        val side = w * 0.045f
        drawRect(Partition.copy(alpha = 0.85f), Offset(0f, 0f), Size(side, floorTop))
        drawRect(Partition.copy(alpha = 0.85f), Offset(w - side, 0f), Size(side, floorTop))
        drawRect(Partition, Offset(0f, 0f), Size(w, u * 0.035f))
        drawRect(Color(0x33000000), Offset(0f, u * 0.035f), Size(w, u * 0.006f))

        // wall decor items
        for ((idx, item) in style.items.withIndex()) {
            if (item == 4 || item == 7) drawWallItem(item, idx, w, h, u)
        }

        // ---- desk ----
        val deskTop = h * 0.60f
        val deskFrontH = min(u * 0.20f, h * 0.22f)
        val topLip = u * 0.025f
        // desk surface lip
        drawRoundRect(
            color = deskColor.copy(alpha = 1f).let { lerpColor(it, Color.White, 0.22f) },
            topLeft = Offset(0f, deskTop),
            size = Size(w, topLip),
            cornerRadius = CornerRadius(6f, 6f),
        )
        // desk front panel
        drawRoundRect(
            color = deskColor,
            topLeft = Offset(0f, deskTop + topLip),
            size = Size(w, deskFrontH),
            cornerRadius = CornerRadius(u * 0.03f, u * 0.03f),
        )
        drawRect(deskColor.copy(alpha = 0.85f).let { lerpColor(it, Color.Black, 0.12f) }, Offset(0f, deskTop + topLip + deskFrontH * 0.9f), Size(w, deskFrontH * 0.1f))

        // desk items on the desk surface (behind the front panel)
        for ((idx, item) in style.items.withIndex()) {
            if (item != 4 && item != 7) drawDeskItem(item, idx, w, deskTop, u, accent)
        }

        // ---- monitor ----
        val mw = u * 0.24f
        val mh = u * 0.19f
        val mx = w * 0.60f
        val my = deskTop - mh - u * 0.02f
        // neck + base
        drawRoundRect(Color(0xFF3A3F4B), Offset(mx + mw * 0.44f, my + mh), Size(mw * 0.12f, u * 0.03f), CornerRadius(2f, 2f))
        drawOval(Color(0xFF3A3F4B), Offset(mx + mw * 0.30f, deskTop - u * 0.018f), Size(mw * 0.40f, u * 0.03f))
        // casing
        drawRoundRect(Color(0xFF3A3F4B), Offset(mx - u * 0.01f, my - u * 0.01f), Size(mw + u * 0.02f, mh + u * 0.02f), CornerRadius(u * 0.025f, u * 0.025f))
        drawRoundRect(ScreenDark, Offset(mx, my), Size(mw, mh), CornerRadius(u * 0.015f, u * 0.015f))
        // screen content
        clipRect(mx, my, mx + mw, my + mh) {
            if (working) {
                val lineH = mh * 0.16f
                val colors = listOf(Color(0xFF7FE3A1), Color(0xFF7FB8F0), Color(0xFFF2C94C), Color(0xFFE58BC5))
                val total = lineH * 8
                val offset = scroll * total
                for (i in 0 until 8) {
                    val y = my + mh - ((i * lineH + offset) % total) + lineH * 0.5f
                    val frac = 0.35f + 0.5f * (((i * 37) % 11) / 10f)
                    drawRoundRect(
                        color = colors[i % colors.size].copy(alpha = 0.85f),
                        topLeft = Offset(mx + mw * 0.10f + (if (i % 3 == 0) 0f else mw * 0.08f), y),
                        size = Size(mw * 0.72f * frac, lineH * 0.45f),
                        cornerRadius = CornerRadius(lineH * 0.2f, lineH * 0.2f),
                    )
                }
            } else if (waiting) {
                val glow = 0.5f + 0.5f * phase
                drawRect(Color(0xFFE8B93E).copy(alpha = 0.25f + 0.2f * glow), Offset(mx, my), Size(mw, mh))
                drawText(
                    measurer,
                    "!",
                    topLeft = Offset(mx + mw * 0.42f, my + mh * 0.18f),
                    style = TextStyle(color = Color(0xFFE8B93E), fontSize = (mh * 0.45f / density).sp, fontWeight = FontWeight.Bold),
                )
            } else {
                // idle screensaver: slow drifting dot wave
                for (i in 0 until 3) {
                    val px = mx + mw * (0.2f + 0.3f * i) + sin((scroll + i * 0.33f) * 2 * PI).toFloat() * mw * 0.05f
                    val py = my + mh * 0.5f + cos((scroll + i * 0.2f) * 2 * PI).toFloat() * mh * 0.10f
                    drawCircle(Color(0xFF6C7080), radius = u * 0.012f, center = Offset(px, py))
                }
            }
            // screen sheen
            drawPath(
                Path().apply {
                    moveTo(mx, my)
                    lineTo(mx + mw * 0.35f, my)
                    lineTo(mx + mw * 0.10f, my + mh)
                    lineTo(mx, my + mh)
                    close()
                },
                Color(0x14FFFFFF),
            )
        }

        // ---- keyboard + mouse ----
        val kx = w * 0.36f
        val kw = u * 0.24f
        val ky = deskTop - u * 0.028f
        drawRoundRect(Color(0xFF4B505C), Offset(kx - kw / 2, ky), Size(kw, u * 0.032f), CornerRadius(u * 0.012f, u * 0.012f))
        for (i in 0 until 7) {
            drawRect(Color(0xFF7A8090), Offset(kx - kw / 2 + kw * 0.08f + i * kw * 0.12f, ky + u * 0.010f), Size(kw * 0.07f, u * 0.012f))
        }
        drawRoundRect(Color(0xFF4B505C), Offset(kx + kw * 0.62f, ky + u * 0.004f), Size(u * 0.032f, u * 0.024f), CornerRadius(u * 0.012f, u * 0.012f))

        // ---- chair + mascot ----
        val bw = u * 0.30f
        val bh = u * 0.25f
        val cx = w * 0.36f
        val bodyBottom = deskTop + u * 0.035f
        val bobAmp = when { working -> u * 0.012f; waiting -> u * 0.035f; else -> u * 0.006f }
        val bob = (if (waiting) -phase else sin(phase * PI).toFloat()) * bobAmp
        val cy = bodyBottom - bh / 2 + bob

        // chair back
        drawRoundRect(Color(0xFF56618B), Offset(cx - bw * 0.70f, cy - bh * 0.62f), Size(bw * 1.40f, bh * 1.15f), CornerRadius(bw * 0.28f, bw * 0.28f))
        drawRoundRect(Color(0xFF6E7AA8), Offset(cx - bw * 0.58f, cy - bh * 0.52f), Size(bw * 1.16f, bh * 0.92f), CornerRadius(bw * 0.22f, bw * 0.22f))

        // feet visible under body (above desk lip)
        drawOval(BlobShade, Offset(cx - bw * 0.34f, bodyBottom - bh * 0.06f), Size(bw * 0.26f, u * 0.045f))
        drawOval(BlobShade, Offset(cx + bw * 0.08f, bodyBottom - bh * 0.06f), Size(bw * 0.26f, u * 0.045f))

        // body
        drawRoundRect(BlobOrange, Offset(cx - bw / 2, cy - bh / 2), Size(bw, bh), CornerRadius(bw * 0.42f, bw * 0.42f))
        drawRoundRect(BlobShade.copy(alpha = 0.35f), Offset(cx - bw / 2 + bw * 0.04f, cy + bh * 0.18f), Size(bw * 0.92f, bh * 0.36f), CornerRadius(bw * 0.3f, bw * 0.3f))
        drawRoundRect(BlobBelly, Offset(cx - bw * 0.26f, cy + bh * 0.02f), Size(bw * 0.52f, bh * 0.42f), CornerRadius(bw * 0.24f, bw * 0.24f))
        // ears / antennae nubs
        drawCircle(BlobOrange, radius = bw * 0.12f, center = Offset(cx - bw * 0.34f, cy - bh * 0.48f))
        drawCircle(BlobOrange, radius = bw * 0.12f, center = Offset(cx + bw * 0.34f, cy - bh * 0.48f))
        // outline
        drawRoundRect(InkDark.copy(alpha = 0.18f), Offset(cx - bw / 2, cy - bh / 2), Size(bw, bh), CornerRadius(bw * 0.42f, bw * 0.42f), style = Stroke(width = u * 0.006f))

        // ---- arms ----
        val shoulderY = cy - bh * 0.02f
        val armW = bw * 0.20f
        if (working) {
            // both arms tapping at keyboard, alternating
            val l = (0.0 + 1.0 * phase).toFloat()
            val r = (1.0 - phase).toFloat()
            drawRoundRect(BlobOrange, Offset(cx + bw * 0.22f, shoulderY - u * 0.02f + l * u * 0.03f), Size(armW, u * 0.075f), CornerRadius(armW * 0.4f, armW * 0.4f))
            drawRoundRect(BlobOrange, Offset(cx - bw * 0.22f - armW - bw * 0.12f, shoulderY - u * 0.02f + r * u * 0.03f), Size(armW * 0.85f, u * 0.075f), CornerRadius(armW * 0.35f, armW * 0.35f))
        } else if (waiting) {
            // left arm down, right arm waving
            drawRoundRect(BlobOrange, Offset(cx - bw * 0.50f - armW * 0.3f, shoulderY + u * 0.02f), Size(armW * 0.8f, u * 0.08f), CornerRadius(armW * 0.35f, armW * 0.35f))
            rotate(degrees = (-55f + 50f * phase), pivot = Offset(cx + bw * 0.46f, shoulderY)) {
                drawRoundRect(BlobOrange, Offset(cx + bw * 0.46f, shoulderY - u * 0.085f), Size(armW, u * 0.09f), CornerRadius(armW * 0.45f, armW * 0.45f))
            }
        } else {
            // arms resting
            drawRoundRect(BlobOrange, Offset(cx - bw * 0.50f - armW * 0.25f, shoulderY + u * 0.035f), Size(armW * 0.75f, u * 0.075f), CornerRadius(armW * 0.35f, armW * 0.35f))
            drawRoundRect(BlobOrange, Offset(cx + bw * 0.50f - armW * 0.50f, shoulderY + u * 0.035f), Size(armW * 0.75f, u * 0.075f), CornerRadius(armW * 0.35f, armW * 0.35f))
        }

        // ---- face ----
        val eyeY = cy - bh * 0.10f
        val eyeDx = bw * 0.17f
        val blinkClosed = cycle in 0.94f..0.97f
        val eyeW = bw * 0.15f
        val eyeH = bh * 0.17f
        if (working || waiting) {
            val lookX = if (working) bw * 0.035f else 0f
            val lookY = if (working) bh * 0.02f else -bh * 0.015f
            if (blinkClosed) {
                for (sgn in listOf(-1f, 1f)) {
                    drawLine(InkDark, Offset(cx + sgn * eyeDx - eyeW * 0.4f, eyeY), Offset(cx + sgn * eyeDx + eyeW * 0.4f, eyeY), strokeWidth = u * 0.01f, cap = StrokeCap.Round)
                }
            } else {
                for (sgn in listOf(-1f, 1f)) {
                    val ex = cx + sgn * eyeDx
                    drawOval(EyeWhite, Offset(ex - eyeW / 2, eyeY - eyeH / 2), Size(eyeW, eyeH))
                    val pupilR = eyeW * 0.30f
                    drawCircle(InkDark, radius = pupilR, center = Offset(ex + lookX, eyeY + lookY))
                    drawCircle(Color.White, radius = pupilR * 0.32f, center = Offset(ex + lookX - pupilR * 0.35f, eyeY + lookY - pupilR * 0.35f))
                }
            }
            // mouth
            if (waiting) {
                val open = 0.7f + 0.3f * phase
                drawOval(InkDark, Offset(cx - bw * 0.08f, cy + bh * 0.12f), Size(bw * 0.16f, bh * 0.12f * open))
            } else {
                drawArc(InkDark, startAngle = 20f, sweepAngle = 140f, useCenter = false, topLeft = Offset(cx - bw * 0.11f, cy + bh * 0.05f), size = Size(bw * 0.22f, bh * 0.16f), style = Stroke(width = u * 0.009f, cap = StrokeCap.Round))
            }
        } else {
            // idle: closed eyes + soft mouth, slow breathing look
            for (sgn in listOf(-1f, 1f)) {
                val ex = cx + sgn * eyeDx
                drawArc(InkDark, startAngle = 200f, sweepAngle = 140f, useCenter = false, topLeft = Offset(ex - eyeW * 0.5f, eyeY - eyeH * 0.25f), size = Size(eyeW, eyeH * 0.7f), style = Stroke(width = u * 0.010f, cap = StrokeCap.Round))
            }
            drawLine(InkDark, Offset(cx - bw * 0.06f, cy + bh * 0.16f), Offset(cx + bw * 0.06f, cy + bh * 0.16f), strokeWidth = u * 0.009f, cap = StrokeCap.Round)
        }

        // ---- accessory ----
        drawAccessory(style.accessory, cx, cy, bw, bh, accent, u)

        // idle Zzz
        if (!working && !waiting) {
            for (i in 0 until 3) {
                val t = (scroll + i * 0.33f) % 1f
                val alpha = (1f - t).coerceIn(0f, 1f)
                val zx = cx + bw * 0.55f + t * u * 0.10f
                val zy = cy - bh * 0.55f - t * u * 0.16f
                drawText(
                    measurer,
                    if (i == 0) "z" else "Z",
                    topLeft = Offset(zx, zy),
                    style = TextStyle(color = InkDark.copy(alpha = 0.55f * alpha), fontSize = ((u * 0.045f + i * u * 0.015f) / density).sp, fontWeight = FontWeight.Bold),
                )
            }
        }

        // waiting speech bubble
        if (waiting) {
            val bx = cx + bw * 0.55f
            val by = cy - bh * 0.95f - phase * u * 0.02f
            val bubbleW = u * 0.11f
            val bubbleH = u * 0.10f
            drawRoundRect(Color.White, Offset(bx, by), Size(bubbleW, bubbleH), CornerRadius(bubbleW * 0.4f, bubbleW * 0.4f))
            drawRoundRect(AlertRed.copy(alpha = 0.9f), Offset(bx, by), Size(bubbleW, bubbleH), CornerRadius(bubbleW * 0.4f, bubbleW * 0.4f), style = Stroke(width = u * 0.006f))
            drawPath(
                Path().apply {
                    moveTo(bx - u * 0.015f, by + bubbleH * 0.75f)
                    lineTo(bx, by + bubbleH * 0.55f)
                    lineTo(bx + u * 0.012f, by + bubbleH * 0.95f)
                    close()
                },
                Color.White,
            )
            drawText(
                measurer,
                "!",
                topLeft = Offset(bx + bubbleW * 0.36f, by + bubbleH * 0.02f),
                style = TextStyle(color = AlertRed, fontSize = ((u * 0.075f) / density).sp, fontWeight = FontWeight.Bold),
            )
        }
    }
}

private fun lerpColor(a: Color, b: Color, t: Float): Color = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = a.alpha + (b.alpha - a.alpha) * t,
)

private fun DrawScope.drawAccessory(kind: Int, cx: Float, cy: Float, bw: Float, bh: Float, accent: Color, u: Float) {
    val ey = cy - bh * 0.10f
    val edx = bw * 0.17f
    when (kind) {
        0 -> { // glasses
            val r = bw * 0.15f
            for (sgn in listOf(-1f, 1f)) {
                drawCircle(InkDark, radius = r, center = Offset(cx + sgn * edx, ey), style = Stroke(width = u * 0.009f))
            }
            drawLine(InkDark, Offset(cx - edx + r, ey), Offset(cx + edx - r, ey), strokeWidth = u * 0.008f)
            drawLine(InkDark, Offset(cx - edx - r, ey), Offset(cx - bw * 0.48f, ey - bh * 0.04f), strokeWidth = u * 0.008f)
            drawLine(InkDark, Offset(cx + edx + r, ey), Offset(cx + bw * 0.48f, ey - bh * 0.04f), strokeWidth = u * 0.008f)
        }
        1 -> { // beanie
            drawArc(accent, startAngle = 180f, sweepAngle = 180f, useCenter = true, topLeft = Offset(cx - bw * 0.44f, cy - bh * 0.66f), size = Size(bw * 0.88f, bh * 0.52f))
            drawRoundRect(accent.copy(alpha = 0.8f), Offset(cx - bw * 0.46f, cy - bh * 0.50f), Size(bw * 0.92f, bh * 0.13f), CornerRadius(bh * 0.06f, bh * 0.06f))
            drawCircle(Color(0xFFFFF6E5), radius = bw * 0.09f, center = Offset(cx, cy - bh * 0.70f))
        }
        2 -> { // headphones
            drawArc(InkDark, startAngle = 190f, sweepAngle = 160f, useCenter = false, topLeft = Offset(cx - bw * 0.44f, cy - bh * 0.62f), size = Size(bw * 0.88f, bh * 0.80f), style = Stroke(width = u * 0.016f, cap = StrokeCap.Round))
            for (sgn in listOf(-1f, 1f)) {
                val x = cx + sgn * bw * 0.46f
                drawRoundRect(accent, Offset(x - bw * 0.09f, cy - bh * 0.20f), Size(bw * 0.18f, bh * 0.34f), CornerRadius(bw * 0.08f, bw * 0.08f))
            }
        }
        3 -> { // bow tie
            val y = cy + bh * 0.32f
            drawPath(
                Path().apply {
                    moveTo(cx, y)
                    lineTo(cx - bw * 0.22f, y - bh * 0.10f)
                    lineTo(cx - bw * 0.22f, y + bh * 0.10f)
                    close()
                },
                accent,
            )
            drawPath(
                Path().apply {
                    moveTo(cx, y)
                    lineTo(cx + bw * 0.22f, y - bh * 0.10f)
                    lineTo(cx + bw * 0.22f, y + bh * 0.10f)
                    close()
                },
                accent,
            )
            drawCircle(accent, radius = bw * 0.07f, center = Offset(cx, y))
        }
        4 -> { // scarf
            val y = cy + bh * 0.26f
            drawRoundRect(accent, Offset(cx - bw * 0.48f, y), Size(bw * 0.96f, bh * 0.14f), CornerRadius(bh * 0.06f, bh * 0.06f))
            drawRoundRect(accent, Offset(cx + bw * 0.18f, y + bh * 0.08f), Size(bw * 0.16f, bh * 0.32f), CornerRadius(bw * 0.05f, bw * 0.05f))
            drawRect(Color.White.copy(alpha = 0.5f), Offset(cx + bw * 0.18f, y + bh * 0.26f), Size(bw * 0.16f, bh * 0.04f))
        }
        5 -> { // baseball cap
            drawArc(accent, startAngle = 180f, sweepAngle = 180f, useCenter = true, topLeft = Offset(cx - bw * 0.42f, cy - bh * 0.64f), size = Size(bw * 0.84f, bh * 0.42f))
            drawRoundRect(accent.copy(alpha = 0.85f), Offset(cx + bw * 0.05f, cy - bh * 0.36f), Size(bw * 0.55f, bh * 0.09f), CornerRadius(bh * 0.04f, bh * 0.04f))
            drawCircle(Color.White.copy(alpha = 0.9f), radius = bw * 0.04f, center = Offset(cx, cy - bh * 0.60f))
        }
        6 -> { // flower
            val fx = cx - bw * 0.34f
            val fy = cy - bh * 0.52f
            drawLine(Color(0xFF4BAE8A), Offset(fx, fy + bw * 0.10f), Offset(fx, fy + bw * 0.24f), strokeWidth = u * 0.008f, cap = StrokeCap.Round)
            for (a in 0 until 6) {
                val ang = a * PI / 3
                drawCircle(Color(0xFFFFD166), radius = bw * 0.055f, center = Offset(fx + cos(ang).toFloat() * bw * 0.075f, fy + sin(ang).toFloat() * bw * 0.075f))
            }
            drawCircle(accent, radius = bw * 0.06f, center = Offset(fx, fy))
        }
        else -> { // crown
            val y = cy - bh * 0.50f
            val path = Path().apply {
                moveTo(cx - bw * 0.30f, y + bh * 0.10f)
                lineTo(cx - bw * 0.34f, y - bh * 0.12f)
                lineTo(cx - bw * 0.14f, y + bh * 0.01f)
                lineTo(cx, y - bh * 0.18f)
                lineTo(cx + bw * 0.14f, y + bh * 0.01f)
                lineTo(cx + bw * 0.34f, y - bh * 0.12f)
                lineTo(cx + bw * 0.30f, y + bh * 0.10f)
                close()
            }
            drawPath(path, Gold)
            drawPath(path, InkDark.copy(alpha = 0.35f), style = Stroke(width = u * 0.005f))
            drawCircle(AlertRed, radius = bw * 0.04f, center = Offset(cx, y + bh * 0.03f))
        }
    }
}

private fun DrawScope.drawWallItem(item: Int, slot: Int, w: Float, h: Float, u: Float) {
    val left = slot == 0
    val anchorX = if (left) w * 0.14f else w * 0.84f
    if (item == 4) { // sticky notes
        val baseY = h * 0.14f
        val colors = listOf(Color(0xFFFFE27A), Color(0xFFFFB3BA), Color(0xFFA8E6CF))
        for (i in 0 until 2) {
            val s = u * 0.09f
            val x = anchorX - s / 2 + (i - 0.5f) * s * 0.25f
            val y = baseY + i * s * 0.85f
            rotate(degrees = if (i == 0) -6f else 5f, pivot = Offset(x, y)) {
                drawRoundRect(colors[(i + slot) % colors.size], Offset(x, y), Size(s, s), CornerRadius(2f, 2f))
                drawRect(Color(0x33000000), Offset(x + s * 0.16f, y + s * 0.28f), Size(s * 0.68f, s * 0.08f))
                drawRect(Color(0x22000000), Offset(x + s * 0.16f, y + s * 0.50f), Size(s * 0.50f, s * 0.08f))
            }
        }
    } else if (item == 7) { // picture frame
        val fw = u * 0.15f
        val fh = u * 0.12f
        val x = anchorX - fw / 2
        val y = h * 0.15f
        drawRoundRect(Color(0xFF6B4E3D), Offset(x - u * 0.012f, y - u * 0.012f), Size(fw + u * 0.024f, fh + u * 0.024f), CornerRadius(3f, 3f))
        drawRect(Color(0xFFBFE3F5), Offset(x, y), Size(fw, fh))
        drawPath(
            Path().apply {
                moveTo(x, y + fh)
                lineTo(x + fw * 0.35f, y + fh * 0.40f)
                lineTo(x + fw * 0.55f, y + fh * 0.65f)
                lineTo(x + fw * 0.72f, y + fh * 0.45f)
                lineTo(x + fw, y + fh)
                close()
            },
            Color(0xFF5E9E6E),
        )
        drawCircle(Color(0xFFFFE08A), radius = fw * 0.08f, center = Offset(x + fw * 0.78f, y + fh * 0.25f))
    }
}

private fun DrawScope.drawDeskItem(item: Int, slot: Int, w: Float, deskTop: Float, u: Float, accent: Color) {
    val objU = u * 0.55f
    val anchorX = if (slot == 0) w * 0.13f else w * 0.87f
    val baseY = deskTop
    translate(left = anchorX - objU / 2, top = baseY - objU) {
        when (item) {
            0 -> { // desk lamp
                val s = objU
                drawRoundRect(Color(0xFF3A3F4B), Offset(s * 0.28f, s * 0.86f), Size(s * 0.44f, s * 0.10f), CornerRadius(3f, 3f))
                drawLine(Color(0xFF3A3F4B), Offset(s * 0.5f, s * 0.86f), Offset(s * 0.5f, s * 0.42f), strokeWidth = s * 0.06f, cap = StrokeCap.Round)
                drawLine(Color(0xFF3A3F4B), Offset(s * 0.5f, s * 0.42f), Offset(s * 0.74f, s * 0.26f), strokeWidth = s * 0.06f, cap = StrokeCap.Round)
                drawPath(
                    Path().apply {
                        moveTo(s * 0.58f, s * 0.16f)
                        lineTo(s * 0.94f, s * 0.34f)
                        lineTo(s * 0.72f, s * 0.50f)
                        close()
                    },
                    accent,
                )
                drawPath(
                    Path().apply {
                        moveTo(s * 0.70f, s * 0.50f)
                        lineTo(s * 0.90f, s * 0.38f)
                        lineTo(s * 0.84f, s * 0.72f)
                        close()
                    },
                    Color(0x33FFE08A),
                )
            }
            1 -> { // plant
                val s = objU
                drawRoundRect(Color(0xFFC97B53), Offset(s * 0.34f, s * 0.66f), Size(s * 0.32f, s * 0.26f), CornerRadius(4f, 4f))
                drawRect(Color(0xFFB06543), Offset(s * 0.32f, s * 0.62f), Size(s * 0.36f, s * 0.07f))
                for ((dx, dy, ang) in listOf(Triple(-0.14f, 0.44f, -32f), Triple(0f, 0.32f, 0f), Triple(0.14f, 0.44f, 32f), Triple(-0.08f, 0.52f, -18f), Triple(0.10f, 0.52f, 20f))) {
                    rotate(degrees = ang, pivot = Offset(s * (0.5f + dx), s * dy)) {
                        drawOval(Color(0xFF4BAE8A), Offset(s * (0.5f + dx) - s * 0.07f, s * dy - s * 0.13f), Size(s * 0.14f, s * 0.26f))
                        drawLine(Color(0xFF2F7D63), Offset(s * (0.5f + dx), s * (dy + 0.10f)), Offset(s * (0.5f + dx), s * (dy - 0.10f)), strokeWidth = s * 0.015f)
                    }
                }
            }
            2 -> { // mug with steam
                val s = objU
                drawRoundRect(Color(0xFFFFFBF2), Offset(s * 0.32f, s * 0.54f), Size(s * 0.30f, s * 0.34f), CornerRadius(4f, 4f))
                drawRoundRect(accent, Offset(s * 0.32f, s * 0.54f), Size(s * 0.30f, s * 0.08f), CornerRadius(2f, 2f))
                drawArc(Color(0xFFFFFBF2), startAngle = -80f, sweepAngle = 160f, useCenter = false, topLeft = Offset(s * 0.54f, s * 0.62f), size = Size(s * 0.20f, s * 0.16f), style = Stroke(width = s * 0.05f))
                drawPath(
                    Path().apply {
                        moveTo(s * 0.40f, s * 0.46f)
                        quadraticBezierTo(s * 0.36f, s * 0.38f, s * 0.42f, s * 0.30f)
                        moveTo(s * 0.52f, s * 0.46f)
                        quadraticBezierTo(s * 0.56f, s * 0.38f, s * 0.50f, s * 0.30f)
                    },
                    Color(0x88FFFFFF),
                    style = Stroke(width = s * 0.03f, cap = StrokeCap.Round),
                )
            }
            3 -> { // books
                val s = objU
                val cols = listOf(Color(0xFF5B8DEF), Color(0xFFE06C75), Color(0xFF4BAE8A), Color(0xFFF0A44B))
                for (i in 0 until 3) {
                    drawRoundRect(cols[i % cols.size], Offset(s * (0.22f + i * 0.04f), s * (0.82f - i * 0.15f)), Size(s * 0.56f, s * 0.13f), CornerRadius(2f, 2f))
                    drawRect(Color(0x33FFFFFF), Offset(s * (0.30f + i * 0.04f), s * (0.855f - i * 0.15f)), Size(s * 0.40f, s * 0.025f))
                }
            }
            5 -> { // cat
                val s = objU
                drawOval(Color(0xFF6B5B4E), Offset(s * 0.22f, s * 0.66f), Size(s * 0.56f, s * 0.26f))
                drawCircle(Color(0xFF6B5B4E), radius = s * 0.14f, center = Offset(s * 0.66f, s * 0.70f))
                drawPath(Path().apply { moveTo(s * 0.55f, s * 0.62f); lineTo(s * 0.58f, s * 0.50f); lineTo(s * 0.68f, s * 0.60f); close() }, Color(0xFF6B5B4E))
                drawPath(Path().apply { moveTo(s * 0.72f, s * 0.60f); lineTo(s * 0.79f, s * 0.52f); lineTo(s * 0.80f, s * 0.65f); close() }, Color(0xFF6B5B4E))
                drawLine(Color(0xFF2B2A28), Offset(s * 0.60f, s * 0.70f), Offset(s * 0.63f, s * 0.70f), strokeWidth = s * 0.015f, cap = StrokeCap.Round)
                drawLine(Color(0xFF2B2A28), Offset(s * 0.70f, s * 0.70f), Offset(s * 0.73f, s * 0.70f), strokeWidth = s * 0.015f, cap = StrokeCap.Round)
                drawArc(Color(0xFF6B5B4E), startAngle = 200f, sweepAngle = 180f, useCenter = false, topLeft = Offset(s * 0.20f, s * 0.74f), size = Size(s * 0.24f, s * 0.20f), style = Stroke(width = s * 0.06f, cap = StrokeCap.Round))
            }
            6 -> { // rubber duck
                val s = objU
                drawOval(Color(0xFFFFD23F), Offset(s * 0.24f, s * 0.64f), Size(s * 0.52f, s * 0.26f))
                drawCircle(Color(0xFFFFD23F), radius = s * 0.15f, center = Offset(s * 0.62f, s * 0.56f))
                drawPath(Path().apply { moveTo(s * 0.74f, s * 0.56f); lineTo(s * 0.90f, s * 0.60f); lineTo(s * 0.74f, s * 0.63f); close() }, Color(0xFFF08A24))
                drawCircle(Color(0xFF2B2A28), radius = s * 0.022f, center = Offset(s * 0.64f, s * 0.53f))
            }
            else -> { // 4) extra sticky/holder fallback: pen cup
                val s = objU
                drawRoundRect(Color(0xFF5B8DEF), Offset(s * 0.36f, s * 0.64f), Size(s * 0.28f, s * 0.24f), CornerRadius(3f, 3f))
                drawLine(Color(0xFFE06C75), Offset(s * 0.42f, s * 0.64f), Offset(s * 0.36f, s * 0.34f), strokeWidth = s * 0.04f, cap = StrokeCap.Round)
                drawLine(Color(0xFFF0A44B), Offset(s * 0.52f, s * 0.64f), Offset(s * 0.58f, s * 0.36f), strokeWidth = s * 0.04f, cap = StrokeCap.Round)
            }
        }
    }
}
