package io.github.alexknight0.notes.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.alexknight0.notes.App
import io.github.alexknight0.notes.Group
import io.github.alexknight0.notes.NotesData
import io.github.alexknight0.notes.PTask
import io.github.alexknight0.notes.Project
import io.github.alexknight0.notes.ageLabel
import io.github.alexknight0.notes.textKey
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

private const val MAP_BARS = 12

/** A task whose group no longer exists (deleted on another device) shows in the first group. */
private fun groupOfTask(t: PTask, groups: List<Group>) = if (groups.any { it.id == t.group }) t.group else groups.firstOrNull()?.id

private fun isLong(t: PTask) = t.text.length > 160 || t.text.count { it == '\n' } >= 3

private sealed interface Dlg {
    data class View(val taskId: String) : Dlg
    data class New(val groupId: String) : Dlg
    data class GroupEdit(val group: Group?) : Dlg
    data object Finished : Dlg
    data object NewProject : Dlg
    data object Rename : Dlg
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun ProjectsScreen(data: NotesData, snack: SnackbarHostState) {
    val c = LocalNotes.current
    val scope = rememberCoroutineScope()
    val projects by data.projects.collectAsState()
    val ptasks by data.ptasks.collectAsState()
    var projectId by remember { mutableStateOf(App.prefs.getString("project", null)) }
    var groupId by remember { mutableStateOf(App.prefs.getString("projectGroup", null)) }
    var dlg by remember { mutableStateOf<Dlg?>(null) }
    var menu by remember { mutableStateOf(false) }
    var confirmDeleteProject by remember { mutableStateOf(false) }

    val sorted = projects.sortedBy { it.createdAt ?: 0 }
    val p = sorted.find { it.id == projectId } ?: sorted.firstOrNull()
    if (p == null) {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("No projects yet.", color = c.muted)
            Pill("Create a project", { dlg = Dlg.NewProject }, Modifier.padding(top = 12.dp), primary = true)
        }
        if (dlg == Dlg.NewProject) NameDialog("New project", "", "Create", { dlg = null }) { name -> projectId = data.createProject(name).also { App.prefs.edit().putString("project", it).apply() } }
        return
    }
    val groups = p.groups
    val gi = groups.indexOfFirst { it.id == groupId }.coerceAtLeast(0)
    val current = groups.getOrNull(gi)
    val mine = ptasks.filter { it.project == p.id }
    val open = mine.filter { !it.done }
    fun tasksIn(g: Group) = open.filter { groupOfTask(it, groups) == g.id }.sortedByDescending { it.createdAt ?: 0 }
    fun setGroup(id: String) { groupId = id; App.prefs.edit().putString("projectGroup", id).apply() }
    fun setProject(id: String) { projectId = id; groupId = null; App.prefs.edit().putString("project", id).putString("projectGroup", "").apply() }

