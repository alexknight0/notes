package io.github.alexknight0.notes.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import io.github.alexknight0.notes.App
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Shows [message] with Undo for a few seconds; runs [undo] if tapped. */
fun undoSnack(scope: kotlinx.coroutines.CoroutineScope, snack: SnackbarHostState, message: String, undo: () -> Unit) {
    scope.launch {
        snack.currentSnackbarData?.dismiss()
        if (snack.showSnackbar(message, actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Short) == SnackbarResult.ActionPerformed) undo()
    }
}

@Composable
fun TasksScreen(data: NotesData, notes: List<Note>, snack: SnackbarHostState, openEditor: (EditorRequest) -> Unit) {
    val c = LocalNotes.current
    val scope = rememberCoroutineScope()
    var showDone by remember { mutableStateOf(false) }
    val tasks = notes.filter { it.type == "task" }
    val open = sortOpenTasks(tasks.filter { !it.done }) { it.due }
    val done = tasks.filter { it.done }.sortedByDescending { it.updatedAt ?: 0 }
    val now = System.currentTimeMillis()
    AskNotificationPermission(data)

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = ListPadding, verticalArrangement = ListSpacing) {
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
                    Surface(
                        onClick = { showDone = !showDone }, shape = RoundedCornerShape(14.dp), color = c.surface2,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(top = 8.dp),
                    ) {
                        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Done (${done.size})", color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Icon(if (showDone) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (showDone) "Hide done tasks" else "Show done tasks", tint = c.muted)
                        }
                    }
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

/**
 * Swipe right = [onRight], left = [onLeft]. Nothing is committed while the finger is down: the card just
 * follows it, and the action runs only on release if it was dragged past the threshold (otherwise it springs back).
 */
@Composable
private fun SwipeRow(rightLabel: String, onRight: () -> Unit, onLeft: () -> Unit, content: @Composable () -> Unit) {
    val c = LocalNotes.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val right by rememberUpdatedState(onRight)
    val left by rememberUpdatedState(onLeft)
    var x by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    var crossed by remember { mutableStateOf(false) }
    val threshold = width * SWIPE_FRACTION
    fun settle(to: Float, then: suspend () -> Unit = {}) {
        scope.launch {
            animate(x, to, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { v, _ -> x = v }
            then()
        }
    }
    Box(Modifier.fillMaxWidth().onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }) {
        if (x != 0f) {
            val toRight = x > 0
            val on = abs(x) >= threshold
            Box(
                Modifier.matchParentSize().clip(RoundedCornerShape(14.dp))
                    .background((if (toRight) Color(0xFF30A46C) else c.danger).copy(alpha = if (on) 1f else 0.55f))
                    .padding(horizontal = 20.dp),
                contentAlignment = if (toRight) Alignment.CenterStart else Alignment.CenterEnd,
            ) { Text(if (toRight) rightLabel else "Delete", color = Color.White, fontWeight = FontWeight.SemiBold) }
        }
        Box(
            Modifier.offset { IntOffset(x.roundToInt(), 0) }.pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { crossed = false },
                    onHorizontalDrag = { change, dx ->
                        change.consume()
                        x += dx
                        val now = abs(x) >= width * SWIPE_FRACTION
                        if (now != crossed) {
                            crossed = now
                            haptic.performHapticFeedback(if (now) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentTick)
                        }
                    },
                    onDragEnd = {
                        val fire = abs(x) >= width * SWIPE_FRACTION
                        val toRight = x > 0
                        crossed = false
                        if (fire) settle(if (toRight) width else -width) { if (toRight) right() else left(); delay(300); x = 0f }
                        else settle(0f)
                    },
                    onDragCancel = { crossed = false; settle(0f) },
                )
            },
        ) { content() }
    }
}

private const val SWIPE_FRACTION = 0.4f

@Composable
private fun TaskItem(n: Note, now: Long, onOpen: () -> Unit, onToggle: () -> Unit, onDelete: () -> Unit) {
    val c = LocalNotes.current
    val overdue = !n.done && n.due != null && n.due < now
    SwipeRow(if (n.done) "↩ Not done" else "✓ Done", onToggle, onDelete) {
        Card(onClick = onOpen) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                if (overdue) Box(Modifier.width(4.dp).fillMaxHeight().background(c.danger))
                Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 12.dp)) {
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

/** Asks for POST_NOTIFICATIONS (Android 13+) the first time Tasks opens while signed in; once only, never nags. */
@Composable
private fun AskNotificationPermission(data: NotesData) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(data.uid) {
        if (data.uid != null && !Reminders.granted(context) && !App.prefs.getBoolean("askedNotifications", false)) {
            App.prefs.edit().putBoolean("askedNotifications", true).apply()
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
