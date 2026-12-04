package com.gces.placement.student.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.gces.placement.student.StudentApp
import com.gces.placement.student.core.*
import com.gces.placement.student.data.*
import com.gces.placement.student.ui.InnerTopBar
import com.gces.placement.student.ui.LocalShell
import com.gces.placement.student.ui.Routes
import com.gces.placement.student.ui.components.*
import com.gces.placement.student.ui.goTab
import com.gces.placement.student.ui.openLink
import com.gces.placement.student.ui.theme.Brand
import kotlinx.coroutines.launch

// ------------------------------------------------------------------ withdraw (shared)

@Composable
private fun WithdrawDialog(a: JobApplication, fromTimeline: Boolean, onDone: (JobApplication) -> Unit, onDismiss: () -> Unit) {
    val api = StudentApp.instance.api
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val role = a.job?.jobRole ?: "this role"
    val company = a.job?.let { Jobs.companyName(it) } ?: "the company"
    ConfirmDialog(
        title = "Withdraw application?",
        message = if (fromTimeline) "Withdraw your application for $role at $company? This cannot be undone."
        else "Your application for $role at $company will be withdrawn. This cannot be undone.",
        confirm = "Withdraw", busy = busy, onDismiss = onDismiss,
        onConfirm = {
            busy = true
            scope.launch {
                try {
                    val updated = api.withdraw(a.id)
                    Toasts.success("Application withdrawn.")
                    AppEvents.emit(AppEvent.NotificationsChanged)
                    onDone(updated)
                } catch (e: ApiException) {
                    Toasts.error(e.message.ifBlank { "Could not withdraw this application. Please try again." })
                    onDismiss()
                } finally { busy = false }
            }
        },
    )
}

// ------------------------------------------------------------------ list

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApplicationsScreen(nav: NavHostController, initialTab: String) {
    val api = StudentApp.instance.api
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<JobApplication>?>(null) }
    var error by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(initialTab.takeIf { it in setOf("ALL", "IN_PROGRESS", "OFFERS", "CLOSED") } ?: "IN_PROGRESS") }
    var query by rememberSaveable { mutableStateOf("") }
    var withdrawing by remember { mutableStateOf<JobApplication?>(null) }

    suspend fun load() {
        error = false
        runCatching { api.allApplications() }.onSuccess { apps = it }.onFailure { error = true }
    }
    LaunchedEffect(Unit) { load() }

    val list = apps ?: emptyList()
    val s = Applications.summarize(list)
    val q = query.trim().lowercase()
    val shown = list.filter { a ->
        (tab == "ALL" || Applications.group(a.status) == tab) &&
            (q.isEmpty() || listOf(a.job?.let { Jobs.companyName(it) }.orEmpty(), a.job?.jobRole.orEmpty()).any { it.lowercase().contains(q) })
    }

    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { scope.launch { refreshing = true; load(); refreshing = false } }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Total applied", "${s.total}", Modifier.weight(1f))
                    StatTile("In progress", "${s.inProgress}", Modifier.weight(1f), Brand.Warning)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Interviews", "${s.interviews}", Modifier.weight(1f), Color(0xFF7C3AED))
                    StatTile("Offers", "${s.offers}", Modifier.weight(1f), Brand.Success)
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text("Search by company or role") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Color.White, focusedContainerColor = Color.White),
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("ALL" to "All (${s.total})", "IN_PROGRESS" to "Active (${s.inProgress})", "OFFERS" to "Offers (${s.offers})", "CLOSED" to "Closed (${s.closed})")
                        .forEach { (k, label) ->
                            FilterChip(selected = tab == k, onClick = { tab = k }, label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Brand.Primary, selectedLabelColor = Color.White, containerColor = Color.White))
                        }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { nav.goTab(Routes.JOBS) }) { Icon(Icons.Outlined.Search, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Find more drives") }
                }
            }
            when {
                apps == null && !error -> item { LoadingBox("Loading your applications…") }
                error -> item {
                    MessageState("Unable to load applications", "Could not connect to the placement server. Please check your network connection and try again.",
                        icon = Icons.Outlined.CloudOff, error = true, action = "Retry", onAction = { scope.launch { apps = null; load() } })
                }
                list.isEmpty() -> item {
                    MessageState("No applications submitted yet",
                        "You haven't applied to any job drives yet. Explore active campus drives and apply to positions matching your profile.",
                        icon = Icons.Outlined.Assignment, action = "Explore Drives", onAction = { nav.goTab(Routes.JOBS) })
                }
                shown.isEmpty() -> item {
                    MessageState("No matching applications found", icon = Icons.Outlined.SearchOff,
                        action = "Show all applications", onAction = { query = ""; tab = "ALL" })
                }
                else -> items(shown, key = { it.id }) { a ->
                    ApplicationCard(a, onTimeline = { nav.navigate(Routes.application(a.id)) }, onWithdraw = { withdrawing = a })
                }
            }
        }
    }

    withdrawing?.let { a ->
        WithdrawDialog(a, fromTimeline = false, onDismiss = { withdrawing = null }, onDone = {
            withdrawing = null
            scope.launch { load() }
        })
    }
}

