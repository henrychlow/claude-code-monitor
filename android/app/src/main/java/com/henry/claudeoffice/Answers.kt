package com.henry.claudeoffice

fun buildAnswers(
    questions: List<Question>,
    picks: Map<String, Set<String>>,
    other: Map<String, String>,
): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for (q in questions) {
        val o = other[q.question]?.trim().orEmpty()
        if (o.isNotEmpty()) {
            out[q.question] = o
            continue
        }
        val chosen = picks[q.question].orEmpty()
        val labels = q.options.map { it.label }.filter { it in chosen }
        if (labels.isNotEmpty()) out[q.question] = labels.joinToString(", ")
    }
    return out
}

fun canSubmit(questions: List<Question>, picks: Map<String, Set<String>>, other: Map<String, String>): Boolean =
    questions.isNotEmpty() && buildAnswers(questions, picks, other).size == questions.size
