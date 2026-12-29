package com.henry.claudepulse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        assertEquals("", normalizeBaseUrl("   "))
        assertEquals("", normalizeBaseUrl("///"))
        assertEquals("http://100.64.0.5:8765", normalizeBaseUrl("HTTP://100.64.0.5:8765///"))
        assertEquals("https://x.ts.net/path", normalizeBaseUrl(" HTTPS://x.ts.net/path/ "))
        assertEquals("", normalizeBaseUrl("ftp://example.com"))
        assertEquals("", normalizeBaseUrl("http://"))
    }

    @Test
    fun rejectsUnsafeOrMalformedServerUrls() {
        assertTrue(checkBaseUrl("100.64.0.5:8765").error == null)
        assertTrue(checkBaseUrl("http://100.127.255.254:8765").error == null)
        assertTrue(checkBaseUrl("http://my-mac.tail1234.ts.net:8765").error == null)
        assertTrue(checkBaseUrl("http://localhost:8765").error == null)
        assertTrue(checkBaseUrl("http://[::1]:8765").error == null)
        assertTrue(checkBaseUrl("http://[fd7a:115c:a1e0::1]:8765").error == null)
        assertTrue(checkBaseUrl("https://example.com").error == null)
        assertTrue(checkBaseUrl("ftp://example.com").error != null)
        assertTrue(checkBaseUrl("http://example.com").error != null)
        assertTrue(checkBaseUrl("http://100.64.0.5@example.com").error != null)
        assertTrue(checkBaseUrl("https://user:pass@example.com").error != null)
        assertTrue(checkBaseUrl("").error != null)
        assertTrue(checkBaseUrl("http://").error != null)
        assertTrue(checkBaseUrl("http://100.64.0.5:8765?x=1").error != null)
        assertTrue(checkBaseUrl("http://100.64.0.5:8765#frag").error != null)
    }
}

class ApiUtilsTest {
    @Test
    fun encodesPathSegments() {
        assertEquals("abc-123", encodePathSegment("abc-123"))
        assertEquals("a%20b%2Fc%3Fd%23e", encodePathSegment("a b/c?d#e"))
    }

    @Test
    fun parsesErrorBodiesWithoutRawJson() {
        assertEquals("unauthorized", parseApiError(401, """{"error":"unauthorized"}"""))
        assertEquals("HTTP 500", parseApiError(500, "<html>oops</html>"))
        assertEquals("HTTP 404", parseApiError(404, ""))
        assertEquals("plain failure", parseApiError(502, "plain failure\nsecond line"))
        assertEquals("HTTP 400", parseApiError(400, "{not json"))
    }

    @Test
    fun healthRequiresOkTrue() {
        assertTrue(parseHealthOk("""{"ok":true}"""))
        assertFalse(parseHealthOk("""{"ok":false}"""))
        assertFalse(parseHealthOk("""{"ok":"true"}"""))
        assertFalse(parseHealthOk("not json"))
    }

    @Test
    fun backoffJitterStaysBounded() {
        assertEquals(1000L, backoffWithJitter(2000, 0.0))
        assertEquals(2000L, backoffWithJitter(2000, 1.0))
        assertEquals(1500L, backoffWithJitter(2000, 0.5))
        assertEquals(500L, backoffWithJitter(100, 0.0))
        assertEquals(15000L, backoffWithJitter(100_000, 1.0))
        assertEquals(500L, backoffWithJitter(1, 0.0))
        assertEquals(15000L, backoffWithJitter(100_000, 1.5))
    }
}
