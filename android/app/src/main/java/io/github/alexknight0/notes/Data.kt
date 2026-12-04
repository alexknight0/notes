package io.github.alexknight0.notes

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.SnapshotMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Date

sealed interface Session {
    data object SignedOut : Session
    /** [error] is set when loading failed, e.g. the account isn't approved. */
    data class SignedIn(val email: String, val uid: String, val error: String? = null) : Session
}

/**
 * Everything that talks to Firebase (project notes-e2b6c3): Google sign-in, live Firestore
 * listeners on the same documents the website uses, and the writes. Created lazily, after the
 * first frame, so the scratch pad (local only) never waits for it. Firestore's persistent cache
 * is on by default on Android, so a signed-in app opens offline with the last-seen data.
 */
class NotesData(private val context: Context, private val scope: CoroutineScope) {
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    private var listeners = emptyList<ListenerRegistration>()
    private var userRef: DocumentReference? = null
    private var notesCol: CollectionReference? = null
    private var projectsCol: CollectionReference? = null
    private var ptasksCol: CollectionReference? = null

    val session = MutableStateFlow<Session>(Session.SignedOut)
    val notes = MutableStateFlow<List<Note>>(emptyList())
    val projects = MutableStateFlow<List<Project>>(emptyList())
    val ptasks = MutableStateFlow<List<PTask>>(emptyList())
    val reviewedAt = MutableStateFlow<Long?>(null)
    /** Sync line like the website's status: Saved / Offline / Not synced yet. */
    val syncText = MutableStateFlow("")
    /** The first snapshot of the notes has arrived (cache or server). */
    val loaded = MutableStateFlow(false)
    val errorText = MutableStateFlow<String?>(null)

    private val metas = HashMap<String, SnapshotMetadata>()

    init {
        auth.addAuthStateListener { onUser() }
    }

