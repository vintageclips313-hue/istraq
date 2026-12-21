package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.net.Uri
import android.util.Log
import com.example.domain.repository.OcrTextExtractor
import com.example.domain.security.InputValidation
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Offline Arabic OCR engine powered by Tesseract4Android (`ara.traineddata`).
 * - Copies `assets/tessdata/ara.traineddata` to `filesDir/tessdata/ara.traineddata` when bundled,
 *   or allows user import via SAF.
 * - Preprocesses bitmaps (ARGB_8888 downscale + grayscale + contrast boost) before OCR.
 * - Wraps all operations in `try/catch` and cleans up native handles cleanly.
 */
class ArabicOcrEngine(
    private val context: Context,
) : OcrTextExtractor {
    private val appContext = context.applicationContext
    private val tessRootDir: File = appContext.filesDir
    private val tessDataDir: File = File(tessRootDir, TESSDATA_DIR)
    private val trainedDataFile: File = File(tessDataDir, ARA_TRAINED_DATA_FILE)

    override fun isReady(): Boolean {
        if (hasValidTrainedDataFile()) return true
        return hasBundledAssetFile()
    }

    suspend fun importTrainedDataFromUri(uri: Uri): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            if (!tessDataDir.exists()) tessDataDir.mkdirs()
            val tempFile = File(tessDataDir, "ara.traineddata.tmp")
            if (!InputValidation.ensureInsideDirectory(tessDataDir, tempFile) ||
                !InputValidation.ensureInsideDirectory(tessDataDir, trainedDataFile)
            ) {
                return@withContext Result.failure(SecurityException("مسار ملف اللغة غير صالح"))
            }
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    InputValidation.copyStreamBounded(input, output, InputValidation.MAX_TRAINEDDATA_BYTES)
                }
            } ?: return@withContext Result.failure(IllegalStateException("تعذر قراءة ملف ara.traineddata"))

            if (tempFile.length() < MIN_TRAINEDDATA_BYTES) {
                tempFile.delete()
                return@withContext Result.failure(IllegalArgumentException("الملف المختار صغير جداً أو غير صالح"))
            }

            if (trainedDataFile.exists()) trainedDataFile.delete()
            if (!tempFile.renameTo(trainedDataFile)) {
                tempFile.copyTo(trainedDataFile, overwrite = true)
                tempFile.delete()
            }
            Result.success(true)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed importing ara.traineddata", t)
            Result.failure(t)
        }
    }

    override fun extractArabicText(imageBytes: ByteArray): Result<String> {
        if (imageBytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("الصورة فارغة"))
        }
        var decoded: Bitmap? = null
        var preprocessed: Bitmap? = null
        var tessApi: TessBaseAPI? = null

        return try {
            if (!ensureTrainedDataOnDisk()) {
                return Result.failure(IllegalStateException("ملف اللغة العربية ara.traineddata غير متوفر"))
            }

            decoded = decodeBoundedBitmap(imageBytes)
                ?: return Result.failure(IllegalStateException("تعذر فك ترميز الصورة"))

            preprocessed = preprocessForArabicOcr(decoded)

            tessApi = TessBaseAPI()
            val initialized = tessApi.init(tessRootDir.absolutePath, LANG_ARABIC)
            if (!initialized) {
                return Result.failure(IllegalStateException("تعذر تهيئة محرك Tesseract للغة العربية"))
            }
            tessApi.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            tessApi.setImage(preprocessed)

            val rawText = tessApi.utF8Text.orEmpty()
                .replace(Regex("[\\u200E\\u200F\\u00A0]+"), " ")
                .replace(Regex("\\s{2,}"), " ")
                .trim()

            if (rawText.isEmpty()) {
                Result.failure(IllegalStateException("لم يُستخرج نص واضح من الصورة"))
            } else {
                Result.success(rawText)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Arabic OCR extraction failed", t)
            Result.failure(t)
        } finally {
            runCatching { tessApi?.recycle() }
            if (preprocessed != null && preprocessed !== decoded) {
                runCatching { preprocessed.recycle() }
            }
            runCatching { decoded?.recycle() }
        }
    }

    fun warmUpTrainedDataIfPresent(): Boolean {
        return ensureTrainedDataOnDisk()
    }

    private fun ensureTrainedDataOnDisk(): Boolean {
        if (hasValidTrainedDataFile()) return true
        return runCatching {
            val assetPath = resolveBundledAssetPath() ?: return false
            if (!tessDataDir.exists()) tessDataDir.mkdirs()
            val tempFile = File(tessDataDir, "$ARA_TRAINED_DATA_FILE.tmp")
            if (tempFile.exists()) tempFile.delete()
            appContext.assets.open(assetPath).use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output, bufferSize = 32_768)
                }
            }
            if (tempFile.length() < MIN_TRAINEDDATA_BYTES) {
                tempFile.delete()
                return false
            }
            if (trainedDataFile.exists()) trainedDataFile.delete()
            if (!tempFile.renameTo(trainedDataFile)) {
                tempFile.copyTo(trainedDataFile, overwrite = true)
                tempFile.delete()
            }
            hasValidTrainedDataFile()
        }.getOrDefault(false)
    }

    private fun hasValidTrainedDataFile(): Boolean {
        return trainedDataFile.exists() && trainedDataFile.length() >= MIN_TRAINEDDATA_BYTES
    }

    private fun hasBundledAssetFile(): Boolean {
        return resolveBundledAssetPath() != null
    }

    private fun resolveBundledAssetPath(): String? {
        val candidateDirs = listOf(LEXICON_ASSET_DIR, TESSDATA_DIR)
        for (dir in candidateDirs) {
            val found = runCatching {
                val list = appContext.assets.list(dir)
                list != null && ARA_TRAINED_DATA_FILE in list
            }.getOrDefault(false)
            if (found) return "$dir/$ARA_TRAINED_DATA_FILE"
        }
        return null
    }

    private fun decodeBoundedBitmap(bytes: ByteArray): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        var sampleSize = 1
        while (
            boundsOpts.outWidth / sampleSize > MAX_OCR_DIMENSION ||
            boundsOpts.outHeight / sampleSize > MAX_OCR_DIMENSION
        ) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    private fun preprocessForArabicOcr(source: Bitmap): Bitmap {
        val maxSide = maxOf(source.width, source.height)
        val scaled = if (maxSide > MAX_OCR_DIMENSION) {
            val scale = MAX_OCR_DIMENSION.toFloat() / maxSide.toFloat()
            val w = (source.width * scale).toInt().coerceAtLeast(1)
            val h = (source.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(source, w, h, true)
        } else {
            source
        }

        val output = Bitmap.createBitmap(scaled.width, scaled.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val contrast = 1.45f
        val translate = (-0.5f * contrast + 0.5f) * 255f

        val grayMatrix = ColorMatrix().apply { setSaturation(0f) }
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f,
            )
        )
        grayMatrix.postConcat(contrastMatrix)

        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(grayMatrix)
        }
        canvas.drawBitmap(scaled, 0f, 0f, paint)
        if (scaled !== source) {
            runCatching { scaled.recycle() }
        }
        return output
    }

    companion object {
        private const val TAG = "ArabicOcrEngine"
        private const val LEXICON_ASSET_DIR = "lexicon"
        private const val TESSDATA_DIR = "tessdata"
        private const val ARA_TRAINED_DATA_FILE = "ara.traineddata"
        private const val LANG_ARABIC = "ara"
        private const val MIN_TRAINEDDATA_BYTES = 10_240L
        private const val MAX_OCR_DIMENSION = 1400
    }
}
