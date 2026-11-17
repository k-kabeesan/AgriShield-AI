package com.agrishield.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

data class DiagnosisResult(
    val condition: String?,
    val confidence: Double,
    val status: String,
    val modelVersion: String,
)

class DiagnosisException(val code: String, message: String) : Exception(message)

object DiagnosisApi {
    private const val MAX_BYTES = 5 * 1024 * 1024

    private fun readPhoto(context: Context, uri: Uri): ByteArray {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri)
            ?: throw DiagnosisException("invalid_image", "Cannot open photo")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth < 160 || bounds.outHeight < 160) {
            throw DiagnosisException("invalid_image", "Photo is too small")
        }
        var sample = 1
        while ((bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600)
            && minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 160
        ) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw DiagnosisException("invalid_image", "Cannot decode photo")
        return try {
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, stream)
            val bytes = stream.toByteArray()
            if (bytes.size > MAX_BYTES) throw DiagnosisException("invalid_image", "Photo is too large")
            bytes
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun diagnose(context: Context, baseUrl: String, crop: String, photo: Uri): DiagnosisResult =
        withContext(Dispatchers.IO) {
            val bytes = readPhoto(context, photo)
            val boundary = "AgriShield-${UUID.randomUUID()}"
            val connection = (URL("${baseUrl.trimEnd('/')}/v1/diagnose").openConnection() as HttpURLConnection)
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 12_000
                connection.readTimeout = 25_000
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                DataOutputStream(connection.outputStream).use { output ->
                    output.writeBytes("--$boundary\r\n")
                    output.writeBytes("Content-Disposition: form-data; name=\"crop\"\r\n\r\n")
                    output.writeBytes("$crop\r\n")
                    output.writeBytes("--$boundary\r\n")
                    output.writeBytes("Content-Disposition: form-data; name=\"image\"; filename=\"leaf.jpg\"\r\n")
                    output.writeBytes("Content-Type: image/jpeg\r\n\r\n")
                    output.write(bytes)
                    output.writeBytes("\r\n--$boundary--\r\n")
                }
                val statusCode = connection.responseCode
                val body = (if (statusCode in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader()?.use { it.readText() } ?: ""
                if (statusCode !in 200..299) {
                    val code = runCatching { JSONObject(body).getJSONObject("detail").getString("code") }
                        .getOrDefault("network_error")
                    throw DiagnosisException(code, "Service returned $statusCode")
                }
                val result = JSONObject(body)
                DiagnosisResult(
                    condition = result.optString("condition").takeIf { it.isNotBlank() && it != "null" },
                    confidence = result.getDouble("confidence"),
                    status = result.getString("status"),
                    modelVersion = result.getString("model_version"),
                )
            } finally {
                connection.disconnect()
            }
        }
}
