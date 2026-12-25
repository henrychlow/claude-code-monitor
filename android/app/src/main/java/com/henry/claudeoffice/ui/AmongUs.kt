package com.henry.claudeoffice.ui

import com.henry.claudeoffice.Activity
import com.henry.claudeoffice.Session
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

// Logical map units (dp): spacious Skeld-style layout
const val MAP_W = 1980f
const val MAP_H = 1340f

data class RoomDef(val id: String, val label: String, val x: Float, val y: Float, val w: Float, val h: Float) {
    fun contains(px: Float, py: Float): Boolean = px >= x && px <= x + w && py >= y && py <= y + h
    val cx: Float get() = x + w / 2f
    val cy: Float get() = y + h / 2f
}

val ROOMS = listOf(
    RoomDef("medbay", "MED", 60f, 120f, 200f, 190f),
    RoomDef("cafeteria", "CAFE", 330f, 60f, 460f, 330f),
    RoomDef("upper_engine", "U.ENG", 900f, 50f, 240f, 200f),
    RoomDef("weapons", "WEAP", 1520f, 60f, 250f, 230f),
    RoomDef("navigation", "NAV", 1680f, 520f, 230f, 260f),
    RoomDef("reactor", "REACT", 40f, 600f, 200f, 230f),
    RoomDef("security", "CT", 320f, 640f, 200f, 160f),
    RoomDef("admin", "ADMIN", 860f, 470f, 220f, 190f),
    RoomDef("o2", "O2", 1180f, 520f, 160f, 150f),
    RoomDef("storage", "STOR", 880f, 830f, 260f, 200f),
    RoomDef("electrical", "ELEC", 560f, 1050f, 250f, 170f),
    RoomDef("lower_engine", "L.ENG", 900f, 1110f, 240f, 190f),
    RoomDef("shields", "SHLD", 1520f, 900f, 250f, 210f),
    RoomDef("communications", "COMMS", 1160f, 1120f, 230f, 170f),
)

val CAFETERIA = ROOMS.first { it.id == "cafeteria" }

// Corridor center lines between rooms
val CORRIDORS = listOf(
    floatArrayOf(260f, 215f, 330f, 215f),     // medbay - cafeteria
    floatArrayOf(790f, 160f, 900f, 150f),     // cafeteria - upper engine
    floatArrayOf(1140f, 160f, 1520f, 170f),   // upper engine - weapons
    floatArrayOf(1600f, 290f, 1760f, 520f),   // weapons - navigation
    floatArrayOf(1770f, 780f, 1640f, 900f),   // navigation - shields
    floatArrayOf(1520f, 1040f, 1390f, 1150f), // shields - communications
    floatArrayOf(1160f, 1200f, 1070f, 1030f), // communications - storage
    floatArrayOf(1010f, 1030f, 1010f, 1110f), // storage - lower engine
    floatArrayOf(1010f, 830f, 990f, 660f),    // storage - admin
    floatArrayOf(860f, 560f, 790f, 390f),     // admin - cafeteria
    floatArrayOf(1080f, 570f, 1180f, 590f),   // admin - o2
    floatArrayOf(1340f, 600f, 1680f, 620f),   // o2 - navigation
    floatArrayOf(420f, 640f, 980f, 250f),     // security - upper engine
    floatArrayOf(420f, 800f, 940f, 1140f),    // security - lower engine
    floatArrayOf(240f, 720f, 320f, 720f),     // reactor - security
    floatArrayOf(810f, 1140f, 900f, 1170f),   // electrical - lower engine
    floatArrayOf(660f, 1050f, 930f, 1030f),   // electrical - storage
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
                Pair(room.cx + cos(a).toFloat() * room.w * 0.34f, room.cy + 30f + sin(a).toFloat() * room.h * 0.24f)
            } else if (n == 1) {
                Pair(room.cx, room.cy + 62f)
            } else {
                val cols = 2
                val col = i % cols
                val row = i / cols
                Pair(room.x + room.w * (0.30f + 0.40f * col), room.y + room.h * (0.60f + 0.28f * row))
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

data class PromptGroup(val promptIndex: Int, val items: List<Int>)

// Each user prompt with the activity that follows it until the next prompt; groups newest prompt first,
// items inside a group stay chronological. Leading orphan items (when the transcript slice cuts a prompt) come last.
fun promptGroups(activity: List<Activity>): List<PromptGroup> {
    val prompts = activity.indices.filter { activity[it].kind == "user" }
    if (prompts.isEmpty()) return if (activity.isEmpty()) emptyList() else listOf(PromptGroup(-1, activity.indices.toList()))
    val groups = mutableListOf<PromptGroup>()
    for ((i, p) in prompts.withIndex()) {
        val end = prompts.getOrNull(i + 1) ?: activity.size
        groups.add(PromptGroup(p, (p + 1 until end).toList()))
    }
    groups.reverse()
    if (prompts.first() > 0) groups.add(PromptGroup(-1, (0 until prompts.first()).toList()))
    return groups
}

fun activityLabel(a: Activity): String = when (a.kind) {
    "tool" -> a.tool ?: "tool"
    "result" -> "result"
    "thought" -> "Thinking"
    "user" -> "you"
    else -> "claude"
}

fun contrastText(bg: androidx.compose.ui.graphics.Color): androidx.compose.ui.graphics.Color =
    if (bg.red * 0.299f + bg.green * 0.587f + bg.blue * 0.114f > 0.55f) SpaceDark else androidx.compose.ui.graphics.Color.White