@Composable
private fun ApplicationCard(a: JobApplication, onTimeline: () -> Unit, onWithdraw: () -> Unit) {
    val j = a.job
    AppCard(onClick = onTimeline) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CompanyLogo(j?.let { Jobs.companyName(it) }, j?.company?.logoUrl, j?.company?.logoColor)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(j?.jobRole ?: "Role", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Brand.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(j?.let { Jobs.companyName(it) } ?: "", fontSize = 13.sp, color = Brand.Body)
            }
            ApplicationStatusPill(a.status)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            j?.location?.takeIf { it.isNotBlank() }?.let { InfoChip(it, Icons.Outlined.Place) }
            (j?.ctcText?.takeIf { it.isNotBlank() } ?: Ctc.format(j?.ctcValue))?.let { InfoChip(it, Icons.Outlined.Payments) }
            Dates.format(a.appliedOn)?.let { InfoChip("Applied $it", Icons.Outlined.Event) }
        }
        a.currentStage?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(8.dp))
            Text("Current: $it", fontSize = 13.sp, color = Brand.Ink, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(10.dp))
        ApplicationProgress(a.status)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (a.status in Applications.WITHDRAWABLE) {
                TextButton(onClick = onWithdraw, colors = ButtonDefaults.textButtonColors(contentColor = Brand.Danger)) { Text("Withdraw") }
            }
            TextButton(onClick = onTimeline) { Text("Timeline"); Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp)) }
        }
    }
}

// ------------------------------------------------------------------ timeline

private val STAGES = listOf("Applied", "Under Review", "Shortlisted", "Interview", "Final Decision")

private fun stageIndexOf(label: String?): Int? {
    val l = label?.lowercase() ?: return null
    return when {
        "decision" in l || "select" in l || "reject" in l -> 4
        "interview" in l || "round" in l -> 3
        "shortlist" in l -> 2
        "review" in l -> 1
        "appl" in l -> 0
        else -> null
    }
}

@Composable
fun TimelineScreen(nav: NavHostController, id: Long) {
    val api = StudentApp.instance.api
    val scope = rememberCoroutineScope()
    var a by remember { mutableStateOf<JobApplication?>(null) }
    var error by remember { mutableStateOf(false) }
    var withdrawing by remember { mutableStateOf(false) }

    suspend fun load() {
        error = false
        runCatching { api.application(id) }.onSuccess { a = it }.onFailure { error = true }
    }
    LaunchedEffect(id) { load() }

    Column(Modifier.fillMaxSize()) {
        InnerTopBar("Application Timeline", onBack = { nav.popBackStack() })
        when {
            error -> MessageState("Unable to load application", "The application timeline could not be loaded. Please try again.",
                icon = Icons.Outlined.ErrorOutline, error = true, action = "Retry", onAction = { scope.launch { load() } },
                secondary = "Back to My Applications", onSecondary = { nav.openLink(Routes.applications("ALL")) })
            a == null -> LoadingBox("Loading application timeline…")
            else -> TimelineContent(a!!, onWithdraw = { withdrawing = true }, onJob = { jid -> nav.navigate(Routes.job(jid)) })
        }
    }
    if (withdrawing && a != null) {
        WithdrawDialog(a!!, fromTimeline = true, onDismiss = { withdrawing = false }, onDone = { updated -> withdrawing = false; a = updated })
    }
}

