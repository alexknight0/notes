package io.github.alexknight0.notes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.alexknight0.notes.App
import io.github.alexknight0.notes.MainActivity
import io.github.alexknight0.notes.NotesData
import io.github.alexknight0.notes.Session
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

@Composable
fun Header(tab: Tab, seg: String, syncText: String, session: Session?, data: NotesData?, activity: MainActivity) {
    val c = LocalNotes.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    val title = when (tab) { Tab.Scratch -> "Scratch"; Tab.Tasks -> "Tasks"; Tab.Library -> seg }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.weight(1f))
        if (tab != Tab.Scratch && syncText.isNotEmpty()) Text(syncText, color = c.muted, fontSize = 12.sp)
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Outlined.AccountCircle, "Account", tint = if (session is Session.SignedIn) c.accentInk else c.muted)
            }
            DropdownMenu(menu, { menu = false }) {
                if (session is Session.SignedIn) {
                    DropdownMenuItem(text = { Text(session.email, color = c.muted) }, onClick = { menu = false }, enabled = false)
                    DropdownMenuItem(text = { Text("Sign out") }, onClick = { menu = false; data?.signOut() })
                } else {
                    DropdownMenuItem(text = { Text("Sign in with Google") }, onClick = {
                        menu = false
                        data?.let { d -> scope.launch { d.signIn(activity) } }
                    })
                }
            }
        }
    }
}

@Composable
fun SignInGate(data: NotesData, activity: MainActivity) {
    val c = LocalNotes.current
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Sign in to use tasks, ideas, thoughts, facts and projects. They sync with the Notes website.",
            color = c.muted, textAlign = TextAlign.Center)
        Pill("Sign in with Google", { scope.launch { data.signIn(activity) } }, Modifier.padding(top = 16.dp), primary = true)
    }
}

@Composable
fun ErrorGate(message: String, data: NotesData) {
    val c = LocalNotes.current
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, color = c.danger, textAlign = TextAlign.Center)
        Pill("Sign out", { data.signOut() }, Modifier.padding(top = 16.dp))
    }
}

/** The start screen. Text comes from a local file (never synced); it appears in the first frame. */
@Composable
fun ScratchScreen(initial: String, session: Session?, data: NotesData?, activity: MainActivity, focusSignal: Int) {
    val c = LocalNotes.current
    val scope = rememberCoroutineScope()
    val state = rememberTextFieldState(initial)
    val focus = remember { FocusRequester() }
    var confirmClear by remember { mutableStateOf(false) }
    // Every change goes straight to the local file (writes are coalesced on a background thread).
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.drop(1).collect { App.instance.scratch.write(it) }
    }
    LaunchedEffect(focusSignal) { if (focusSignal > 0) focus.requestFocus() }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            BasicTextField(
                state, Modifier.fillMaxSize().focusRequester(focus),
                textStyle = TextStyle(color = c.text, fontSize = 17.sp, lineHeight = 25.sp),
                cursorBrush = SolidColor(c.accent),
                decorator = { inner ->
                    Box(Modifier.fillMaxSize()) {
                        if (state.text.isEmpty()) Text("Scratch pad (stays on this device)", color = c.muted, fontSize = 17.sp)
                        inner()
                    }
                },
            )
            if (state.text.isNotEmpty()) {
                Pill("Clear", { confirmClear = true }, Modifier.align(Alignment.TopEnd))
            }
        }
        if (session is Session.SignedOut && data != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Sign in to use tasks, ideas and projects synced with the website.", color = c.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Pill("Sign in", { scope.launch { data.signIn(activity) } }, primary = true)
            }
        }
    }
    if (confirmClear) ConfirmDialog("Clear the scratch pad?", "Clear", { state.edit { replace(0, length, "") } }) { confirmClear = false }
}
