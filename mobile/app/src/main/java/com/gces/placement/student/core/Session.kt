package com.gces.placement.student.core

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.gces.placement.student.data.AppJson
import com.gces.placement.student.data.AuthResponse
import com.gces.placement.student.data.SessionUser
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.contentOrNull

/** App-wide signals, the Android counterpart of the web's window events. */
sealed interface AppEvent {
    /** Any 401 outside sign-in: the session is over. */
    data object Unauthorized : AppEvent
    /** 403 PASSWORD_CHANGE_REQUIRED: first-login setup is still pending. */
    data object SetupRequired : AppEvent
    /** The unread badge should refresh (push received, read/unread/dismiss). */
    data object NotificationsChanged : AppEvent
    /** The verification badge should refresh (draft saved/submitted/withdrawn/discarded). */
    data object VerificationChanged : AppEvent
    /**
     * Data on the server changed (live stream or push): open screens showing [topic] reload.
     * Topics: applications, jobs, profile, notifications, verifications; "all" = everything
     * (sent after reconnecting or returning to the app, when signals may have been missed).
     */
    data class DataChanged(val topic: String) : AppEvent
}

/** Live-update topics, matching the server's LiveUpdates. */
object Topics {
    const val ALL = "all"
    const val APPLICATIONS = "applications"
    const val JOBS = "jobs"
    const val PROFILE = "profile"
    const val NOTIFICATIONS = "notifications"

    /** The topics a push notification of this type touches. */
    fun forPushType(type: String?): List<String> = when (type) {
        "APPLICATION", "INTERVIEW" -> listOf(NOTIFICATIONS, APPLICATIONS)
        "JOB", "PLACEMENT_DRIVE", "DEADLINE" -> listOf(NOTIFICATIONS, JOBS)
        "VERIFICATION" -> listOf(NOTIFICATIONS, PROFILE)
        else -> listOf(NOTIFICATIONS)
    }

    /** Emits the signals for one topic, including the older badge events. */
    fun emit(topic: String) {
        AppEvents.emit(AppEvent.DataChanged(topic))
        if (topic == NOTIFICATIONS || topic == ALL) AppEvents.emit(AppEvent.NotificationsChanged)
        if (topic == PROFILE || topic == ALL) AppEvents.emit(AppEvent.VerificationChanged)
    }
}

object AppEvents {
    private val _events = MutableSharedFlow<AppEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<AppEvent> = _events
    fun emit(event: AppEvent) {
        _events.tryEmit(event)
    }
}

/**
 * The signed-in student's token and user, kept in encrypted preferences. Mirrors the web's
 * placement_jwt / placement_user and its isAuthenticated() checks (token not expired, uid/sub/role match).
 */
class SessionStore(context: Context) {

    data class Session(val token: String, val user: SessionUser)

    private val prefs: SharedPreferences = openPrefs(context)
    private val _session = MutableStateFlow(load())
    val session: StateFlow<Session?> = _session.asStateFlow()

    fun token(): String? = _session.value?.token

    fun current(): Session? = _session.value

    /** Stores a sign-in / setup / password-change response (each returns a fresh token). */
    fun save(auth: AuthResponse, fallbackEmail: String? = null) {
        val token = auth.token ?: return
        val claims = claims(token)
        val user = SessionUser(
            userId = auth.userId ?: claims?.get("uid")?.jsonPrimitive?.longOrNull ?: 0L,
            email = auth.email ?: fallbackEmail,
            role = auth.role ?: claims?.get("role")?.jsonPrimitive?.contentOrNull ?: "",
            fullName = auth.fullName ?: auth.name,
            setupRequired = auth.setupRequired,
            passwordChangeRequired = auth.passwordChangeRequired,
        )
        write(Session(token, user))
    }

    fun update(transform: (SessionUser) -> SessionUser) {
        val s = _session.value ?: return
        write(s.copy(user = transform(s.user)))
    }

    fun clear() {
        prefs.edit().clear().apply()
        _session.value = null
    }

    private fun write(s: Session) {
        prefs.edit()
            .putString(KEY_TOKEN, s.token)
            .putString(KEY_USER, AppJson.encodeToString(SessionUser.serializer(), s.user))
            .apply()
        _session.value = s
    }

    private fun load(): Session? {
        val token = prefs.getString(KEY_TOKEN, null) ?: return null
        val user = prefs.getString(KEY_USER, null)
            ?.let { runCatching { AppJson.decodeFromString(SessionUser.serializer(), it) }.getOrNull() }
        val s = if (user != null) Session(token, user) else null
        if (s == null || !isValid(s)) {
            prefs.edit().clear().apply()
            return null
        }
        return s
    }

    companion object {
        private const val KEY_TOKEN = "placement_jwt"
        private const val KEY_USER = "placement_user"

        /** Token present, not expired, and its uid/role match the stored user. */
        fun isValid(s: Session, nowMs: Long = System.currentTimeMillis()): Boolean {
            val c = claims(s.token) ?: return false
            val exp = c["exp"]?.jsonPrimitive?.longOrNull ?: return false
            if (exp * 1000 <= nowMs) return false
            val uid = c["uid"]?.jsonPrimitive?.longOrNull
            if (uid != null && s.user.userId != 0L && uid != s.user.userId) return false
            val role = c["role"]?.jsonPrimitive?.contentOrNull
            if (role != null && role != s.user.role) return false
            return true
        }

        fun claims(token: String): JsonObject? = runCatching {
            val payload = token.split(".")[1]
            val bytes = java.util.Base64.getUrlDecoder().decode(payload.trimEnd('='))
            AppJson.parseToJsonElement(String(bytes, Charsets.UTF_8)).jsonObject
        }.getOrNull()

        private fun openPrefs(context: Context): SharedPreferences {
            fun open(): SharedPreferences {
                val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
                return EncryptedSharedPreferences.create(
                    context, "student_session", key,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
            }
            return try {
                open()
            } catch (e: Exception) {
                // A restored or corrupted keystore entry: start over (the student signs in again).
                context.deleteSharedPreferences("student_session")
                runCatching { open() }.getOrElse { context.getSharedPreferences("student_session_plain", Context.MODE_PRIVATE) }
            }
        }
    }
}

/** Small non-secret preferences: bookmarks and the last registered push token. */
class LocalPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("student_local", Context.MODE_PRIVATE)
    private val _bookmarks = MutableStateFlow(prefs.getStringSet("bookmarks", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet())
    val bookmarks: StateFlow<Set<Long>> = _bookmarks.asStateFlow()

    fun toggleBookmark(jobId: Long): Boolean {
        val next = _bookmarks.value.toMutableSet()
        val added = next.add(jobId) || run { next.remove(jobId); false }
        prefs.edit().putStringSet("bookmarks", next.map { it.toString() }.toSet()).apply()
        _bookmarks.value = next
        return added
    }

    var pushToken: String?
        get() = prefs.getString("push_token", null)
        set(value) = prefs.edit().putString("push_token", value).apply()

    /** Whether the onboarding explanation of notifications has been seen. */
    var onboardingSeen: Boolean
        get() = prefs.getBoolean("onboarding_seen", false)
        set(value) = prefs.edit().putBoolean("onboarding_seen", value).apply()
}
