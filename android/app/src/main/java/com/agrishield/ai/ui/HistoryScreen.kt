package com.agrishield.ai.ui

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.agrishield.ai.R
import com.agrishield.ai.ScanRecord
import java.io.File

@Composable
fun HistoryRow(record: ScanRecord, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            HistoryThumbnail(record.previewPath)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(stringResource(cropLabel(record.crop)), color = Forest, fontWeight = FontWeight.Bold)
                Text(scanDate(record), style = MaterialTheme.typography.bodySmall, color = Leaf)
                Spacer(Modifier.height(6.dp))
                StatusPill(record.status)
            }
            Text("›", color = Leaf, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
fun HistoryContent(
    records: List<ScanRecord>,
    filter: String,
    onFilterChange: (String) -> Unit,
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
    Spacer(Modifier.height(14.dp))

    if (records.isEmpty()) {
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_leaf),
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                )
                Spacer(Modifier.height(12.dp))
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
        return
    }

    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf("all" to R.string.filter_all, "rice" to R.string.rice, "tomato" to R.string.tomato, "chilli" to R.string.chilli)
            .forEach { (key, labelId) ->
                FilterChip(
                    selected = filter == key,
                    onClick = { onFilterChange(key) },
                    label = { Text(stringResource(labelId)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PaleGreen,
                        selectedLabelColor = Forest,
                    ),
                )
            }
    }
    Spacer(Modifier.height(14.dp))

    val visible = remember(records, filter) {
        if (filter == "all") records else records.filter { it.crop == filter }
    }
    if (visible.isEmpty()) {
        Text(stringResource(R.string.no_matching_history), color = Leaf, modifier = Modifier.padding(vertical = 16.dp))
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 1200.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            userScrollEnabled = false,
        ) {
            items(visible, key = { it.id }) { record ->
                HistoryRow(record) { onRecord(record) }
            }
        }
    }
}

@Composable
fun HistoryDetail(
    record: ScanRecord,
    onBack: () -> Unit,
    onNewScan: () -> Unit,
    onRetry: () -> Unit,
    onSavePdf: () -> Unit,
    onSharePdf: () -> Unit,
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
                    Text(stringResource(R.string.delete), color = Danger)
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
        AgriShieldViewModel.parseDiagnosis(record.resultJson)?.let { result ->
            ResultScreen(record.crop, result, onNewScan, onSavePdf, onSharePdf)
        }
    } else {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (record.status == "unavailable") Warning else if (record.status == "error") DangerBg else PaleGreen,
            ),
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text(scanStatus(record), color = Forest, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.history_no_result), color = Forest)
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onRetry,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(stringResource(R.string.retry_analysis)) }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = onSavePdf,
                modifier = Modifier.weight(1f).height(52.dp),
            ) { Text(stringResource(R.string.save_pdf)) }
            OutlinedButton(
                onClick = onSharePdf,
                modifier = Modifier.weight(1f).height(52.dp),
            ) { Text(stringResource(R.string.share_pdf)) }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onNewScan,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(stringResource(R.string.new_scan)) }
    }
    Spacer(Modifier.height(14.dp))
    TextButton(onClick = { confirmDelete = true }) {
        Text(stringResource(R.string.delete_check), color = Danger)
    }
}
