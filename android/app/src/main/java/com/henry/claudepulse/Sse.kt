package com.henry.claudepulse

data class SseEvent(val event: String, val data: String)

class SseReader {
    private var event: String? = null
    private val data = StringBuilder()

    fun feed(line: String): SseEvent? {
        if (line.isEmpty()) {
            val e = if (data.isEmpty() && event == null) null else SseEvent(event ?: "message", data.toString())
            event = null
            data.setLength(0)
            return e
        }
        if (line.startsWith(":")) return null
        when {
            line.startsWith("event:") -> event = line.removePrefix("event:").trim()
            line.startsWith("data:") -> {
                if (data.isNotEmpty()) data.append('\n')
                // SSE spec: strip at most one optional space after the colon.
                data.append(line.removePrefix("data:").removePrefix(" "))
            }
        }
        return null
    }

    fun reset() {
        event = null
        data.setLength(0)
    }
}
