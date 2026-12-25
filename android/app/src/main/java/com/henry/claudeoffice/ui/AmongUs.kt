package com.henry.claudeoffice.ui

import com.henry.claudeoffice.Activity
import com.henry.claudeoffice.Session
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

// Logical map units (dp): The Skeld-ish layout
const val MAP_W = 1400f
const val MAP_H = 900f

data class RoomDef(val id: String, val label: String, val x: Float, val y: Float, val w: Float, val h: Float) {
    fun contains(px: Float, py: Float): Boolean = px >= x && px <= x + w && py >= y && py <= y + h
    val cx: Float get() = x + w / 2f
    val cy: Float get() = y + h / 2f
}

val ROOMS = listOf(
    RoomDef("medbay", "MEDBAY", 110f, 90f, 170f, 150f),
    RoomDef("cafeteria", "CAFETERIA", 340f, 40f, 330f, 250f),
    RoomDef("upper_engine", "UPPER ENGINE", 730f, 40f, 190f, 160f),
    RoomDef("weapons", "WEAPONS", 1120f, 50f, 210f, 190f),
    RoomDef("reactor", "REACTOR", 20f, 380f, 150f, 180f),
    RoomDef("security", "SECURITY", 210f, 410f, 160f, 130f),
    RoomDef("admin", "ADMIN", 620f, 350f, 170f, 150f),
    RoomDef("o2", "O2", 860f, 380f, 130f, 120f),
    RoomDef("navigation", "NAVIGATION", 1200f, 360f, 180f, 200f),
    RoomDef("electrical", "ELECTRICAL", 400f, 730f, 200f, 140f),
    RoomDef("lower_engine", "LOWER ENGINE", 730f, 710f, 190f, 160f),
    RoomDef("storage", "STORAGE", 610f, 560f, 210f, 130f),
    RoomDef("shields", "SHIELDS", 1120f, 660f, 200f, 170f),
    RoomDef("communications", "COMMUNICATIONS", 860f, 760f, 180f, 120f),
)

// Corridor center lines between rooms
val CORRIDORS = listOf(
    floatArrayOf(280f, 150f, 340f, 150f),     // medbay - cafeteria
    floatArrayOf(670f, 120f, 730f, 120f),     // cafeteria - upper engine
    floatArrayOf(920f, 125f, 1120f, 130f),    // upper engine - weapons
    floatArrayOf(1240f, 240f, 1290f, 360f),   // weapons - navigation
    floatArrayOf(1290f, 560f, 1220f, 660f),   // navigation - shields
    floatArrayOf(1120f, 780f, 1040f, 800f),   // shields - communications
    floatArrayOf(860f, 820f, 760f, 690f),     // communications - storage
    floatArrayOf(820f, 690f, 820f, 710f),     // storage - lower engine
    floatArrayOf(700f, 560f, 700f, 500f),     // storage - admin
    floatArrayOf(640f, 360f, 480f, 290f),     // admin - cafeteria
    floatArrayOf(790f, 430f, 860f, 430f),     // admin - o2
    floatArrayOf(990f, 440f, 1200f, 450f),    // o2 - navigation
    floatArrayOf(365f, 410f, 790f, 190f),     // security - upper engine
    floatArrayOf(365f, 540f, 790f, 740f),     // security - lower engine
    floatArrayOf(170f, 470f, 210f, 470f),     // reactor - security
    floatArrayOf(600f, 800f, 730f, 800f),     // electrical - lower engine
    floatArrayOf(560f, 730f, 640f, 690f),     // electrical - storage
)

private val TASK_ROOMS = ROOMS.filter { it.id != "cafeteria" }

fun roomIdFor(session: Session): String {
    if (session.status != "working") return "cafeteria"
    val h = session.id.hashCode()
    var x = h * 31 + 12345
    x = x xor (x ushr 16)
    return TASK_ROOMS[((x % TASK_ROOMS.size) + TASK_ROOMS.size) % TASK_ROOMS.size].id
}

data class PlacedCrew(val session: Session, val room: RoomDef, val x: Float, val y: Float)

fun crewPlacements(sessions: List<Session>): List<PlacedCrew> {
    val out = mutableListOf<PlacedCrew>()
    for ((rid, list) in sessions.groupBy { roomIdFor(it) }) {
        val room = ROOMS.first { it.id == rid }
        val n = list.size
        list.forEachIndexed { i, s ->
            val (px, py) = if (rid == "cafeteria") {
                // ring around the emergency table
                val a = (2 * PI * i / max(n, 1)) + PI * 0.75
                Pair(room.cx + cos(a).toFloat() * room.w * 0.26f, room.cy + 30f + sin(a).toFloat() * room.h * 0.22f)
            } else if (n == 1) {
                Pair(room.cx, room.cy + 52f)
            } else {
                val cols = 2
                val col = i % cols
                val row = i / cols
                Pair(room.x + room.w * (0.33f + 0.34f * col), room.y + room.h * (0.58f + 0.26f * row))
            }
            out.add(PlacedCrew(s, room, px, py))
        }
    }
    return out
}

const val MAC_HOME = "/Users/dev"

fun prettyPath(p: String): String = when {
    p == MAC_HOME -> "~"
    p.startsWith("$MAC_HOME/") -> "~" + p.removePrefix(MAC_HOME)
    else -> p
}

fun activitySummary(a: Activity): String {
    val flat = a.text.replace(Regex("\\s+"), " ").trim()
    return when (a.kind) {
        "tool" -> "${a.tool ?: "tool"}: ${flat.take(70)}"
        "thought" -> "Thought · ${flat.take(70)}"
        "result" -> (if (a.error) "Error · " else "Result · ") + flat.take(70)
        else -> flat.take(70)
    }
}

// Exclusive end index of the activity items that belong to the user prompt at userIndex.
fun groupEnd(activity: List<Activity>, userIndex: Int): Int {
    var i = userIndex + 1
    while (i < activity.size && activity[i].kind != "user") i++
    return i
}

fun activityLabel(a: Activity): String = when (a.kind) {
    "tool" -> a.tool ?: "tool"
    "result" -> "result"
    "thought" -> "thought"
    "user" -> "you"
    else -> "claude"
}

fun contrastText(bg: androidx.compose.ui.graphics.Color): androidx.compose.ui.graphics.Color =
    if (bg.red * 0.299f + bg.green * 0.587f + bg.blue * 0.114f > 0.55f) SpaceDark else androidx.compose.ui.graphics.Color.White
