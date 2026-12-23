package com.example.data.ai

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Executes an OkHttp [Request] cooperatively with Kotlin coroutine cancellation.
 * Calling [kotlinx.coroutines.Job.cancel] immediately invokes [Call.cancel],
 * aborting stalled TLS handshakes, DNS lookups, or pending server responses without waiting
 * for the full read timeout.
 */
suspend fun OkHttpClient.executeCancellable(request: Request): Response {
    return suspendCancellableCoroutine { cont ->
        val call = newCall(request)
        cont.invokeOnCancellation {
            runCatching { call.cancel() }
        }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isCancelled) return
                cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (!cont.isActive) {
                    runCatching { response.close() }
                    return
                }
                cont.resume(response) { _, value, _ ->
                    runCatching { value.close() }
                }
            }
        })
    }
}
