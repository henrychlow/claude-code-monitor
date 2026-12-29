package com.henry.claudepulse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswersTest {
    private val qs = listOf(
        Question("Q1", "H1", listOf(Option("A"), Option("B"), Option("C")), false),
        Question("Q2", "H2", listOf(Option("A"), Option("B")), true),
    )

    @Test
    fun singlePickUsesLabel() {
        assertEquals(mapOf("Q1" to "B"), buildAnswers(qs.take(1), mapOf("Q1" to setOf("B")), emptyMap()))
    }

    @Test
    fun multiSelectJoinsInOptionOrder() {
        assertEquals("A, B", buildAnswers(qs, mapOf("Q1" to setOf("A"), "Q2" to setOf("B", "A")), emptyMap())["Q2"])
    }

    @Test
    fun otherOverridesPickAndEmptyOtherIgnored() {
        val a = buildAnswers(qs.take(1), mapOf("Q1" to setOf("A")), mapOf("Q1" to "  custom  "))
        assertEquals("custom", a["Q1"])
        val b = buildAnswers(qs.take(1), mapOf("Q1" to setOf("A")), mapOf("Q1" to "   "))
        assertEquals("A", b["Q1"])
    }

    @Test
    fun canSubmitRequiresEveryQuestion() {
        assertFalse(canSubmit(qs, mapOf("Q1" to setOf("A")), emptyMap()))
        assertTrue(canSubmit(qs, mapOf("Q1" to setOf("A"), "Q2" to setOf("B")), emptyMap()))
        assertTrue(canSubmit(qs, mapOf("Q1" to setOf("A")), mapOf("Q2" to "free")))
    }

    @Test
    fun unicodeAndQuotesPassThroughIdentically() {
        val weird = listOf(Question("Pick \"one\"\n☃?", "H", listOf(Option("He said \"hi\"\n☃")), false))
        val a = buildAnswers(weird, mapOf("Pick \"one\"\n☃?" to setOf("He said \"hi\"\n☃")), emptyMap())
        assertEquals("He said \"hi\"\n☃", a["Pick \"one\"\n☃?"])
    }

    @Test
    fun indexKeyedAnswersHandleDuplicateLabelsAndQuestionText() {
        val dupOptions = Question("Pick?", "H", listOf(Option("A"), Option("A"), Option("B")), true)
        val dupQuestions = listOf(
            Question("Same?", "H", listOf(Option("A"), Option("B")), false),
            Question("Same?", "H", listOf(Option("A"), Option("B")), false),
        )
        assertEquals(
            "A, B",
            buildAnswersByIndex(listOf(dupOptions), mapOf(0 to setOf(0, 1, 2)), emptyMap())["Pick?"],
        )
        assertEquals("A", buildAnswersByIndex(listOf(dupOptions), mapOf(0 to setOf(1)), emptyMap())["Pick?"])
        assertEquals(
            mapOf("Same?" to "B"),
            buildAnswersByIndex(dupQuestions, mapOf(0 to setOf(0), 1 to setOf(1)), emptyMap()),
        )
        assertTrue(canSubmitByIndex(dupQuestions, mapOf(0 to setOf(0), 1 to setOf(1)), emptyMap()))
        assertTrue(canSubmitByIndex(dupQuestions, mapOf(0 to setOf(0)), mapOf(1 to "free")))
        assertFalse(canSubmitByIndex(dupQuestions, mapOf(0 to setOf(0)), emptyMap()))
        assertFalse(canSubmitByIndex(emptyList(), emptyMap(), emptyMap()))
        assertTrue(canSubmitByIndex(listOf(dupOptions), emptyMap(), mapOf(0 to "  custom  ")))
        assertFalse(canSubmitByIndex(listOf(dupOptions), mapOf(0 to setOf(9)), emptyMap()))
    }
}

class VisiblePendingTest {
    private val q = listOf(Question("Q", "H", listOf(Option("A")), false))
    @Test
    fun filtersUnknownKindsAndEmptyQuestions() {
        val p = listOf(
            Pending(id = "1", kind = "permission", toolName = "Bash"),
            Pending(id = "2", kind = "question", questions = q),
            Pending(id = "3", kind = "plan"),
            Pending(id = "4", kind = "question", questions = emptyList()),
        )
        assertEquals(listOf("1", "2"), visiblePending(p).map { it.id })
    }

    @Test
    fun emptyQuestionListCannotSubmit() {
        assertFalse(canSubmit(emptyList(), emptyMap(), emptyMap()))
    }
}
