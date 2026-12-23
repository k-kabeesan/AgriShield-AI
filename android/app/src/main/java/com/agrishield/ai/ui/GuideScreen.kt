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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agrishield.ai.GuidanceRepository
import com.agrishield.ai.R

@Composable
fun GuideContent(
    selectedCrop: String,
    onSelectCrop: (String) -> Unit,
) {
    val context = LocalContext.current
    val language = LocalConfiguration.current.locales[0].language.let { if (it == "si" || it == "ta") it else "en" }
    val entries = remember(selectedCrop, language) {
        GuidanceRepository.listForCrop(context, selectedCrop, language)
    }

    Text(
        stringResource(R.string.guide),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        color = Forest,
    )
    Spacer(Modifier.height(6.dp))
    Text(stringResource(R.string.guide_intro), color = Leaf, style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(14.dp))

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("rice", "tomato", "chilli").forEach { crop ->
            FilterChip(
                selected = selectedCrop == crop,
                onClick = { onSelectCrop(crop) },
                label = { Text(stringResource(cropLabel(crop))) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = PaleGreen,
                    selectedLabelColor = Forest,
                ),
            )
        }
    }
    Spacer(Modifier.height(16.dp))

    entries.forEach { entry ->
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Forest,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.symptoms_heading),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Leaf,
                )
                Spacer(Modifier.height(3.dp))
                Text(entry.symptoms, color = Forest, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.next_step_heading),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Leaf,
                )
                Spacer(Modifier.height(3.dp))
                Text(entry.next, color = Forest, style = MaterialTheme.typography.bodyMedium)
                val safeUri = remember(entry.source) {
                    Uri.parse(entry.source).takeIf { it.scheme == "https" && !it.host.isNullOrBlank() }
                }
                if (safeUri != null) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, safeUri))
                        } catch (_: ActivityNotFoundException) {
                            // Device has no browser.
                        }
                    }) {
                        Text(stringResource(R.string.open_source))
                    }
                }
            }
        }
    }
}
