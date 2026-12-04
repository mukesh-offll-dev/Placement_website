package com.gces.placement.student.ui

import android.net.Uri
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
import com.gces.placement.student.core.firstName
import com.gces.placement.student.core.greeting
import com.gces.placement.student.ui.components.Avatar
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

private val TITLES = mapOf(
    "home" to "Home", "jobs" to "Job Drives", "applications" to "My Applications", "notifications" to "Notifications",
)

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
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val session by app.session.session.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    // Live updates while the app is in the foreground: unread badge every 30 s and on every push / change,
    // verification badge on change, and the server's session stream (instant sign-out when revoked).
    LaunchedEffect(Unit) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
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

    // Tapped push notification → its screen.
    val link by pendingLink.collectAsState()
    LaunchedEffect(link) {
        val target = link?.route ?: return@LaunchedEffect
        pendingLink.value = null
        nav.openLink(target)
    }

    val go: (String) -> Unit = { r -> scope.launch { drawer.close() }; nav.goTab(r) }

    CompositionLocalProvider(LocalShell provides shell) {
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = drawer.isOpen,
            drawerContent = {
                ModalDrawerSheet(drawerContainerColor = Color.White) {
                    Column(Modifier.padding(20.dp)) {
                        Avatar(session?.user?.fullName, null, 48.dp)
                        Spacer(Modifier.height(10.dp))
                        Text(session?.user?.fullName ?: "Student", style = MaterialTheme.typography.titleMedium)
                        Text(session?.user?.email.orEmpty(), style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider(color = Brand.Line)
                    Spacer(Modifier.height(8.dp))
                    DrawerItem("Home", Icons.Outlined.Home, tabFor(route) == Routes.HOME) { go(Routes.HOME) }
                    DrawerItem("Job Drives", Icons.Outlined.Work, tabFor(route) == Routes.JOBS) { go(Routes.JOBS) }
                    DrawerItem("My Applications", Icons.Outlined.Assignment, tabFor(route) == "applications") { go(Routes.applications()) }
                    DrawerItem("Alerts", Icons.Outlined.Notifications, route == Routes.ALERTS,
                        badge = shell.unread.takeIf { it > 0 }?.let { if (it > 99) "99+" else "$it" }) { go(Routes.ALERTS) }
                    DrawerItem("My Profile", Icons.Outlined.Person, route == Routes.PROFILE) { go(Routes.PROFILE) }
                    DrawerItem("Verification", Icons.Outlined.VerifiedUser, route?.startsWith("verification") == true,
                        badge = when (shell.draftStatus) { "PENDING" -> "Pending"; "REJECTED" -> "Action"; else -> null }) { go(Routes.verification()) }
                    Spacer(Modifier.weight(1f))
                    HorizontalDivider(color = Brand.Line)
                    DrawerItem("Logout", Icons.AutoMirrored.Outlined.Logout, false, danger = true) {
                        scope.launch { drawer.close() }
                        onLogout()
                    }
                    Spacer(Modifier.height(12.dp))
                }
            },
        ) {
            Scaffold(
                containerColor = Brand.Background,
                topBar = {
                    val t = tabFor(route)
                    val isTabRoot = route == Routes.HOME || route == Routes.JOBS || route?.startsWith("applications") == true || route == Routes.ALERTS
                    if (isTabRoot && t != null) {
                        ShellHeader(
                            name = session?.user?.fullName,
                            title = TITLES[route?.substringBefore('?')] ?: "",
                            unread = shell.unread,
                            onAvatar = { nav.goTab(Routes.PROFILE) },
                            onBell = { nav.goTab(Routes.ALERTS) },
                            onMenu = { scope.launch { drawer.open() } },
                        )
                    }
                },
                bottomBar = {
                    val t = tabFor(route)
                    NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) {
                        TABS.forEach { tab ->
                            val selected = t == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { nav.goTab(if (tab.route == "applications") Routes.applications() else tab.route) },
                                icon = {
                                    BadgedBox(badge = { if (tab.route == Routes.ALERTS && shell.unread > 0) Badge(containerColor = Brand.Danger) }) {
                                        Icon(if (selected) tab.selectedIcon else tab.icon, tab.label)
                                    }
                                },
                                label = { Text(tab.label, fontSize = 11.sp) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Brand.Primary, selectedTextColor = Brand.Primary,
                                    indicatorColor = Brand.PrimarySoft, unselectedIconColor = Brand.Muted, unselectedTextColor = Brand.Muted,
                                ),
                            )
                        }
                    }
                },
            ) { padding ->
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
}

@Composable
private fun DrawerItem(label: String, icon: ImageVector, selected: Boolean, badge: String? = null, danger: Boolean = false, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label, color = if (danger) Brand.Danger else Color.Unspecified) },
        icon = { Icon(icon, null, tint = if (danger) Brand.Danger else if (selected) Brand.Primary else Brand.Body) },
        selected = selected,
        onClick = onClick,
        badge = badge?.let { { Text(it, color = Brand.Danger, fontWeight = FontWeight.SemiBold, fontSize = 12.sp) } },
        colors = NavigationDrawerItemDefaults.colors(selectedContainerColor = Brand.PrimarySoft, unselectedContainerColor = Color.Transparent),
        modifier = Modifier.padding(horizontal = 12.dp),
    )
}

@Composable
private fun ShellHeader(name: String?, title: String, unread: Long, onAvatar: () -> Unit, onBell: () -> Unit, onMenu: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Brand.Background).statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(name, null, 40.dp, onClick = onAvatar)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(greeting(), fontSize = 12.sp, color = Brand.Muted)
            Text(firstName(name), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Brand.Ink)
        }
        Box {
            IconButton(onClick = onBell) { Icon(Icons.Outlined.Notifications, if (unread > 0) "Notifications, $unread unread" else "Notifications", tint = Brand.Ink) }
            if (unread > 0) Box(Modifier.padding(top = 10.dp, end = 10.dp).size(9.dp).clip(CircleShape).background(Brand.Danger).align(Alignment.TopEnd))
        }
        IconButton(onClick = onMenu) { Icon(Icons.Outlined.Menu, "Menu", tint = Brand.Ink) }
    }
}

/** Top bar for inner screens (job detail, timeline, profile, ...). */
@Composable
fun InnerTopBar(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        // No statusBarsPadding: without a shell header the Scaffold content padding already includes the status bar.
        Modifier.fillMaxWidth().background(Brand.Background).padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = Brand.Ink) }
        } else Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        actions()
    }
}
