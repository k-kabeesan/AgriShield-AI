package com.agrishield.ai

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

private val Forest = Color(0xFF153A2C)
private val Leaf = Color(0xFF2F7953)
private val Cream = Color(0xFFF6F5EE)
private val PaleGreen = Color(0xFFE7F0E6)
private val Warning = Color(0xFFFFF1D2)

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Forest, onPrimary = Color.White, background = Cream, surface = Color.White)) {
                AgriShieldApp()
            }
        }
    }
}

private data class Guidance(val title: String, val symptoms: String, val next: String, val source: String)

@Composable
private fun AgriShieldApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedCrop by rememberSaveable { mutableStateOf("rice") }
    var screen by rememberSaveable { mutableStateOf("home") }
    var photoText by rememberSaveable { mutableStateOf("") }
    var ownedPhotoPath by rememberSaveable { mutableStateOf("") }
    var activeScanId by rememberSaveable { mutableStateOf("") }
    var selectedRecordId by rememberSaveable { mutableStateOf("") }
    var pendingPdfRecordId by rememberSaveable { mutableStateOf("") }
    var resultPayload by rememberSaveable { mutableStateOf("") }
    var errorMessage by rememberSaveable { mutableStateOf<Int?>(null) }
    var working by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(ScanHistory.all(context)) }
    val scrollState = rememberScrollState()
    LaunchedEffect(screen) { scrollState.scrollTo(0) }
    LaunchedEffect(errorMessage) {
        if (errorMessage != null) scrollState.animateScrollTo(0)
    }

    fun clearOwnedPhoto() {
        if (ownedPhotoPath.isNotBlank()) File(ownedPhotoPath).delete()
        ownedPhotoPath = ""
    }

    fun openSelectedPhoto(uri: Uri, ownedPath: String = "") {
        clearOwnedPhoto()
        ownedPhotoPath = ownedPath
        errorMessage = null
        working = true
        scope.launch {
            try {
                val record = ScanHistory.add(context, selectedCrop, uri)
                history = ScanHistory.all(context)
                activeScanId = record.id
                photoText = uri.toString()
                screen = "review"
            } catch (_: Exception) {
                clearOwnedPhoto()
                errorMessage = R.string.invalid_photo
                screen = "home"
            } finally {
                working = false
            }
        }
    }

    val galleryLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) openSelectedPhoto(uri) }
    val pdfLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val recordId = pendingPdfRecordId
        pendingPdfRecordId = ""
        if (uri != null && recordId.isNotBlank()) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        val record = ScanHistory.all(context).first { it.id == recordId }
                        ScanPdfReport.write(context, record, uri)
                    }.isSuccess
                }
                Toast.makeText(
                    context, context.getString(if (saved) R.string.pdf_saved else R.string.pdf_failed),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
    fun savePdf(record: ScanRecord) {
        pendingPdfRecordId = record.id
        pdfLauncher.launch(ScanPdfReport.fileName(record))
    }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            errorMessage = null
            screen = "camera"
        } else errorMessage = R.string.camera_permission
    }

    fun returnHome() {
        clearOwnedPhoto()
        photoText = ""
        errorMessage = null
        screen = "home"
    }

    BackHandler(enabled = screen != "home") {
        when (screen) {
            "history_detail" -> screen = "history"
            "history" -> screen = "home"
            else -> returnHome()
        }
    }

    Surface(modifier = Modifier.fillMaxSize().systemBarsPadding(), color = Cream) {
        if (screen == "camera") {
            CameraScreen(
                onBack = { screen = "home" },
                onCaptured = { file -> openSelectedPhoto(Uri.fromFile(file), file.absolutePath) },
                onCameraError = { errorMessage = R.string.camera_unavailable; screen = "home" },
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
                        errorMessage?.let { id ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Warning),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            ) {
                                Text(stringResource(id), color = Forest, modifier = Modifier.padding(16.dp))
                            }
                        }
                        if (screen == "review" && errorMessage != null && !working) {
                            history.firstOrNull { it.id == activeScanId }?.let { record ->
                                OutlinedButton(
                                    onClick = { savePdf(record) },
                                    modifier = Modifier.fillMaxWidth().height(52.dp).padding(bottom = 8.dp),
                                ) { Text(stringResource(R.string.save_pdf)) }
                            }
                        }
                        when (screen) {
                            "home" -> {
                                HomeContent(
                                    selectedCrop = selectedCrop,
                                    onCropSelected = { selectedCrop = it },
                                    latest = history.firstOrNull(),
                                    onRecent = { record ->
                                        selectedRecordId = record.id
                                        screen = "history_detail"
                                    },
                                    working = working,
                                    onCamera = {
                                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                            screen = "camera"
                                        } else permissionLauncher.launch(Manifest.permission.CAMERA)
                                    },
                                    onGallery = {
                                        galleryLauncher.launch(
                                            androidx.activity.result.PickVisualMediaRequest(
                                                ActivityResultContracts.PickVisualMedia.ImageOnly
                                            )
                                        )
                                    },
                                )
                            }
                            "history" -> HistoryContent(history, onStart = { screen = "home" }) { record ->
                                selectedRecordId = record.id
                                screen = "history_detail"
                            }
                            "review" -> {
                                OutlinedButton(onClick = { returnHome() }) {
                                    Text(stringResource(R.string.back))
                                }
                                Spacer(Modifier.height(18.dp))
                                Text(
                                    stringResource(R.string.review_photo),
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Forest,
                                )
                                Spacer(Modifier.height(10.dp))
                                CropSummary(selectedCrop)
                                Spacer(Modifier.height(16.dp))
                                PhotoPreview(Uri.parse(photoText))
                                Spacer(Modifier.height(14.dp))
                                Text(stringResource(R.string.photo_hint), color = Forest)
                                Spacer(Modifier.height(18.dp))
                                Button(
                                    onClick = {
                                        val serviceUrl = BuildConfig.API_BASE_URL.trim().trimEnd('/')
                                        if (!isValidServer(serviceUrl)) {
                                            errorMessage = R.string.analysis_not_ready
                                            working = true
                                            scope.launch {
                                                try {
                                                    history = ScanHistory.update(context, activeScanId, "unavailable")
                                                } finally {
                                                    working = false
                                                }
                                            }
                                        } else {
                                            errorMessage = null
                                            working = true
                                            scope.launch {
                                                try {
                                                    val diagnosis = DiagnosisApi.diagnose(
                                                        context, serviceUrl, selectedCrop, Uri.parse(photoText)
                                                    )
                                                    resultPayload = JSONObject()
                                                        .put("condition", diagnosis.condition)
                                                        .put("confidence", diagnosis.confidence)
                                                        .put("status", diagnosis.status)
                                                        .put("model_version", diagnosis.modelVersion)
                                                        .toString()
                                                    history = ScanHistory.update(
                                                        context, activeScanId, diagnosis.status, resultPayload
                                                    )
                                                    clearOwnedPhoto()
                                                    screen = "result"
                                                } catch (exc: DiagnosisException) {
                                                    errorMessage = when (exc.code) {
                                                        "model_not_ready" -> R.string.model_unavailable
                                                        "invalid_image", "unsupported_media" -> R.string.invalid_photo
                                                        else -> R.string.network_error
                                                    }
                                                    history = ScanHistory.update(
                                                        context, activeScanId,
                                                        if (exc.code == "model_not_ready") "unavailable" else "error",
                                                    )
                                                } catch (_: Exception) {
                                                    errorMessage = R.string.network_error
                                                    history = ScanHistory.update(context, activeScanId, "error")
                                                } finally {
                                                    working = false
                                                }
                                            }
                                        }
                                    },
                                    enabled = !working,
                                    modifier = Modifier.fillMaxWidth().height(56.dp),
                                ) { Text(stringResource(if (working) R.string.working else R.string.analyze)) }
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    stringResource(R.string.saved_on_device),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Leaf,
                                )
                            }
                            "result" -> {
                                val diagnosis = parseDiagnosis(resultPayload)
                                if (diagnosis != null) {
                                    val record = history.firstOrNull { it.id == activeScanId }
                                    ResultScreen(
                                        selectedCrop, diagnosis, onNewScan = { returnHome() },
                                        onSavePdf = record?.let { { savePdf(it) } },
                                    )
                                }
                            }
                            "history_detail" -> {
                                history.firstOrNull { it.id == selectedRecordId }?.let { record ->
                                    HistoryDetail(
                                        record = record,
                                        onBack = { screen = "history" },
                                        onNewScan = { returnHome() },
                                        onSavePdf = { savePdf(record) },
                                        onDelete = {
                                            scope.launch {
                                                history = ScanHistory.remove(context, record.id)
                                                screen = "history"
                                            }
                                        },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(22.dp))
                    }
                }
                if (screen == "home" || screen == "history") {
                    BottomNavigation(screen) { destination ->
                        errorMessage = null
                        screen = destination
                    }
                }
            }
        }
    }
}

