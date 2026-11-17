package com.agrishield.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class ScanRecord(
    val id: String,
    val crop: String,
    val createdAt: Long,
    val previewPath: String,
    val status: String,
    val resultJson: String,
)

/** A small, private on-device history. Only reduced previews are retained. */
object ScanHistory {
    private const val LIMIT = 30

    private fun index(context: Context) = File(context.filesDir, "scan-history.json")

    private fun read(context: Context): List<ScanRecord> = runCatching {
        val file = index(context)
        if (!file.exists()) return@runCatching emptyList()
        val array = JSONArray(file.readText())
        (0 until array.length()).map { position ->
            val item = array.getJSONObject(position)
            ScanRecord(
                id = item.getString("id"),
                crop = item.getString("crop"),
                createdAt = item.getLong("created_at"),
                previewPath = item.getString("preview_path"),
                status = item.optString("status", "saved"),
                resultJson = item.optString("result_json", ""),
            )
        }
    }.getOrDefault(emptyList())

    @Synchronized
    fun all(context: Context): List<ScanRecord> = read(context)

    private fun write(context: Context, records: List<ScanRecord>) {
        val array = JSONArray()
        records.forEach { record ->
            array.put(JSONObject().apply {
                put("id", record.id)
                put("crop", record.crop)
                put("created_at", record.createdAt)
                put("preview_path", record.previewPath)
                put("status", record.status)
                put("result_json", record.resultJson)
            })
        }
        val target = index(context)
        val temp = File(context.filesDir, "scan-history.tmp")
        temp.writeText(array.toString())
        if (!temp.renameTo(target)) {
            target.writeText(array.toString())
            temp.delete()
        }
    }

    private fun savePreview(context: Context, uri: Uri, destination: File) {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri) ?: error("Cannot open photo")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Invalid photo" }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 900) sample *= 2
        val bitmap = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Cannot decode photo")
        try {
            val scale = minOf(1f, 640f / maxOf(bitmap.width, bitmap.height))
            val preview = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1), true,
                )
            } else bitmap
            try {
                destination.outputStream().use {
                    check(preview.compress(Bitmap.CompressFormat.JPEG, 78, it))
                }
            } finally {
                if (preview !== bitmap) preview.recycle()
            }
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun add(context: Context, crop: String, uri: Uri): ScanRecord = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val directory = File(context.filesDir, "scan-previews").apply { mkdirs() }
        val preview = File(directory, "$id.jpg")
        try {
            savePreview(context, uri, preview)
            synchronized(this@ScanHistory) {
                val record = ScanRecord(id, crop, System.currentTimeMillis(), preview.absolutePath, "saved", "")
                val records = listOf(record) + read(context)
                records.drop(LIMIT).forEach { File(it.previewPath).delete() }
                write(context, records.take(LIMIT))
                record
            }
        } catch (error: Exception) {
            preview.delete()
            throw error
        }
    }

    suspend fun update(context: Context, id: String, status: String, resultJson: String = ""): List<ScanRecord> =
        withContext(Dispatchers.IO) {
            synchronized(this@ScanHistory) {
                val records = read(context).map {
                    if (it.id == id) it.copy(status = status, resultJson = resultJson) else it
                }
                write(context, records)
                records
            }
        }

    suspend fun remove(context: Context, id: String): List<ScanRecord> = withContext(Dispatchers.IO) {
        synchronized(this@ScanHistory) {
            val records = read(context)
            records.firstOrNull { it.id == id }?.let { File(it.previewPath).delete() }
            val remaining = records.filterNot { it.id == id }
            write(context, remaining)
            remaining
        }
    }
}
