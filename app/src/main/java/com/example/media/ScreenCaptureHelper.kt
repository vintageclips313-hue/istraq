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
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

class ScreenCaptureHelper(private val context: Context) {

    suspend fun captureSingleFrameJpeg(
        resultCode: Int,
        data: Intent,
        maxWidth: Int = 1080,
    ): ByteArray? = withContext(Dispatchers.IO) {
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            ?: return@withContext null

        val projection: MediaProjection = try {
            manager.getMediaProjection(resultCode, data)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to obtain MediaProjection", t)
            null
        } ?: return@withContext null

        val metrics = context.resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(320)
        val height = metrics.heightPixels.coerceAtLeast(320)
        val densityDpi = metrics.densityDpi.coerceAtLeast(160)

        var imageReader: ImageReader? = null
        var virtualDisplay: VirtualDisplay? = null
        val handler = Handler(Looper.getMainLooper())
        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                Log.d(TAG, "MediaProjection single-frame stopped")
            }
        }

        try {
            projection.registerCallback(callback, handler)

            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader

            val capturedBitmap = withTimeoutOrNull(3500L) {
                suspendCancellableCoroutine<Bitmap?> { cont ->
                    val completed = AtomicBoolean(false)
                    cont.invokeOnCancellation {
                        runCatching { reader.setOnImageAvailableListener(null, null) }
                    }
                    reader.setOnImageAvailableListener({ r ->
                        if (!completed.compareAndSet(false, true)) return@setOnImageAvailableListener
                        r.setOnImageAvailableListener(null, null)
                        var softwareBitmap: Bitmap? = null
                        val image = runCatching { r.acquireLatestImage() }.getOrNull()
                        if (image != null) {
                            try {
                                val plane = image.planes[0]
                                val buffer = plane.buffer
                                buffer.rewind()
                                val pixelStride = plane.pixelStride
                                val rowStride = plane.rowStride
                                if (pixelStride <= 0) {
                                    throw IllegalStateException("Invalid pixelStride: $pixelStride")
                                }
                                val rowPadding = (rowStride - pixelStride * width).coerceAtLeast(0)
                                val rawBitmap = Bitmap.createBitmap(
                                    width + rowPadding / pixelStride,
                                    height,
                                    Bitmap.Config.ARGB_8888,
                                )
                                rawBitmap.copyPixelsFromBuffer(buffer)
                                softwareBitmap = if (rawBitmap.width != width || rawBitmap.height != height) {
                                    Bitmap.createBitmap(rawBitmap, 0, 0, width, height).also {
                                        runCatching { rawBitmap.recycle() }
                                    }
                                } else {
                                    rawBitmap
                                }
                            } catch (t: Throwable) {
                                Log.e(TAG, "Failed extracting MediaProjection frame", t)
                                runCatching { softwareBitmap?.recycle() }
                                softwareBitmap = null
                            } finally {
                                runCatching { image.close() }
                            }
                        }
                        if (cont.isActive) {
                            cont.resume(softwareBitmap)
                        } else {
                            runCatching { softwareBitmap?.recycle() }
                        }
                    }, handler)

                    try {
                        virtualDisplay = projection.createVirtualDisplay(
                            "istraq_single_frame",
                            width,
                            height,
                            densityDpi,
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                            reader.surface,
                            null,
                            handler,
                        )
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed creating single-frame VirtualDisplay", t)
                        if (completed.compareAndSet(false, true) && cont.isActive) {
                            cont.resume(null)
                        }
                    }
                }
            } ?: return@withContext null

            return@withContext try {
                val scaled = if (capturedBitmap.width > maxWidth) {
                    val ratio = maxWidth.toFloat() / capturedBitmap.width.toFloat()
                    val targetHeight = (capturedBitmap.height * ratio).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(capturedBitmap, maxWidth, targetHeight, true).also {
                        if (it !== capturedBitmap) runCatching { capturedBitmap.recycle() }
                    }
                } else {
                    capturedBitmap
                }
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
                runCatching { scaled.recycle() }
                out.toByteArray()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed compressing MediaProjection frame", t)
                runCatching { capturedBitmap.recycle() }
                null
            }
        } catch (t: Throwable) {
            Log.e(TAG, "MediaProjection single-frame capture error", t)
            return@withContext null
        } finally {
            runCatching { imageReader?.setOnImageAvailableListener(null, null) }
            runCatching { virtualDisplay?.release() }
            runCatching { imageReader?.close() }
            runCatching { projection.unregisterCallback(callback) }
            runCatching { projection.stop() }
        }
    }

    companion object {
        private const val TAG = "ScreenCaptureHelper"
    }
}