private fun parseDiagnosis(payload: String): DiagnosisResult? = runCatching {
    val data = JSONObject(payload)
    DiagnosisResult(
        data.optString("condition").takeIf { it.isNotBlank() && it != "null" },
        data.getDouble("confidence"),
        data.getString("status"),
        data.getString("model_version"),
    )
}.getOrNull()


private fun isValidServer(value: String): Boolean = runCatching {
    val parsed = Uri.parse(value)
    parsed.scheme == "https" && !parsed.host.isNullOrBlank()
}.getOrDefault(false)

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(R.drawable.agrishield_logo),
            contentDescription = stringResource(R.string.app_name),
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(52.dp),
        )
        Column(Modifier.padding(start = 12.dp)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Forest)
            Text(stringResource(R.string.tagline), style = MaterialTheme.typography.bodySmall, color = Forest)
        }
    }
}

@Composable
private fun LanguagePicker() {
    val language = LocalConfiguration.current.locales[0].language
    Text(stringResource(R.string.language), style = MaterialTheme.typography.labelLarge, color = Forest)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("en" to "English", "si" to "සිංහල", "ta" to "தமிழ்").forEach { (tag, label) ->
            FilterChip(
                selected = language == tag,
                onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) },
                label = { Text(label) },
            )
        }
    }
}

