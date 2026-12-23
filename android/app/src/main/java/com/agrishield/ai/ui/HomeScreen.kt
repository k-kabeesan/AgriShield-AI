package com.agrishield.ai.ui

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.agrishield.ai.R
import com.agrishield.ai.ScanRecord

@Composable
fun LanguagePicker() {
    val language = LocalConfiguration.current.locales[0].language
    Text(stringResource(R.string.language), style = MaterialTheme.typography.labelLarge, color = Forest)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("en" to "English", "si" to "සිංහල", "ta" to "தமிழ்").forEach { (tag, label) ->
            FilterChip(
                selected = language == tag,
                onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) },
                label = { Text(label) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = PaleGreen,
                    selectedLabelColor = Forest,
                ),
            )
        }
    }
}

@Composable
fun HomeContent(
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
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CropTile("rice", selectedCrop == "rice", Modifier.weight(1f)) { onCropSelected("rice") }
        CropTile("tomato", selectedCrop == "tomato", Modifier.weight(1f)) { onCropSelected("tomato") }
        CropTile("chilli", selectedCrop == "chilli", Modifier.weight(1f)) { onCropSelected("chilli") }
    }
    Spacer(Modifier.height(24.dp))
    SectionTitle("02", R.string.add_photo)
    Spacer(Modifier.height(12.dp))
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text(stringResource(R.string.photo_hint), color = Forest, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onCamera,
                enabled = !working,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(stringResource(R.string.take_photo), fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onGallery,
                enabled = !working,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(stringResource(R.string.choose_photo), fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(13.dp))
            Text(stringResource(R.string.saved_on_device), style = MaterialTheme.typography.bodySmall, color = Leaf)
        }
    }
    if (latest != null) {
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.recent_check),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Forest,
        )
        Spacer(Modifier.height(10.dp))
        HistoryRow(latest) { onRecent(latest) }
    }
}

@Composable
private fun CropTile(
    crop: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .height(112.dp)
            .background(if (selected) PaleGreen else Color.White, shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) Leaf else SoftBorder, shape)
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        if (selected) {
            Surface(
                color = Leaf,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.align(Alignment.TopEnd).size(18.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("✓", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(
                painter = painterResource(cropIcon(crop)),
                contentDescription = stringResource(cropLabel(crop)),
                modifier = Modifier.size(34.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(cropLabel(crop)),
                color = Forest,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}
