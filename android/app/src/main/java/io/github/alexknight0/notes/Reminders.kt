package io.github.alexknight0.notes

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.firebase.firestore.FieldValue
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.tasks.await
import java.util.TimeZone

/**
 * Task reminders. This device's FCM token goes to users/{uid}/devices/{deviceId}
 * = {token, timeZone, userAgent, updatedAt} (the same document the website writes); the
 * notes-reminders Worker sends data-only messages {title, body, tag, url} when a task is due,
 * and [RemindersService] turns them into notifications.
 */
object Reminders {
    private const val CHANNEL = "reminders"
    /** The uid that turned reminders on here (until Turn off / sign out); null = off. */
    val on = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)

    fun init(context: Context) {
        on.value = App.prefs.getString("remindersOn", null)
    }

    fun granted(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun deviceId(): String {
        var id = App.prefs.getString("deviceId", null)
        if (id == null) {
            id = java.util.UUID.randomUUID().toString()
            App.prefs.edit().putString("deviceId", id).apply()
        }
        return id
    }

    private fun deviceRef(data: NotesData, uid: String) =
        data.db_.collection("users").document(uid).collection("devices").document(deviceId())

    /** Gets this device's token and saves it (tokens can change, so this runs on every sign-in). */
    suspend fun saveToken(data: NotesData, uid: String, fresh: Boolean = false) {
        val messaging = FirebaseMessaging.getInstance()
        if (fresh) runCatching { messaging.deleteToken().await() }
        val token = messaging.token.await()
        val tz = TimeZone.getDefault().id
        val sig = "$uid|$token|$tz"
        val ref = deviceRef(data, uid)
        if (App.prefs.getString("pushSignature", null) == sig && runCatching { ref.get().await().exists() }.getOrDefault(false)) return
        ref.set(mapOf(
            "token" to token, "timeZone" to tz,
            "userAgent" to "NotesAndroid/1.0 (Android ${Build.VERSION.RELEASE}; ${Build.MODEL})",
            "updatedAt" to FieldValue.serverTimestamp(),
        )).await()
        App.prefs.edit().putString("pushSignature", sig).putString("remindersOn", uid).apply()
        on.value = uid
    }

    /** Turned on here but the device doc is gone (the server deletes dead tokens): register again. */
    fun onSignedIn(context: Context, data: NotesData, uid: String) {
        if (on.value != uid || !granted(context)) return
        App.instance.scope.launchIO {
            val exists = runCatching { deviceRef(data, uid).get().await().exists() }.getOrDefault(true)
            runCatching { saveToken(data, uid, fresh = !exists) }
        }
    }

    suspend fun turnOn(context: Context, data: NotesData): String? {
        val uid = data.uid ?: return "Sign in first"
        busy.value = true
        return try {
            createChannel(context)
            saveToken(data, uid)
            showNotification(context, "Reminders are on", "You'll get one of these when a task is due.", "test")
            null
        } catch (e: Exception) {
            "Couldn't turn on reminders: ${e.message}"
        } finally { busy.value = false }
    }

    suspend fun turnOff(context: Context, data: NotesData) {
        busy.value = true
        try {
            runCatching { FirebaseMessaging.getInstance().deleteToken().await() }
            removeDevice(context, data)
        } finally { busy.value = false }
    }

    suspend fun removeDevice(context: Context, data: NotesData) {
        val uid = data.uid
        if (uid != null) runCatching { deviceRef(data, uid).delete().await() }
        App.prefs.edit().remove("pushSignature").remove("remindersOn").apply()
        on.value = null
    }

    fun createChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_reminders), NotificationManager.IMPORTANCE_HIGH))
    }

    fun showNotification(context: Context, title: String, body: String, tag: String) {
        if (!granted(context)) return
        createChannel(context)
        val open = Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN, "tasks")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_notes).setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(pi).build()
        // One notification per task (tag); a repeat replaces it.
        context.getSystemService(NotificationManager::class.java).notify(tag, 1, n)
    }
}

class RemindersService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        val d = message.data
        Reminders.showNotification(this, d["title"] ?: "Task due", d["body"] ?: "", d["tag"] ?: "task")
    }

    override fun onNewToken(token: String) {
        val uid = App.prefs.getString("remindersOn", null) ?: return
        App.instance.ensureFirebase()
        val data = App.instance.data
        if (data.uid != uid) return
        App.instance.scope.launchIO { runCatching { Reminders.saveToken(data, uid) } }
    }
}
