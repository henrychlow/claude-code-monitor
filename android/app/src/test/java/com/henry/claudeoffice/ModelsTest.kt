package com.henry.claudeoffice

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
}