@Composable
private fun TimelineContent(a: JobApplication, onWithdraw: () -> Unit, onJob: (Long) -> Unit) {
    val j = a.job
    val events = a.timeline.sortedWith(compareBy<TimelineItem>({ it.displayOrder ?: Int.MAX_VALUE }, { it.stageDate ?: it.createdAt ?: "" }))
    val byStage = events.groupBy { stageIndexOf(it.stageLabel) }
    val current = when (a.status) {
        "APPLIED" -> 0; "UNDER_REVIEW" -> 1; "SHORTLISTED" -> 2; "INTERVIEW" -> 3; "SELECTED", "REJECTED" -> 4
        else -> stageIndexOf(a.currentStage) ?: events.lastOrNull { it.status == "DONE" }?.let { stageIndexOf(it.stageLabel) } ?: 0
    }
    val currentText = when (a.status) {
        "SELECTED" -> "Congratulations — selected"
        "REJECTED" -> "Final decision: not selected"
        "WITHDRAWN" -> "This application was withdrawn"
        else -> a.currentStage?.takeIf { it.isNotBlank() } ?: Applications.label(a.status)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        AppCard(onClick = j?.id?.let { { onJob(it) } }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CompanyLogo(j?.let { Jobs.companyName(it) }, j?.company?.logoUrl, j?.company?.logoColor, 52.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(j?.jobRole ?: "Role", style = MaterialTheme.typography.titleMedium)
                    Text(j?.let { Jobs.companyName(it) } ?: "", style = MaterialTheme.typography.bodyMedium)
                }
                ApplicationStatusPill(a.status)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (j?.ctcText?.takeIf { it.isNotBlank() } ?: Ctc.format(j?.ctcValue))?.let { InfoChip(it, Icons.Outlined.Payments) }
                j?.location?.takeIf { it.isNotBlank() }?.let { InfoChip(it, Icons.Outlined.Place) }
                Dates.format(a.appliedOn)?.let { InfoChip("Applied $it", Icons.Outlined.Event) }
                InfoChip("Application #${a.id}")
            }
        }
        Spacer(Modifier.height(12.dp))
        Banner("Current stage", currentText,
            if (a.status == "SELECTED") Brand.Success else if (a.status == "REJECTED") Brand.Danger else Brand.PrimaryDark,
            if (a.status == "SELECTED") Brand.SuccessSoft else if (a.status == "REJECTED") Brand.DangerSoft else Brand.PrimarySoft,
            Icons.Outlined.Flag)
        a.currentRound?.let { r ->
            Spacer(Modifier.height(8.dp))
            AppCard {
                Text("Current round", style = MaterialTheme.typography.labelMedium, color = Brand.Muted)
                Text("Round ${r.roundNumber ?: ""}: ${r.roundName ?: ""}", style = MaterialTheme.typography.titleSmall)
                Text(listOfNotNull(r.roundMode?.let { ProfileDraft.enumLabel(it) }, Dates.format(r.scheduledOn)).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Progress", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        AppCard {
            STAGES.forEachIndexed { i, stage ->
                val stageEvents = byStage[i].orEmpty()
                val failed = (i == current && a.status == "REJECTED") || stageEvents.any { it.status == "FAILED" }
                val done = a.status != "WITHDRAWN" && (i < current || (i == current && a.status == "SELECTED")) || stageEvents.any { it.status == "DONE" }
                val isCurrent = i == current && a.status != "WITHDRAWN"
                val dotColor = when { failed -> Brand.Danger; done -> Brand.Success; isCurrent -> Brand.Primary; else -> Brand.Line }
                Row {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(28.dp)) {
                        Box(Modifier.size(20.dp).clip(CircleShape).background(dotColor), contentAlignment = Alignment.Center) {
                            if (done && !failed) Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                            if (failed) Icon(Icons.Outlined.Close, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                        if (i < STAGES.lastIndex) Box(Modifier.width(2.dp).height(if (stageEvents.isEmpty()) 34.dp else (34 + 44 * stageEvents.size).dp).background(Brand.Line))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f).padding(bottom = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stage, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = if (done || isCurrent) Brand.Ink else Brand.Muted)
                            Spacer(Modifier.width(6.dp))
                            if (isCurrent) Pill("Current", Brand.Primary, Brand.PrimarySoft)
                            if (failed) { Spacer(Modifier.width(4.dp)); Pill("Not cleared", Brand.Danger, Brand.DangerSoft) }
                        }
                        stageEvents.forEach { ev ->
                            Column(Modifier.padding(top = 6.dp)) {
                                Text(listOfNotNull(ev.stageLabel, Dates.format(ev.stageDate)).joinToString(" · "), fontSize = 13.sp, color = Brand.Body)
                                ev.remarks?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 12.sp, color = Brand.Muted) }
                            }
                        }
                        if (isCurrent && stageEvents.isEmpty() && !a.remarks.isNullOrBlank()) {
                            Text(a.remarks!!, fontSize = 12.sp, color = Brand.Muted, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
            if (events.isEmpty()) Text("Dates and notes will appear here when the placement cell shares updates.", style = MaterialTheme.typography.bodySmall)
        }
        // Events the keyword buckets could not place.
        byStage[null]?.takeIf { it.isNotEmpty() }?.let { other ->
            Spacer(Modifier.height(12.dp))
            Text("Other updates", style = MaterialTheme.typography.titleSmall)
            other.forEach { ev ->
                Text("• ${listOfNotNull(ev.stageLabel, Dates.format(ev.stageDate), ev.remarks).joinToString(" · ")}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (!a.coverLetter.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            AppCard {
                Text("Your cover note", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(a.coverLetter!!, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (a.status in Applications.WITHDRAWABLE) {
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onWithdraw, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = Brand.Danger)) {
                Text("Withdraw application")
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ------------------------------------------------------------------ notifications

private fun category(type: String?) = when (type) {
    "JOB", "PLACEMENT_DRIVE", "DEADLINE" -> "job"
    "APPLICATION", "INTERVIEW" -> "application"
    "ANNOUNCEMENT", "GENERAL" -> "success"
    "VERIFICATION" -> "verification"
    else -> "alert"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(nav: NavHostController) {
    val api = StudentApp.instance.api
    val shell = LocalShell.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<AppNotification>?>(null) }
    var error by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("all") }

    suspend fun load() {
        error = false
        runCatching { api.notifications() }.onSuccess { items = it }.onFailure { if (items == null) error = true }
    }
    LaunchedEffect(Unit) { load() }
    // A push arriving while this screen is open refreshes the list.
    LaunchedEffect(Unit) {
        AppEvents.events.collect { if (it == AppEvent.NotificationsChanged) load() }
    }

    val list = items.orEmpty()
    val unread = list.count { !it.isRead }
    val shown = list.filter {
        when (filter) {
            "unread" -> !it.isRead
            "application" -> category(it.notificationType) == "application"
            "job" -> category(it.notificationType) == "job"
            "verification" -> category(it.notificationType) == "verification"
            else -> true
        }
    }

    fun changed() { AppEvents.emit(AppEvent.NotificationsChanged); scope.launch { shell.refreshUnread() } }

    fun setRead(n: AppNotification, read: Boolean) {
        val before = items
        items = items?.map { if (it.id == n.id) it.copy(isRead = read) else it }
        scope.launch {
            try { if (read) api.markRead(n.id) else api.markUnread(n.id); changed() }
            catch (e: ApiException) { items = before; Toasts.error("Failed to update notification. Please try again.") }
        }
    }

    fun open(n: AppNotification) {
        val target = Routes.forLink(n.actionUrl, n.notificationType, n.relatedJobId) ?: return
        if (!n.isRead) setRead(n, true)
        nav.openLink(target)
    }

    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { scope.launch { refreshing = true; load(); refreshing = false } }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (unread > 0) "You have $unread unread notification${if (unread == 1) "" else "s"}." else "All caught up!",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    if (unread > 0) TextButton(onClick = {
                        val before = items
                        items = items?.map { it.copy(isRead = true) }
                        scope.launch {
                            try { api.markAllRead(); Toasts.success("All notifications marked as read."); changed() }
                            catch (e: ApiException) { items = before; Toasts.error("Failed to mark all as read. Please try again.") }
                        }
                    }) { Icon(Icons.Outlined.DoneAll, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Mark all read") }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("all" to "All", "unread" to "Unread ($unread)", "application" to "Applications", "job" to "Drives", "verification" to "Verification").forEach { (k, l) ->
                        FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(l) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Brand.Primary, selectedLabelColor = Color.White, containerColor = Color.White))
                    }
                }
            }
            when {
                items == null && !error -> item { LoadingBox("Loading notifications…") }
                error -> item { MessageState("Failed to Load Notifications", icon = Icons.Outlined.ErrorOutline, error = true, action = "Try Again", onAction = { scope.launch { load() } }) }
                list.isEmpty() -> item { MessageState("No notifications yet", "Updates from the placement cell will appear here.", icon = Icons.Outlined.NotificationsNone, action = "Refresh", onAction = { scope.launch { load() } }) }
                shown.isEmpty() -> item {
                    val name = when (filter) { "unread" -> "unread"; "application" -> "application"; "job" -> "drive"; else -> filter }
                    MessageState("No $name notifications", icon = Icons.Outlined.FilterAltOff, action = "View All Notifications", onAction = { filter = "all" })
                }
                else -> items(shown, key = { it.id }) { n ->
                    NotificationCard(n,
                        onOpen = { open(n) },
                        onToggle = { setRead(n, !n.isRead) },
                        onDismiss = {
                            val before = items
                            items = items?.filterNot { it.id == n.id }
                            scope.launch {
                                try { api.dismiss(n.id); Toasts.success("Notification dismissed."); changed() }
                                catch (e: ApiException) { items = before; Toasts.error("Failed to dismiss notification. Please try again.") }
                            }
                        })
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(n: AppNotification, onOpen: () -> Unit, onToggle: () -> Unit, onDismiss: () -> Unit) {
    val cat = category(n.notificationType)
    val (icon, fg, bg) = when (cat) {
        "job" -> Triple(Icons.Outlined.Work, Brand.Primary, Brand.PrimarySoft)
        "application" -> Triple(Icons.Outlined.Assignment, Color(0xFF7C3AED), Color(0xFFF5F3FF))
        "success" -> Triple(Icons.Outlined.Campaign, Brand.Success, Brand.SuccessSoft)
        "verification" -> Triple(Icons.Outlined.VerifiedUser, Brand.Warning, Brand.WarningSoft)
        else -> Triple(Icons.Outlined.Info, Brand.Danger, Brand.DangerSoft)
    }
    val hasLink = Routes.forLink(n.actionUrl, n.notificationType, n.relatedJobId) != null
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(if (n.isRead) Color.White else Color(0xFFF5F8FF))
            .border(1.dp, if (n.isRead) Brand.Line else Brand.PrimaryBorder, shape)
            .clickable(enabled = hasLink, onClick = onOpen).padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) { Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(n.title?.takeIf { it.isNotBlank() } ?: "Notification", fontWeight = if (n.isRead) FontWeight.Medium else FontWeight.Bold,
                        fontSize = 14.sp, color = Brand.Ink, modifier = Modifier.weight(1f))
                    if (!n.isRead) Box(Modifier.size(8.dp).clip(CircleShape).background(Brand.Primary))
                }
                n.message?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 13.sp, color = Brand.Body, modifier = Modifier.padding(top = 2.dp)) }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Dates.relative(n.createdAt ?: n.publishedAt), fontSize = 11.sp, color = Brand.Muted)
                    if (n.priority == "HIGH" || n.priority == "URGENT") { Spacer(Modifier.width(6.dp)); Pill(ProfileDraft.enumLabel(n.priority), Brand.Danger, Brand.DangerSoft) }
                }
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.Close, "Dismiss", tint = Brand.Muted, modifier = Modifier.size(18.dp)) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onToggle) { Text(if (n.isRead) "Unread" else "Mark read", fontSize = 12.sp) }
            if (hasLink) TextButton(onClick = onOpen) { Text(if (n.notificationType == "VERIFICATION") "Open request" else "View details", fontSize = 12.sp) }
        }
    }
}
