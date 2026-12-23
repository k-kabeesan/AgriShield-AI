package com.agrishield.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import kotlin.math.abs

enum class PhotoQuality {
    GOOD,
    TOO_DARK,
    BLURRY,
}

/** Handles EXIF-aware bitmap decoding, thumbnail caching, and local photo quality checks. */
object ImageUtils {
    private val cacheBytes = (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt().coerceIn(4096, 24576)
    private val bitmapCache = object : LruCache<String, Bitmap>(cacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    fun getCachedBitmap(key: String): Bitmap? = bitmapCache.get(key)

    fun putCachedBitmap(key: String, bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            bitmapCache.put(key, bitmap)
        }
    }

    fun evictCachedBitmap(prefix: String) {
        bitmapCache.snapshot().keys.filter { it.startsWith(prefix) }.forEach { bitmapCache.remove(it) }
    }

    private fun readExifOrientation(context: Context, uri: Uri): Int {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    }

    private fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    fun decodeOrientedBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int,
        minDimension: Int = 1,
    ): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri)
            ?: throw DiagnosisException("invalid_image", "Cannot open photo")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth < minDimension || bounds.outHeight < minDimension) {
            throw DiagnosisException("invalid_image", "Photo is too small")
        }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDimension &&
            minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= minDimension
        ) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw DiagnosisException("invalid_image", "Cannot decode photo")
        val orientation = readExifOrientation(context, uri)
        return applyOrientation(decoded, orientation)
    }

    fun analyzePhotoQuality(context: Context, uri: Uri): PhotoQuality {
        return runCatching {
            val bitmap = decodeOrientedBitmap(context, uri, maxDimension = 160, minDimension = 32)
            try {
                val w = bitmap.width
                val h = bitmap.height
                val pixels = IntArray(w * h)
                bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                val luma = FloatArray(pixels.size)
                var sumLuma = 0f
                for (i in pixels.indices) {
                    val c = pixels[i]
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    val y = 0.299f * r + 0.587f * g + 0.114f * b
                    luma[i] = y
                    sumLuma += y
                }
                val meanLuma = sumLuma / pixels.size
                if (meanLuma < 48f) return@runCatching PhotoQuality.TOO_DARK

                var edgeSum = 0f
                var edgeCount = 0
                for (y in 1 until h - 1) {
                    val row = y * w
                    for (x in 1 until w - 1) {
                        val idx = row + x
                        val lap = abs(4f * luma[idx] - luma[idx - 1] - luma[idx + 1] - luma[idx - w] - luma[idx + w])
                        edgeSum += lap
                        edgeCount++
                    }
                }
                val meanEdge = if (edgeCount > 0) edgeSum / edgeCount else 0f
                if (meanEdge < 6.5f) PhotoQuality.BLURRY else PhotoQuality.GOOD
            } finally {
                bitmap.recycle()
            }
        }.getOrDefault(PhotoQuality.GOOD)
    }
}
