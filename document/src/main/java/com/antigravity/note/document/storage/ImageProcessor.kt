package com.antigravity.note.document.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import com.antigravity.note.document.model.CanvasImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Off-thread image ingestion engine.
 * Handles downsampling safeguards, WebP compression, and content-addressed storage.
 */
object ImageProcessor {

    private const val MAX_DIMENSION_LIMIT = 4096
    private const val PAGE_BG_MAX_DIMENSION = 2400
    private const val DEFAULT_TARGET_DISPLAY_WIDTH = 700f
    const val A4_WIDTH = 2100f
    const val A4_HEIGHT = 2970f

    /**
     * Stores an imported photo/image upright (respecting EXIF orientation) as a locked
     * full-page background centered inside an ISO A4 notebook sheet (2100 x 2970).
     */
    suspend fun processImageForFullA4Page(
        inputStream: InputStream,
        assetsDir: File,
        a4Width: Float = A4_WIDTH,
        a4Height: Float = A4_HEIGHT,
        margin: Float = 0f
    ): CanvasImage? = withContext(Dispatchers.IO) {
        var decoded: Bitmap? = null
        var upright: Bitmap? = null
        try {
            if (!assetsDir.exists()) assetsDir.mkdirs()
            val rawBytes = inputStream.readBytes()
            if (rawBytes.isEmpty()) return@withContext null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            val origW = bounds.outWidth
            val origH = bounds.outHeight
            if (origW <= 0 || origH <= 0) return@withContext null

            val orientation = try {
                ExifInterface(ByteArrayInputStream(rawBytes)).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }

            var sampleSize = 1
            val maxEdge = maxOf(origW, origH)
            while (maxEdge / sampleSize > PAGE_BG_MAX_DIMENSION) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts) ?: return@withContext null
            upright = applyExifOrientation(decoded, orientation)

            storeRenderedPageBitmap(
                bitmap = upright,
                assetsDir = assetsDir,
                a4Width = a4Width,
                a4Height = a4Height,
                margin = margin
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        } finally {
            if (upright != null && upright !== decoded && !upright.isRecycled) upright.recycle()
            if (decoded != null && !decoded.isRecycled) decoded.recycle()
        }
    }

    /**
     * Compresses a rendered bitmap (e.g., from PdfRenderer or EXIF-normalized photo) into
     * content-addressed WebP storage and returns a locked `page_bg` CanvasImage centered on A4.
     */
    suspend fun storeRenderedPageBitmap(
        bitmap: Bitmap,
        assetsDir: File,
        a4Width: Float = A4_WIDTH,
        a4Height: Float = A4_HEIGHT,
        margin: Float = 0f,
        quality: Int = 88
    ): CanvasImage? = withContext(Dispatchers.IO) {
        try {
            if (!assetsDir.exists()) assetsDir.mkdirs()
            val bw = bitmap.width.coerceAtLeast(1)
            val bh = bitmap.height.coerceAtLeast(1)

            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, out)
            val webpBytes = out.toByteArray()
            val sha256 = computeSha256(webpBytes)
            val assetRef = "hash_$sha256.webp"
            val targetFile = File(assetsDir, assetRef)
            if (!targetFile.exists()) {
                targetFile.writeBytes(webpBytes)
            }

            val availW = (a4Width - 2f * margin).coerceAtLeast(100f)
            val availH = (a4Height - 2f * margin).coerceAtLeast(100f)
            val scale = minOf(availW / bw.toFloat(), availH / bh.toFloat())
            val fitW = bw.toFloat() * scale
            val fitH = bh.toFloat() * scale
            val x = (a4Width - fitW) * 0.5f
            val y = (a4Height - fitH) * 0.5f

            CanvasImage(
                id = UUID.randomUUID().toString(),
                type = CanvasImage.TYPE_PAGE_BACKGROUND,
                assetRef = assetRef,
                x = x,
                y = y,
                width = fitW,
                height = fitH,
                rotation = 0f,
                zIndex = -100
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                m.postRotate(90f)
                m.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                m.postRotate(270f)
                m.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
        } catch (_: Exception) {
            bitmap
        }
    }

