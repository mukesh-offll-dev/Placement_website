package com.gces.placement.student.ui

import android.net.Uri
import com.gces.placement.student.update.AppUpdater
import com.gces.placement.student.update.UpdateHost
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.gces.placement.student.StudentApp
import com.gces.placement.student.core.AppEvent
import com.gces.placement.student.core.AppEvents
import com.gces.placement.student.core.SessionGuard
import com.gces.placement.student.ui.components.SquareIconButton
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.gces.placement.student.ui.screens.*
import com.gces.placement.student.ui.theme.Brand
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val JOBS = "jobs"
    const val JOB = "job/{id}"
    const val APPLICATIONS = "applications?tab={tab}"
    const val APPLICATION = "application/{id}"
    const val ALERTS = "notifications"
    const val PROFILE = "profile"
    const val ADD_PROJECT = "add-project"
    const val VERIFICATION = "verification?id={id}"

    fun job(id: Long) = "job/$id"
    fun applications(tab: String = "IN_PROGRESS") = "applications?tab=$tab"
    fun application(id: Long) = "application/$id"
    fun verification(id: Long? = null) = if (id == null) "verification" else "verification?id=$id"

    /**
     * Maps a notification's web link ("/student/jobs/12", "/student/verification?id=3", ...) or its type to
     * an app destination; null when it has nowhere to go.
     */
    fun forLink(actionUrl: String?, type: String?, jobId: Long?): String? {
        val url = actionUrl?.trim()?.takeIf { it.startsWith("/") && !it.startsWith("//") }
        if (url != null) {
            val uri = Uri.parse("app://x$url")
            val segs = uri.pathSegments.dropWhile { it == "student" }
            val first = segs.firstOrNull()
            val second = segs.getOrNull(1)
            when (first) {
                "dashboard", null -> return HOME
                "jobs" -> return second?.toLongOrNull()?.let { job(it) } ?: JOBS
                "applications" -> return second?.toLongOrNull()?.let { application(it) }
                    ?: applications(uri.getQueryParameter("tab") ?: "ALL")
                "notifications" -> return ALERTS
                "profile" -> return PROFILE
                "add-project" -> return ADD_PROJECT
                "verification" -> return verification(uri.getQueryParameter("id")?.toLongOrNull())
            }
        }
        if (type == "APPLICATION" || type == "INTERVIEW") return applications("ALL")
        if (jobId != null) return job(jobId)
        if (type == "VERIFICATION") return verification()
        return null
    }
}

/** A link to open (from a tapped push notification). */
data class PendingLink(val route: String)

/** Shared state of the signed-in shell: unread badge and verification badge. */
class ShellState {
    var unread by mutableLongStateOf(0L)
    var draftStatus by mutableStateOf<String?>(null)

    /** Signs out (the profile screen's "Sign out"). Set by MainShell. */
    var logout: () -> Unit = {}

    suspend fun refreshUnread() {
        // Keep the last count on error (the web does the same).
        runCatching { StudentApp.instance.api.unreadCount() }.onSuccess { unread = it }
    }

    suspend fun refreshVerification() {
        runCatching { StudentApp.instance.api.draft() }.onSuccess { draftStatus = it.status }
    }
}

val LocalShell = compositionLocalOf { ShellState() }

private data class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val TABS = listOf(
    Tab(Routes.HOME, "Home", Icons.Outlined.Home, Icons.Filled.Home),
    Tab(Routes.JOBS, "Drives", Icons.Outlined.Work, Icons.Filled.Work),
    Tab("applications", "Applied", Icons.Outlined.Assignment, Icons.Filled.Assignment),
    Tab(Routes.ALERTS, "Alerts", Icons.Outlined.Notifications, Icons.Filled.Notifications),
    Tab(Routes.PROFILE, "Profile", Icons.Outlined.Person, Icons.Filled.Person),
)

private fun tabFor(route: String?): String? = when {
    route == null -> null
    route.startsWith("home") -> Routes.HOME
    route.startsWith("jobs") || route.startsWith("job/") -> Routes.JOBS
    route.startsWith("application") -> "applications"
    route.startsWith("notifications") -> Routes.ALERTS
    route.startsWith("profile") || route.startsWith("verification") || route.startsWith("add-project") -> Routes.PROFILE
    else -> null
}



fun NavHostController.goTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * Opens a route coming from a link (notification, push, banner). Tab roots switch tabs; pushing a tab
 * root on top of another tab's stack would leave that tab stuck showing it after the next tab switch.
 */
