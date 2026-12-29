package com.henry.claudepulse

import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsTest {
    @Test
    fun decodesSnapshotWithUnknownFieldsAndPending() {
        val json = """
            {"extraTop":1,"sessions":[
              {"id":"s1","title":"Fix login","cwd":"/p/x","project":"x","status":"waiting","extraField":"ignored",
               "usage":{"input":100,"output":50,"cacheRead":1000,"cacheWrite":10},
               "context":{"tokens":2200,"window":128000},
               "activity":[{"at":"t","kind":"text","text":"hi"},{"at":"t","kind":"tool","text":"ls","tool":"Bash"}],
               "pending":[
                 {"id":"p1","sessionId":"s1","kind":"permission","toolName":"Bash","toolInput":{"command":"ls"},"createdAt":"c","expiresAt":"e"},
                 {"id":"p2","sessionId":"s1","kind":"question","questions":[{"question":"Pick?","header":"P","options":[{"label":"He said \"hi\"\n☃","description":""},{"label":"B","description":""}],"multiSelect":true}],"createdAt":"c","expiresAt":"e"}
               ],
               "queue":[{"id":"q1","text":"next","createdAt":"c"}]}
            ]}
        """.trimIndent()
        val snap = AppJson.decodeFromString(Snapshot.serializer(), json)
        assertEquals(1, snap.sessions.size)
        val s = snap.sessions[0]
        assertEquals("waiting", s.status)
        assertEquals(100L, s.usage.input)
        assertEquals(2200L, s.context.tokens)
        assertEquals(128000L, s.context.window)
        assertEquals(2, s.pending.size)
        assertEquals("Bash", s.pending[0].toolName)
        assertTrue(s.pending[0].toolInput is JsonObject)
        assertEquals("He said \"hi\"\n☃", s.pending[1].questions[0].options[0].label)
        assertTrue(s.pending[1].questions[0].multiSelect)
        assertEquals("next", s.queue[0].text)
    }

    @Test
    fun handlesMissingOptionalSections() {
        val snap = AppJson.decodeFromString(Snapshot.serializer(), """{"sessions":[{"id":"a","status":"idle"}]}""")
        assertEquals(0, snap.sessions[0].pending.size)
        assertEquals(0L, snap.sessions[0].usage.input)
        assertEquals(null, snap.sessions[0].context.window)
    }

    @Test
    fun mergeSessionFollowsLivePendingAndOnlyNewerActivity() {
        val detail = Session(
            id = "s1",
            title = "Full title",
            status = "idle",
            pending = emptyList(),
            queue = emptyList(),
            activity = listOf(Activity(at = "t1", kind = "user", text = "old")),
            usage = Usage(input = 10),
            context = ContextInfo(tokens = 100, window = 1000),
            lastActivity = "2026-12-29T10:00:00Z",
            startedAt = "2026-12-29T09:00:00Z",
            turnStartedAt = "2026-12-29T10:00:00Z",
        )
        val pending = Pending(id = "p1", sessionId = "s1", kind = "permission")
        val live = Session(
            id = "s1",
            title = "",
            status = "waiting",
            pending = listOf(pending),
            queue = listOf(QueuedPrompt(id = "q1", text = "next")),
            activity = listOf(Activity(at = "t2", kind = "user", text = "new")),
            usage = Usage(input = 20),
            context = ContextInfo(tokens = 200, window = 2000),
            lastActivity = "2026-12-29T10:05:00Z",
        )
        val merged = mergeSession(detail, live, "s1")!!
        assertEquals("Full title", merged.title)
        assertEquals("waiting", merged.status)
        assertEquals(listOf(pending), merged.pending)
        assertEquals(listOf("next"), merged.queue.map { it.text })
        assertEquals(listOf("new"), merged.activity.map { it.text })
        assertEquals(20L, merged.usage.input)
        assertEquals(200L, merged.context.tokens)
        assertEquals("2026-12-29T09:00:00Z", merged.startedAt)
        assertEquals(null, merged.turnStartedAt)

        val newerAnchors = live.copy(
            startedAt = "2026-12-29T08:30:00Z",
            turnStartedAt = "2026-12-29T10:04:00Z",
        )
        val anchored = mergeSession(detail, newerAnchors, "s1")!!
        assertEquals("2026-12-29T08:30:00Z", anchored.startedAt)
        assertEquals("2026-12-29T10:04:00Z", anchored.turnStartedAt)

        val olderLive = live.copy(lastActivity = "2026-12-29T09:59:00Z", activity = listOf(Activity(text = "ignored")))
        val kept = mergeSession(detail, olderLive, "s1")!!
        assertEquals(listOf("old"), kept.activity.map { it.text })
        assertEquals(20L, kept.usage.input)
        assertEquals(200L, kept.context.tokens)
        assertEquals("2026-12-29T10:00:00Z", kept.lastActivity)
        assertEquals(null, kept.turnStartedAt)
        assertEquals("waiting", kept.status)
    }
}