    suspend fun processAndStoreImage(
        inputStream: InputStream,
        assetsDir: File,
        targetCenterX: Float = 400f,
        targetCenterY: Float = 500f,
        maxDisplayWidth: Float = DEFAULT_TARGET_DISPLAY_WIDTH
    ): CanvasImage? = withContext(Dispatchers.IO) {
        try {
            if (!assetsDir.exists()) {
                assetsDir.mkdirs()
            }

            // 1. Read input stream bytes
            val rawBytes = inputStream.readBytes()
            if (rawBytes.isEmpty()) return@withContext null

            // 2. Compute SHA-256 content hash
            val sha256 = computeSha256(rawBytes)
            val assetRef = "hash_$sha256.webp"
            val targetFile = File(assetsDir, assetRef)

            // 3. Inspect image dimensions with inJustDecodeBounds
            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOptions)
            val origWidth = boundsOptions.outWidth
            val origHeight = boundsOptions.outHeight
            if (origWidth <= 0 || origHeight <= 0) return@withContext null

            // Downsampling safeguard if longest edge > 4096px
            var sampleSize = 1
            val maxEdge = maxOf(origWidth, origHeight)
            while (maxEdge / sampleSize > MAX_DIMENSION_LIMIT) {
                sampleSize *= 2
            }

            // 4. Decode full bitmap or reuse existing file
            if (!targetFile.exists()) {
                val decodeOptions = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOptions)
                    ?: return@withContext null

                targetFile.outputStream().use { outStream ->
                    bitmap.compress(Bitmap.CompressFormat.WEBP, 90, outStream)
                }
            }

            // 5. Calculate display dimensions preserving aspect ratio
            val aspectRatio = origHeight.toFloat() / origWidth.toFloat()
            val displayWidth = minOf(origWidth.toFloat() / sampleSize, maxDisplayWidth)
            val displayHeight = displayWidth * aspectRatio

            CanvasImage(
                id = UUID.randomUUID().toString(),
                assetRef = assetRef,
                x = targetCenterX - (displayWidth / 2f),
                y = targetCenterY - (displayHeight / 2f),
                width = displayWidth,
                height = displayHeight,
                rotation = 0f,
                zIndex = 0
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun cropAndStoreImage(
        assetsDir: File,
        sourceAssetRef: String,
        cropNormLeft: Float,
        cropNormTop: Float,
        cropNormRight: Float,
        cropNormBottom: Float,
        rotationDegrees: Float = 0f
    ): Pair<String, Pair<Float, Float>>? = withContext(Dispatchers.IO) {
        try {
            val sourceFile = File(assetsDir, sourceAssetRef)
            if (!sourceFile.exists()) return@withContext null

            val origBitmap = BitmapFactory.decodeFile(sourceFile.absolutePath) ?: return@withContext null
            val baseBitmap = if (rotationDegrees != 0f) {
                val rotMatrix = android.graphics.Matrix().apply { postRotate(rotationDegrees) }
                Bitmap.createBitmap(origBitmap, 0, 0, origBitmap.width, origBitmap.height, rotMatrix, true)
            } else {
                origBitmap
            }
            val bw = baseBitmap.width
            val bh = baseBitmap.height

            val left = (cropNormLeft.coerceIn(0f, 1f) * bw).toInt().coerceIn(0, bw - 1)
            val top = (cropNormTop.coerceIn(0f, 1f) * bh).toInt().coerceIn(0, bh - 1)
            val right = (cropNormRight.coerceIn(0f, 1f) * bw).toInt().coerceIn(left + 1, bw)
            val bottom = (cropNormBottom.coerceIn(0f, 1f) * bh).toInt().coerceIn(top + 1, bh)

            val cropW = right - left
            val cropH = bottom - top

            val cropped = Bitmap.createBitmap(baseBitmap, left, top, cropW, cropH)

            val stream = java.io.ByteArrayOutputStream()
            cropped.compress(Bitmap.CompressFormat.WEBP, 90, stream)
            val rawBytes = stream.toByteArray()
            val sha256 = computeSha256(rawBytes)
            val newAssetRef = "hash_$sha256.webp"
            val targetFile = File(assetsDir, newAssetRef)
            if (!targetFile.exists()) {
                targetFile.writeBytes(rawBytes)
            }

            Pair(newAssetRef, Pair(cropped.width.toFloat(), cropped.height.toFloat()))
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun computeSha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(bytes)
        val sb = StringBuilder(hash.size * 2)
        for (b in hash) {
            sb.append(String.format("%02x", b.toInt() and 0xFF))
        }
        return sb.toString()
    }
}