    val pager = rememberPagerState(initialPage = gi) { groups.size }
    LaunchedEffect(gi, groups.size) { if (pager.currentPage != gi && gi < groups.size) pager.animateScrollToPage(gi) }
    LaunchedEffect(pager.settledPage) {
        val g = groups.getOrNull(pager.settledPage)
        if (g != null && g.id != current?.id) setGroup(g.id)
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Project name ▾ and the count.
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Text("${p.name.ifEmpty { "Untitled project" }} ▾", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { menu = true }.padding(vertical = 6.dp))
                    DropdownMenu(menu, { menu = false }) {
                        sorted.forEach { x ->
                            DropdownMenuItem(
                                text = { Text("${x.name.ifEmpty { "Untitled project" }}  (${ptasks.count { it.project == x.id && !it.done }})", fontWeight = if (x.id == p.id) FontWeight.Bold else FontWeight.Normal) },
                                onClick = { menu = false; setProject(x.id) })
                        }
                        DropdownMenuItem(text = { Text("Finished tasks (${mine.count { it.done }})") }, onClick = { menu = false; dlg = Dlg.Finished })
                        DropdownMenuItem(text = { Text("Rename project") }, onClick = { menu = false; dlg = Dlg.Rename })
                        DropdownMenuItem(text = { Text("New project") }, onClick = { menu = false; dlg = Dlg.NewProject })
                        DropdownMenuItem(text = { Text("Delete project", color = c.danger) }, onClick = { menu = false; confirmDeleteProject = true })
                    }
                }
                Text("${open.size} remaining", color = c.muted, fontSize = 13.sp)
            }
            // The map: every group with its count and a dot per task; the one on screen is filled.
            LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(groups, key = { it.id }) { g ->
                    val n = tasksIn(g)
                    val col = groupColor(g.color, c.dark)
                    val on = g.id == current?.id
                    Column(
                        Modifier.width(104.dp).clip(RoundedCornerShape(12.dp)).background(if (on) col else c.surface)
                            .combinedClickable(onClick = { setGroup(g.id) }, onLongClick = { dlg = Dlg.GroupEdit(g) }).padding(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!on) Box(Modifier.size(8.dp).clip(CircleShape).background(col))
                            Text(g.name, color = if (on) Color.White else c.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(start = if (on) 0.dp else 6.dp))
                            Text("${n.size}", color = if (on) Color.White else c.muted, fontSize = 12.sp)
                        }
                        Row(Modifier.padding(top = 6.dp).heightIn(min = 5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            repeat(minOf(n.size, MAP_BARS)) { Box(Modifier.size(5.dp).clip(CircleShape).background(if (on) Color.White.copy(alpha = 0.8f) else col)) }
                        }
                    }
                }
                item("add") {
                    Box(Modifier.width(48.dp).height(58.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, c.muted, RoundedCornerShape(12.dp)).clickable { dlg = Dlg.GroupEdit(null) }.padding(10.dp),
                        contentAlignment = Alignment.Center) { Text("+", color = c.muted, fontSize = 18.sp) }
                }
            }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { groups.getOrNull(it)?.id ?: it }) { page ->
                val g = groups.getOrNull(page)
                if (g != null) {
                    val tasks = tasksIn(g)
                    val col = groupColor(g.color, c.dark)
                    val now = LocalDateTime.now()
                    Box(Modifier.fillMaxSize().padding(horizontal = 8.dp).clip(RoundedCornerShape(16.dp)).background(col.copy(alpha = 0.09f))) {
                        LazyColumn(contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
                            if (tasks.isEmpty()) item("empty") { Empty("Nothing here") }
                            var label: String? = null
                            for (t in tasks) {
                                val l = ageLabel(t.createdAt?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()) }, now)
                                if (l != label) { label = l; item("l-$l-${t.id}") { SectionLabel(l) } }
                                item(t.id) {
                                    PTaskCard(data, t, groups, g.id, onOpen = { dlg = Dlg.View(t.id) })
                                }
                            }
                        }
                    }
                }
            }
        }
        if (current != null) AddFab("Add task", Modifier.align(Alignment.BottomEnd)) { dlg = Dlg.New(current.id) }
    }

    when (val d = dlg) {
        is Dlg.View -> mine.find { it.id == d.taskId }?.let { t ->
            TaskDialog(data, p, t, groupOfTask(t, groups) ?: t.group, { dlg = null }) {
                data.finishPTask(t)
                undoSnack(scope, snack, "Done") { data.unfinishPTask(t, groupOfTask(t, groups) ?: t.group) }
            }
        } ?: run { dlg = null }
        is Dlg.New -> TaskDialog(data, p, null, d.groupId, { dlg = null }) {}
        is Dlg.GroupEdit -> GroupDialog(data, p, d.group, tasksIn = { g -> open.count { groupOfTask(it, groups) == g.id } }, mine = mine, onDismiss = { dlg = null }, onPick = { setGroup(it) })
        Dlg.Finished -> FinishedDialog(data, p, mine.filter { it.done }.sortedByDescending { it.doneAt ?: 0 }, { dlg = null })
        Dlg.NewProject -> NameDialog("New project", "", "Create", { dlg = null }) { name -> setProject(data.createProject(name)) }
        Dlg.Rename -> NameDialog("Project name", p.name, "Save", { dlg = null }) { data.renameProject(p, it) }
        null -> {}
    }
    if (confirmDeleteProject) ConfirmDialog("Delete “${p.name}” and its ${mine.size} task${if (mine.size == 1) "" else "s"}? This can't be undone.", "Delete",
        { projectId = null; data.deleteProject(p) }) { confirmDeleteProject = false }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PTaskCard(data: NotesData, t: PTask, groups: List<Group>, groupId: String, onOpen: () -> Unit) {
    val c = LocalNotes.current
    var move by remember { mutableStateOf(false) }
    val long = isLong(t)
    val summary = if (long && t.summary != null && t.summaryOf == textKey(t.text)) t.summary else null
    if (long && summary == null) LaunchedEffect(t.id, t.text) { data.requestSummary(t) }
    Box {
        Surface(
            Modifier.fillMaxWidth().combinedClickable(onClick = onOpen, onLongClick = { move = true }),
            shape = RoundedCornerShape(12.dp), color = c.surface, shadowElevation = 1.dp,
        ) {
            Column(Modifier.padding(12.dp)) {
                if (summary != null) {
                    Text("✦ AI summary", color = c.accentInk, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Text(summary, color = c.text, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
                } else Text(t.text, color = c.text, fontSize = 15.sp, maxLines = if (long) 3 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
            }
        }
        DropdownMenu(move, { move = false }) {
            Text("Move to", color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            groups.filter { it.id != groupId }.forEach { g ->
                DropdownMenuItem(
                    leadingIcon = { Dot(groupColor(g.color, c.dark)) },
                    text = { Text(g.name) }, onClick = { move = false; data.movePTask(t, g.id) })
            }
        }
    }
}

/** Read a task in full (Done / Edit / Close), edit it, or add a new one ([task] == null). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskDialog(data: NotesData, p: Project, task: PTask?, group: String, onDismiss: () -> Unit, onDone: () -> Unit) {
    val c = LocalNotes.current
    var mode by remember { mutableStateOf(if (task == null) "new" else "view") }
    var text by remember { mutableStateOf(task?.text ?: "") }
    var grp by remember { mutableStateOf(group) }
    var confirmDelete by remember { mutableStateOf(false) }
    val g = p.groups.find { it.id == grp }
    val col = groupColor(g?.color ?: "grey", c.dark)
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(mode) { if (mode == "new") focus.requestFocus() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.94f).heightIn(min = 320.dp, max = 640.dp).imePadding(), shape = RoundedCornerShape(20.dp), color = c.surface) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(g?.name ?: "", color = col, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(if (mode == "new") "  new task" else task?.createdAt?.let { "  added ${shortDate(it)}" } ?: "", color = c.muted, fontSize = 13.sp)
                }
                if (mode == "view") {
                    Text(task!!.text, color = c.text, fontSize = 17.sp, lineHeight = 25.sp,
                        modifier = Modifier.weight(1f, fill = true).fillMaxWidth().padding(vertical = 12.dp).verticalScroll(rememberScrollState()))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF30A46C)).clickable { onDismiss(); onDone() }.padding(horizontal = 18.dp, vertical = 10.dp)) {
                            Text("✓ Done", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        Pill("✎ Edit", { mode = "edit" }, primary = true)
                        Box(Modifier.weight(1f))
                        Pill("Close", onDismiss)
                    }
                } else {
                    OutlinedTextField(
                        text, { text = it }, Modifier.weight(1f, fill = true).fillMaxWidth().padding(vertical = 12.dp).focusRequester(focus),
                        placeholder = { Text("Write the task…") }, shape = RoundedCornerShape(14.dp),
                    )
                    if (p.groups.size > 1 && mode == "edit") FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                        p.groups.forEach { x -> Chip(x.name, x.id == grp, { grp = x.id }, color = groupColor(x.color, c.dark)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (mode == "edit") Pill("Delete", { confirmDelete = true }, danger = true)
                        Box(Modifier.weight(1f))
                        Pill("Cancel", { if (mode == "edit") { text = task!!.text; grp = group; mode = "view" } else onDismiss() })
                        Pill(if (mode == "new") "Add" else "Save", {
                            val t = text.trim()
                            if (mode == "new") { if (t.isNotEmpty()) data.addPTask(p.id, grp, t); onDismiss() }
                            else { if (t.isNotEmpty()) data.savePTask(task!!, t, grp); onDismiss() } // an emptied task is kept; Delete removes it
                        }, primary = true)
                    }
                }
            }
        }
    }
    if (confirmDelete) ConfirmDialog("Delete this task?", "Delete", { task?.let { data.deletePTask(it.id) }; onDismiss() }) { confirmDelete = false }
}



@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupDialog(data: NotesData, p: Project, group: Group?, tasksIn: (Group) -> Int, mine: List<PTask>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val c = LocalNotes.current
    var name by remember { mutableStateOf(group?.name ?: "") }
    var color by remember {
        mutableStateOf(group?.color ?: (GROUP_COLORS.keys.firstOrNull { k -> p.groups.none { it.color == k } } ?: "grey"))
    }
    var confirm by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (group == null) "New group" else "Edit group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, placeholder = { Text("Group name") })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GROUP_COLORS.forEach { (k, label) ->
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(groupColor(k, c.dark))
                                .border(if (k == color) 3.dp else 0.dp, c.text, CircleShape).clickable { color = k },
                        )
                    }
                }
                if (group != null && p.groups.size > 1) Pill("Delete group", { confirm = true }, danger = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = name.trim()
                if (n.isNotEmpty()) {
                    if (group != null) data.saveGroups(p, p.groups.map { if (it.id == group.id) it.copy(name = n, color = color) else it })
                    else { val id = data.newGroupId(); data.saveGroups(p, p.groups + Group(id, n, color)); onPick(id) }
                }
                onDismiss()
            }) { Text(if (group == null) "Add" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (confirm && group != null) {
        val i = p.groups.indexOfFirst { it.id == group.id }
        val heir = p.groups.getOrNull(i + 1) ?: p.groups.getOrNull(i - 1)
        val open = tasksIn(group)
        ConfirmDialog(
            if (open > 0 && heir != null) "Delete “${group.name}”? Its $open task${if (open == 1) "" else "s"} will move to “${heir.name}”." else "Delete “${group.name}”?",
            "Delete", {
                if (heir != null) {
                    mine.filter { (if (p.groups.any { g -> g.id == it.group }) it.group else p.groups.first().id) == group.id }.forEach { data.movePTask(it.copy(group = group.id), heir.id) }
                    onPick(heir.id)
                    data.saveGroups(p, p.groups.filter { it.id != group.id })
                }
                onDismiss()
            }) { confirm = false }
    }
}

@Composable
private fun FinishedDialog(data: NotesData, p: Project, done: List<PTask>, onDismiss: () -> Unit) {
    val c = LocalNotes.current
    var confirmClear by remember { mutableStateOf(false) }
    val today = java.time.LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.94f).heightIn(min = 240.dp, max = 640.dp), shape = RoundedCornerShape(20.dp), color = c.surface) {
            Column(Modifier.padding(16.dp)) {
                Text("Finished tasks", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = c.text)
                Text("${done.size} in ${p.name}", color = c.muted, fontSize = 13.sp)
                LazyColumn(Modifier.weight(1f, fill = true).padding(vertical = 8.dp)) {
                    if (done.isEmpty()) item { Empty("Nothing finished yet.") }
                    for ((label, list) in listOf("Today" to done.filter { (it.doneAt ?: 0) >= today }, "Earlier" to done.filter { (it.doneAt ?: 0) < today })) {
                        if (list.isEmpty()) continue
                        item("h-$label") { SectionLabel(label) }
                        items(list, key = { it.id }) { t ->
                            val g = p.groups.find { it.id == t.group }
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Dot(groupColor(g?.color ?: "grey", c.dark), 8)
                                Text(t.text, color = c.text, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                                Pill("Put back", { data.unfinishPTask(t, if (g != null) g.id else p.groups.firstOrNull()?.id ?: t.group) })
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (done.isNotEmpty()) Pill("Clear all", { confirmClear = true }, danger = true)
                    Box(Modifier.weight(1f))
                    Pill("Close", onDismiss)
                }
            }
        }
    }
    if (confirmClear) ConfirmDialog("Delete all ${done.size} finished task${if (done.size == 1) "" else "s"}?", "Delete", { done.forEach { data.deletePTask(it.id) } }) { confirmClear = false }
}

@Composable
private fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true) },
        confirmButton = { TextButton(onClick = { val n = name.trim(); if (n.isNotEmpty()) onConfirm(n); onDismiss() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
