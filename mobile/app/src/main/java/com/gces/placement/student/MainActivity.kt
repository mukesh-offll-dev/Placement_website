package com.gces.placement.student

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.gces.placement.student.core.AppEvent
import com.gces.placement.student.core.AppEvents
import com.gces.placement.student.push.Push
import com.gces.placement.student.ui.MainShell
import com.gces.placement.student.ui.PendingLink
import com.gces.placement.student.ui.Routes
import com.gces.placement.student.ui.components.ToastHost
import com.gces.placement.student.ui.components.Toasts
import com.gces.placement.student.ui.screens.*
import com.gces.placement.student.ui.theme.StudentTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    /** Screen to open after a push notification is tapped. */
    val pendingLink = MutableStateFlow<PendingLink?>(null)
    /** Token from a password-reset link (https://<web host>/reset-password?token=...). */
    val resetToken = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        setContent {
            StudentTheme {
                Box(Modifier.fillMaxSize()) {
                    AppRoot(this@MainActivity)
                    ToastHost(Modifier.align(Alignment.TopCenter).statusBarsPadding())
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        val data = intent.data
        if (intent.action == Intent.ACTION_VIEW && data != null && data.path?.startsWith("/reset-password") == true) {
            resetToken.value = data.getQueryParameter("token").orEmpty()
            return
        }
        // Push taps carry the FCM data payload as extras (both foreground and background notifications).
        val extras = intent.extras ?: return
        val actionUrl = extras.getString(Push.EXTRA_ACTION_URL)
        val type = extras.getString(Push.EXTRA_TYPE)
        val jobId = extras.getString(Push.EXTRA_JOB_ID)?.toLongOrNull()
        if (actionUrl != null || type != null || jobId != null) {
            val route = Routes.forLink(actionUrl, type, jobId) ?: Routes.ALERTS
            pendingLink.value = PendingLink(route)
            AppEvents.emit(AppEvent.NotificationsChanged)
        }
    }
}

@Composable
private fun AppRoot(activity: MainActivity) {
    val app = StudentApp.instance
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val session by app.session.session.collectAsState()
    val resetToken by activity.resetToken.collectAsState()
    var notificationsOk by remember { mutableStateOf(Push.notificationsEnabled(context)) }
    var showForgot by rememberSaveable { mutableStateOf(false) }
    var showDevelopers by rememberSaveable { mutableStateOf(false) }

    // Re-check on every return to the app (the student may have switched notifications off in settings).
    LaunchedEffect(Unit) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            notificationsOk = Push.notificationsEnabled(context)
            if (app.session.current()?.let { com.gces.placement.student.core.SessionStore.isValid(it) } == false) {
                app.session.clear()
                Toasts.error("Your session has expired. Please sign in again.")
            }
        }
    }

    // 401 anywhere → signed out; 403 PASSWORD_CHANGE_REQUIRED → back to setup.
    LaunchedEffect(Unit) {
        AppEvents.events.collect { e ->
            when (e) {
                AppEvent.Unauthorized -> if (app.session.current() != null) {
                    app.session.clear()
                    app.prefs.pushToken = null
                    Toasts.error("Your session has expired or you are not authorized. Please log in again.")
                }
                AppEvent.SetupRequired -> app.session.update { it.copy(setupRequired = true) }
                else -> Unit
            }
        }
    }

    // Keep this phone registered for pushes (token may have rotated since the last launch).
    LaunchedEffect(session?.token, session?.user?.setupRequired) {
        if (session != null && session?.user?.setupRequired == false) Push.register(context)
    }

    val logout: () -> Unit = {
        scope.launch {
            Push.unregister(context)
            app.session.clear()
            Toasts.info("You have been signed out successfully.")
        }
    }

    val s = session
    when {
        !notificationsOk -> NotificationGateScreen(onGranted = { notificationsOk = true })
        resetToken != null -> {
            // Leaving the reset screen always lands on sign in, not on a forgot-password screen left underneath.
            val leave = { activity.resetToken.value = null; showForgot = false }
            BackHandler { leave() }
            ResetPasswordScreen(resetToken) { leave() }
        }
        s == null -> {
            if (showForgot) {
                BackHandler { showForgot = false }
                ForgotPasswordScreen(onBack = { showForgot = false })
            } else if (showDevelopers) {
                BackHandler { showDevelopers = false }
                DevelopersScreen(onBack = { showDevelopers = false })
            } else {
                LoginScreen(onForgot = { showForgot = true }, onDevelopers = { showDevelopers = true })
            }
        }
        s.user.role != "STUDENT" -> {
            LaunchedEffect(Unit) {
                app.session.clear()
                Toasts.error("This app is for students. Faculty and admins: use the website.")
            }
        }
        s.user.setupRequired -> SetupScreen(onSignOut = {
            app.session.clear()
            Toasts.info("You have been signed out.")
        })
        else -> MainShell(activity.pendingLink, onLogout = logout)
    }
}
