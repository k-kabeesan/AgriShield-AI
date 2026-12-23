package com.agrishield.ai.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.agrishield.ai.BuildConfig
import com.agrishield.ai.DiagnosisApi
import com.agrishield.ai.DiagnosisException
import com.agrishield.ai.DiagnosisResult
import com.agrishield.ai.ImageUtils
import com.agrishield.ai.PhotoQuality
import com.agrishield.ai.R
import com.agrishield.ai.ScanHistory
import com.agrishield.ai.ScanPdfReport
import com.agrishield.ai.ScanRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

enum class AppScreen {
    HOME,
    GUIDE,
    HISTORY,
    CAMERA,
    REVIEW,
    RESULT,
    HISTORY_DETAIL,
}

data class AgriShieldUiState(
    val screen: AppScreen = AppScreen.HOME,
    val selectedCrop: String = "rice",
    val historyFilter: String = "all",
    val guideCrop: String = "rice",
    val photoUriText: String = "",
    val ownedPhotoPath: String = "",
    val activeScanId: String = "",
    val selectedRecordId: String = "",
    val pendingPdfRecordId: String = "",
    val resultPayload: String = "",
    val errorMessage: Int? = null,
    val working: Boolean = false,
    val photoQuality: PhotoQuality = PhotoQuality.GOOD,
    val history: List<ScanRecord> = emptyList(),
)

class AgriShieldViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(AgriShieldUiState())
    val uiState: StateFlow<AgriShieldUiState> = _uiState.asStateFlow()

    private var diagnosisJob: Job? = null

    init {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { ScanHistory.all(getApplication()) }
            _uiState.update { it.copy(history = loaded) }
        }
    }

    fun selectCrop(crop: String) {
        _uiState.update { it.copy(selectedCrop = crop) }
    }

    fun selectHistoryFilter(filter: String) {
        _uiState.update { it.copy(historyFilter = filter) }
    }

    fun selectGuideCrop(crop: String) {
        _uiState.update { it.copy(guideCrop = crop) }
    }

    fun navigateTo(screen: AppScreen, clearError: Boolean = true) {
        _uiState.update {
            it.copy(
                screen = screen,
                errorMessage = if (clearError) null else it.errorMessage,
            )
        }
    }

    fun openRecord(record: ScanRecord) {
        _uiState.update {
            it.copy(
                selectedRecordId = record.id,
                screen = AppScreen.HISTORY_DETAIL,
                errorMessage = null,
            )
        }
    }

    fun setError(messageId: Int?) {
        _uiState.update { it.copy(errorMessage = messageId) }
    }

    fun setPendingPdfRecord(recordId: String) {
        _uiState.update { it.copy(pendingPdfRecordId = recordId) }
    }

    fun clearPendingPdfRecord(): String {
        val current = _uiState.value.pendingPdfRecordId
        _uiState.update { it.copy(pendingPdfRecordId = "") }
        return current
    }

    fun openSelectedPhoto(uri: Uri, ownedPath: String = "") {
        clearOwnedPhoto()
        _uiState.update {
            it.copy(
                ownedPhotoPath = ownedPath,
                errorMessage = null,
                working = true,
                photoQuality = PhotoQuality.GOOD,
            )
        }
        viewModelScope.launch {
            val app = getApplication<Application>()
            try {
                val crop = _uiState.value.selectedCrop
                val record = ScanHistory.add(app, crop, uri)
                val quality = withContext(Dispatchers.IO) { ImageUtils.analyzePhotoQuality(app, uri) }
                val updatedHistory = withContext(Dispatchers.IO) { ScanHistory.all(app) }
                _uiState.update {
                    it.copy(
                        history = updatedHistory,
                        activeScanId = record.id,
                        photoUriText = uri.toString(),
                        photoQuality = quality,
                        screen = AppScreen.REVIEW,
                        working = false,
                    )
                }
            } catch (_: Exception) {
                clearOwnedPhoto()
                _uiState.update {
                    it.copy(
                        errorMessage = R.string.invalid_photo,
                        screen = AppScreen.HOME,
                        working = false,
                    )
                }
            }
        }
    }

    fun retryFromHistory(record: ScanRecord) {
        val previewFile = File(record.previewPath)
        if (!previewFile.exists()) {
            _uiState.update { it.copy(errorMessage = R.string.invalid_photo) }
            return
        }
        val uri = Uri.fromFile(previewFile)
        _uiState.update {
            it.copy(
                selectedCrop = record.crop,
                activeScanId = record.id,
                photoUriText = uri.toString(),
                ownedPhotoPath = "",
                errorMessage = null,
                photoQuality = PhotoQuality.GOOD,
                screen = AppScreen.REVIEW,
            )
        }
        analyzeCurrentPhoto()
    }

    fun analyzeCurrentPhoto() {
        val state = _uiState.value
        val serviceUrl = BuildConfig.API_BASE_URL.trim().trimEnd('/')
        val app = getApplication<Application>()
        if (!isValidServer(serviceUrl)) {
            _uiState.update { it.copy(errorMessage = R.string.analysis_not_ready, working = true) }
            viewModelScope.launch {
                try {
                    val updated = ScanHistory.update(app, state.activeScanId, "unavailable")
                    _uiState.update { it.copy(history = updated) }
                } finally {
                    _uiState.update { it.copy(working = false) }
                }
            }
            return
        }

        diagnosisJob?.cancel()
        _uiState.update { it.copy(errorMessage = null, working = true) }
        diagnosisJob = viewModelScope.launch {
            try {
                val diagnosis = DiagnosisApi.diagnose(
                    app,
                    serviceUrl,
                    state.selectedCrop,
                    Uri.parse(state.photoUriText),
                )
                val payload = JSONObject()
                    .put("condition", diagnosis.condition)
                    .put("confidence", diagnosis.confidence)
                    .put("status", diagnosis.status)
                    .put("model_version", diagnosis.modelVersion)
                    .toString()
                val updated = ScanHistory.update(app, state.activeScanId, diagnosis.status, payload)
                clearOwnedPhoto()
                _uiState.update {
                    it.copy(
                        history = updated,
                        resultPayload = payload,
                        screen = AppScreen.RESULT,
                        working = false,
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(working = false) }
            } catch (exc: DiagnosisException) {
                val errId = when (exc.code) {
                    "model_not_ready" -> R.string.model_unavailable
                    "invalid_image", "unsupported_media" -> R.string.invalid_photo
                    "rate_limited" -> R.string.rate_limited_error
                    else -> R.string.network_error
                }
                val updated = ScanHistory.update(
                    app,
                    state.activeScanId,
                    if (exc.code == "model_not_ready") "unavailable" else "error",
                )
                _uiState.update { it.copy(errorMessage = errId, history = updated, working = false) }
            } catch (_: Exception) {
                val updated = ScanHistory.update(app, state.activeScanId, "error")
                _uiState.update {
                    it.copy(errorMessage = R.string.network_error, history = updated, working = false)
                }
            }
        }
    }

    fun cancelAnalysis() {
        diagnosisJob?.cancel()
        diagnosisJob = null
        _uiState.update { it.copy(working = false) }
    }

    fun deleteRecord(recordId: String) {
        viewModelScope.launch {
            val updated = ScanHistory.remove(getApplication(), recordId)
            _uiState.update {
                it.copy(
                    history = updated,
                    screen = AppScreen.HISTORY,
                )
            }
        }
    }

    fun returnHome() {
        diagnosisJob?.cancel()
        clearOwnedPhoto()
        _uiState.update {
            it.copy(
                photoUriText = "",
                errorMessage = null,
                working = false,
                screen = AppScreen.HOME,
            )
        }
    }

    fun handleBack(): Boolean {
        return when (_uiState.value.screen) {
            AppScreen.HOME -> false
            AppScreen.HISTORY_DETAIL -> {
                navigateTo(AppScreen.HISTORY)
                true
            }
            AppScreen.HISTORY, AppScreen.GUIDE -> {
                navigateTo(AppScreen.HOME)
                true
            }
            else -> {
                returnHome()
                true
            }
        }
    }

    suspend fun createShareIntent(record: ScanRecord): Intent? = withContext(Dispatchers.IO) {
        runCatching {
            val app = getApplication<Application>()
            val file = ScanPdfReport.writeToCacheForShare(app, record)
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
            Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }.getOrNull()
    }

    private fun clearOwnedPhoto() {
        val path = _uiState.value.ownedPhotoPath
        if (path.isNotBlank()) File(path).delete()
        _uiState.update { it.copy(ownedPhotoPath = "") }
    }

    companion object {
        fun parseDiagnosis(payload: String): DiagnosisResult? = runCatching {
            val data = JSONObject(payload)
            DiagnosisResult(
                data.optString("condition").takeIf { it.isNotBlank() && it != "null" },
                data.getDouble("confidence"),
                data.getString("status"),
                data.getString("model_version"),
            )
        }.getOrNull()

        fun isValidServer(value: String): Boolean = runCatching {
            val parsed = Uri.parse(value)
            parsed.scheme == "https" && !parsed.host.isNullOrBlank()
        }.getOrDefault(false)
    }
}
