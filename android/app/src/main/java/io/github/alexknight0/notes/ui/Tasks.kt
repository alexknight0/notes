package io.github.alexknight0.notes.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.alexknight0.notes.Note
import io.github.alexknight0.notes.NotesData
import io.github.alexknight0.notes.Reminders
import io.github.alexknight0.notes.relativeTime
import io.github.alexknight0.notes.sortOpenTasks
import kotlinx.coroutines.launch

/** Shows [message] with Undo for a few seconds; runs [undo] if tapped. */
fun undoSnack(scope: kotlinx.coroutines.CoroutineScope, snack: SnackbarHostState, message: String, undo: () -> Unit) {
    scope.launch {
        snack.currentSnackbarData?.dismiss()
        if (snack.showSnackbar(message, actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Short) == SnackbarResult.ActionPerformed) undo()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(data: NotesData, notes: List<Note>, snack: SnackbarHostState, openEditor: (EditorRequest) -> Unit) {
    val c = LocalNotes.current
    val scope = rememberCoroutineScope()
    var showDone by remember { mutableStateOf(false) }
    val tasks = notes.filter { it.type == "task" }
    val open = sortOpenTasks(tasks.filter { !it.done }) { it.due }
    val done = tasks.filter { it.done }.sortedByDescending { it.updatedAt ?: 0 }
    val now = System.currentTimeMillis()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = ListPadding, verticalArrangement = ListSpacing) {
            item(key = "reminders") { RemindersRow(data) }
            if (open.isEmpty()) item(key = "empty") { Empty("No tasks 🎉") }
            items(open, key = { it.id }) { n ->
                TaskItem(n, now, onOpen = { openEditor(EditorRequest(n, "task")) },
                    onToggle = {
                        data.setDone(n, !n.done)
                        undoSnack(scope, snack, if (!n.done) "Done" else "Moved back to tasks") { data.setDone(n, n.done) }
                    },
                    onDelete = {
                        data.deleteNote(n.id)
                        undoSnack(scope, snack, "Deleted") { data.restoreNote(n) }
                    })
            }
            if (done.isNotEmpty()) {
                item(key = "done-head") {
                    Text("${if (showDone) "▾" else "▸"}  Done (${done.size})", color = c.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().clickable { showDone = !showDone }.padding(8.dp))
                }
                if (showDone) items(done, key = { "d" + it.id }) { n ->
                    TaskItem(n, now, onOpen = { openEditor(EditorRequest(n, "task")) },
                        onToggle = {
                            data.setDone(n, false)
                            undoSnack(scope, snack, "Moved back to tasks") { data.setDone(n, true) }
                        },
                        onDelete = {
                            data.deleteNote(n.id)
                            undoSnack(scope, snack, "Deleted") { data.restoreNote(n) }
                        })
                }
            }
        }
        AddFab("Add task", Modifier.align(Alignment.BottomEnd)) { openEditor(EditorRequest(null, "task")) }
    }
}

@Composable
fun AddFab(label: String, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalNotes.current
    ExtendedFloatingActionButton(
        onClick = onClick, modifier = modifier.padding(16.dp),
        containerColor = c.accent, contentColor = Color.White,
        icon = { Icon(Icons.Filled.Add, null) }, text = { Text(label, fontWeight = FontWeight.SemiBold) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskItem(n: Note, now: Long, onOpen: () -> Unit, onToggle: () -> Unit, onDelete: () -> Unit) {
    val c = LocalNotes.current
    val overdue = !n.done && n.due != null && n.due < now
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> { onToggle(); true }
            SwipeToDismissBoxValue.EndToStart -> { onDelete(); true }
            else -> false
        }
    })
    SwipeToDismissBox(state, enableDismissFromStartToEnd = true, enableDismissFromEndToStart = true, backgroundContent = {
        val right = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
        Box(
            Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))
                .background(if (right) Color(0xFF30A46C) else c.danger).padding(horizontal = 20.dp),
            contentAlignment = if (right) Alignment.CenterStart else Alignment.CenterEnd,
        ) { Text(if (right) (if (n.done) "↩ Not done" else "✓ Done") else "Delete", color = Color.White, fontWeight = FontWeight.SemiBold) }
    }) {
        Card(onClick = onOpen) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                if (overdue) Box(Modifier.width(4.dp).fillMaxHeight().background(c.danger))
                Row(Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Round tick box: tap to toggle (swiping does the same).
                    Box(Modifier.size(48.dp).clickable(onClick = onToggle), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.size(24.dp).clip(CircleShape)
                                .background(if (n.done) c.accent else Color.Transparent)
                                .border(2.dp, if (n.done) c.accent else c.muted, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { if (n.done) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                    }
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(n.text, color = if (n.done) c.muted else c.text, fontSize = 16.sp,
                            textDecoration = if (n.done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                            maxLines = 6, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(
                            n.due?.let { "${formatDate(it)} · ${relativeTime(it, now)}" } ?: "No deadline",
                            color = if (overdue) c.danger else c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

/** "Get a notification when a task is due" with the permission flow. */
@Composable
fun RemindersRow(data: NotesData) {
    val c = LocalNotes.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val on by Reminders.on.collectAsState()
    val busy by Reminders.busy.collectAsState()
    var denied by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val uid = data.uid
    val turnOn = {
        scope.launch { message = Reminders.turnOn(context, data) }
        Unit
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok
        if (ok) turnOn()
    }
    val active = on != null && on == uid
    Card {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        busy -> "Working…"
                        denied -> "Notifications are blocked for Notes. Allow them in Android settings to get task reminders."
                        active -> "🔔 Reminders on (this device)"
                        else -> "Get a notification when a task is due."
                    }, color = c.muted, fontSize = 13.sp, modifier = Modifier.weight(1f),
                )
                if (!busy) {
                    if (denied) Pill("Settings", {
                        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    })
                    else if (active) {
                        Pill("Test", { Reminders.showNotification(context, "Test reminder", "This is what a task reminder looks like.", "test") })
                        Pill("Turn off", { scope.launch { Reminders.turnOff(context, data) } }, Modifier.padding(start = 6.dp))
                    } else Pill("🔔 Turn on", {
                        if (Reminders.granted(context)) turnOn() else permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }, primary = true)
                }
            }
            message?.let { Text(it, color = c.danger, fontSize = 12.sp) }
        }
    }
}
