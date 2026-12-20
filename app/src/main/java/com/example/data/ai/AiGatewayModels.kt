package com.example.data.ai

import com.example.domain.model.AiProvider
import com.example.domain.model.ArabicLetterRuleMatcher
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.AiRequestConfig
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONObject

sealed interface QueryPayload {
    data class Audio(val bytes: ByteArray) : QueryPayload
    data class Image(val bytes: ByteArray) : QueryPayload
    data class MultiModal(
        val images: List<ByteArray> = emptyList(),
        val audioBytes: ByteArray? = null,
    ) : QueryPayload
    data class Text(val spokenText: String) : QueryPayload
}

interface AiProviderClient {
    suspend fun generate(
        payload: QueryPayload,
        promptText: String,
        config: AiRequestConfig,
        startMs: Long,
        useCorrectionSchema: Boolean = false,
        onPartialText: ((String) -> Unit)? = null,
    ): VoiceQueryResult

    suspend fun fetchModels(
        provider: AiProvider,
        apiKey: String,
        customBaseUrl: String = "",
    ): Result<List<String>>
}

object AiResponseParser {
    val JSON_MEDIA_TYPE = "application/json; charset=UTF-8".toMediaType()
    const val MIME_AUDIO_M4A = "audio/m4a"
    const val MIME_IMAGE_JPEG = "image/jpeg"

    data class ParsedResponse(
        val heard: String,
        val topic: String,
        val check: String,
        val answer: String,
        val alternatives: List<String>,
    )

    fun toVoiceQueryResult(rawText: String, elapsedMs: Long, modelUsed: String = ""): VoiceQueryResult {
        if (rawText.isBlank()) {
            return VoiceQueryResult(
                answer = "لم يتم استلام إجابة",
                topic = "عام",
                elapsedMs = elapsedMs,
                isError = true,
                modelUsed = modelUsed,
            )
        }
        val parsed = parseStructuredResult(rawText)
        return if (parsed.answer.isBlank()) {
            VoiceQueryResult(
                answer = "لم يتم استلام إجابة",
                topic = parsed.topic,
                heard = parsed.heard,
                check = parsed.check,
                alternatives = parsed.alternatives,
                elapsedMs = elapsedMs,
                isError = true,
                modelUsed = modelUsed,
            )
        } else {
            VoiceQueryResult(
                answer = parsed.answer,
                topic = ArabicLetterRuleMatcher.normalizeTopicName(parsed.topic),
                questionPattern = "",
                heard = parsed.heard,
                check = parsed.check,
                alternatives = parsed.alternatives,
                elapsedMs = elapsedMs,
                isError = false,
                modelUsed = modelUsed,
            )
        }
    }

    /**
     * Extracts the earliest displayable answer text (or first non-empty line) while a JSON or plain-text
     * response is still streaming, so the overlay updates immediately on the first chunk.
     */
    fun extractPartialAnswer(rawSoFar: String): String {
        val cleaned = rawSoFar
            .replace(Regex("```json\\s*", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trimStart()
        if (cleaned.isEmpty()) return ""

        val answerKeyIdx = cleaned.indexOf("\"answer\"")
        if (answerKeyIdx >= 0) {
            val colonIdx = cleaned.indexOf(':', answerKeyIdx + 8)
            if (colonIdx < 0) return ""
            val quoteStart = cleaned.indexOf('"', colonIdx + 1)
            if (quoteStart < 0) return ""
            val sb = StringBuilder()
            var i = quoteStart + 1
            while (i < cleaned.length) {
                val ch = cleaned[i]
                if (ch == '\\' && i + 1 < cleaned.length) {
                    val next = cleaned[i + 1]
                    when (next) {
                        'n', 'r' -> break
                        '"', '\\', '/' -> sb.append(next)
                        else -> sb.append(next)
                    }
                    i += 2
                    continue
                }
                if (ch == '"' || ch == '\n' || ch == '\r') break
                sb.append(ch)
                i++
            }
            return stripCitations(sb.toString()).trim()
        }

        if (cleaned.startsWith("{")) return ""
        return stripCitations(
            cleaned.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
        )
    }

    fun parseStructuredResult(rawText: String): ParsedResponse {
        val cleaned = rawText
            .replace(Regex("```json\\s*", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trim()

        val candidates = extractBalancedJsonObjects(cleaned)
        for (jsonSlice in candidates.asReversed()) {
            try {
                val obj = JSONObject(jsonSlice)
                val heard = obj.optString("heard", "").trim()
                val topic = obj.optString("topic", "عام").trim().ifEmpty { "عام" }
                val check = obj.optString("check", "").trim()
                val answer = stripCitations(obj.optString("answer", "")).trim()
                val altArray = obj.optJSONArray("alternatives")
                val alternatives = buildList {
                    if (altArray != null) {
                        for (i in 0 until altArray.length()) {
                            val alt = stripCitations(altArray.optString(i, "")).trim()
                            if (alt.isNotEmpty() && alt != answer && alt !in this) add(alt)
                        }
                    }
                }
                if (answer.isNotEmpty()) {
                    return ParsedResponse(
                        heard = heard,
                        topic = ArabicLetterRuleMatcher.normalizeTopicName(topic),
                        check = check,
                        answer = answer,
                        alternatives = alternatives,
                    )
                }
            } catch (_: Exception) {
                // Continue scanning slices
            }
        }

        val regexAnswer = Regex("\"answer\"\\s*:\\s*\"([^\"]+)\"").find(cleaned)?.groupValues?.getOrNull(1)?.trim()
        if (!regexAnswer.isNullOrEmpty()) {
            val regexHeard = Regex("\"heard\"\\s*:\\s*\"([^\"]*)\"").find(cleaned)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val regexTopic = Regex("\"topic\"\\s*:\\s*\"([^\"]*)\"").find(cleaned)?.groupValues?.getOrNull(1)?.trim().orEmpty().ifEmpty { "عام" }
            val regexCheck = Regex("\"check\"\\s*:\\s*\"([^\"]*)\"").find(cleaned)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            return ParsedResponse(
                heard = regexHeard,
                topic = ArabicLetterRuleMatcher.normalizeTopicName(regexTopic),
                check = regexCheck,
                answer = stripCitations(regexAnswer).trim(),
                alternatives = emptyList(),
            )
        }

        return ParsedResponse(
            heard = "",
            topic = "عام",
            check = "",
            answer = stripCitations(cleaned).trim(),
            alternatives = emptyList(),
        )
    }

    private fun extractBalancedJsonObjects(text: String): List<String> {
        val results = mutableListOf<String>()
        var depth = 0
        var inString = false
        var escaped = false
        var startIdx = -1

        for (i in text.indices) {
            val ch = text[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (inString) continue
            if (ch == '{') {
                if (depth == 0) startIdx = i
                depth++
            } else if (ch == '}' && depth > 0) {
                depth--
                if (depth == 0 && startIdx != -1) {
                    results.add(text.substring(startIdx, i + 1))
                    startIdx = -1
                }
            }
        }
        return results
    }

    private fun stripCitations(value: String): String {
        return value.replace(Regex("\\s*\\[\\d+(?:\\s*,\\s*\\d+)*\\]"), "")
    }
}
