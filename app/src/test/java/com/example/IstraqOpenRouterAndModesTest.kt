package com.example

import com.example.data.ai.AiProviderClient
import com.example.data.ai.GatewayRouter
import com.example.data.ai.OpenAiCompatibleClient
import com.example.data.ai.QueryPayload
import com.example.data.ai.SpeechToTextEngine
import com.example.domain.model.AiProvider
import com.example.domain.model.RiddleMatchResult
import com.example.domain.model.RiddleRulesProvider
import com.example.domain.model.ScreenCaptureMode
import com.example.domain.model.UserErrorSanitizer
import com.example.domain.model.VoiceInputMode
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.AiRequestConfig
import com.example.domain.usecase.ArabicLetterValidator
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IstraqOpenRouterAndModesTest {

    @Test
    fun providers_openRouterIsDefaultWithValidHttpsKeyUrls() {
        assertEquals(AiProvider.OPENROUTER, AiProvider.fromPref(null))
        assertEquals(AiProvider.OPENROUTER, AiProvider.fromPref(""))
        assertEquals(AiProvider.OPENROUTER, AiProvider.fromPref("UNKNOWN_PROVIDER"))
        assertEquals(AiProvider.GEMINI, AiProvider.fromPref("GEMINI"))
        assertEquals(ScreenCaptureMode.MEDIA_PROJECTION_SINGLE_FRAME, ScreenCaptureMode.fromPref("ACCESSIBILITY_FIRST"))
        assertEquals(ScreenCaptureMode.MEDIA_PROJECTION_SINGLE_FRAME, ScreenCaptureMode.fromPref(null))

        val requiredUrlProviders = listOf(
            AiProvider.OPENROUTER,
            AiProvider.GEMINI,
            AiProvider.GROQ,
            AiProvider.OPENAI,
            AiProvider.ANTHROPIC,
        )
        requiredUrlProviders.forEach { provider ->
            assertTrue(
                "Expected https:// apiKeyUrl for $provider",
                provider.apiKeyUrl.startsWith("https://"),
            )
        }
        assertEquals("", AiProvider.CUSTOM.apiKeyUrl)
        assertEquals("", AiProvider.OPENROUTER.defaultModel)
        assertTrue(AiProvider.OPENROUTER.suggestedModels.isEmpty())
    }

    @Test
    fun userErrorSanitizer_returnsClearArabicMessagesForHttp401_402_403_404() {
        val err401 = UserErrorSanitizer.fromHttpFailure(401, "unauthorized", "OpenRouter", "x:free")
        val err402 = UserErrorSanitizer.fromHttpFailure(402, "insufficient credits", "OpenRouter", "paid/model")
        val err403 = UserErrorSanitizer.fromHttpFailure(403, "forbidden", "OpenRouter", "x:free")
        val err404 = UserErrorSanitizer.fromHttpFailure(404, "not found", "OpenRouter", "missing/model")

        assertTrue(err401.userMessage.contains("401"))
        assertTrue(err402.userMessage.contains("402"))
        assertTrue(err402.userMessage.contains(":free"))
        assertTrue(err403.userMessage.contains("403"))
        assertTrue(err404.userMessage.contains("404"))
    }

    @Test
    fun openAiCompatibleClient_openRouterSortsFreeFirstSendsHeadersAndRejectsBlankModel() = runTest {
        var capturedReferer: String? = null
        var capturedTitle: String? = null
        var capturedUrl = ""
        val modelsJson = """
            {
              "data": [
                {"id": "openai/gpt-4o-mini"},
                {"id": "meta-llama/llama-3.3-70b-instruct:free"},
                {"id": "anthropic/claude-sonnet-4"},
                {"id": "google/gemma-3-27b-it:free"}
              ]
            }
        """.trimIndent()

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                capturedUrl = req.url.toString()
                capturedReferer = req.header("HTTP-Referer")
                capturedTitle = req.header("X-Title")
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(modelsJson.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val client = OpenAiCompatibleClient(fakeClient)
        val fetched = client.fetchModels(AiProvider.OPENROUTER, apiKey = "sk-or-test", customBaseUrl = "").getOrThrow()
        assertEquals("https://openrouter.ai/api/v1/models", capturedUrl)
        assertEquals("https://istraq.app", capturedReferer)
        assertEquals("Istraq Assistant", capturedTitle)
        assertEquals(
            listOf(
                "meta-llama/llama-3.3-70b-instruct:free",
                "google/gemma-3-27b-it:free",
                "openai/gpt-4o-mini",
                "anthropic/claude-sonnet-4",
            ),
            fetched,
        )

        val blankResult = client.generate(
            payload = QueryPayload.Text("سؤال"),
            promptText = "سؤال",
            config = AiRequestConfig(
                provider = AiProvider.OPENROUTER,
                apiKey = "sk-or-test",
                modelName = "   ",
            ),
            startMs = 0L,
        )
        assertTrue(blankResult.isError)
        assertTrue(blankResult.answer.contains("OpenRouter"))
    }

    @Test
    fun gatewayRouter_askFromAudioRematchesBahrHarbRulesFromTranscriptOnly() = runTest {
        var capturedSystemInstruction = ""
        val diagnosticLogs = mutableListOf<String>()

        val fakeProvider = object : AiProviderClient {
            override suspend fun generate(
                payload: QueryPayload,
                promptText: String,
                config: AiRequestConfig,
                startMs: Long,
                useCorrectionSchema: Boolean,
                onPartialText: ((String) -> Unit)?,
            ): VoiceQueryResult {
                capturedSystemInstruction = config.systemInstruction
                return VoiceQueryResult(
                    answer = "جواب تجريبي",
                    topic = "ألغاز",
                    elapsedMs = 25L,
                    isError = false,
                    modelUsed = "test:free",
                )
            }

            override suspend fun fetchModels(provider: AiProvider, apiKey: String, customBaseUrl: String) =
                Result.success(emptyList<String>())
        }

        val fakeStt = object : SpeechToTextEngine {
            override suspend fun transcribe(
                audioBytes: ByteArray,
                config: AiRequestConfig,
                vocabularyHint: String,
            ): Result<String> = Result.success("لغز بحر حرب سفينة رمل")
        }

        val fakeRiddleRules = object : RiddleRulesProvider {
            override fun buildCompactHint(queryText: String): String = matchWithDiagnostics(queryText).hint

            override fun matchWithDiagnostics(queryText: String): RiddleMatchResult {
                return if (queryText.contains("بحر حرب")) {
                    RiddleMatchResult(
                        hint = "[قاعدة بحر حرب فقط]: احذف الحرف الأول وبدّل المعنى.",
                        matchedTypeName = "بحر حرب",
                        status = RiddleMatchResult.STATUS_MATCHED,
                        matchedFileName = "riddles_bahr_harb.json",
                    )
                } else {
                    RiddleMatchResult(
                        hint = "[كتالوج عام يحتوي كل الأنواع الأخرى مثل مرايا مبهم]: غير مطلوب.",
                        matchedTypeName = "كتالوج عام",
                        status = RiddleMatchResult.STATUS_FALLBACK_CATALOG,
                        matchedFileName = "riddles_reference.json",
                    )
                }
            }
        }

        val router = GatewayRouter(
            geminiClient = fakeProvider,
            openAiClient = fakeProvider,
            anthropicClient = fakeProvider,
            sttEngine = fakeStt,
            letterValidator = ArabicLetterValidator(),
            riddleRulesProvider = fakeRiddleRules,
            onDiagnosticLog = { diagnosticLogs.add(it) },
        )

        val preSttFallback = fakeRiddleRules.matchWithDiagnostics("")
        val result = router.askFromAudio(
            audioBytes = byteArrayOf(1, 2, 3, 4),
            contextHint = "",
            config = AiRequestConfig(
                provider = AiProvider.OPENROUTER,
                apiKey = "sk-or-test",
                modelName = "meta-llama/llama-3.3-70b-instruct:free",
                voiceInputMode = VoiceInputMode.STT_FIRST,
                riddlesModeEnabled = true,
                matchedRiddleType = preSttFallback.matchedTypeName,
                matchedRiddleFile = preSttFallback.matchedFileName,
                riddleHint = preSttFallback.hint,
                multiAnswerModeEnabled = true,
            ),
        )

        assertFalse(result.isError)
        assertEquals("لغز بحر حرب سفينة رمل", result.heard)
        assertTrue(
            "Expected بحر حرب instructions in systemInstruction",
            capturedSystemInstruction.contains("قاعدة بحر حرب فقط"),
        )
        assertFalse(
            "Unrelated fallback catalog rules must NOT leak after transcript rematch",
            capturedSystemInstruction.contains("مرايا مبهم"),
        )
        assertTrue(
            "Expected multi-answer instruction when multiAnswerModeEnabled = true",
            capturedSystemInstruction.contains("وضع الأجوبة المتعددة مفعّل"),
        )
        assertTrue(diagnosticLogs.any { it.contains("match=بحر حرب") && it.contains("multi=true") })
    }

    @Test
    fun gatewayRouter_omitsMultiAnswerInstructionWhenDisabled() {
        val router = GatewayRouter(
            geminiClient = noopClient,
            openAiClient = noopClient,
            anthropicClient = noopClient,
            sttEngine = object : SpeechToTextEngine {
                override suspend fun transcribe(
                    audioBytes: ByteArray,
                    config: AiRequestConfig,
                    vocabularyHint: String,
                ) = Result.success("")
            },
            letterValidator = ArabicLetterValidator(),
        )
        val sys = router.buildSystemInstruction(
            contextHint = "",
            config = AiRequestConfig(
                provider = AiProvider.OPENROUTER,
                multiAnswerModeEnabled = false,
            ),
            isVision = false,
        )
        assertFalse(sys.contains("وضع الأجوبة المتعددة مفعّل"))
    }

    private val noopClient = object : AiProviderClient {
        override suspend fun generate(
            payload: QueryPayload,
            promptText: String,
            config: AiRequestConfig,
            startMs: Long,
            useCorrectionSchema: Boolean,
            onPartialText: ((String) -> Unit)?,
        ) = VoiceQueryResult(answer = "ok", topic = "عام", elapsedMs = 1L, isError = false)

        override suspend fun fetchModels(provider: AiProvider, apiKey: String, customBaseUrl: String) =
            Result.success(emptyList<String>())
    }
}
