package com.agrishield.ai

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.coroutines.coroutineContext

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
        val bitmap = ImageUtils.decodeOrientedBitmap(context, uri, maxDimension = 1600, minDimension = 160)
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

    suspend fun diagnose(
        context: Context,
        baseUrl: String,
        crop: String,
        photo: Uri,
        apiKey: String = BuildConfig.API_KEY,
    ): DiagnosisResult = withContext(Dispatchers.IO) {
        val bytes = readPhoto(context, photo)
        var lastError: Exception? = null
        for (attempt in 0..1) {
            coroutineContext.ensureActive()
            try {
                return@withContext executeUpload(baseUrl, crop, bytes, apiKey)
            } catch (exc: DiagnosisException) {
                if (exc.code in setOf("model_not_ready", "invalid_image", "unsupported_media", "unsupported_crop", "unauthorized", "rate_limited")) {
                    throw exc
                }
                lastError = exc
            } catch (exc: IOException) {
                lastError = exc
            }
            if (attempt == 0) delay(500)
        }
        throw lastError ?: DiagnosisException("network_error", "Network request failed")
    }

    private fun executeUpload(
        baseUrl: String,
        crop: String,
        bytes: ByteArray,
        apiKey: String,
    ): DiagnosisResult {
        val boundary = "AgriShield-${UUID.randomUUID()}"
        val connection = (URL("${baseUrl.trimEnd('/')}/v1/diagnose").openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 12_000
            connection.readTimeout = 25_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            if (apiKey.isNotBlank()) {
                connection.setRequestProperty("X-API-Key", apiKey)
            }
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
            return DiagnosisResult(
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