@Composable
private fun HomeContent(
    selectedCrop: String,
    onCropSelected: (String) -> Unit,
    latest: ScanRecord?,
    onRecent: (ScanRecord) -> Unit,
    working: Boolean,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
) {
    LanguagePicker()
    Spacer(Modifier.height(20.dp))
    SectionTitle("01", R.string.select_crop)
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        CropTile("\uD83C\uDF3E", R.string.rice, selectedCrop == "rice", Modifier.weight(1f)) { onCropSelected("rice") }
        CropTile("\uD83C\uDF45", R.string.tomato, selectedCrop == "tomato", Modifier.weight(1f)) { onCropSelected("tomato") }
        CropTile("\uD83C\uDF36\uFE0F", R.string.chilli, selectedCrop == "chilli", Modifier.weight(1f)) { onCropSelected("chilli") }
    }
    Spacer(Modifier.height(24.dp))
    SectionTitle("02", R.string.add_photo)
    Spacer(Modifier.height(12.dp))
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text(stringResource(R.string.photo_hint), color = Forest)
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onCamera, enabled = !working,
                modifier = Modifier.fillMaxWidth().height(54.dp),
            ) { Text(stringResource(R.string.take_photo)) }
            Spacer(Modifier.height(9.dp))
            OutlinedButton(
                onClick = onGallery, enabled = !working,
                modifier = Modifier.fillMaxWidth().height(54.dp),
            ) { Text(stringResource(R.string.choose_photo)) }
            Spacer(Modifier.height(13.dp))
            Text(stringResource(R.string.saved_on_device), style = MaterialTheme.typography.bodySmall, color = Leaf)
        }
    }
    if (latest != null) {
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.recent_check), style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold, color = Forest,
        )
        Spacer(Modifier.height(10.dp))
        HistoryRow(latest) { onRecent(latest) }
    }
}

@Composable
private fun SectionTitle(number: String, titleId: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).background(PaleGreen, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) { Text(number, color = Leaf, fontWeight = FontWeight.Bold) }
        Text(
            stringResource(titleId), modifier = Modifier.padding(start = 10.dp),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Forest,
        )
    }
}

@Composable
private fun CropTile(
    emoji: String, labelId: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier.height(108.dp)
            .background(if (selected) PaleGreen else Color.White, shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) Leaf else Color(0xFFD9DFD7), shape)
            .clickable(onClick = onClick).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(emoji, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(5.dp))
        Text(
            stringResource(labelId), color = Forest,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, maxLines = 2,
        )
    }
}

