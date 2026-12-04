package io.github.alexknight0.notes.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.alexknight0.notes.decodeDataUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val zone get() = ZoneId.systemDefault()

/** "8 Nov" (with the year if it isn't this year), for list items. */
fun shortDate(ms: Long?): String {
    if (ms == null) return ""
    val d = Instant.ofEpochMilli(ms).atZone(zone)
    val pattern = if (d.year != java.time.LocalDate.now().year) "d MMM yyyy" else "d MMM"
    return d.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

/** "Fri, 4 Dec, 3:00 pm" */
fun formatDate(ms: Long): String {
    val d = Instant.ofEpochMilli(ms).atZone(zone)
    val pattern = if (d.year != java.time.LocalDate.now().year) "EEE, d MMM yyyy, h:mm a" else "EEE, d MMM, h:mm a"
    return d.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val c = LocalNotes.current
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = modifier.fillMaxWidth(), shape = shape, color = c.surface, shadowElevation = 1.dp,
        onClick = onClick ?: {}, enabled = onClick != null,
    ) { content() }
}

@Composable
fun Pill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false, primary: Boolean = false) {
    val c = LocalNotes.current
    val bg = when { primary -> c.accent; else -> c.surface2 }
    val fg = when { primary -> Color.White; danger -> c.danger; else -> c.text }
    Box(
        modifier.clip(RoundedCornerShape(50)).background(bg).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color? = null) {
    val c = LocalNotes.current
    val on = color ?: c.accent
    Box(
        modifier.clip(RoundedCornerShape(50))
            .background(if (selected) on.copy(alpha = 0.18f) else c.surface2)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    ) { Text(text, color = if (selected) (color ?: c.accentInk) else c.text, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) }
}

@Composable
fun Empty(text: String) {
    Text(text, color = LocalNotes.current.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(32.dp))
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), color = LocalNotes.current.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp, modifier = modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp))
}

@Composable
fun Dot(color: Color, size: Int = 10) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(color))
}

val ListPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp)
val ListSpacing = Arrangement.spacedBy(8.dp)

@Composable
fun ConfirmDialog(text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A photo from a stored data URL; decoded off the main thread. */
@Composable
fun DataImage(url: String, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, url) {
        value = withContext(Dispatchers.Default) { decodeDataUrl(url)?.asImageBitmap() }
    }
    val b = bmp
    if (b != null) Image(b, null, modifier, contentScale = contentScale)
    else Box(modifier.background(LocalNotes.current.surface2))
}

@Composable
fun Thumbs(images: List<String>, onOpen: (Int) -> Unit) {
    if (images.isEmpty()) return
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        images.forEachIndexed { i, url ->
            DataImage(url, Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)).clickable { onOpen(i) })
        }
    }
}

/** Full-screen photo viewer: swipe between photos, tap to close. */
@Composable
fun Lightbox(images: List<String>, start: Int, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val pager = rememberPagerState(start) { images.size }
        Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onClose)) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
                DataImage(images[i], Modifier.fillMaxSize(), ContentScale.Fit)
            }
            if (images.size > 1) Text("${pager.currentPage + 1} / ${images.size}", color = Color.White,
                modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp))
        }
    }
}
