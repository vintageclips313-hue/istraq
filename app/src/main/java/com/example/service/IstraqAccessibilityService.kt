package com.example.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
        _isConnectedFlow.value = true
        Log.i(TAG, "IstraqAccessibilityService connected for single-frame capture")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Not inspecting UI events; used purely for single-frame takeScreenshot on user tap
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instanceRef?.get() === this) {
            instanceRef = null
            _isConnectedFlow.value = false
        }
        super.onDestroy()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun takeSingleScreenshotInternal(maxWidth: Int): ByteArray? = withContext(Dispatchers.IO) {
        val rawBitmap = withTimeoutOrNull(2800L) {
            suspendCancellableCoroutine<Bitmap?> { cont ->
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val hwBuffer = screenshot.hardwareBuffer
                            val bitmap = try {
                                val wrapped = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace)
                                wrapped?.copy(Bitmap.Config.ARGB_8888, false).also {
                                    wrapped?.recycle()
                                }
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed converting HardwareBuffer", e)
                                null
                            } finally {
                                runCatching { hwBuffer.close() }
                            }
                            if (cont.isActive) cont.resume(bitmap) else bitmap?.recycle()
                        }

                        override fun onFailure(errorCode: Int) {
                            Log.w(TAG, "Accessibility takeScreenshot failed with code $errorCode")
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                )
            }
        } ?: return@withContext null

        return@withContext try {
            val scaled = if (rawBitmap.width > maxWidth) {
                val ratio = maxWidth.toFloat() / rawBitmap.width.toFloat()
                val targetHeight = (rawBitmap.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(rawBitmap, maxWidth, targetHeight, true).also {
                    if (it !== rawBitmap) rawBitmap.recycle()
                }
            } else {
                rawBitmap
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 86, out)
            scaled.recycle()
            out.toByteArray()
        } catch (e: Exception) {
            Log.e(TAG, "Failed compressing accessibility screenshot", e)
            runCatching { rawBitmap.recycle() }
            null
        }
    }

    companion object {
        private const val TAG = "IstraqAccessibility"

        @Volatile
        private var instanceRef: WeakReference<IstraqAccessibilityService>? = null

        private val _isConnectedFlow = MutableStateFlow(false)
        val isConnectedFlow: StateFlow<Boolean> = _isConnectedFlow.asStateFlow()

        val isConnected: Boolean
            get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && instanceRef?.get() != null

        suspend fun captureSingleFrameJpeg(maxWidth: Int = 1080): ByteArray? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            val service = instanceRef?.get() ?: return null
            return service.takeSingleScreenshotInternal(maxWidth)
        }
    }
}
