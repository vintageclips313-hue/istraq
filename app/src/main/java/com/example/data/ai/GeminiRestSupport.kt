package com.example.data.ai

import com.example.domain.security.SecurityRedactor
import org.json.JSONObject

/**
 * Pure REST JSON parsing and HTTP error classification helpers for [GeminiClient].
 */
internal object GeminiRestSupport {

    data class RestChunkExtract(
        val text: String = "",
        val diagnosticNote: String = "",
        val embeddedError: String = "",
        val embeddedErrorCode: Int = 0,
    )

    val SEARCH_TOOL_ERROR_PHRASES = listOf(
        "google_search",
        "googlesearch",
        "grounding",
        "search tool",
        "tool not supported",
        "unsupported",
    )

    fun extractTextFromGeminiRest(responseJson: String): RestChunkExtract {
        return try {
            val root = JSONObject(responseJson)
            val errObj = root.optJSONObject("error")
            if (errObj != null) {
                val errCode = errObj.optInt("code", 0)
                val errMsg = errObj.optString("message", errObj.toString()).trim()
                return RestChunkExtract(
                    embeddedError = if (errCode > 0) "HTTP $errCode: $errMsg" else errMsg,
                    embeddedErrorCode = errCode,
                )
            }
            val candidates = root.optJSONArray("candidates")
                ?: return RestChunkExtract(diagnosticNote = "no_candidates")
            if (candidates.length() == 0) {
                return RestChunkExtract(diagnosticNote = "empty_candidates")
            }
            val first = candidates.optJSONObject(0) ?: return RestChunkExtract(diagnosticNote = "null_candidate")
            val finishReason = first.optString("finishReason", "").trim()
            val content = first.optJSONObject("content")
            val parts = content?.optJSONArray("parts")
            val text = if (parts == null) {
                ""
            } else {
                buildString {
                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        if (part.optBoolean("thought", false)) continue
                        val partText = part.optString("text", "")
                        if (partText.isNotEmpty()) append(partText)
                    }
                }
            }
            val note = if (finishReason.isNotEmpty() && finishReason != "STOP") "finish=$finishReason" else ""
            RestChunkExtract(text = text, diagnosticNote = note)
        } catch (e: Exception) {
            RestChunkExtract(diagnosticNote = "json_parse:${e::class.java.simpleName}:${e.message.orEmpty().take(60)}")
        }
    }

    fun extractApiErrorMessage(responseBody: String): String {
        val clean = responseBody.trim()
        if (clean.isEmpty()) return ""
        val extracted = runCatching {
            val err = JSONObject(clean).optJSONObject("error")
            err?.optString("message", "")?.trim().orEmpty().ifBlank { clean.take(120) }
        }.getOrDefault(clean.take(120))
        return SecurityRedactor.truncateAndRedact(extracted, 120)
    }

    fun isSearchToolOnlyHttpFailure(code: Int, responseBody: String): Boolean {
        if (code != 400 && code != 404) return false
        val lower = responseBody.lowercase()
        return SEARCH_TOOL_ERROR_PHRASES.any { it in lower }
    }

    fun isNonTransientClientError(t: Throwable): Boolean {
        val msg = t.message.orEmpty().lowercase()
        return "401" in msg || "403" in msg || "api_key" in msg || "unknownhost" in msg
    }
}
