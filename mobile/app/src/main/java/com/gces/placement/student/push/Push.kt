package com.gces.placement.student.push

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.gces.placement.student.BuildConfig
import com.gces.placement.student.MainActivity
import com.gces.placement.student.R
import com.gces.placement.student.StudentApp
import com.gces.placement.student.core.AppEvent
import com.gces.placement.student.core.AppEvents
import com.gces.placement.student.core.Topics
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Push notifications (Firebase Cloud Messaging). The server sends one push per in-app notification
 * to every phone the student is signed in on; the phone's token is registered with POST /student/devices
 * after sign-in/setup and removed on sign-out.
 */
object Push {
    const val CHANNEL_ID = "placement_updates"
    const val EXTRA_ACTION_URL = "actionUrl"
    const val EXTRA_TYPE = "type"
    const val EXTRA_JOB_ID = "jobId"
    private const val TAG = "Push"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** True when this build has a google-services.json (Firebase initialised). */
    fun available(context: Context): Boolean =
        BuildConfig.FIREBASE_CONFIGURED && runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_name), NotificationManager.IMPORTANCE_HIGH)
            .apply { description = context.getString(R.string.channel_description); enableVibration(true) }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** Notifications are allowed for the app and our channel is not switched off. */
    fun notificationsEnabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return false
        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL_ID)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** Current FCM token, or null when Firebase is not configured / unreachable. */
    suspend fun currentToken(context: Context): String? {
        if (!available(context)) return null
        return suspendCancellableCoroutine { cont ->
            runCatching {
                FirebaseMessaging.getInstance().token
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { Log.w(TAG, "No FCM token: ${it.message}"); cont.resume(null) }
            }.onFailure { cont.resume(null) }
        }
    }

    /** Registers this phone for the signed-in student (call after sign-in, after setup, and on token refresh). */
    fun register(context: Context) {
        val app = context.applicationContext as StudentApp
        val s = app.session.current() ?: return
        if (s.user.role != "STUDENT" || s.user.setupRequired) return
        scope.launch {
            val token = currentToken(context) ?: return@launch
            runCatching { app.api.registerDevice(token) }
                .onSuccess { app.prefs.pushToken = token }
                .onFailure { Log.w(TAG, "Device registration failed: ${it.message}") }
        }
    }

    /** Removes this phone from the student's account; must run while the JWT is still valid. */
    suspend fun unregister(context: Context) {
        val app = context.applicationContext as StudentApp
        val token = app.prefs.pushToken ?: currentToken(context) ?: return
        runCatching { app.api.unregisterDevice(token) }
        app.prefs.pushToken = null
    }

    const val ACTION_MARK_READ = "com.gces.placement.student.MARK_READ"
    const val EXTRA_NOTIFICATION_ID = "notificationId"
    private const val EXTRA_SYSTEM_ID = "systemNotificationId"

    /**
     * Shows a push as a notification (pushes are data-only, so this runs in the background too) with up to two
     * action buttons: a shortcut that opens the right screen, and "Mark as read" which works without opening the app.
     */
    fun show(context: Context, title: String, body: String, data: Map<String, String>) {
        if (!notificationsEnabled(context)) return
        val id = data[EXTRA_NOTIFICATION_ID]?.toIntOrNull() ?: (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
        val open = openIntent(context, id, data)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(context, R.color.brand))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(open)

        shortcutLabel(data)?.let { label -> builder.addAction(0, label, open) }
        val serverId = data[EXTRA_NOTIFICATION_ID]?.toLongOrNull()
        if (serverId != null) {
            val markRead = Intent(context, NotificationActionReceiver::class.java).apply {
                action = ACTION_MARK_READ
                putExtra(EXTRA_NOTIFICATION_ID, serverId)
                putExtra(EXTRA_SYSTEM_ID, id)
            }
            val pending = PendingIntent.getBroadcast(context, id, markRead, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            builder.addAction(0, "Mark as read", pending)
        }
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission missing")
        }
    }

    private fun openIntent(context: Context, id: Int, data: Map<String, String>): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            data.forEach { (k, v) -> putExtra(k, v) }
        }
        return PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** The shortcut button's label, only for notifications that lead somewhere specific. */
    internal fun shortcutLabel(data: Map<String, String>): String? {
        val url = data[EXTRA_ACTION_URL].orEmpty()
        return when (data[EXTRA_TYPE]) {
            "JOB", "PLACEMENT_DRIVE", "DEADLINE" -> if (data[EXTRA_JOB_ID] != null || url.contains("/jobs/")) "View drive" else null
            "APPLICATION", "INTERVIEW" -> "Track application"
            "VERIFICATION" -> "Open verification"
            else -> null
        }
    }

    /** Marks the notification read on the server, then removes it from the tray. */
    internal fun markRead(context: Context, serverId: Long, systemId: Int, onDone: () -> Unit) {
        NotificationManagerCompat.from(context).cancel(systemId)
        val app = context.applicationContext as StudentApp
        if (app.session.current() == null) { onDone(); return }
        scope.launch {
            try {
                runCatching { app.api.markRead(serverId) }
                    .onSuccess { Topics.emit(Topics.NOTIFICATIONS) }
                    .onFailure { Log.w(TAG, "Mark as read failed: ${it.message}") }
            } finally {
                onDone()
            }
        }
    }

    internal fun systemId(intent: Intent) = intent.getIntExtra(EXTRA_SYSTEM_ID, 0)
}

/** Handles the "Mark as read" button of a notification without opening the app. */
class NotificationActionReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Push.ACTION_MARK_READ) return
        val serverId = intent.getLongExtra(Push.EXTRA_NOTIFICATION_ID, -1L).takeIf { it > 0 } ?: return
        // Keep the receiver alive until the server call finishes (the system allows ~10 s).
        val pending = goAsync()
        Push.markRead(context, serverId, Push.systemId(intent)) { pending.finish() }
    }
}

class StudentMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        Push.register(applicationContext)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.notification?.title ?: message.data["title"] ?: "Placement update"
        val body = message.notification?.body ?: message.data["body"] ?: ""
        Push.show(applicationContext, title, body, message.data)
        // Open screens reload what this notification is about (also covers a dropped live stream).
        Topics.forPushType(message.data["type"]).forEach { Topics.emit(it) }
    }
}
