package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.PreferencesRepositoryImpl
import com.example.data.WhisperSttClient
import com.example.data.ai.AiProviderClient
import com.example.data.ai.GatewayRouter
import com.example.data.ai.GeminiClient
import com.example.data.ai.QueryPayload
import com.example.data.ai.SpeechToTextEngine
import com.example.data.ai.WhisperAndGeminiSttEngine
import com.example.domain.model.AiProvider
import com.example.domain.model.VoiceQueryResult
import com.example.domain.repository.AiRequestConfig
import com.example.domain.usecase.ArabicLetterValidator
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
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
class GeminiLiveModelsAndPersistenceTest {

    private fun mockHttpClient(handler: (Interceptor.Chain) -> Response): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor { chain -> handler(chain) }
            .build()
    }

    private fun jsonResponse(chain: Interceptor.Chain, code: Int, body: String): Response {
        return Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }

    @Test
    fun fetchModels_failsOnEmptyKeyWithoutHttpCalls() = runTest {
        var calls = 0
        val client = GeminiClient(
            httpClient = mockHttpClient { chain ->
                calls++
                jsonResponse(chain, 200, """{"models":[]}""")
            }
        )
        val result = client.fetchModels(AiProvider.GEMINI, apiKey = "   ", customBaseUrl = "")
        assertTrue(result.isFailure)
        assertEquals(0, calls)
    }

    @Test
    fun fetchModels_paginatesFiltersGenerateContentSortsAndNeverMixesHardcoded() = runTest {
        val hitUrls = mutableListOf<String>()
        val client = GeminiClient(
            httpClient = mockHttpClient { chain ->
                val url = chain.request().url.toString()
                hitUrls.add(url)
                if (url.contains("pageToken=page2")) {
                    jsonResponse(
                        chain,
                        200,
                        """
                        {
                          "models": [
                            { "name": "models/gemini-live-a", "supportedGenerationMethods": ["generateContent"] },
                            { "name": "models/gemini-live-dup", "supportedGenerationMethods": ["generateContent", "countTokens"] }
                          ]
                        }
                        """.trimIndent(),
                    )
                } else {
                    jsonResponse(
                        chain,
                        200,
                        """
                        {
                          "models": [
                            { "name": "models/gemini-live-dup", "supportedGenerationMethods": ["generateContent"] },
                            { "name": "models/text-embedding-004", "supportedGenerationMethods": ["embedContent"] },
                            { "name": "models/gemini-live-z", "supportedGenerationMethods": ["generateContent"] }
                          ],
                          "nextPageToken": "page2"
                        }
                        """.trimIndent(),
                    )
                }
            }
        )

        val models = client.fetchModels(AiProvider.GEMINI, apiKey = "test-key", customBaseUrl = "").getOrThrow()
        assertEquals(2, hitUrls.size)
        assertTrue(hitUrls[0].contains("pageSize=100"))
        assertTrue(hitUrls[1].contains("pageToken=page2"))
        assertEquals(listOf("gemini-live-a", "gemini-live-dup", "gemini-live-z"), models)
        assertFalse(models.contains("text-embedding-004"))
        assertFalse(models.contains("gemini-2.5-flash"))
    }

    @Test
    fun fetchModels_failsCleanlyOnHttp401Http500AndEmptyFilteredList() = runTest {
        for (status in listOf(401, 500)) {
            val client = GeminiClient(
                httpClient = mockHttpClient { chain ->
                    jsonResponse(chain, status, """{"error":{"message":"failure $status"}}""")
                }
            )
            val res = client.fetchModels(AiProvider.GEMINI, apiKey = "k", customBaseUrl = "")
            assertTrue("Expected failure on HTTP $status", res.isFailure)
            assertTrue(res.exceptionOrNull()?.message.orEmpty().contains("$status"))
        }

        val emptyFilteredClient = GeminiClient(
            httpClient = mockHttpClient { chain ->
                jsonResponse(
                    chain,
                    200,
                    """{"models":[{"name":"models/embed-only","supportedGenerationMethods":["embedContent"]}]}""",
                )
            }
        )
        assertTrue(emptyFilteredClient.fetchModels(AiProvider.GEMINI, apiKey = "k", customBaseUrl = "").isFailure)
    }

    @Test
    fun generate_failsOnBlankModelWithoutHttpCall() = runTest {
        var calls = 0
        val client = GeminiClient(
            httpClient = mockHttpClient { chain ->
                calls++
                jsonResponse(chain, 200, "{}")
            }
        )
        val res = client.generate(
            payload = QueryPayload.Text("مرحبا"),
            promptText = "مرحبا",
            config = AiRequestConfig(provider = AiProvider.GEMINI, apiKey = "test-key", modelName = "  "),
            startMs = 0L,
            useCorrectionSchema = false,
            onPartialText = null,
        )
        assertTrue(res.isError)
        assertEquals("", res.modelUsed)
        assertEquals(0, calls)
    }

    @Test
    fun generate_neverFallsBackToAnotherModelOnHttp404429500503() = runTest {
        val chosenModel = "gemini-user-chosen-model"
        for (code in listOf(404, 429, 500, 503)) {
            val hitUrls = mutableListOf<String>()
            val client = GeminiClient(
                httpClient = mockHttpClient { chain ->
                    hitUrls.add(chain.request().url.toString())
                    jsonResponse(chain, code, """{"error":{"message":"simulated error $code"}}""")
                }
            )
            val res = client.generate(
                payload = QueryPayload.Text("سؤال"),
                promptText = "سؤال",
                config = AiRequestConfig(
                    provider = AiProvider.GEMINI,
                    apiKey = "test-key",
                    modelName = chosenModel,
                    useGoogleSearch = false,
                ),
                startMs = 0L,
                useCorrectionSchema = false,
                onPartialText = null,
            )
            assertTrue("Expected error for HTTP $code", res.isError)
            assertEquals("modelUsed must stay exact chosen model for HTTP $code", chosenModel, res.modelUsed)
            assertTrue("Expected at least one call for HTTP $code", hitUrls.isNotEmpty())
            assertTrue(
                "Every request for HTTP $code must target ONLY $chosenModel, got $hitUrls",
                hitUrls.all { it.contains("/models/$chosenModel:") },
            )
        }
    }

    @Test
    fun generate_reportsExactSelectedModelOnSuccess() = runTest {
        val chosenModel = "gemini-exact-ok-model"
        val hitUrls = mutableListOf<String>()
        val ssePayload = """data: {"candidates":[{"content":{"parts":[{"text":"{\"heard\":\"س\",\"topic\":\"عام\",\"check\":\"\",\"answer\":\"الرياض\",\"alternatives\":[]}"}]}}]}""" + "\n\n"
        val client = GeminiClient(
            httpClient = mockHttpClient { chain ->
                hitUrls.add(chain.request().url.toString())
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "text/event-stream")
                    .body(ssePayload.toResponseBody("text/event-stream".toMediaType()))
                    .build()
            }
        )
        val res = client.generate(
            payload = QueryPayload.Text("عاصمة السعودية"),
            promptText = "عاصمة السعودية",
            config = AiRequestConfig(
                provider = AiProvider.GEMINI,
                apiKey = "test-key",
                modelName = chosenModel,
                useGoogleSearch = false,
            ),
            startMs = 0L,
            useCorrectionSchema = false,
            onPartialText = null,
        )
        assertFalse(res.isError)
        assertEquals("الرياض", res.answer)
        assertEquals(chosenModel, res.modelUsed)
        assertEquals(1, hitUrls.size)
        assertTrue(hitUrls.first().contains("/models/$chosenModel:"))
    }

    @Test
    fun gatewayRouter_testConnectionRejectsBlankGeminiModelAndTestsExactSelectedModel() = runTest {
        var capturedModel = ""
        var clientCalls = 0
        val fakeClient = object : AiProviderClient {
            override suspend fun generate(
                payload: QueryPayload,
                promptText: String,
                config: AiRequestConfig,
                startMs: Long,
                useCorrectionSchema: Boolean,
                onPartialText: ((String) -> Unit)?,
            ): VoiceQueryResult {
                clientCalls++
                capturedModel = config.modelName
                return VoiceQueryResult("جاهز", "نظام", elapsedMs = 15L, isError = false, modelUsed = config.modelName)
            }

            override suspend fun fetchModels(provider: AiProvider, apiKey: String, customBaseUrl: String) =
                Result.success(emptyList<String>())
        }
        val fakeStt = object : SpeechToTextEngine {
            override suspend fun transcribe(audioBytes: ByteArray, config: AiRequestConfig, vocabularyHint: String) =
                Result.success("")
        }
        val router = GatewayRouter(
            geminiClient = fakeClient,
            openAiClient = fakeClient,
            anthropicClient = fakeClient,
            sttEngine = fakeStt,
            letterValidator = ArabicLetterValidator(),
        )

        val blankRes = router.testConnection(AiProvider.GEMINI, apiKey = "k", modelName = "  ", customBaseUrl = "")
        assertTrue(blankRes.isFailure)
        assertEquals(0, clientCalls)

        val okRes = router.testConnection(AiProvider.GEMINI, apiKey = "k", modelName = "gemini-live-pick", customBaseUrl = "")
        assertTrue(okRes.isSuccess)
        assertEquals(1, clientCalls)
        assertEquals("gemini-live-pick", capturedModel)
        assertTrue(okRes.getOrThrow().contains("gemini-live-pick"))
    }

    @Test
    fun sttEngine_neverUsesHardcodedGeminiFallbackWhenModelIsBlank() = runTest {
        var httpCalls = 0
        val httpClient = mockHttpClient { chain ->
            httpCalls++
            jsonResponse(chain, 200, """{"candidates":[{"content":{"parts":[{"text":"{\"answer\":\"مرحبا\"}"}]}}]}""")
        }
        val geminiClient = GeminiClient(httpClient = httpClient)
        val sttEngine = WhisperAndGeminiSttEngine(
            whisperSttClient = WhisperSttClient(httpClient = httpClient),
            geminiClient = geminiClient,
        )

        val blankModelRes = sttEngine.transcribe(
            audioBytes = byteArrayOf(1, 2, 3),
            config = AiRequestConfig(provider = AiProvider.GEMINI, apiKey = "k", modelName = ""),
        )
        assertTrue(blankModelRes.isFailure)
        assertEquals(0, httpCalls)

        val hitUrls = mutableListOf<String>()
        val selectedClient = GeminiClient(
            httpClient = mockHttpClient { chain ->
                hitUrls.add(chain.request().url.toString())
                val sse = """data: {"candidates":[{"content":{"parts":[{"text":"{\"answer\":\"أهلاً\"}"}]}}]}""" + "\n\n"
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "text/event-stream")
                    .body(sse.toResponseBody("text/event-stream".toMediaType()))
                    .build()
            }
        )
        val selectedStt = WhisperAndGeminiSttEngine(
            whisperSttClient = WhisperSttClient(httpClient = httpClient),
            geminiClient = selectedClient,
        )
        val okRes = selectedStt.transcribe(
            audioBytes = byteArrayOf(1, 2, 3),
            config = AiRequestConfig(provider = AiProvider.GEMINI, apiKey = "k", modelName = "gemini-stt-selected"),
        )
        assertTrue(okRes.isSuccess)
        assertEquals("أهلاً", okRes.getOrThrow())
        assertEquals(1, hitUrls.size)
        assertTrue(hitUrls.first().contains("/models/gemini-stt-selected:"))
    }

    @Test
    fun preferencesRepository_persistsGeminiSelectedModelFetchedListAndTimestampAcrossRestarts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("istraq_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val firstRepo = PreferencesRepositoryImpl(context)
        assertFalse("Default theme must be Warm Ivory for new installs", firstRepo.currentSnapshot().isDarkTheme)
        assertEquals("", firstRepo.currentSnapshot().providerModels[AiProvider.GEMINI].orEmpty())
        assertEquals(emptyList<String>(), firstRepo.currentSnapshot().providerFetchedModels[AiProvider.GEMINI].orEmpty())
        assertEquals(0L, firstRepo.currentSnapshot().providerModelsFetchedAtMs[AiProvider.GEMINI] ?: 0L)

        val ts = 1_765_000_123_456L
        firstRepo.saveFetchedModels(
            provider = AiProvider.GEMINI,
            models = listOf("gemini-alpha", "gemini-beta", "gemini-alpha"),
            fetchedAtMs = ts,
        )
        firstRepo.saveProviderConfig(
            provider = AiProvider.GEMINI,
            apiKey = "",
            modelName = "gemini-beta",
            customBaseUrl = "",
        )
        firstRepo.setDarkTheme(true)

        val restartedRepo = PreferencesRepositoryImpl(context)
        val snap = restartedRepo.currentSnapshot()
        assertEquals("gemini-beta", snap.providerModels[AiProvider.GEMINI])
        assertEquals("gemini-beta", snap.activeModelName)
        assertEquals(listOf("gemini-alpha", "gemini-beta"), snap.providerFetchedModels[AiProvider.GEMINI])
        assertEquals(ts, snap.providerModelsFetchedAtMs[AiProvider.GEMINI])
        assertTrue("Saved dark theme must survive restart", snap.isDarkTheme)

        // Clearing Gemini model must persist empty string (no auto-fallback default)
        restartedRepo.saveProviderConfig(
            provider = AiProvider.GEMINI,
            apiKey = "",
            modelName = "  ",
            customBaseUrl = "",
        )
        val afterClear = PreferencesRepositoryImpl(context).currentSnapshot()
        assertEquals("", afterClear.providerModels[AiProvider.GEMINI].orEmpty())
        assertEquals("", afterClear.activeModelName)
    }
}
