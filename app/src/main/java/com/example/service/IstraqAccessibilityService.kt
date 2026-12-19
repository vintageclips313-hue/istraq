package com.example.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.RequiresApi
import com.example.data.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import kotlin.coroutines.resume

class IstraqAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        AppContainer.overlayStateHolder.setAccessibilityConnected(true)
        Log.i(TAG, "IstraqAccessibilityService connected for single-frame capture")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Not inspecting UI events; used strictly for one-shot takeScreenshot on user tap
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instanceRef?.get() === this) {
            instanceRef = null
            AppContainer.overlayStateHolder.setAccessibilityConnected(false)
        }
        super.onDestroy()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun takeSingleScreenshotInternal(maxWidth: Int): ByteArray? = withContext(Dispatchers.IO) {
        val rawBitmap = withTimeoutOrNull(3000L) {
            suspendCancellableCoroutine<Bitmap?> { cont ->
                try {
                    takeScreenshot(
                        Display.DEFAULT_DISPLAY,
                        mainExecutor,
                        object : TakeScreenshotCallback {
                            override fun onSuccess(screenshot: ScreenshotResult) {
                                var wrapped: Bitmap? = null
                                val converted: Bitmap? = try {
                                    val hwBuffer = screenshot.hardwareBuffer
                                    try {
                                        wrapped = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace)
                                        // Convert HardwareBitmap immediately to software ARGB_8888 before crop/compress
                                        wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                                    } finally {
                                        runCatching { wrapped?.recycle() }
                                        runCatching { hwBuffer.close() }
                                    }
                                } catch (t: Throwable) {
                                    Log.e(TAG, "Failed converting HardwareBuffer to ARGB_8888", t)
                                    null
                                }
                                if (cont.isActive) cont.resume(converted) else runCatching { converted?.recycle() }
                            }

                            override fun onFailure(errorCode: Int) {
                                Log.w(TAG, "Accessibility takeScreenshot failed with code $errorCode")
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                    )
                } catch (t: Throwable) {
                    Log.e(TAG, "Accessibility takeScreenshot invocation threw", t)
                    if (cont.isActive) cont.resume(null)
                }
            }
        } ?: return@withContext null

        return@withContext try {
            val scaled = if (rawBitmap.width > maxWidth) {
                val ratio = maxWidth.toFloat() / rawBitmap.width.toFloat()
                val targetHeight = (rawBitmap.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(rawBitmap, maxWidth, targetHeight, true).also {
                    if (it !== rawBitmap) runCatching { rawBitmap.recycle() }
                }
            } else {
                rawBitmap
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 86, out)
            runCatching { scaled.recycle() }
            out.toByteArray()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed compressing accessibility screenshot", t)
            runCatching { rawBitmap.recycle() }
            null
        }
    }

    companion object {
        private const val TAG = "IstraqAccessibility"

        @Volatile
        private var instanceRef: WeakReference<IstraqAccessibilityService>? = null

        val isConnected: Boolean
            get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && instanceRef?.get() != null

        suspend fun captureSingleFrameJpeg(maxWidth: Int = 1080): ByteArray? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            val service = instanceRef?.get() ?: return null
            return service.takeSingleScreenshotInternal(maxWidth)
        }
    }
}