@Composable
private fun BottomNavigation(screen: String, onSelect: (String) -> Unit) {
    Surface(shadowElevation = 10.dp, color = Color.White) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            listOf("home" to R.string.home, "history" to R.string.history).forEach { (destination, label) ->
                val selected = screen == destination
                Box(
                    modifier = Modifier.weight(1f)
                        .background(if (selected) PaleGreen else Color.Transparent, RoundedCornerShape(16.dp))
                        .clickable { onSelect(destination) }.padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(label), color = if (selected) Forest else Leaf,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun CropSummary(crop: String) {
    Text(
        stringResource(cropLabel(crop)),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = Leaf,
    )
}

private fun cropLabel(crop: String): Int = when (crop) {
    "rice" -> R.string.rice
    "tomato" -> R.string.tomato
    else -> R.string.chilli
}

@Composable
private fun scanStatus(record: ScanRecord): String = stringResource(
    when (record.status) {
        "supported" -> R.string.result_ready
        "uncertain" -> R.string.not_certain
        "unavailable" -> R.string.analysis_not_ready
        "error" -> R.string.check_failed
        else -> R.string.photo_saved
    }
)

@Composable
private fun scanDate(record: ScanRecord): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(record.createdAt, locale) {
        java.text.DateFormat.getDateTimeInstance(
            java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, locale
        ).format(java.util.Date(record.createdAt))
    }
}

@Composable
private fun HistoryThumbnail(path: String) {
    val bitmap by produceState<Bitmap?>(initialValue = null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = stringResource(R.string.photo_alt),
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(72.dp).background(PaleGreen, RoundedCornerShape(14.dp)),
        )
    } else Box(Modifier.size(72.dp).background(PaleGreen, RoundedCornerShape(14.dp)))
}

@Composable
private fun HistoryRow(record: ScanRecord, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            HistoryThumbnail(record.previewPath)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(stringResource(cropLabel(record.crop)), color = Forest, fontWeight = FontWeight.Bold)
                Text(scanDate(record), style = MaterialTheme.typography.bodySmall, color = Leaf)
                Spacer(Modifier.height(4.dp))
                Text(scanStatus(record), style = MaterialTheme.typography.bodySmall, color = Forest)
            }
            Text("›", color = Leaf, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun HistoryContent(
    records: List<ScanRecord>,
    onStart: () -> Unit,
    onRecord: (ScanRecord) -> Unit,
) {
    Text(
        stringResource(R.string.history),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        color = Forest,
    )
    Spacer(Modifier.height(7.dp))
    Text(stringResource(R.string.history_intro), color = Leaf)
    Spacer(Modifier.height(20.dp))
    if (records.isEmpty()) {
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("\uD83C\uDF3F", style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.empty_history),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Forest,
                )
                Spacer(Modifier.height(7.dp))
                Text(
                    stringResource(R.string.empty_history_hint),
                    color = Leaf,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(18.dp))
                Button(onClick = onStart) { Text(stringResource(R.string.start_check)) }
            }
        }
    } else {
        records.forEach { record ->
            HistoryRow(record) { onRecord(record) }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun HistoryDetail(
    record: ScanRecord,
    onBack: () -> Unit,
    onNewScan: () -> Unit,
    onSavePdf: () -> Unit,
    onDelete: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_check)) },
            text = { Text(stringResource(R.string.delete_check_confirm)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
    OutlinedButton(onClick = onBack) { Text(stringResource(R.string.back)) }
    Spacer(Modifier.height(18.dp))
    Text(
        stringResource(R.string.check_details),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        color = Forest,
    )
    Spacer(Modifier.height(8.dp))
    Text(stringResource(cropLabel(record.crop)) + " · " + scanDate(record), color = Leaf)
    Spacer(Modifier.height(16.dp))
    PhotoPreview(Uri.fromFile(File(record.previewPath)))
    Spacer(Modifier.height(18.dp))
    if (record.resultJson.isNotBlank()) {
        parseDiagnosis(record.resultJson)?.let { result ->
            ResultScreen(record.crop, result, onNewScan, onSavePdf)
        }
    } else {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (record.status == "unavailable") Warning else PaleGreen
            ),
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text(scanStatus(record), color = Forest, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.history_no_result), color = Forest)
            }
        }
        Spacer(Modifier.height(18.dp))
        OutlinedButton(
            onClick = onSavePdf,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(stringResource(R.string.save_pdf)) }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onNewScan,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(stringResource(R.string.new_scan)) }
    }
    Spacer(Modifier.height(14.dp))
    TextButton(onClick = { confirmDelete = true }) {
        Text(stringResource(R.string.delete_check), color = Color(0xFF9F3A27))
    }
}

@Composable
private fun PhotoPreview(uri: Uri) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1400) sample *= 2
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(
                        stream, null, BitmapFactory.Options().apply { inSampleSize = sample }
                    )
                }
            }.getOrNull()
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(), contentDescription = stringResource(R.string.photo_alt),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(1.25f).background(PaleGreen, RoundedCornerShape(18.dp)),
        )
    } else Box(Modifier.fillMaxWidth().height(220.dp).background(PaleGreen, RoundedCornerShape(18.dp)))
}

