package com.henry.claudepulse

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

/** Index-keyed variant: duplicate question text or option labels still round-trip correctly through the UI. */
fun buildAnswersByIndex(
    questions: List<Question>,
    picks: Map<Int, Set<Int>>,
    other: Map<Int, String>,
): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    questions.forEachIndexed { qi, q ->
        val freeText = other[qi]?.trim().orEmpty()
        if (freeText.isNotEmpty()) {
            out[q.question] = freeText
            return@forEachIndexed
        }
        val chosen = picks[qi].orEmpty()
        val labels = q.options.mapIndexedNotNull { oi, opt -> if (oi in chosen) opt.label else null }.distinct()
        if (labels.isNotEmpty()) out[q.question] = labels.joinToString(", ")
    }
    return out
}

fun canSubmitByIndex(
    questions: List<Question>,
    picks: Map<Int, Set<Int>>,
    other: Map<Int, String>,
): Boolean {
    if (questions.isEmpty()) return false
    return questions.indices.all { qi ->
        if (other[qi]?.trim().orEmpty().isNotEmpty()) {
            true
        } else {
            val options = questions[qi].options
            picks[qi].orEmpty().any { it in options.indices }
        }
    }
}
