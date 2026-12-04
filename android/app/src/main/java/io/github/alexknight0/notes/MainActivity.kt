package io.github.alexknight0.notes

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import io.github.alexknight0.notes.ui.AppRoot
import io.github.alexknight0.notes.ui.NotesTheme
import kotlinx.coroutines.flow.MutableStateFlow

/** What a launcher shortcut or a tapped reminder asks for: "task"/"idea"/"fact"/"thought" = new note, "scratch", "tasks". */
data class LaunchRequest(val what: String, val n: Int)

class MainActivity : ComponentActivity() {
    val requests = MutableStateFlow<LaunchRequest?>(null)
    private var counter = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The scratch pad is read here, synchronously, from a local file: its text is in the
        // very first frame, without waiting for sign-in, the network or Firestore.
        val scratch = App.instance.scratch.read()
        if (savedInstanceState == null) handle(intent)
        setContent { NotesTheme { AppRoot(this, scratch) } }
    }

    override fun onStop() {
        super.onStop()
        App.instance.ink.flush() // a pending (debounced) drawing write must not be lost if the process is killed
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (BuildConfig.DEBUG && intent?.getStringExtra("demo") != null) {
            lifecycleScope.launch { App.instance.data; kotlinx.coroutines.delay(1500); App.instance.data.loadDemo() }
        }
        val what = intent?.getStringExtra("new") ?: intent?.getStringExtra(EXTRA_OPEN) ?: return
        requests.value = LaunchRequest(what, ++counter)
        intent?.removeExtra("new"); intent?.removeExtra(EXTRA_OPEN)
    }

    companion object {
        const val EXTRA_OPEN = "open"
    }
}
