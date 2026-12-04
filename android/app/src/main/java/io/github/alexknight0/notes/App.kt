package io.github.alexknight0.notes

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors

fun CoroutineScope.launchIO(block: suspend () -> Unit) = launch(Dispatchers.IO) { block() }

/**
 * The scratch pad lives only on this device (never in Firestore, by Alex's choice), in a plain
 * file read synchronously on start-up, so its text is on screen in the first frame whatever
 * the network or sign-in state. Writes are queued on one thread and coalesced to the latest text.
 */
class ScratchStore(context: Context) {
    private val file = File(context.filesDir, "scratch.txt")
    private val writer = Executors.newSingleThreadExecutor()
    @Volatile private var latest: String? = null

    fun read(): String = runCatching { file.readText() }.getOrDefault("")

    fun write(text: String) {
        latest = text
        writer.execute {
            val t = latest ?: return@execute
            latest = null
            val tmp = File(file.parentFile, "scratch.txt.tmp")
            tmp.writeText(t)
            tmp.renameTo(file) // atomic replace: a crash never leaves half a pad
        }
    }
}

/**
 * The scratch drawing (strokes, see Ink.kt), local only like the text, in `scratch.ink` beside
 * `scratch.txt`. Read lazily on a background thread after the first frame; writes are debounced
 * (300 ms), done off the main thread and atomic (temp file + rename). [flush] writes at once.
 */
class InkStore(context: Context) {
    private val file = File(context.filesDir, "scratch.ink")
    private val writer = java.util.concurrent.Executors.newSingleThreadScheduledExecutor()
    private var latest: List<Stroke>? = null
    private var scheduled = false

    fun read(): List<Stroke> = runCatching { Ink.decode(file.readText()) }.getOrDefault(emptyList())

    @Synchronized fun write(strokes: List<Stroke>) {
        latest = strokes
        if (!scheduled) { scheduled = true; writer.schedule({ flush() }, 300, java.util.concurrent.TimeUnit.MILLISECONDS) }
    }

    @Synchronized fun flush() {
        scheduled = false
        val s = latest ?: return
        latest = null
        runCatching {
            val tmp = File(file.parentFile, "scratch.ink.tmp")
            tmp.writeText(Ink.encode(s))
            tmp.renameTo(file)
        }
    }
}

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var scratch: ScratchStore
    lateinit var ink: InkStore
    /** Firebase-backed data; first touched after the first frame so start-up never waits for it. */
    val data: NotesData by lazy { ensureFirebase(); NotesData(this, scope) }

    fun ensureFirebase() { com.google.firebase.FirebaseApp.initializeApp(this) }

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = getSharedPreferences("notes", Context.MODE_PRIVATE)
        scratch = ScratchStore(this)
        ink = InkStore(this)
        Reminders.init(this)
    }

    companion object {
        lateinit var instance: App
            private set
        lateinit var prefs: SharedPreferences
            private set
    }
}
