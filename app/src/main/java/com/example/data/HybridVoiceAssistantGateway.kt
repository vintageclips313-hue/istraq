package com.example.data

import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.example.domain.model.PreferencesSnapshot
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.VoiceAssistantGateway
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class HybridVoiceAssistantGateway : VoiceAssistantGateway {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private val answerSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "topic" to Schema.string(
                    description = "اسم نوع أو مجال السؤال المستنتج مباشرة من السؤال أو من الأنواع المتعلمة"
                ),
                "pattern" to Schema.string(
                    description = "وصف مختصر جداً لصيغة طرح السؤال في 2 إلى 5 كلمات"
                ),
                "answer" to Schema.string(
                    description = "الإجابة فقط بأقل كلمات ممكنة دون نقطة في النهاية"
                ),
            )
        )
    }

    private val fastFallbackModel by lazy {
        buildFirebaseModel(PreferencesSnapshot.DEFAULT_MODEL)
    }

    override suspend fun askFromAudio(
        audioBytes: ByteArray,
        modelName: String,
        contextHint: String,
        customApiKey: String,
    ): VoiceQueryResult = withContext(Dispatchers.IO) {
        val startMs = SystemClock.elapsedRealtime()
        val effectiveModel = modelName.trim().ifEmpty { PreferencesSnapshot.DEFAULT_MODEL }
        val promptText = buildPromptText(contextHint)
        val trimmedKey = customApiKey.trim()

        return@withContext if (trimmedKey.isNotEmpty()) {
            askViaCustomRestApi(audioBytes, promptText, trimmedKey, effectiveModel, startMs)
        } else {
            askViaFirebaseAiLogic(audioBytes, promptText, effectiveModel, startMs)
        }
    }

    private fun resolveThinkingLevel(modelName: String): ThinkingLevel {
        return if ("flash-lite" in modelName.lowercase()) ThinkingLevel.MINIMAL else ThinkingLevel.LOW
    }

    private fun resolveThinkingLevelString(modelName: String): String {
        return if ("flash-lite" in modelName.lowercase()) "minimal" else "low"
    }

    private fun buildFirebaseModel(modelName: String): GenerativeModel {
        val level = resolveThinkingLevel(modelName)
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = answerSchema
                maxOutputTokens = 512
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )
    }

    private fun buildPromptText(contextHint: String): String {
        return buildString {
            appendLine("استمع إلى السؤال الصوتي بدقة، واستنتج نوع السؤال وصيغته، ثم قدّم الإجابة فقط بأقل كلمات ممكنة دون نقطة في النهاية.")
            appendLine("أجب بصيغة JSON فقط بهذا الشكل:")
            appendLine("{\"topic\":\"اسم نوع السؤال المستنتج\",\"pattern\":\"صيغة السؤال باختصار\",\"answer\":\"الإجابة بأقل كلمات ممكنة\"}")
            if (contextHint.isNotBlank()) {
                appendLine()
                append(contextHint.trim())
            }
        }
    }

    private suspend fun askViaFirebaseAiLogic(
        audioBytes: ByteArray,
        promptText: String,
        modelName: String,
        startMs: Long,
    ): VoiceQueryResult {
        val inputContent = content {
            inlineData(audioBytes, MIME_AUDIO_MP4)
            text(promptText)
        }
        val primary = if (modelName == PreferencesSnapshot.DEFAULT_MODEL) {
            fastFallbackModel
        } else {
            buildFirebaseModel(modelName)
        }

        return try {
            val rawJson = runFirebaseWithFallback(
                primary = primary,
                fallback = if (modelName == PreferencesSnapshot.DEFAULT_MODEL) null else fastFallbackModel,
            ) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(inputContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }

            val elapsed = SystemClock.elapsedRealtime() - startMs
            if (rawJson.isBlank()) {
                VoiceQueryResult("لم يتم استلام إجابة", "عام", "", elapsed, isError = true)
            } else {
                val parsed = parseStructuredResult(rawJson)
                if (parsed.answer.isBlank()) {
                    VoiceQueryResult("لم يتم استلام إجابة", "عام", "", elapsed, isError = true)
                } else {
                    VoiceQueryResult(
                        answer = parsed.answer,
                        topic = parsed.topic,
                        questionPattern = parsed.pattern,
                        elapsedMs = elapsed,
                        isError = false,
                    )
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Firebase AI request timed out", e)
            VoiceQueryResult("انتهت مهلة الاتصال، حاول مجدداً", "عام", "", SystemClock.elapsedRealtime() - startMs, isError = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI Logic error", e)
            val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "تعذر الاتصال بنموذج الذكاء الاصطناعي"
            VoiceQueryResult(msg, "عام", "", SystemClock.elapsedRealtime() - startMs, isError = true)
        }
    }

    private suspend fun <T> runFirebaseWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel?,
        block: suspend (GenerativeModel) -> T,
    ): T {
        val primaryTimeout = if (fallback == null) 30_000L else PRIMARY_TIMEOUT_MS
        try {
            return withTimeout(primaryTimeout) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (fallback == null) throw e
            Log.w(TAG, "Primary model timed out; failing over to fast fallback", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (fallback == null || !isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private fun askViaCustomRestApi(
        audioBytes: ByteArray,
        promptText: String,
        apiKey: String,
        modelName: String,
        startMs: Long,
    ): VoiceQueryResult {
        return try {
            val base64Audio = Base64.encodeToString(audioBytes, Base64.NO_WRAP)
            val payload = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().apply {
                            put(
                                "parts",
                                JSONArray()
                                    .put(
                                        JSONObject().apply {
                                            put(
                                                "inline_data",
                                                JSONObject().apply {
                                                    put("mime_type", MIME_AUDIO_MP4)
                                                    put("data", base64Audio)
                                                }
                                            )
                                        }
                                    )
                                    .put(JSONObject().apply { put("text", promptText) })
                            )
                        }
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put(
                            "thinkingConfig",
                            JSONObject().apply {
                                put("thinkingLevel", resolveThinkingLevelString(modelName))
                            }
                        )
                        put("maxOutputTokens", 256)
                    }
                )
            }

            val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$apiKey"
            val request = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .header("Content-Type", "application/json; charset=UTF-8")
                .header("Connection", "close")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val elapsed = SystemClock.elapsedRealtime() - startMs
                val responseBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    Log.e(TAG, "Custom API HTTP ${response.code}: $responseBody")
                    return VoiceQueryResult("خطأ من الخادم (${response.code})", "عام", "", elapsed, isError = true)
                }
                val text = extractTextFromRestResponse(responseBody)
                if (text.isBlank()) {
                    return VoiceQueryResult("لم يتم استلام إجابة", "عام", "", elapsed, isError = true)
                }
                val parsed = parseStructuredResult(text)
                if (parsed.answer.isBlank()) {
                    VoiceQueryResult("لم يتم استلام إجابة", "عام", "", elapsed, isError = true)
                } else {
                    VoiceQueryResult(
                        answer = parsed.answer,
                        topic = parsed.topic,
                        questionPattern = parsed.pattern,
                        elapsedMs = elapsed,
                        isError = false,
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Custom API request failed", e)
            val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "فشل الاتصال بالخادم"
            VoiceQueryResult(msg, "عام", "", SystemClock.elapsedRealtime() - startMs, isError = true)
        }
    }

    private fun extractTextFromRestResponse(responseJson: String): String {
        return try {
            val root = JSONObject(responseJson)
            val candidates = root.optJSONArray("candidates") ?: return ""
            if (candidates.length() == 0) return ""
            val content = candidates.optJSONObject(0)?.optJSONObject("content") ?: return ""
            val parts = content.optJSONArray("parts") ?: return ""
            buildString {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    if (part.optBoolean("thought", false)) continue
                    val partText = part.optString("text", "")
                    if (partText.isNotBlank()) append(partText)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse REST candidates", e)
            ""
        }
    }

    private data class ParsedResponse(val topic: String, val pattern: String, val answer: String)

    private fun parseStructuredResult(rawText: String): ParsedResponse {
        val cleaned = rawText
            .replace(Regex("```json\\s*", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start != -1 && end > start) {
            val jsonSlice = cleaned.substring(start, end + 1)
            try {
                val obj = JSONObject(jsonSlice)
                val topic = obj.optString("topic", "عام").trim().ifEmpty { "عام" }
                val pattern = obj.optString("pattern", "").trim()
                val answer = obj.optString("answer", "").trim()
                if (answer.isNotEmpty()) return ParsedResponse(topic, pattern, answer)
            } catch (_: Exception) {
                // Fall back to raw text
            }
        }
        return ParsedResponse("عام", "", cleaned)
    }

    companion object {
        private const val TAG = "HybridVoiceGateway"
        private const val MIME_AUDIO_MP4 = "audio/mp4"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private val JSON_MEDIA_TYPE = "application/json; charset=UTF-8".toMediaType()
        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable", "overloaded", "high demand", "resource exhausted",
            "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded",
        )
    }
}
