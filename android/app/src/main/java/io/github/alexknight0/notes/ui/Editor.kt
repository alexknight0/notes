package io.github.alexknight0.notes.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.alexknight0.notes.DEFAULT_DUE_HOUR
import io.github.alexknight0.notes.DateParser
import io.github.alexknight0.notes.MAX_IMAGES
import io.github.alexknight0.notes.Note
import io.github.alexknight0.notes.NotesData
import io.github.alexknight0.notes.compressImage
import io.github.alexknight0.notes.zoneNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

private val TYPES = listOf("task" to "Task", "idea" to "Idea", "thought" to "Thought", "fact" to "Fact")

fun chipDate(kind: String): Long {
    val zone = ZoneId.systemDefault()
    val now = zoneNow(zone)
    if (kind == "today") {
        var d = now.toLocalDate().atTime(17, 0).atZone(zone) // end of the working day...
        if (!d.isAfter(now)) { // ...or an hour from now (rounded up to 15 min) if that's past
            val t = now.plusHours(1)
            val m = (t.minute + 14) / 15 * 15
            d = t.withMinute(0).withSecond(0).withNano(0).plusMinutes(m.toLong())
        }
        return d.toInstant().toEpochMilli()
    }
    val days = if (kind == "tomorrow") 1L else 7L
    return now.toLocalDate().plusDays(days).atTime(DEFAULT_DUE_HOUR, 0).atZone(zone).toInstant().toEpochMilli()
}

