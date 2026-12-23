package com.agrishield.ai

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.agrishield.ai.ui.AgriShieldColorScheme
import com.agrishield.ai.ui.AgriShieldViewModel
import com.agrishield.ai.ui.AppScreen
import com.agrishield.ai.ui.CameraScreen
import com.agrishield.ai.ui.Cream
import com.agrishield.ai.ui.Forest
import com.agrishield.ai.ui.GuideContent
import com.agrishield.ai.ui.Header
import com.agrishield.ai.ui.HistoryContent
import com.agrishield.ai.ui.HistoryDetail
import com.agrishield.ai.ui.HomeContent
import com.agrishield.ai.ui.Leaf
import com.agrishield.ai.ui.PaleGreen
import com.agrishield.ai.ui.ResultScreen
import com.agrishield.ai.ui.ReviewScreen
import com.agrishield.ai.ui.Warning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {
    private val viewModel: AgriShieldViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = AgriShieldColorScheme) {
                AgriShieldApp(viewModel)
            }
        }
    }
}

@Composable
private fun AgriShieldApp(viewModel: AgriShieldViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()

    LaunchedEffect(state.screen) { scrollState.scrollTo(0) }
    LaunchedEffect(state.errorMessage) {
        if (state.errorMessage != null) scrollState.animateScrollTo(0)
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) viewModel.openSelectedPhoto(uri) }

    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val recordId = viewModel.clearPendingPdfRecord()
        if (uri != null && recordId.isNotBlank()) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        val record = ScanHistory.all(context).first { it.id == recordId }
                        ScanPdfReport.write(context, record, uri)
                    }.isSuccess
                }
                Toast.makeText(
                    context,
                    context.getString(if (saved) R.string.pdf_saved else R.string.pdf_failed),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    fun savePdf(record: ScanRecord) {
        viewModel.setPendingPdfRecord(record.id)
        pdfLauncher.launch(ScanPdfReport.fileName(record))
    }

    fun sharePdf(record: ScanRecord) {
        scope.launch {
            val intent = viewModel.createShareIntent(record)
            if (intent != null) {
                runCatching {
                    context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_pdf)))
                }.onFailure {
                    Toast.makeText(context, context.getString(R.string.pdf_failed), Toast.LENGTH_LONG).show()
                }
            } else {
                Toast.makeText(context, context.getString(R.string.pdf_failed), Toast.LENGTH_LONG).show()
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setError(null)
            viewModel.navigateTo(AppScreen.CAMERA)
        } else {
            viewModel.setError(R.string.camera_permission)
        }
    }

    BackHandler(enabled = state.screen != AppScreen.HOME) {
        viewModel.handleBack()
    }

    Surface(modifier = Modifier.fillMaxSize().systemBarsPadding(), color = Cream) {
        if (state.screen == AppScreen.CAMERA) {
            CameraScreen(
                onBack = { viewModel.navigateTo(AppScreen.HOME) },
                onCaptured = { file -> viewModel.openSelectedPhoto(Uri.fromFile(file), file.absolutePath) },
                onCameraError = {
                    viewModel.setError(R.string.camera_unavailable)
                    viewModel.navigateTo(AppScreen.HOME, clearError = false)
                },
            )
        } else {
            Column(Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(scrollState)
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                        Header()
                        Spacer(Modifier.height(18.dp))
                        state.errorMessage?.let { id ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Warning),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            ) {
                                Text(stringResource(id), color = Forest, modifier = Modifier.padding(16.dp))
                            }
                        }

                        when (state.screen) {
                            AppScreen.HOME -> HomeContent(
                                selectedCrop = state.selectedCrop,
                                onCropSelected = viewModel::selectCrop,
                                latest = state.history.firstOrNull(),
                                onRecent = viewModel::openRecord,
                                working = state.working,
                                onCamera = {
                                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                        viewModel.navigateTo(AppScreen.CAMERA)
                                    } else {
                                        permissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                },
                                onGallery = {
                                    galleryLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                            )
                            AppScreen.GUIDE -> GuideContent(
                                selectedCrop = state.guideCrop,
                                onSelectCrop = viewModel::selectGuideCrop,
                            )
                            AppScreen.HISTORY -> HistoryContent(
                                records = state.history,
                                filter = state.historyFilter,
                                onFilterChange = viewModel::selectHistoryFilter,
                                onStart = { viewModel.navigateTo(AppScreen.HOME) },
                                onRecord = viewModel::openRecord,
                            )
                            AppScreen.REVIEW -> {
                                val record = state.history.firstOrNull { it.id == state.activeScanId }
                                ReviewScreen(
                                    selectedCrop = state.selectedCrop,
                                    photoUri = Uri.parse(state.photoUriText),
                                    photoQuality = state.photoQuality,
                                    working = state.working,
                                    showPdfActions = state.errorMessage != null && record != null,
                                    onBack = { viewModel.returnHome() },
                                    onAnalyze = { viewModel.analyzeCurrentPhoto() },
                                    onCancelAnalysis = { viewModel.cancelAnalysis() },
                                    onSavePdf = record?.let { { savePdf(it) } },
                                    onSharePdf = record?.let { { sharePdf(it) } },
                                )
                            }
                            AppScreen.RESULT -> {
                                val diagnosis = AgriShieldViewModel.parseDiagnosis(state.resultPayload)
                                if (diagnosis != null) {
                                    val record = state.history.firstOrNull { it.id == state.activeScanId }
                                    ResultScreen(
                                        crop = state.selectedCrop,
                                        diagnosis = diagnosis,
                                        onNewScan = { viewModel.returnHome() },
                                        onSavePdf = record?.let { { savePdf(it) } },
                                        onSharePdf = record?.let { { sharePdf(it) } },
                                    )
                                }
                            }
                            AppScreen.HISTORY_DETAIL -> {
                                state.history.firstOrNull { it.id == state.selectedRecordId }?.let { record ->
                                    HistoryDetail(
                                        record = record,
                                        onBack = { viewModel.navigateTo(AppScreen.HISTORY) },
                                        onNewScan = { viewModel.returnHome() },
                                        onRetry = { viewModel.retryFromHistory(record) },
                                        onSavePdf = { savePdf(record) },
                                        onSharePdf = { sharePdf(record) },
                                        onDelete = { viewModel.deleteRecord(record.id) },
                                    )
                                }
                            }
                            AppScreen.CAMERA -> Unit
                        }
                        Spacer(Modifier.height(22.dp))
                    }
                }
                if (state.screen in setOf(AppScreen.HOME, AppScreen.GUIDE, AppScreen.HISTORY)) {
                    BottomNavigation(state.screen) { destination ->
                        viewModel.navigateTo(destination)
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomNavigation(screen: AppScreen, onSelect: (AppScreen) -> Unit) {
    Surface(shadowElevation = 10.dp, color = Color.White) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                AppScreen.HOME to R.string.home,
                AppScreen.GUIDE to R.string.guide,
                AppScreen.HISTORY to R.string.history,
            ).forEach { (destination, label) ->
                val selected = screen == destination
                Box(
                    modifier = Modifier.weight(1f)
                        .background(if (selected) PaleGreen else Color.Transparent, RoundedCornerShape(16.dp))
                        .clickable { onSelect(destination) }
                        .padding(vertical = 12.dp, horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(label),
                        color = if (selected) Forest else Leaf,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
