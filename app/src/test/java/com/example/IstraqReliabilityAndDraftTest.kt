package com.example

import com.example.data.ai.GeminiRestSupport
import com.example.data.ai.executeCancellable
import com.example.domain.model.AiProvider
import com.example.domain.model.SettingsDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IstraqReliabilityAndDraftTest {

    @Test
    fun executeCancellable_returnsResponseAndCancelsUnderlyingCallOnJobCancel() = runTest {
        val okClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("hello".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        val resp = withContext(Dispatchers.IO) {
            okClient.executeCancellable(Request.Builder().url("https://example.com/ok").build())
        }
        resp.use {
            assertTrue(it.isSuccessful)
            assertEquals("hello", it.body?.string())
        }

        val callStarted = CountDownLatch(1)
        val callCanceled = AtomicBoolean(false)
        val cancelledEvent = CountDownLatch(1)
        val slowClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val call = chain.call()
                callStarted.countDown()
                val deadline = System.currentTimeMillis() + 5_000L
                while (System.currentTimeMillis() < deadline && !call.isCanceled()) {
                    Thread.sleep(10L)
                }
                if (call.isCanceled()) {
                    callCanceled.set(true)
                    cancelledEvent.countDown()
                    throw java.io.IOException("Canceled")
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("late".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        var caughtCancellation = false
        val job = launch(Dispatchers.IO) {
            try {
                slowClient.executeCancellable(Request.Builder().url("https://example.com/slow").build()).close()
            } catch (ce: CancellationException) {
                caughtCancellation = true
                throw ce
            }
        }
        assertTrue("Expected interceptor to start", callStarted.await(2, TimeUnit.SECONDS))
        job.cancel()
        assertTrue("Expected underlying OkHttp call to be cancelled immediately", cancelledEvent.await(2, TimeUnit.SECONDS))
        job.join()
        assertTrue(callCanceled.get())
        assertTrue(caughtCancellation)
    }

    @Test
    fun geminiRestSupport_skipsThoughtsExtractsTextAndEmbeddedErrorsSafely() {
        val normalJson = """
            {
              "candidates": [{
                "finishReason": "STOP",
                "content": {
                  "parts": [
                    {"text": "تفكير داخلي", "thought": true},
                    {"text": "{\"answer\":\"الذهب\"}"}
                  ]
                }
              }]
            }
        """.trimIndent()
        val parsed = GeminiRestSupport.extractTextFromGeminiRest(normalJson)
        assertEquals("""{"answer":"الذهب"}""", parsed.text)
        assertEquals("", parsed.embeddedError)

        val errJson = """{"error":{"code":429,"message":"Quota exceeded"}}"""
        val errParsed = GeminiRestSupport.extractTextFromGeminiRest(errJson)
        assertEquals(429, errParsed.embeddedErrorCode)
        assertTrue(errParsed.embeddedError.contains("Quota exceeded"))

        val badParsed = GeminiRestSupport.extractTextFromGeminiRest("{not json")
        assertTrue(badParsed.diagnosticNote.startsWith("json_parse:"))
        assertEquals("", badParsed.text)

        assertTrue(GeminiRestSupport.isSearchToolOnlyHttpFailure(400, "google_search tool not supported"))
        assertFalse(GeminiRestSupport.isSearchToolOnlyHttpFailure(401, "google_search"))
    }

    @Test
    fun settingsDraft_defaultsMatchOpenRouterAndSafeSingleFrameCapture() {
        val draft = SettingsDraft()
        assertEquals(AiProvider.OPENROUTER, draft.provider)
        assertFalse(draft.riddlesModeEnabled)
        assertFalse(draft.multiAnswerModeEnabled)
        assertTrue(draft.showScreenshotInPill)
        assertTrue(draft.autoStopOnSilence)
    }
}