/** Full-screen editor, used for new and existing notes. Changes are saved ~0.6 s after you stop typing. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    data: NotesData, notes: List<Note>, req: EditorRequest, onClose: () -> Unit,
    onOpenPhoto: (List<String>, Int) -> Unit, snack: SnackbarHostState,
) {
    val c = LocalNotes.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var base by remember { mutableStateOf(req.note) }
    var id by remember { mutableStateOf(req.note?.id) }
    var type by remember { mutableStateOf(req.type) }
    var text by remember { mutableStateOf(req.note?.text ?: "") }
    var due by remember { mutableStateOf(req.note?.due ?: req.due) }
    val images = remember { mutableStateListOf<String>().apply { addAll(req.note?.images ?: emptyList()) } }
    val tags = remember { mutableStateListOf<String>().apply { addAll(req.note?.tags ?: req.tags) } }
    var tagInput by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf("") }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf<LocalDate?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    fun snapshot() = listOf(type, text.trim(), due, images.toList(), tags.toList())
    var lastSaved by remember { mutableStateOf(snapshot()) }

    fun save() {
        val snap = snapshot()
        if (snap == lastSaved) return
        val t = text.trim()
        val imgs = images.toList(); val tg = tags.toList()
        val b = base
        if (id == null || b == null) {
            if (t.isEmpty() && !(type == "fact" && imgs.isNotEmpty())) return // nothing worth keeping yet
            val nid = data.newNoteId()
            data.createNote(nid, type, t, due, imgs, tg)
            id = nid
            base = Note(nid, type, t, null, null, due, false, imgs, false, tg)
        } else {
            data.saveNote(b, type, t, due, imgs, tg)
            base = b.copy(type = type, text = t, due = due, images = imgs, tags = tg)
        }
        lastSaved = snap
        status = "Saved"
    }

    fun close() {
        if (tagInput.isNotBlank()) { addTagTo(tags, tagInput, notes); tagInput = "" }
        save()
        // A new task with no due date takes one from its text ("dentist fri 3pm"), like the website.
        val nid = id
        if (req.note == null && nid != null && type == "task" && due == null) {
            DateParser.parse(text.trim(), zoneNow())?.let { p ->
                data.updateNote(nid, mapOf("text" to p.text, "due" to com.google.firebase.Timestamp(java.util.Date(p.millis))))
            }
        }
        onClose()
    }

    BackHandler { close() }
    val key = snapshot()
    LaunchedEffect(key) {
        if (key == lastSaved) return@LaunchedEffect
        status = "Saving…"
        delay(600)
        save()
    }
    LaunchedEffect(Unit) { if (req.note == null) focus.requestFocus() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_IMAGES)) { uris ->
        scope.launch {
            for (uri in uris) {
                if (images.size >= MAX_IMAGES) { hint = "Photo limit reached ($MAX_IMAGES)"; break }
                val url = withContext(Dispatchers.IO) { compressImage(context, uri) }
                if (url != null) images.add(url) else hint = "Couldn't read that image"
            }
        }
    }

    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { close() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Close", tint = c.text) }
            Text(if (req.note == null && id == null) "New note" else "Edit note", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = c.text, modifier = Modifier.weight(1f))
            Text(status, color = c.muted, fontSize = 12.sp)
            if (id != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Delete", tint = c.danger) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TYPES.forEach { (t, label) -> Chip(label, type == t, { type = t }) }
        }
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(14.dp)).background(c.surface).padding(14.dp),
        ) {
            BasicTextField(
                text, { text = it }, Modifier.fillMaxSize().focusRequester(focus),
                textStyle = TextStyle(color = c.text, fontSize = 17.sp, lineHeight = 25.sp),
                cursorBrush = SolidColor(c.accent),
                decorationBox = { inner ->
                    Box { if (text.isEmpty()) Text("Write here…", color = c.muted, fontSize = 17.sp); inner() }
                },
            )
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (type == "task") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((kind, label) in listOf("today" to "Today", "tomorrow" to "Tomorrow", "week" to "+1 week")) {
                        val target = chipDate(kind)
                        val active = due != null && sameMinute(due!!, target) && kind != "today" || (kind == "today" && due != null && isToday(due!!))
                        Chip(label, active, { due = if (active) null else target })
                    }
                    Chip(
                        "📅 " + (due?.takeIf { d -> listOf("tomorrow", "week").none { sameMinute(d, chipDate(it)) } && !isToday(d) }?.let { formatDate(it) } ?: "Pick"),
                        due != null && listOf("tomorrow", "week").none { sameMinute(due!!, chipDate(it)) } && !isToday(due!!), { pickDate = true },
                    )
                    if (due != null) Chip("Clear", false, { due = null })
                }
                due?.let { Text("Due ${formatDate(it)}", color = c.muted, fontSize = 13.sp) }
            }
            if (type == "idea") {
                val used = notes.filter { it.type == "idea" }.flatMap { it.tags }.distinct().sortedBy { it.lowercase() }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.toList().forEach { t -> Chip("$t ✕", true, { tags.remove(t) }) }
                }
                OutlinedTextField(
                    tagInput, { tagInput = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Add a tag") },
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { addTagTo(tags, tagInput, notes); tagInput = "" }),
                )
                val suggestions = used.filter { it !in tags && (tagInput.isBlank() || it.contains(tagInput.trim(), true)) }
                if (suggestions.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    suggestions.forEach { t -> Chip(t, false, { tags.add(t); tagInput = "" }) }
                }
            }
            if (type == "fact" || images.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    images.toList().forEachIndexed { i, url ->
                        Box {
                            DataImage(url, Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)).clickable { onOpenPhoto(images.toList(), i) })
                            Box(
                                Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(Color(0xAA000000)).clickable { images.removeAt(i) },
                                contentAlignment = Alignment.Center,
                            ) { Text("✕", color = Color.White, fontSize = 11.sp) }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (images.size < MAX_IMAGES) Pill("📷 Add photo", { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                    Text(hint.ifEmpty { if (images.size >= MAX_IMAGES) "Photo limit reached ($MAX_IMAGES)" else "" }, color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (due ?: chipDate("tomorrow")).let { localDate(it).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() })
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { pickTime = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    pickDate = false
                }) { Text("Next") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
    pickTime?.let { date ->
        val initial = due?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalTime() } ?: LocalTime.of(DEFAULT_DUE_HOUR, 0)
        val state = rememberTimePickerState(initial.hour, initial.minute, false)
        AlertDialog(
            onDismissRequest = { pickTime = null },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    due = date.atTime(state.hour, state.minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    pickTime = null
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { pickTime = null }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) ConfirmDialog("Delete this note?", "Delete", {
        id?.let { data.deleteNote(it) }
        onClose()
    }) { confirmDelete = false }
}

private fun localDate(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
private fun isToday(ms: Long) = localDate(ms) == LocalDate.now()
private fun sameMinute(a: Long, b: Long) = a / 60000 == b / 60000

/** Tidy a typed tag; reuse an existing tag's spelling if it differs only in case. */
private fun addTagTo(tags: MutableList<String>, raw: String, notes: List<Note>) {
    val t = raw.trim().replace(Regex("\\s+"), " ")
    if (t.isEmpty()) return
    val existing = notes.filter { it.type == "idea" }.flatMap { it.tags }.firstOrNull { it.equals(t, true) } ?: t
    if (existing !in tags) tags.add(existing)
}