@Composable
private fun ResultScreen(
    crop: String,
    diagnosis: DiagnosisResult,
    onNewScan: () -> Unit,
    onSavePdf: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val language = LocalConfiguration.current.locales[0].language.let { if (it == "si" || it == "ta") it else "en" }
    val guidance = remember(crop, diagnosis.condition, language) {
        runCatching {
            val data = context.assets.open("content.json").bufferedReader().use { JSONObject(it.readText()) }
            val condition = data.getJSONObject("conditions").getJSONObject("$crop.${diagnosis.condition}")
            val localized = condition.getJSONObject(language)
            Guidance(localized.getString("title"), localized.getString("symptoms"), localized.getString("next"), condition.getString("source"))
        }.getOrNull()
    }
    Text(stringResource(R.string.result_heading), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Forest)
    Spacer(Modifier.height(16.dp))
    val supported = diagnosis.status == "supported" && guidance != null
    if (supported) {
        Text(stringResource(R.string.draft_notice), style = MaterialTheme.typography.bodySmall, color = Forest)
        Spacer(Modifier.height(12.dp))
    }
    Card(colors = CardDefaults.cardColors(containerColor = if (supported) PaleGreen else Warning), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text(stringResource(if (supported) R.string.possible_condition else R.string.not_certain), color = Forest, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            if (supported) Text(guidance!!.title, color = Forest, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            else Text(stringResource(R.string.uncertain_message), color = Forest)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.confidence_label, (diagnosis.confidence * 100).roundToInt()), color = Forest, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (supported) {
        Spacer(Modifier.height(20.dp))
        if (diagnosis.condition == "healthy") Text(stringResource(R.string.healthy_message), color = Forest)
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.symptoms_heading), fontWeight = FontWeight.Bold, color = Forest)
        Text(guidance!!.symptoms, color = Forest)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.next_step_heading), fontWeight = FontWeight.Bold, color = Forest)
        Text(guidance!!.next, color = Forest)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.source_heading), fontWeight = FontWeight.Bold, color = Forest)
        OutlinedButton(onClick = {
            try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(guidance!!.source))) }
            catch (_: ActivityNotFoundException) { /* Device has no browser. */ }
        }) { Text(stringResource(R.string.open_source)) }
    }
    Spacer(Modifier.height(24.dp))
    onSavePdf?.let { save ->
        OutlinedButton(onClick = save, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(stringResource(R.string.save_pdf))
        }
        Spacer(Modifier.height(10.dp))
    }
    Button(onClick = onNewScan, modifier = Modifier.fillMaxWidth().height(54.dp)) { Text(stringResource(R.string.new_scan)) }
}

@Composable
private fun CameraScreen(onBack: () -> Unit, onCaptured: (File) -> Unit, onCameraError: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
    }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        var active = true
        future.addListener({
            if (active) {
                try {
                    val provider = future.get()
                    val preview = Preview.Builder().build().apply { setSurfaceProvider(previewView.surfaceProvider) }
                    val imageCapture = ImageCapture.Builder().build()
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
                    capture = imageCapture
                } catch (_: Exception) { onCameraError() }
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            active = false
            if (future.isDone) runCatching { future.get().unbindAll() }
        }
    }
    Column(Modifier.fillMaxSize().background(Forest).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            OutlinedButton(
                onClick = onBack,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                border = BorderStroke(1.dp, Color.White),
            ) { Text(stringResource(R.string.back)) }
            Image(
                painter = painterResource(R.drawable.agrishield_logo),
                contentDescription = stringResource(R.string.app_name),
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(48.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.photo_hint), color = Color.White, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Spacer(Modifier.height(32.dp))
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { previewView }, modifier = Modifier.weight(1f).fillMaxWidth().background(Color.Black, RoundedCornerShape(18.dp)),
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                val imageCapture = capture ?: return@Button
                val file = File(context.cacheDir, "leaf-${System.currentTimeMillis()}.jpg")
                imageCapture.takePicture(
                    ImageCapture.OutputFileOptions.Builder(file).build(),
                    ContextCompat.getMainExecutor(context),
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) { onCaptured(file) }
                        override fun onError(exception: androidx.camera.core.ImageCaptureException) { file.delete(); onCameraError() }
                    },
                )
            },
            enabled = capture != null,
            modifier = Modifier.fillMaxWidth().height(58.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Forest),
        ) { Text(stringResource(R.string.capture)) }
    }
}
