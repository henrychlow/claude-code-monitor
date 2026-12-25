package com.henry.claudeoffice.ui

import androidx.compose.ui.graphics.Color
import com.henry.claudeoffice.Session

// Logical map units (dp), loosely following the Singapore MRT network.
const val METRO_W = 2000f
const val METRO_H = 1300f
const val METRO_ZONE_W = 440f

data class MrtLine(val id: String, val code: String, val name: String, val color: Color)

val MRT_LINES = listOf(
    MrtLine("ns", "NS", "North-South Line", Color(0xFFD42E12)),
    MrtLine("ew", "EW", "East-West Line", Color(0xFF009645)),
    MrtLine("ne", "NE", "North East Line", Color(0xFF9900AA)),
    MrtLine("cc", "CC", "Circle Line", Color(0xFFFA9E0D)),
    MrtLine("dt", "DT", "Downtown Line", Color(0xFF005EC4)),
    MrtLine("te", "TE", "Thomson-East Coast Line", Color(0xFF9D5B25)),
)

data class MrtStation(
    val id: String,
    val code: String,
    val name: String,
    val x: Float,
    val y: Float,
    val lines: List<String>,
    val isDepot: Boolean = false,
)

val MRT_STATIONS = listOf(
    MrtStation("jurong_east", "NS1/EW24", "Jurong East", 240f, 560f, listOf("NS", "EW")),
    MrtStation("woodlands", "NS9/TE2", "Woodlands", 660f, 200f, listOf("NS", "TE")),
    MrtStation("yishun", "NS13", "Yishun", 830f, 250f, listOf("NS")),
    MrtStation("bishan", "NS17/CC15", "Bishan", 880f, 480f, listOf("NS", "CC")),
    MrtStation("newton", "NS21/DT11", "Newton", 730f, 640f, listOf("NS", "DT")),
    MrtStation("orchard", "NS22/TE14", "Orchard", 660f, 790f, listOf("NS", "TE")),
    MrtStation("dhoby_ghaut", "NS24/NE6/CC1", "Dhoby Ghaut", 860f, 850f, listOf("NS", "NE", "CC")),
    MrtStation("city_hall", "NS25/EW13", "City Hall", 960f, 930f, listOf("NS", "EW")),
    MrtStation("raffles_place", "NS26/EW14", "Raffles Place", 990f, 1010f, listOf("NS", "EW")),
    MrtStation("marina_bay", "NS27/TE20", "Marina Bay", 1140f, 1120f, listOf("NS", "TE")),
    MrtStation("buona_vista", "EW21/CC22", "Buona Vista", 330f, 830f, listOf("EW", "CC")),
    MrtStation("outram_park", "EW16/NE3/TE17", "Outram Park", 640f, 1050f, listOf("EW", "NE", "TE")),
    MrtStation("bugis", "EW12/DT14", "Bugis", 1060f, 730f, listOf("EW", "DT")),
    MrtStation("promenade", "CC4", "Promenade", 1100f, 910f, listOf("CC")),
    MrtStation("paya_lebar", "EW8/CC9", "Paya Lebar", 1340f, 790f, listOf("EW", "CC")),
    MrtStation("tampines", "EW2/DT32", "Tampines", 1600f, 680f, listOf("EW", "DT")),
    MrtStation("pasir_ris", "EW1", "Pasir Ris", 1790f, 560f, listOf("EW")),
    MrtStation("changi_airport", "CG2", "Changi Airport", 1760f, 900f, listOf("EW")),
    MrtStation("serangoon", "NE12/CC13", "Serangoon", 1200f, 520f, listOf("NE", "CC")),
    MrtStation("harbourfront", "NE1/CC29", "HarbourFront", 350f, 1100f, listOf("NE", "CC")),
    MrtStation("botanic_gardens", "CC19/DT9", "Botanic Gardens", 560f, 600f, listOf("CC", "DT")),
    MrtStation("depot", "DP1", "BISHAN DEPOT", 1040f, 360f, emptyList(), isDepot = true),
)

val MRT_EDGES: List<Pair<String, String>> = listOf(
    // North-South Line
    "jurong_east" to "woodlands",
    "woodlands" to "yishun",
    "yishun" to "bishan",
    "bishan" to "newton",
    "newton" to "orchard",
    "orchard" to "dhoby_ghaut",
    "dhoby_ghaut" to "city_hall",
    "city_hall" to "raffles_place",
    "raffles_place" to "marina_bay",
    // East-West Line (City Hall - Raffles Place is shared with NS)
    "jurong_east" to "buona_vista",
    "buona_vista" to "outram_park",
    "outram_park" to "raffles_place",
    "city_hall" to "bugis",
    "bugis" to "paya_lebar",
    "paya_lebar" to "tampines",
    "tampines" to "pasir_ris",
    "tampines" to "changi_airport",
    // North East Line
    "harbourfront" to "outram_park",
    "outram_park" to "dhoby_ghaut",
    "dhoby_ghaut" to "serangoon",
    // Circle Line
    "harbourfront" to "buona_vista",
    "buona_vista" to "botanic_gardens",
    "botanic_gardens" to "bishan",
    "bishan" to "serangoon",
    "serangoon" to "paya_lebar",
    "paya_lebar" to "promenade",
    "promenade" to "dhoby_ghaut",
    // Downtown Line
    "botanic_gardens" to "newton",
    "newton" to "bugis",
    "bugis" to "tampines",
    // Thomson-East Coast Line
    "woodlands" to "orchard",
    "orchard" to "outram_park",
    "outram_park" to "marina_bay",
)

val MRT_DEPOT: MrtStation = MRT_STATIONS.first { it.isDepot }

fun metroStationFor(session: Session): MrtStation {
    if (session.status != "working") return MRT_DEPOT
    val work = MRT_STATIONS.filter { !it.isDepot }
    val h = session.id.hashCode()
    var x = h xor (h ushr 16)
    x *= 0x45d9f3b
    x = x xor (x ushr 16)
    return work[((x % work.size) + work.size) % work.size]
}

data class PlacedTrain(val session: Session, val station: MrtStation, val x: Float, val y: Float)

fun metroPlacements(sessions: List<Session>): List<PlacedTrain> {
    val out = mutableListOf<PlacedTrain>()
    for ((sid, group) in sessions.groupBy { metroStationFor(it).id }) {
        val st = MRT_STATIONS.first { it.id == sid }
        val list = group.sortedBy { it.id }
        val cols = minOf(list.size, if (st.isDepot) 4 else 3).coerceAtLeast(1)
        val dx = if (st.isDepot) 60f else 70f
        val baseY = st.y - when {
            st.isDepot -> 52f
            st.lines.size >= 2 -> 80f
            else -> 66f
        }
        list.forEachIndexed { i, s ->
            val col = i % cols
            val row = i / cols
            val px = (st.x + (col - (cols - 1) / 2f) * dx).coerceIn(36f, METRO_W - 36f)
            val py = (baseY - row * 62f).coerceIn(36f, METRO_H - 36f)
            out.add(PlacedTrain(s, st, px, py))
        }
    }
    return out
}
