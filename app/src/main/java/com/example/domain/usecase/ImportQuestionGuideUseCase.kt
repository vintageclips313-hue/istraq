package com.example.domain.usecase

import com.example.domain.model.LearnedTopic

data class ImportedGuidePack(
    val packName: String,
    val systemInstruction: String = "",
    val topics: List<LearnedTopic> = emptyList(),
)

class ImportQuestionGuideUseCase {

    fun parse(rawContent: String, fallbackTitle: String = "دليل مخصص"): List<LearnedTopic> {
        return parsePack(rawContent, fallbackTitle).topics
    }

    fun parsePack(rawContent: String, fallbackTitle: String = "دليل مخصص"): ImportedGuidePack {
        val text = rawContent.trim()
        if (text.isEmpty()) {
            return ImportedGuidePack(packName = fallbackTitle)
        }

        parseJsonPack(text, fallbackTitle)?.let { pack ->
            if (pack.topics.isNotEmpty() || pack.systemInstruction.isNotBlank()) return pack
        }

        val parsed = linkedMapOf<String, MutableList<String>>()
        var currentHeading: String? = null

        text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { line ->
                when {
                    line.startsWith("#") -> {
                        val heading = line.trimStart('#').trim()
                        if (heading.isNotEmpty()) {
                            currentHeading = heading
                            parsed.getOrPut(heading) { mutableListOf() }
                        }
                    }

                    line.contains(':') || line.contains('：') || line.contains('|') || line.contains(" - ") || line.contains(',') -> {
                        val delimiter = when {
                            line.contains('|') -> "|"
                            line.contains(':') -> ":"
                            line.contains('：') -> "："
                            line.contains(" - ") -> " - "
                            else -> ","
                        }
                        val parts = line.split(delimiter, limit = 2)
                        val name = parts[0].trim().trim('"', '\'', '-', '*', '•')
                        val patternPart = parts.getOrNull(1)?.trim().orEmpty()
                        if (name.isNotEmpty() && name.length <= 48) {
                            val list = parsed.getOrPut(name) { mutableListOf() }
                            if (patternPart.isNotEmpty()) {
                                patternPart.split(';', '،', '|')
                                    .map { it.trim().trim('"', '\'') }
                                    .filter { it.isNotEmpty() }
                                    .forEach { p -> if (p !in list) list.add(p) }
                            }
                            currentHeading = name
                        } else if (currentHeading != null) {
                            parsed.getOrPut(currentHeading!!) { mutableListOf() }.add(line)
                        }
                    }

                    currentHeading != null -> {
                        val cleanLine = line.trimStart('-', '*', '•', ' ').trim()
                        if (cleanLine.isNotEmpty()) {
                            parsed.getOrPut(currentHeading!!) { mutableListOf() }.add(cleanLine)
                        }
                    }

                    else -> {
                        val cleanLine = line.trimStart('-', '*', '•', ' ').trim()
                        if (cleanLine.isNotEmpty()) {
                            parsed.getOrPut(fallbackTitle) { mutableListOf() }.add(cleanLine)
                        }
                    }
                }
            }

        val topics = parsed.entries
            .filter { it.key.isNotBlank() }
            .map { (name, patterns) ->
                LearnedTopic(
                    name = name,
                    patterns = patterns.distinct(),
                    hitCount = 0,
                    fromFile = true,
                )
            }
        return ImportedGuidePack(
            packName = fallbackTitle,
            topics = topics,
        )
    }

