package com.example.domain.usecase

import com.example.domain.model.LearnedExample

class LearnedMemoryJsonUseCase {

    fun exportToJson(examples: List<LearnedExample>): String {
        val sb = StringBuilder()
        sb.appendLine("[")
        examples.forEachIndexed { idx, item ->
            sb.appendLine("  {")
            sb.append("    \"id\": \"").append(escapeJson(item.id)).appendLine("\",")
            sb.append("    \"topic\": \"").append(escapeJson(item.topic)).appendLine("\",")
            sb.append("    \"heard\": \"").append(escapeJson(item.heard)).appendLine("\",")
            sb.append("    \"answer\": \"").append(escapeJson(item.answer)).appendLine("\",")
            sb.append("    \"wrongAnswer\": \"").append(escapeJson(item.wrongAnswer)).appendLine("\",")
            sb.append("    \"rejectedAnswers\": [")
            val rejected = item.allRejected
            rejected.forEachIndexed { rIdx, rVal ->
                sb.append("\"").append(escapeJson(rVal)).append("\"")
                if (rIdx < rejected.lastIndex) sb.append(", ")
            }
            sb.appendLine("],")
            sb.append("    \"isCorrection\": ").append(item.isCorrection).appendLine(",")
            sb.append("    \"timestamp\": ").append(item.timestamp)
            sb.appendLine()
            sb.append("  }")
            if (idx < examples.lastIndex) sb.appendLine(",") else sb.appendLine()
        }
        sb.append("]")
        return sb.toString()
    }

    fun importFromJson(rawJson: String): List<LearnedExample> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()
        return try {
            val parsed = JsonReader(trimmed).parseValue()
            val list = when (parsed) {
                is List<*> -> parsed
                is Map<*, *> -> (parsed["examples"] ?: parsed["memory"] ?: parsed["items"]) as? List<*>
                else -> null
            } ?: return emptyList()

            list.mapIndexedNotNull { index, entry ->
                val map = entry as? Map<*, *> ?: return@mapIndexedNotNull null
                val answer = map["answer"]?.toString()?.trim().orEmpty()
                val heard = map["heard"]?.toString()?.trim().orEmpty()
                if (answer.isEmpty() || heard.isEmpty()) return@mapIndexedNotNull null
                val topic = map["topic"]?.toString()?.trim().orEmpty().ifEmpty { "عام" }
                val wrong = map["wrongAnswer"]?.toString()?.trim().orEmpty()
                val rawRejected = map["rejectedAnswers"] as? List<*>
                val rejectedList = buildList {
                    rawRejected?.forEach { item ->
                        val s = item?.toString()?.trim().orEmpty()
                        if (s.isNotEmpty() && s != answer && s !in this) add(s)
                    }
                    if (wrong.isNotEmpty() && wrong != answer && wrong !in this) add(wrong)
                }
                val isCorrection = when (val c = map["isCorrection"]) {
                    is Boolean -> c
                    is String -> c.equals("true", ignoreCase = true)
                    else -> rejectedList.isNotEmpty()
                }
                val ts = map["timestamp"]?.toString()?.toLongOrNull() ?: (System.currentTimeMillis() - index)
                val id = map["id"]?.toString()?.trim().orEmpty().ifEmpty { "imp_${ts}_$index" }
                LearnedExample(
                    id = id,
                    heard = heard,
                    topic = topic,
                    answer = answer,
                    wrongAnswer = wrong.ifEmpty { rejectedList.firstOrNull().orEmpty() },
                    rejectedAnswers = rejectedList,
                    isCorrection = isCorrection,
                    timestamp = ts,
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun escapeJson(value: String): String {
        val sb = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private class JsonReader(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWs()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '{' -> parseObj()
                '[' -> parseArr()
                '"' -> parseStr()
                't', 'f' -> parseBool()
                'n' -> { pos += 4; null }
                else -> parseAtom()
            }
        }

        private fun parseObj(): Map<String, Any?> {
            pos++
            val map = linkedMapOf<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (pos < src.length) {
                skipWs()
                val key = parseStr()
                skipWs()
                if (pos < src.length && src[pos] == ':') pos++
                map[key] = parseValue()
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else {
                    if (pos < src.length && src[pos] == '}') pos++
                    break
                }
            }
            return map
        }

        private fun parseArr(): List<Any?> {
            pos++
            val list = mutableListOf<Any?>()
            skipWs()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                list.add(parseValue())
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else {
                    if (pos < src.length && src[pos] == ']') pos++
                    break
                }
            }
            return list
        }

        private fun parseStr(): String {
            if (src[pos] != '"') error("Expected quote")
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) break
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> if (pos + 4 <= src.length) {
                                sb.append(src.substring(pos, pos + 4).toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun parseBool(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4; true
            } else {
                pos += 5; false
            }
        }

        private fun parseAtom(): String {
            val start = pos
            while (pos < src.length && src[pos] !in charArrayOf(',', '}', ']', ' ', '\n', '\r', '\t')) {
                pos++
            }
            return src.substring(start, pos)
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }
}
