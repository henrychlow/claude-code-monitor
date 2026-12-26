package com.henry.claudeoffice

import org.junit.Assert.assertEquals
import org.junit.Test

class DecisionBodyTest {
    @Test
    fun permissionBodyHasNoNulls() {
        assertEquals("""{"actionId":"a","decision":"allow"}""", decisionJson("a", "allow", null))
    }

    @Test
    fun questionBodyUsesAnswers() {
        assertEquals("""{"actionId":"a","answers":{"Q":"A"}}""", decisionJson("a", null, mapOf("Q" to "A")))
    }
}

class BaseUrlTest {
    @Test
    fun normalizesUrl() {
        assertEquals("http://100.64.0.5:8765", normalizeBaseUrl(" 100.64.0.5:8765/ "))
        assertEquals("https://x.ts.net", normalizeBaseUrl("https://x.ts.net/"))
    }
}