    private fun parseJsonPack(text: String, fallbackTitle: String): ImportedGuidePack? {
        if (!text.startsWith("[") && !text.startsWith("{")) return null
        return try {
            val parsed = SimpleJsonParser(text).parseValue()
            when (parsed) {
                is List<*> -> ImportedGuidePack(
                    packName = fallbackTitle,
                    topics = parseJsonList(parsed),
                )

                is Map<*, *> -> {
                    val packName = listOf("packName", "guideName", "name", "title", "domain")
                        .firstNotNullOfOrNull { k -> parsed[k]?.toString()?.trim()?.takeIf { it.isNotEmpty() } }
                        ?: fallbackTitle
                    val instruction = listOf("systemInstruction", "instruction", "instructions", "prompt", "context")
                        .firstNotNullOfOrNull { k -> parsed[k]?.toString()?.trim()?.takeIf { it.isNotEmpty() } }
                        .orEmpty()
                    val nestedList = (parsed["types"] ?: parsed["topics"] ?: parsed["categories"] ?: parsed["questions"] ?: parsed["items"]) as? List<*>
                    val topics = if (nestedList != null) {
                        parseJsonList(nestedList)
                    } else {
                        val reserved = setOf("packName", "guideName", "name", "title", "domain", "systemInstruction", "instruction", "instructions", "prompt", "context")
                        parsed.entries.mapNotNull { (k, v) ->
                            val key = k?.toString()?.trim().orEmpty()
                            if (key.isEmpty() || key in reserved) null
                            else LearnedTopic(name = key, patterns = extractPatterns(v), fromFile = true)
                        }
                    }
                    ImportedGuidePack(
                        packName = packName,
                        systemInstruction = instruction,
                        topics = topics,
                    )
                }

                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseJsonList(items: List<*>): List<LearnedTopic> {
        return items.mapNotNull { item ->
            when (item) {
                is Map<*, *> -> {
                    val name = listOf("name", "topic", "type", "title")
                        .firstNotNullOfOrNull { key -> item[key]?.toString()?.trim()?.takeIf { it.isNotEmpty() } }
                        ?: return@mapNotNull null
                    val rawPatterns = item["patterns"] ?: item["examples"] ?: item["how_asked"] ?: item["questions"]
                    val description = listOf("rule", "description", "instructions", "hint")
                        .firstNotNullOfOrNull { key -> item[key]?.toString()?.trim()?.takeIf { it.isNotEmpty() } }
                        .orEmpty()
                    val answerFormat = listOf("answerFormat", "answer_format", "format")
                        .firstNotNullOfOrNull { key -> item[key]?.toString()?.trim()?.takeIf { it.isNotEmpty() } }
                        .orEmpty()
                    val letterRule = listOf("letterRule", "letter_rule", "validator")
                        .firstNotNullOfOrNull { key -> item[key]?.toString()?.trim()?.takeIf { it.isNotEmpty() } }
                        .orEmpty()
                    val combinedPatterns = buildList {
                        addAll(extractPatterns(rawPatterns))
                        if (description.isNotEmpty() && isEmpty()) {
                            add(description)
                        }
                    }
                    LearnedTopic(
                        name = name,
                        patterns = combinedPatterns.distinct(),
                        fromFile = true,
                        description = description,
                        answerFormat = answerFormat,
                        letterRule = letterRule,
                    )
                }

                is String -> item.trim().takeIf { it.isNotEmpty() }?.let { LearnedTopic(name = it, fromFile = true) }
                else -> null
            }
        }
    }

    private fun extractPatterns(value: Any?): List<String> {
        return when (value) {
            is List<*> -> value.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }.distinct()
            is String -> value.split(';', '،', '\n', '|').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            else -> emptyList()
        }
    }

    private class SimpleJsonParser(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                else -> parseNumberOrToken()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++
            val map = linkedMapOf<String, Any?>()
            skipWhitespace()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (pos < src.length) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                if (pos < src.length && src[pos] == ':') pos++
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else {
                    if (pos < src.length && src[pos] == '}') pos++
                    break
                }
            }
            return map
        }

        private fun parseArray(): List<Any?> {
            pos++
            val list = mutableListOf<Any?>()
            skipWhitespace()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                list.add(parseValue())
                skipWhitespace()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else {
                    if (pos < src.length && src[pos] == ']') pos++
                    break
                }
            }
            return list
        }

        private fun parseString(): String {
            if (src[pos] != '"') error("Expected string")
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
                            'u' -> {
                                if (pos + 4 <= src.length) {
                                    val hex = src.substring(pos, pos + 4)
                                    sb.append(hex.toInt(16).toChar())
                                    pos += 4
                                }
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun parseBoolean(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4; true
            } else {
                pos += 5; false
            }
        }

        private fun parseNull(): Any? {
            pos += 4
            return null
        }

        private fun parseNumberOrToken(): String {
            val start = pos
            while (pos < src.length && src[pos] !in charArrayOf(',', '}', ']', ' ', '\n', '\r', '\t')) {
                pos++
            }
            return src.substring(start, pos)
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }
}