    private fun onUser() {
        listeners.forEach { it.remove() }
        listeners = emptyList()
        notes.value = emptyList(); projects.value = emptyList(); ptasks.value = emptyList()
        reviewedAt.value = null; metas.clear(); syncText.value = ""; loaded.value = false
        val user = auth.currentUser
        if (user == null) {
            session.value = Session.SignedOut
            userRef = null; notesCol = null; projectsCol = null; ptasksCol = null
            return
        }
        val email = user.email ?: "your account"
        session.value = Session.SignedIn(email, user.uid)
        val u = db.collection("users").document(user.uid)
        userRef = u
        notesCol = u.collection("notes"); projectsCol = u.collection("projects"); ptasksCol = u.collection("ptasks")
        val fail = { what: String, err: FirebaseFirestoreException ->
            session.value = Session.SignedIn(
                email, user.uid,
                if (err.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    "$email doesn't have access to Notes. Sign out and use an account that's been given access."
                } else "Couldn't load $what: ${err.message}",
            )
        }
        listeners = listOf(
            u.addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                if (err != null) return@addSnapshotListener fail("settings", err)
                reviewedAt.value = snap?.getTimestamp("thoughtsReviewedAt", com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                snap?.let { sync("user", it.metadata) }
            },
            notesCol!!.addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                if (err != null) return@addSnapshotListener fail("notes", err)
                snap ?: return@addSnapshotListener
                notes.value = snap.documents.mapNotNull { it.toNote() }
                loaded.value = true
                sync("notes", snap.metadata)
                // Old "urgent" tasks: rewrite them like the website does (server snapshots only).
                if (!snap.metadata.isFromCache) snap.documents.filter { it.getString("type") == "urgent" }.forEach { it.reference.update("type", "task") }
            },
            projectsCol!!.addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                if (err != null) return@addSnapshotListener fail("projects", err)
                snap ?: return@addSnapshotListener
                projects.value = snap.documents.map { it.toProject() }
                sync("projects", snap.metadata)
            },
            ptasksCol!!.addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                if (err != null) return@addSnapshotListener fail("project tasks", err)
                snap ?: return@addSnapshotListener
                ptasks.value = snap.documents.map { it.toPTask() }
                sync("ptasks", snap.metadata)
            },
        )
        Reminders.onSignedIn(context, this, user.uid)
    }

    /** Debug builds only (`am start --es demo 1`): fill the screens with sample data, no Firebase sign-in. */
    fun loadDemo() {
        listeners.forEach { it.remove() }
        listeners = emptyList()
        demo = true
        val u = db.collection("demo").document("demo")
        userRef = u; notesCol = u.collection("notes"); projectsCol = u.collection("projects"); ptasksCol = u.collection("ptasks")
        val h = 3_600_000L; val d = 24 * h; val t = System.currentTimeMillis()
        val bmp = android.graphics.Bitmap.createBitmap(240, 160, android.graphics.Bitmap.Config.ARGB_8888).also { it.eraseColor(0xFF6B8CFF.toInt()) }
        val out = java.io.ByteArrayOutputStream(); bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, out)
        val photo = "data:image/jpeg;base64," + android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
        fun n(id: String, type: String, text: String, ago: Long, due: Long? = null, done: Boolean = false, tags: List<String> = emptyList(), archived: Boolean = false, images: List<String> = emptyList()) =
            Note(id, type, text, t - ago, t - ago, due, done, images, archived, tags)
        notes.value = listOf(
            n("t1", "task", "Pay rent", 3 * d, t - 5 * h), n("t2", "task", "Dentist\nbring the forms", 2 * d, t + 20 * h),
            n("t3", "task", "Call mum", d, null), n("t4", "task", "Renew passport", 5 * d, t + 6 * d), n("t5", "task", "Buy milk", 4 * d, t - d, done = true),
            n("i1", "idea", "An app that reminds me to water the plants when it hasn't rained", 2 * d, tags = listOf("apps", "home")),
            n("i2", "idea", "Learn to juggle", 6 * d, tags = listOf("hobbies")), n("i3", "idea", "Old idea", 30 * d, archived = true),
            n("h1", "thought", "Why do I always think best in the shower?", h), n("h2", "thought", "Maybe move the desk to the window", 10 * d),
            n("f1", "fact", "Wifi password is hunter2", 3 * d), n("f2", "fact", "Car rego is ABC123", 9 * d, images = listOf(photo)),
        )
        reviewedAt.value = t - 2 * d
        val groups = listOf(Group("g1", "Now", "red"), Group("g2", "Next", "orange"), Group("g3", "Later", "blue"))
        projects.value = listOf(Project("p1", "Thesis", groups, t - 40 * d), Project("p2", "House", groups, t - 30 * d))
        val long = "Write the introduction chapter, covering the motivation, the research question, the related work and the structure of the rest of the thesis, and then send it to the supervisor for comments."
        ptasks.value = listOf(
            PTask("a", "p1", "g1", "Fix the plots", false, null, t - h, null, null),
            PTask("b", "p1", "g1", long, false, null, t - 2 * d, "Draft the intro chapter and send it to the supervisor.", textKey(long)),
            PTask("c", "p1", "g1", "Email the examiner", false, null, t - 12 * d, null, null),
            PTask("d", "p1", "g2", "Book the room", false, null, t - 3 * d, null, null),
            PTask("e", "p1", "g3", "Tidy references", false, null, t - 40 * d, null, null),
            PTask("f", "p1", "g2", "Old finished thing", true, t - d, t - 9 * d, null, null),
        )
        loaded.value = true
        syncText.value = "Saved"
        session.value = Session.SignedIn("demo@example.com", "demo")
    }

    private fun sync(name: String, m: SnapshotMetadata) {
        metas[name] = m
        val offline = metas.values.any { it.isFromCache }
        val pending = metas.values.any { it.hasPendingWrites() }
        syncText.value = when {
            offline && pending -> "Offline — changes will sync later"
            offline -> "Offline"
            pending -> "Not synced yet"
            else -> "Saved"
        }
    }

    val uid: String? get() = auth.currentUser?.uid
    val db_: FirebaseFirestore get() = db

    // ---------- sign in / out ----------

    /** Google sign-in with Credential Manager (needs this app's SHA-1 registered in Firebase). */
    suspend fun signIn(activity: Activity) {
        try {
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(GetSignInWithGoogleOption.Builder(WEB_CLIENT_ID).build())
                .build()
            val result = CredentialManager.create(activity).getCredential(activity, request)
            val idToken = GoogleIdTokenCredential.createFrom(result.credential.data).idToken
            auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
        } catch (_: GetCredentialCancellationException) {
            // closed the account picker
        } catch (e: Exception) {
            errorText.value = "Couldn't sign in: ${e.message}"
        }
    }

    fun signOut() {
        scope.launch {
            // A signed-out device shouldn't keep getting this account's reminders (3 s cap if offline).
            withTimeoutOrNull(3000) { Reminders.removeDevice(context, this@NotesData) }
            auth.signOut()
            runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
        }
    }

    // ---------- writes ----------

    private fun <T> guard(what: String, task: com.google.android.gms.tasks.Task<T>) {
        task.addOnFailureListener { errorText.value = "Couldn't $what: ${it.message}" }
    }
    private val now get() = FieldValue.serverTimestamp()
    private fun ts(ms: Long?) = ms?.let { Timestamp(Date(it)) }

    fun newNoteId(): String = notesCol!!.document().id

    /** Create a note with a known id (works offline: the id is made locally). */
    fun createNote(id: String, type: String, text: String, due: Long?, images: List<String>, tags: List<String>) {
        val fresh = hashMapOf<String, Any?>("type" to type, "text" to text, "createdAt" to now, "updatedAt" to now)
        when (type) {
            "task" -> { fresh["due"] = ts(due); fresh["done"] = false }
            "fact" -> { fresh["images"] = images; fresh["embedding"] = null }
            else -> { fresh["archived"] = false; if (type == "idea") fresh["tags"] = tags }
        }
        guard("add", notesCol!!.document(id).set(fresh))
    }

    /** Same changes as the website's editor: text/type/images (+ due, tags); embedding reset when the text changes. */
    fun saveNote(old: Note, type: String, text: String, due: Long?, images: List<String>, tags: List<String>) {
        val c = hashMapOf<String, Any?>("type" to type, "text" to text, "images" to images, "image" to null, "updatedAt" to now)
        if (type == "task") { c["due"] = ts(due); c["done"] = if (old.type == "task") old.done else false }
        if ((type == "thought" || type == "idea") && type != old.type) c["archived"] = false
        if (type == "idea") c["tags"] = tags
        if (text != old.text || type != old.type) c["embedding"] = null // the website recomputes it
        guard("save", notesCol!!.document(old.id).update(c))
    }

    fun updateNote(id: String, changes: Map<String, Any?>) =
        guard("update", notesCol!!.document(id).update(changes + ("updatedAt" to now)))

    private var demo = false

    fun setDone(n: Note, done: Boolean) = if (demo) { notes.value = notes.value.map { if (it.id == n.id) it.copy(done = done) else it } } else updateNote(n.id, mapOf("done" to done))
    fun setArchived(n: Note, archived: Boolean) = updateNote(n.id, mapOf("archived" to archived))
    fun convert(n: Note, type: String) = updateNote(n.id, mapOf("type" to type))
    fun deleteNote(id: String) = if (demo) { notes.value = notes.value.filter { it.id != id } } else guard("delete", notesCol!!.document(id).delete())

    fun restoreNote(n: Note) {
        if (demo) { notes.value = notes.value.filter { it.id != n.id } + n; return }
        val d = hashMapOf<String, Any?>(
            "type" to n.type, "text" to n.text, "createdAt" to (ts(n.createdAt) ?: now), "updatedAt" to now,
        )
        if (n.type == "task") { d["due"] = ts(n.due); d["done"] = n.done } else { d["archived"] = n.archived }
        if (n.type == "fact") { d["images"] = n.images; d["embedding"] = null }
        if (n.type == "idea") d["tags"] = n.tags
        guard("restore", notesCol!!.document(n.id).set(d))
    }

    fun markThoughtsReviewed() =
        guard("save", userRef!!.set(mapOf("thoughtsReviewedAt" to now), SetOptions.merge()))

    // ----- projects -----

    private fun shortId() = java.util.UUID.randomUUID().toString().take(8)

    fun createProject(name: String): String {
        val ref = projectsCol!!.document()
        val groups = listOf("Now" to "red", "Next" to "orange", "Later" to "blue").map { (n, c) ->
            mapOf("id" to shortId(), "name" to n, "color" to c)
        }
        guard("create the project", ref.set(mapOf("name" to name, "groups" to groups, "createdAt" to now, "updatedAt" to now)))
        return ref.id
    }

    fun renameProject(p: Project, name: String) =
        guard("rename the project", projectsCol!!.document(p.id).update(mapOf("name" to name, "updatedAt" to now)))

    fun saveGroups(p: Project, groups: List<Group>) = guard("save the groups", projectsCol!!.document(p.id).update(
        mapOf("groups" to groups.map { mapOf("id" to it.id, "name" to it.name, "color" to it.color) }, "updatedAt" to now)))

    fun newGroupId() = shortId()

    fun deleteProject(p: Project) {
        ptasks.value.filter { it.project == p.id }.forEach { guard("delete the tasks", ptasksCol!!.document(it.id).delete()) }
        guard("delete the project", projectsCol!!.document(p.id).delete())
    }

    fun addPTask(project: String, group: String, text: String) = guard("add the task", ptasksCol!!.add(mapOf(
        "project" to project, "group" to group, "text" to text, "order" to System.currentTimeMillis(),
        "done" to false, "doneAt" to null, "createdAt" to now, "updatedAt" to now)))

    fun savePTask(t: PTask, text: String, group: String) {
        val c = hashMapOf<String, Any?>("text" to text, "updatedAt" to now)
        if (group != t.group) { c["group"] = group; c["order"] = System.currentTimeMillis() }
        guard("save the task", ptasksCol!!.document(t.id).update(c))
    }

    fun movePTask(t: PTask, group: String) {
        if (group == t.group) return
        guard("move the task", ptasksCol!!.document(t.id).update(mapOf("group" to group, "order" to System.currentTimeMillis(), "updatedAt" to now)))
    }

    fun finishPTask(t: PTask) = guard("finish the task", ptasksCol!!.document(t.id).update(
        mapOf("done" to true, "doneAt" to now, "updatedAt" to now)))

    fun unfinishPTask(t: PTask, group: String) = guard("put the task back", ptasksCol!!.document(t.id).update(
        mapOf("done" to false, "doneAt" to null, "group" to group, "order" to System.currentTimeMillis(), "updatedAt" to now)))

    fun deletePTask(id: String) = guard("delete the task", ptasksCol!!.document(id).delete())

    // ----- AI summaries of long project tasks (notes-ai Worker, same as app.js) -----

    private val summaryWanted = HashSet<String>()
    private val summaryFailed = HashSet<String>()
    private val summarySlots = kotlinx.coroutines.sync.Semaphore(2)

    fun requestSummary(t: PTask) {
        val job = "${t.id}:${textKey(t.text)}"
        if (auth.currentUser == null || job in summaryWanted || job in summaryFailed) return
        summaryWanted += job
        scope.launch(Dispatchers.IO) {
            summarySlots.acquire()
            try {
                val token = auth.currentUser?.getIdToken(false)?.await()?.token ?: error("not signed in")
                val summary = Summary.fetch(token, t.text)
                val current = ptasks.value.find { it.id == t.id }
                if (current != null && current.text == t.text) {
                    // Not updatedAt: a summary isn't an edit.
                    ptasksCol?.document(t.id)?.update(mapOf("summary" to summary, "summaryOf" to textKey(t.text)))
                }
            } catch (e: Exception) {
                summaryFailed += job
            } finally {
                summarySlots.release()
                summaryWanted -= job
            }
        }
    }

    companion object {
        // Web OAuth client used by Firebase's Google provider (client_type 3 in google-services.json).
        const val WEB_CLIENT_ID = "901046426288-bng2j5101hr5rn3dncj0vjda3s5drgsq.apps.googleusercontent.com"
    }
}

object Summary {
    private const val URL = "https://notes-ai.alexknight0.workers.dev/summary"

    fun fetch(idToken: String, text: String): String {
        val conn = java.net.URL(URL).openConnection() as java.net.HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000; conn.readTimeout = 60000
            conn.doOutput = true
            conn.setRequestProperty("Authorization", "Bearer $idToken")
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(org.json.JSONObject().put("text", text).toString().toByteArray()) }
            val body = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream).bufferedReader().use { it.readText() }
            val summary = org.json.JSONObject(body).optString("summary")
            if (conn.responseCode !in 200..299 || summary.isEmpty()) error("HTTP ${conn.responseCode}")
            return summary
        } finally {
            conn.disconnect()
        }
    }
}
