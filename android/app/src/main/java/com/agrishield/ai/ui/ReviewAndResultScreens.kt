package com.agrishield.ai.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agrishield.ai.DiagnosisResult
import com.agrishield.ai.GuidanceRepository
import com.agrishield.ai.PhotoQuality
import com.agrishield.ai.R
import kotlin.math.roundToInt

@Composable
fun ReviewScreen(
    selectedCrop: String,
    photoUri: Uri,
    photoQuality: PhotoQuality,
    working: Boolean,
    showPdfActions: Boolean,
    onBack: () -> Unit,
    onAnalyze: () -> Unit,
    onCancelAnalysis: () -> Unit,
    onSavePdf: (() -> Unit)?,
    onSharePdf: (() -> Unit)?,
) {
    if (showPdfActions && !working && onSavePdf != null && onSharePdf != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            OutlinedButton(onClick = onSavePdf, modifier = Modifier.weight(1f).height(50.dp)) {
                Text(stringResource(R.string.save_pdf))
            }
            OutlinedButton(onClick = onSharePdf, modifier = Modifier.weight(1f).height(50.dp)) {
                Text(stringResource(R.string.share_pdf))
            }
        }
    }

    OutlinedButton(onClick = onBack) { Text(stringResource(R.string.back)) }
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
    PhotoPreview(photoUri)
    Spacer(Modifier.height(12.dp))

    val (qualityBg, qualityTextId) = when (photoQuality) {
        PhotoQuality.GOOD -> PaleGreen to R.string.quality_good
        PhotoQuality.TOO_DARK -> Warning to R.string.quality_dark
        PhotoQuality.BLURRY -> Warning to R.string.quality_blurry
    }
    Surface(color = qualityBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(qualityTextId),
            color = Forest,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }

    Spacer(Modifier.height(12.dp))
    Text(stringResource(R.string.photo_hint), color = Forest)
    Spacer(Modifier.height(18.dp))

    Button(
        onClick = onAnalyze,
        enabled = !working,
        modifier = Modifier.fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(16.dp),
    ) {
        if (working) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(20.dp).padding(end = 2.dp),
            )
            Text(
                stringResource(R.string.working),
                modifier = Modifier.padding(start = 10.dp),
            )
        } else {
            Text(stringResource(R.string.analyze), fontWeight = FontWeight.SemiBold)
        }
    }

    if (working) {
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onCancelAnalysis,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Text(stringResource(R.string.cancel))
        }
    }

    Spacer(Modifier.height(12.dp))
    Text(
        stringResource(R.string.saved_on_device),
        style = MaterialTheme.typography.bodySmall,
        color = Leaf,
    )
}

@Composable
fun ResultScreen(
    crop: String,
    diagnosis: DiagnosisResult,
    onNewScan: () -> Unit,
    onSavePdf: (() -> Unit)? = null,
    onSharePdf: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val language = LocalConfiguration.current.locales[0].language.let { if (it == "si" || it == "ta") it else "en" }
    val guidance = remember(crop, diagnosis.condition, language) {
        GuidanceRepository.getGuidance(context, crop, diagnosis.condition, language)
    }

    Text(
        stringResource(R.string.result_heading),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = Forest,
    )
    Spacer(Modifier.height(14.dp))
    val supported = diagnosis.status == "supported" && guidance != null
    if (supported) {
        Text(stringResource(R.string.draft_notice), style = MaterialTheme.typography.bodySmall, color = Forest)
        Spacer(Modifier.height(12.dp))
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = if (supported) PaleGreen else Warning),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text(
                stringResource(if (supported) R.string.possible_condition else R.string.not_certain),
                color = Forest,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            if (supported) {
                Text(
                    guidance!!.title,
                    color = Forest,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
            } else {
                Text(stringResource(R.string.uncertain_message), color = Forest)
            }
            Spacer(Modifier.height(10.dp))
            val pct = (diagnosis.confidence * 100).roundToInt().coerceIn(0, 100)
            Text(
                stringResource(R.string.confidence_label, pct),
                color = Forest,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { (diagnosis.confidence.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                color = if (supported) Leaf else Forest,
                trackColor = Color.White.copy(alpha = 0.7f),
            )
        }
    }
    if (supported) {
        Spacer(Modifier.height(20.dp))
        if (diagnosis.condition == "healthy") {
            Text(stringResource(R.string.healthy_message), color = Forest)
            Spacer(Modifier.height(14.dp))
        }
        Text(stringResource(R.string.symptoms_heading), fontWeight = FontWeight.Bold, color = Forest)
        Spacer(Modifier.height(4.dp))
        Text(guidance!!.symptoms, color = Forest)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.next_step_heading), fontWeight = FontWeight.Bold, color = Forest)
        Spacer(Modifier.height(4.dp))
        Text(guidance.next, color = Forest)
        val safeUri = remember(guidance.source) {
            Uri.parse(guidance.source).takeIf { it.scheme == "https" && !it.host.isNullOrBlank() }
        }
        if (safeUri != null) {
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.source_heading), fontWeight = FontWeight.Bold, color = Forest)
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, safeUri))
                } catch (_: ActivityNotFoundException) {
                    // Device has no browser.
                }
            }) { Text(stringResource(R.string.open_source)) }
        }
    }
    Spacer(Modifier.height(22.dp))
    if (onSavePdf != null || onSharePdf != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            onSavePdf?.let { save ->
                OutlinedButton(onClick = save, modifier = Modifier.weight(1f).height(52.dp)) {
                    Text(stringResource(R.string.save_pdf))
                }
            }
            onSharePdf?.let { share ->
                OutlinedButton(onClick = share, modifier = Modifier.weight(1f).height(52.dp)) {
                    Text(stringResource(R.string.share_pdf))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
    Button(
        onClick = onNewScan,
        modifier = Modifier.fillMaxWidth().height(54.dp),
        shape = RoundedCornerShape(16.dp),
    ) { Text(stringResource(R.string.new_scan), fontWeight = FontWeight.SemiBold) }
}
