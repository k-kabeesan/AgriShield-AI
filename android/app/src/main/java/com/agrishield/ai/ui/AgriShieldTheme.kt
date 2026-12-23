package com.agrishield.ai.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agrishield.ai.ImageUtils
import com.agrishield.ai.R
import com.agrishield.ai.ScanRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

val Forest = Color(0xFF153A2C)
val Leaf = Color(0xFF2F7953)
val Cream = Color(0xFFF6F5EE)
val PaleGreen = Color(0xFFE7F0E6)
val SoftBorder = Color(0xFFD5DFD4)
val Warning = Color(0xFFFFF1D2)
val Danger = Color(0xFFB33A2B)
val DangerBg = Color(0xFFFDECE9)

val AgriShieldColorScheme = lightColorScheme(
    primary = Forest,
    onPrimary = Color.White,
    secondary = Leaf,
    onSecondary = Color.White,
    background = Cream,
    onBackground = Forest,
    surface = Color.White,
    onSurface = Forest,
)

fun cropLabel(crop: String): Int = when (crop) {
    "rice" -> R.string.rice
    "tomato" -> R.string.tomato
    else -> R.string.chilli
}

fun cropIcon(crop: String): Int = when (crop) {
    "rice" -> R.drawable.ic_crop_rice
    "tomato" -> R.drawable.ic_crop_tomato
    else -> R.drawable.ic_crop_chilli
}

@Composable
fun scanStatus(record: ScanRecord): String = stringResource(
    when (record.status) {
        "supported" -> R.string.result_ready
        "uncertain" -> R.string.not_certain
        "unavailable" -> R.string.analysis_not_ready
        "error" -> R.string.check_failed
        else -> R.string.photo_saved
    }
)

@Composable
fun StatusPill(status: String) {
    val (bg, fg, label) = when (status) {
        "supported" -> Triple(PaleGreen, Forest, R.string.result_ready)
        "uncertain" -> Triple(Warning, Forest, R.string.not_certain)
        "unavailable" -> Triple(Warning, Forest, R.string.pdf_analysis_unavailable)
        "error" -> Triple(DangerBg, Danger, R.string.check_failed)
        else -> Triple(PaleGreen, Leaf, R.string.photo_saved)
    }
    Surface(color = bg, shape = RoundedCornerShape(999.dp)) {
        Text(
            text = stringResource(label),
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun scanDate(record: ScanRecord): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(record.createdAt, locale) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
            .format(Date(record.createdAt))
    }
}

@Composable
fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(R.drawable.agrishield_logo),
            contentDescription = stringResource(R.string.app_name),
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(48.dp),
        )
        Column(Modifier.padding(start = 12.dp)) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Forest,
            )
            Text(
                stringResource(R.string.tagline),
                style = MaterialTheme.typography.bodySmall,
                color = Leaf,
            )
        }
    }
}

@Composable
fun SectionTitle(number: String, titleId: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(32.dp).background(PaleGreen, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(number, color = Leaf, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
        }
        Text(
            stringResource(titleId),
            modifier = Modifier.padding(start = 10.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Forest,
        )
    }
}

@Composable
fun CropSummary(crop: String) {
    Surface(color = PaleGreen, shape = RoundedCornerShape(999.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(cropIcon(crop)),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                stringResource(cropLabel(crop)),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Forest,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

@Composable
fun HistoryThumbnail(path: String) {
    val cacheKey = "thumb:$path"
    val bitmap by produceState<Bitmap?>(initialValue = ImageUtils.getCachedBitmap(cacheKey), path) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching { BitmapFactory.decodeFile(path) }.getOrNull()?.also {
                    ImageUtils.putCachedBitmap(cacheKey, it)
                }
            }
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = stringResource(R.string.photo_alt),
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)),
        )
    } else {
        Box(Modifier.size(72.dp).background(PaleGreen, RoundedCornerShape(14.dp)))
    }
}

@Composable
fun PhotoPreview(uri: Uri) {
    val context = LocalContext.current
    val cacheKey = "preview:$uri"
    val bitmap by produceState<Bitmap?>(initialValue = ImageUtils.getCachedBitmap(cacheKey), uri) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    ImageUtils.decodeOrientedBitmap(context, uri, maxDimension = 1400, minDimension = 1)
                }.getOrNull()?.also {
                    ImageUtils.putCachedBitmap(cacheKey, it)
                }
            }
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = stringResource(R.string.photo_alt),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(1.25f).clip(RoundedCornerShape(18.dp)),
        )
    } else {
        Box(Modifier.fillMaxWidth().height(220.dp).background(PaleGreen, RoundedCornerShape(18.dp)))
    }
}
