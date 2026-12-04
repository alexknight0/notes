package io.github.alexknight0.notes.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Badge
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.alexknight0.notes.Fuzzy
import io.github.alexknight0.notes.Note
import io.github.alexknight0.notes.NotesData

@Composable
fun LibraryScreen(
    data: NotesData, notes: List<Note>, reviewedAt: Long?, seg: String, setSeg: (String) -> Unit,
    snack: SnackbarHostState, openEditor: (EditorRequest) -> Unit, openPhoto: (List<String>, Int) -> Unit,
) {
    val c = LocalNotes.current
    val fresh = notes.count { it.type == "thought" && !it.archived && (it.createdAt ?: 0) > (reviewedAt ?: 0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(3.dp)) {
            for (s in SEGMENTS) {
                val on = s == seg
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) c.surface else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { setSeg(s) }.padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s, fontSize = 13.sp, color = if (on) c.accentInk else c.muted, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                        if (s == "Thoughts" && fresh > 0) Badge(Modifier.padding(start = 4.dp)) { Text("$fresh") }
                    }
                }
            }
        }
        Box(Modifier.weight(1f)) {
            when (seg) {
                "Ideas" -> IdeasList(data, notes, snack, openEditor, openPhoto)
                "Thoughts" -> ThoughtsList(data, notes, reviewedAt, openEditor, openPhoto)
                "Facts" -> FactsList(data, notes, openEditor, openPhoto)
                else -> ProjectsScreen(data, snack)
            }
        }
    }
}

/** A note card: text, photos, tags, and a foot line with the date and the action buttons. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoteCard(
    n: Note, openEditor: (EditorRequest) -> Unit, openPhoto: (List<String>, Int) -> Unit,
    onTag: ((String) -> Unit)? = null, actions: @Composable () -> Unit = {},
) {
    val c = LocalNotes.current
    Card(onClick = { openEditor(EditorRequest(n, n.type)) }) {
        Column(Modifier.padding(12.dp)) {
            Text(n.text, color = c.text, fontSize = 16.sp, maxLines = 12, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Thumbs(n.images) { openPhoto(n.images, it) }
            if (onTag != null && n.tags.isNotEmpty()) FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                n.tags.forEach { t ->
                    Text(t, color = c.accentInk, fontSize = 12.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(c.accentSoft).clickable { onTag(t) }.padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
            FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(shortDate(n.createdAt), color = c.muted, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterVertically).padding(end = 6.dp))
                actions()
            }
        }
    }
}

@Composable
private fun MoveActions(n: Note, data: NotesData) {
    Pill("→ Task", { data.convert(n, "task") })
    Pill("→ Fact", { data.convert(n, "fact") })
    Pill(if (n.archived) "Unarchive" else "Archive", { data.setArchived(n, !n.archived) })
}

@Composable
private fun Collapsible(label: String, count: Int, content: @Composable () -> Unit) {
    val c = LocalNotes.current
    var open by rememberSaveable(label) { mutableStateOf(false) }
    Text("${if (open) "▾" else "▸"}  $label ($count)", color = c.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(8.dp))
    if (open) content()
}

@Composable
private fun IdeasList(data: NotesData, notes: List<Note>, snack: SnackbarHostState, openEditor: (EditorRequest) -> Unit, openPhoto: (List<String>, Int) -> Unit) {
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    val ideas = notes.filter { it.type == "idea" }.sortedByDescending { it.createdAt ?: 0 }
    val tags = ideas.flatMap { it.tags }.distinct().sortedBy { it.lowercase() }
    val active = filter?.takeIf { it in tags }
    val shown = if (active != null) ideas.filter { active in it.tags } else ideas
    val live = shown.filter { !it.archived }
    val archived = shown.filter { it.archived }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = ListPadding, verticalArrangement = ListSpacing) {
            if (tags.isNotEmpty()) item("filter") {
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { Chip("All", active == null, { filter = null }) }
                    items(tags) { t -> Chip(t, active == t, { filter = if (active == t) null else t }) }
                }
            }
            if (live.isEmpty()) item("empty") { Empty(if (active != null) "No ideas tagged “$active”" else "No ideas yet") }
            items(live, key = { it.id }) { n -> NoteCard(n, openEditor, openPhoto, onTag = { filter = if (active == it) null else it }) { MoveActions(n, data) } }
            if (archived.isNotEmpty()) item("archived") {
                Column { Collapsible("Archived", archived.size) {
                    Column(verticalArrangement = ListSpacing) { archived.forEach { n -> NoteCard(n, openEditor, openPhoto, onTag = { filter = it }) { MoveActions(n, data) } } }
                } }
            }
        }
        AddFab("Add idea", Modifier.align(Alignment.BottomEnd)) { openEditor(EditorRequest(null, "idea", tags = listOfNotNull(active))) }
    }
}

@Composable
private fun ThoughtsList(data: NotesData, notes: List<Note>, reviewedAt: Long?, openEditor: (EditorRequest) -> Unit, openPhoto: (List<String>, Int) -> Unit) {
    val thoughts = notes.filter { it.type == "thought" }.sortedByDescending { it.createdAt ?: 0 }
    val cutoff = reviewedAt ?: 0
    val live = thoughts.filter { !it.archived }
    val fresh = live.filter { (it.createdAt ?: 0) > cutoff }
    val older = live.filter { (it.createdAt ?: 0) <= cutoff }
    val archived = thoughts.filter { it.archived }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = ListPadding, verticalArrangement = ListSpacing) {
            item("to-review") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("To review", Modifier.weight(1f))
                    if (fresh.isNotEmpty()) Pill("Mark all reviewed", { data.markThoughtsReviewed() })
                }
            }
            if (fresh.isEmpty()) item("none-new") { Empty("Nothing new since your last review") }
            items(fresh, key = { it.id }) { n -> NoteCard(n, openEditor, openPhoto) { MoveActions(n, data) } }
            item("older") { SectionLabel("Reviewed") }
            if (older.isEmpty()) item("none-old") { Empty("Nothing here") }
            items(older, key = { it.id }) { n -> NoteCard(n, openEditor, openPhoto) { MoveActions(n, data) } }
            if (archived.isNotEmpty()) item("archived") {
                Column { Collapsible("Archived", archived.size) {
                    Column(verticalArrangement = ListSpacing) { archived.forEach { n -> NoteCard(n, openEditor, openPhoto) { MoveActions(n, data) } } }
                } }
            }
        }
        AddFab("Add thought", Modifier.align(Alignment.BottomEnd)) { openEditor(EditorRequest(null, "thought")) }
    }
}

@Composable
private fun FactsList(data: NotesData, notes: List<Note>, openEditor: (EditorRequest) -> Unit, openPhoto: (List<String>, Int) -> Unit) {
    val c = LocalNotes.current
    var query by rememberSaveable { mutableStateOf("") }
    val facts = notes.filter { it.type == "fact" }
    val shown = if (query.isBlank()) facts.sortedByDescending { it.createdAt ?: 0 } else Fuzzy.rank(facts.sortedByDescending { it.createdAt ?: 0 }, query.trim()) { it.text }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = ListPadding, verticalArrangement = ListSpacing) {
            item("search") {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search facts") },
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                )
            }
            if (shown.isEmpty()) item("empty") { Empty(if (query.isBlank()) "No facts yet" else "No matching facts") }
            items(shown, key = { it.id }) { n -> NoteCard(n, openEditor, openPhoto) }
        }
        AddFab("Add fact", Modifier.align(Alignment.BottomEnd)) { openEditor(EditorRequest(null, "fact")) }
    }
}
