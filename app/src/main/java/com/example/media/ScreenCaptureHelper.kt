package com.example.media

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.WindowManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

class ScreenCaptureHelper(private val context: Context) {
    private val projectionManager =
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var mediaProjection: MediaProjection? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    val hasActiveProjection: Boolean
        get() = mediaProjection != null

    fun createCaptureIntent(): Intent {
        return projectionManager.createScreenCaptureIntent()
    }

    fun attachProjection(resultCode: Int, data: Intent): Boolean {
        release()
        return try {
            val projection = projectionManager.getMediaProjection(resultCode, data) ?: return false
            val thread = HandlerThread("IstraqScreenCapture").apply { start() }
            val handler = Handler(thread.looper)
            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    Log.i(TAG, "MediaProjection stopped by system or user")
                    release()
                }
            }, handler)
            mediaProjection = projection
            captureThread = thread
            captureHandler = handler
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach MediaProjection", e)
            release()
            false
        }
    }

    suspend fun captureSingleJpeg(maxWidth: Int = 1080): ByteArray? = withContext(Dispatchers.IO) {
        val projection = mediaProjection ?: return@withContext null
        val handler = captureHandler ?: return@withContext null

        val (width, height, densityDpi) = readDisplayDimensions()
        val targetWidth = width.coerceAtLeast(320)
        val targetHeight = height.coerceAtLeast(320)

        var imageReader: ImageReader? = null
        var virtualDisplay: VirtualDisplay? = null

        return@withContext try {
            imageReader = ImageReader.newInstance(targetWidth, targetHeight, PixelFormat.RGBA_8888, 2)
            val bitmap = withTimeoutOrNull(2500L) {
                suspendCancellableCoroutine<Bitmap?> { cont ->
                    var handled = false
                    imageReader.setOnImageAvailableListener({ reader ->
                        if (handled) return@setOnImageAvailableListener
                        val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                        handled = true
                        try {
                            val plane = image.planes[0]
                            val buffer = plane.buffer
                            val pixelStride = plane.pixelStride
                            val rowStride = plane.rowStride
                            val rowPadding = rowStride - pixelStride * targetWidth
                            val rawBitmap = Bitmap.createBitmap(
                                targetWidth + rowPadding / pixelStride,
                                targetHeight,
                                Bitmap.Config.ARGB_8888
                            )
                            rawBitmap.copyPixelsFromBuffer(buffer)
                            val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, targetWidth, targetHeight)
                            if (cropped !== rawBitmap) rawBitmap.recycle()
                            if (cont.isActive) cont.resume(cropped) else cropped.recycle()
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed reading screen frame", e)
                            if (cont.isActive) cont.resume(null)
                        } finally {
                            image.close()
                        }
                    }, handler)

                    virtualDisplay = projection.createVirtualDisplay(
                        "IstraqCapture",
                        targetWidth,
                        targetHeight,
                        densityDpi,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        imageReader.surface,
                        null,
                        handler,
                    )

                    cont.invokeOnCancellation {
                        runCatching { virtualDisplay?.release() }
                        runCatching { imageReader.close() }
                    }
                }
            }

            if (bitmap == null) {
                null
            } else {
                val scaled = if (bitmap.width > maxWidth) {
                    val ratio = maxWidth.toFloat() / bitmap.width.toFloat()
                    val newH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(bitmap, maxWidth, newH, true).also {
                        if (it !== bitmap) bitmap.recycle()
                    }
                } else {
                    bitmap
                }
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
                scaled.recycle()
                out.toByteArray()
            }
        } catch (e: Exception) {
            Log.e(TAG, "MediaProjection frame capture failed", e)
            null
        } finally {
            runCatching { virtualDisplay?.release() }
            runCatching { imageReader?.close() }
        }
    }

    private fun readDisplayDimensions(): Triple<Int, Int, Int> {
        val densityDpi = context.resources.displayMetrics.densityDpi.coerceAtLeast(160)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            Triple(bounds.width(), bounds.height(), densityDpi)
        } else {
            val metrics = context.resources.displayMetrics
            Triple(metrics.widthPixels, metrics.heightPixels, densityDpi)
        }
    }

    fun release() {
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        runCatching { captureThread?.quitSafely() }
        captureThread = null
        captureHandler = null
    }

    companion object {
        private const val TAG = "ScreenCaptureHelper"
    }
}
