package io.github.alexknight0.notes.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.alexknight0.notes.App
import io.github.alexknight0.notes.MainActivity
import io.github.alexknight0.notes.Note
import io.github.alexknight0.notes.NotesData
import io.github.alexknight0.notes.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab { Library, Scratch, Tasks }
val SEGMENTS = listOf("Ideas", "Thoughts", "Facts", "Projects")

/** A note open in the editor; [note] == null is a new note of [type]. */
data class EditorRequest(val note: Note?, val type: String, val tags: List<String> = emptyList(), val due: Long? = null, val n: Int = 0)

@Composable
fun AppRoot(activity: MainActivity, initialScratch: String) {
    val app = App.instance
    val c = LocalNotes.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(Tab.Scratch) }
    var seg by rememberSaveable { mutableStateOf(App.prefs.getString("libraryView", "Ideas") ?: "Ideas") }
    var editor by remember { mutableStateOf<EditorRequest?>(null) }
    var lightbox by remember { mutableStateOf<Pair<List<String>, Int>?>(null) }
    var focusScratch by remember { mutableStateOf(0) }
    val snack = remember { SnackbarHostState() }

    // Firebase is only touched after the first frame is on screen.
    val data by produceState<NotesData?>(null) {
        androidx.compose.runtime.withFrameNanos { }
        value = withContext(Dispatchers.Default) { app.data }
    }
    val session = data?.session?.collectAsState()?.value
    val notes = data?.notes?.collectAsState()?.value ?: emptyList()
    val reviewedAt = data?.reviewedAt?.collectAsState()?.value
    val syncText = data?.syncText?.collectAsState()?.value ?: ""
    val errorText = data?.errorText?.collectAsState()?.value
    LaunchedEffect(errorText) { errorText?.let { snack.showSnackbar(it); data?.errorText?.value = null } }

    val request = activity.requests.collectAsState().value
    LaunchedEffect(request, session) {
        val r = request ?: return@LaunchedEffect
        when (r.what) {
            "scratch" -> { tab = Tab.Scratch; focusScratch++ }
            "tasks" -> tab = Tab.Tasks
            else -> {
                if (session == null) return@LaunchedEffect // wait until we know whether we're signed in
                if (session is Session.SignedIn && session.error == null) {
                    tab = if (r.what == "task") Tab.Tasks else Tab.Library
                    if (r.what != "task") seg = when (r.what) { "idea" -> "Ideas"; "thought" -> "Thoughts"; else -> "Facts" }
                    editor = EditorRequest(null, r.what, n = r.n)
                } else tab = if (r.what == "task") Tab.Tasks else Tab.Library
            }
        }
        activity.requests.value = null
    }
    LaunchedEffect(seg) { App.prefs.edit().putString("libraryView", seg).apply() }

    val now = System.currentTimeMillis()
    val overdue = notes.count { it.type == "task" && !it.done && it.due != null && it.due < now }
    val unreviewed = notes.count { it.type == "thought" && !it.archived && (it.createdAt ?: 0) > (reviewedAt ?: 0) }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Header(tab, seg, syncText, session, data, activity)
            Box(Modifier.weight(1f).fillMaxWidth().imePadding()) {
                when (tab) {
                    Tab.Scratch -> ScratchScreen(initialScratch, session, data, activity, focusScratch)
                    else -> {
                        val d = data
                        when {
                            session == null || d == null -> Box(Modifier.fillMaxSize())
                            session is Session.SignedOut -> SignInGate(d, activity)
                            session is Session.SignedIn && session.error != null -> ErrorGate(session.error, d)
                            tab == Tab.Tasks -> TasksScreen(d, notes, snack, { editor = it })
                            else -> LibraryScreen(d, notes, reviewedAt, seg, { seg = it }, snack, { editor = it }, { l, i -> lightbox = l to i })
                        }
                    }
                }
                androidx.compose.material3.SnackbarHost(snack, Modifier.align(Alignment.BottomCenter))
            }
            NavigationBar(containerColor = c.surface) {
                val item = @Composable { t: Tab, label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, badge: Int ->
                    NavigationBarItem(
                        selected = tab == t, onClick = { tab = t }, label = { Text(label) },
                        icon = { BadgedBox(badge = { if (badge > 0) Badge { Text("$badge") } }) { Icon(icon, label) } },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = c.accentInk, selectedTextColor = c.accentInk, indicatorColor = c.accentSoft,
                            unselectedIconColor = c.muted, unselectedTextColor = c.muted),
                    )
                }
                item(Tab.Library, "Library", Icons.Outlined.MenuBook, unreviewed)
                item(Tab.Scratch, "Scratch", Icons.Outlined.Edit, 0)
                item(Tab.Tasks, "Tasks", Icons.Outlined.CheckBox, overdue)
            }
        }
        val ed = editor
        val d = data
        if (ed != null && d != null) {
            EditorScreen(d, notes, ed, onClose = { editor = null }, onOpenPhoto = { l, i -> lightbox = l to i }, snack = snack)
        }
        lightbox?.let { (l, i) -> Lightbox(l, i) { lightbox = null } }
    }
}