fun NavHostController.openLink(route: String) {
    when {
        // Carries a ?tab= argument, so open it fresh instead of restoring the saved stack (which keeps the old tab).
        route.startsWith("applications") -> navigate(route) {
            popUpTo(graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
        }
        route == Routes.HOME || route == Routes.JOBS || route == Routes.ALERTS || route == Routes.PROFILE -> goTab(route)
        else -> navigate(route) { launchSingleTop = true }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainShell(pendingLink: MutableStateFlow<PendingLink?>, onLogout: () -> Unit) {
    val app = StudentApp.instance
    val nav = rememberNavController()
    val shell = remember { ShellState() }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val lifecycleOwner = LocalLifecycleOwner.current

    // Live updates while the app is in the foreground: unread badge every 30 s and on every push / change,
    // verification badge on change, and the server's session stream (instant sign-out when revoked).
    LaunchedEffect(Unit) {
        var resumedBefore = false
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Back from the background: anything may have changed while the stream was closed.
            if (resumedBefore) com.gces.placement.student.core.Topics.emit(com.gces.placement.student.core.Topics.ALL)
            resumedBefore = true
            val guard = SessionGuard(app.api, this)
            guard.start()
            launch { guard.recheck() }
            launch { shell.refreshVerification() }
            launch {
                while (true) {
                    shell.refreshUnread()
                    delay(30_000)
                }
            }
            AppEvents.events.collect { e ->
                when (e) {
                    AppEvent.NotificationsChanged -> launch { shell.refreshUnread() }
                    AppEvent.VerificationChanged -> launch { shell.refreshVerification() }
                    else -> Unit
                }
            }
        }
    }

    // A newer build on GitHub Releases → offer it once per launch (release builds only).
    LaunchedEffect(Unit) {
        if (AppUpdater.enabled && AppUpdater.check() != null) AppUpdater.dialogOpen.value = true
    }

    // Tapped push notification → its screen.
    val link by pendingLink.collectAsState()
    LaunchedEffect(link) {
        val target = link?.route ?: return@LaunchedEffect
        pendingLink.value = null
        nav.openLink(target)
    }

    shell.logout = onLogout

    UpdateHost()

    CompositionLocalProvider(LocalShell provides shell) {
        Scaffold(
            containerColor = Brand.Background,
            // Every screen draws its own header (see the design); the shell only adds the bottom navigation,
            // hidden on detail screens that carry their own bottom action bar.
            contentWindowInsets = WindowInsets.statusBars,
            bottomBar = {
                val t = tabFor(route)
                val detail = route == Routes.JOB || route == Routes.APPLICATION || route == Routes.ADD_PROJECT
                if (!detail) BottomNav(current = t, unread = shell.unread) { tab ->
                    nav.goTab(if (tab == "applications") Routes.applications() else tab)
                }
            },
        ) { padding ->
            // Screens with a navy header (profile, job detail) continue it under the status bar, with white icons.
            val navyTop = route == Routes.PROFILE || route == Routes.JOB
            val view = androidx.compose.ui.platform.LocalView.current
            if (!view.isInEditMode) SideEffect {
                (view.context as? android.app.Activity)?.window?.let {
                    androidx.core.view.WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = !navyTop
                }
            }
            Box(Modifier.fillMaxWidth().height(padding.calculateTopPadding()).background(if (navyTop) Brand.Navy else Brand.Background))
            NavHost(nav, startDestination = Routes.HOME, modifier = Modifier.padding(padding)) {
                composable(Routes.HOME) { DashboardScreen(nav) }
                composable(Routes.JOBS) { JobsScreen(nav) }
                composable(Routes.JOB, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                    JobDetailScreen(nav, it.arguments?.getLong("id") ?: 0L)
                }
                composable(Routes.APPLICATIONS, arguments = listOf(navArgument("tab") { type = NavType.StringType; defaultValue = "IN_PROGRESS" })) {
                    ApplicationsScreen(nav, it.arguments?.getString("tab") ?: "IN_PROGRESS")
                }
                composable(Routes.APPLICATION, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                    TimelineScreen(nav, it.arguments?.getLong("id") ?: 0L)
                }
                composable(Routes.ALERTS) { NotificationsScreen(nav) }
                composable(Routes.PROFILE) { ProfileScreen(nav) }
                composable(Routes.ADD_PROJECT) { AddProjectScreen(nav) }
                composable(Routes.VERIFICATION, arguments = listOf(navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null })) {
                    VerificationScreen(nav, it.arguments?.getString("id")?.toLongOrNull())
                }
            }
        }
    }
}

/** Bottom navigation: the selected tab's icon sits in a soft blue pill. */
@Composable
private fun BottomNav(current: String?, unread: Long, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color.White)) {
        HorizontalDivider(color = Color(0xFFE5E9F2), thickness = 1.dp)
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 6.dp, vertical = 8.dp),
        ) {
            TABS.forEach { tab ->
                val selected = current == tab.route
                val badge = tab.route == Routes.ALERTS && unread > 0
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(role = androidx.compose.ui.semantics.Role.Tab) { onSelect(tab.route) }
                        .semantics(mergeDescendants = true) {
                            this.selected = selected
                            if (badge) stateDescription = "$unread unread"
                        }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.width(52.dp).height(30.dp).clip(RoundedCornerShape(15.dp))
                            .background(if (selected) Brand.PrimaryTint else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (selected) tab.selectedIcon else tab.icon, null, tint = if (selected) Brand.Primary else Brand.Muted, modifier = Modifier.size(22.dp))
                        if (badge) {
                            Box(
                                Modifier.align(Alignment.TopCenter).offset(x = 9.dp, y = 2.dp)
                                    .clip(RoundedCornerShape(50)).background(Color.White).padding(1.5.dp)
                                    .clip(RoundedCornerShape(50)).background(Brand.Danger)
                                    .padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(if (unread > 99) "99+" else "$unread", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, lineHeight = 12.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        tab.label, fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (selected) Brand.Primary else Brand.Muted,
                    )
                }
            }
        }
    }
}

/** Top bar for inner screens (job detail, timeline, add project, ...): square back button and a title. */
@Composable
fun InnerTopBar(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(Brand.Background).padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            SquareIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack)
            Spacer(Modifier.width(12.dp))
        }
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Brand.Ink, modifier = Modifier.weight(1f), maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        actions()
    }
}
