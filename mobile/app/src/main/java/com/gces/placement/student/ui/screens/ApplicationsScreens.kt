package com.gces.placement.student.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.gces.placement.student.StudentApp
import com.gces.placement.student.core.*
import com.gces.placement.student.data.*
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

/** "Company · Location · CTC" line shown under a role. */
private fun jobLine(j: JobSummary?): String {
    if (j == null) return ""
    val ctc = j.ctcText?.takeIf { it.isNotBlank() } ?: Ctc.format(j.ctcValue)
    return listOfNotNull(Jobs.companyName(j).takeIf { it.isNotBlank() }, j.location?.takeIf { it.isNotBlank() }, ctc).joinToString(" · ")
}

// ------------------------------------------------------------------ list

private val APP_TABS = listOf("IN_PROGRESS", "OFFERS", "CLOSED", "ALL")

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
        runCatching { api.allApplications() }.onSuccess { apps = it }.onFailure { if (apps == null) error = true }
    }
    LaunchedEffect(Unit) { load() }
    LiveRefresh(Topics.APPLICATIONS) { load() }

    val list = apps ?: emptyList()
    val s = Applications.summarize(list)
    val q = query.trim().lowercase()
    val shown = list.filter { a ->
        (tab == "ALL" || Applications.group(a.status) == tab) &&
            (q.isEmpty() || listOf(a.job?.let { Jobs.companyName(it) }.orEmpty(), a.job?.jobRole.orEmpty()).any { it.lowercase().contains(q) })
    }

    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { scope.launch { refreshing = true; load(); refreshing = false } }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item(key = "header") {
                Column {
                    ScreenTitle("Applications", "Follow every drive you applied to, round by round.") {
                        Spacer(Modifier.width(12.dp))
                        SquareIconButton(Icons.Outlined.Add, "Find more drives", { nav.goTab(Routes.JOBS) }, bg = Brand.Primary, tint = Color.White)
                    }
                    SegmentedTabs(
                        options = APP_TABS, selected = tab, onSelect = { tab = it },
                        label = { k ->
                            val (name, count) = when (k) {
                                "IN_PROGRESS" -> "Active" to s.inProgress
                                "OFFERS" -> "Offers" to s.offers
                                "CLOSED" -> "Closed" to s.closed
                                else -> "All" to s.total
                            }
                            if (apps == null) name else "$name $count"
                        },
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp),
                    )
                    if (list.isNotEmpty()) {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it }, singleLine = true,
                            placeholder = { Text("Search by company or role", fontSize = 14.sp, color = Brand.Muted) },
                            leadingIcon = { Icon(Icons.Outlined.Search, null, tint = Brand.Muted) },
                            trailingIcon = if (query.isNotEmpty()) {
                                { IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Clear search", tint = Brand.Muted) } }
                            } else null,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = Color.White, focusedContainerColor = Color.White,
                                unfocusedBorderColor = Color.Transparent, focusedBorderColor = Brand.PrimaryBorder,
                            ),
                        )
                    }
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
                        icon = Icons.AutoMirrored.Outlined.Assignment, action = "Explore Drives", onAction = { nav.goTab(Routes.JOBS) })
                }
                shown.isEmpty() -> item {
                    MessageState("No matching applications found", icon = Icons.Outlined.SearchOff,
                        action = "Show all applications", onAction = { query = ""; tab = "ALL" })
                }
                else -> items(shown, key = { it.id }) { a ->
                    ApplicationCard(
                        a, Modifier.padding(horizontal = 20.dp),
                        onTimeline = { nav.navigate(Routes.application(a.id)) }, onWithdraw = { withdrawing = a },
                    )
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
private fun ApplicationCard(a: JobApplication, modifier: Modifier = Modifier, onTimeline: () -> Unit, onWithdraw: () -> Unit) {
    val j = a.job
    val company = j?.let { Jobs.companyName(it) }?.takeIf { it.isNotBlank() }
    val group = Applications.group(a.status)
    val closed = group == "CLOSED"
    val applied = Dates.formatShort(a.appliedOn)?.let { "Applied $it" }

    AppCard(modifier, onClick = onTimeline, radius = 24.dp, border = if (group == "OFFERS") Brand.SuccessLine else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CompanyLogo(company, j?.company?.logoUrl, j?.company?.logoColor)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(j?.jobRole ?: "Role", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = if (closed) Brand.Slate700 else Brand.Ink,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                jobLine(j).takeIf { it.isNotEmpty() }?.let {
                    Text(it, fontSize = 13.sp, color = Brand.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (group != "OFFERS") { Spacer(Modifier.width(8.dp)); ApplicationStatusPill(a.status) }
        }

        when (group) {
            "OFFERS" -> {
                OutcomePanel(
                    Icons.Outlined.WorkspacePremium, "Selected · Offer received",
                    company?.let { "Congratulations on your offer from $it." } ?: "Congratulations on your offer.",
                    bg = Brand.SuccessSoft, iconTint = Brand.Success, titleColor = Brand.SuccessDeep, textColor = Brand.SuccessText,
                )
                applied?.let { Text(it, fontSize = 12.sp, color = Brand.Body, modifier = Modifier.padding(top = 12.dp)) }
                PrimaryButton("View timeline", onTimeline, Modifier.padding(top = 12.dp), tone = ButtonTone.SOFT, height = 44.dp)
            }
            "CLOSED" -> {
                if (a.status == "WITHDRAWN") {
                    OutcomePanel(Icons.AutoMirrored.Outlined.Undo, "Application withdrawn", "You withdrew this application.",
                        bg = Brand.Slate100, iconTint = Brand.Muted, titleColor = Brand.Slate700, textColor = Brand.Muted)
                } else {
                    OutcomePanel(Icons.Outlined.Cancel, "Not selected", "The final decision for this drive is out.",
                        bg = Brand.Slate100, iconTint = Brand.Muted, titleColor = Brand.Slate700, textColor = Brand.Muted)
                }
                applied?.let { Text(it, fontSize = 12.sp, color = Brand.Muted, modifier = Modifier.padding(top = 12.dp)) }
                PrimaryButton("View timeline", onTimeline, Modifier.padding(top = 12.dp), tone = ButtonTone.SOFT, height = 44.dp)
            }
            else -> {
                Spacer(Modifier.height(18.dp))
                StepTracker(Applications.PIPELINE_LABELS, current = Applications.step(a.status).coerceAtLeast(0))
                val stage = a.currentStage?.trim()?.takeIf { it.isNotEmpty() && !it.equals(Applications.label(a.status), ignoreCase = true) }
                val updated = a.updatedAt?.takeIf { Dates.dateTime(it) != null && Dates.dateTime(it) != Dates.dateTime(a.createdAt ?: a.appliedOn) }
                    ?.let { Dates.relative(it) }?.takeIf { it.isNotBlank() }
                    ?.let { "Updated ${it.replaceFirstChar { c -> c.lowercaseChar() }}" }
                val meta = listOfNotNull(applied, stage ?: updated).joinToString(" · ")
                if (meta.isNotEmpty()) Text(meta, fontSize = 12.sp, color = Brand.Body, modifier = Modifier.padding(top = 14.dp))
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (a.status in Applications.WITHDRAWABLE) {
                        PrimaryButton("Withdraw", onWithdraw, Modifier.weight(1f), tone = ButtonTone.DANGER_OUTLINE, height = 44.dp)
                    }
                    PrimaryButton("Timeline", onTimeline, Modifier.weight(1f), height = 44.dp)
                }
            }
        }
    }
}

@Composable
private fun OutcomePanel(icon: ImageVector, title: String, message: String, bg: Color, iconTint: Color, titleColor: Color, textColor: Color) {
    Row(
        Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = titleColor)
            Text(message, fontSize = 12.sp, color = textColor)
        }
    }
}

// ------------------------------------------------------------------ timeline

private val STAGES = listOf("Application submitted", "Under review", "Shortlisted", "Interview", "Final decision")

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
        runCatching { api.application(id) }.onSuccess { a = it }.onFailure { if (a == null) error = true }
    }
    LaunchedEffect(id) { load() }
    LiveRefresh(Topics.APPLICATIONS) { load() }

    Column(Modifier.fillMaxSize().background(Brand.Background)) {
        BackHeader("Application", onBack = { nav.popBackStack() })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                error -> MessageState("Unable to load application", "The application timeline could not be loaded. Please try again.",
                    icon = Icons.Outlined.ErrorOutline, error = true, action = "Retry", onAction = { scope.launch { load() } },
                    secondary = "Back to My Applications", onSecondary = { nav.openLink(Routes.applications("ALL")) })
                a == null -> LoadingBox("Loading application timeline…")
                else -> TimelineContent(a!!, onJob = { jid -> nav.navigate(Routes.job(jid)) })
            }
        }
        val current = a
        if (!error && current != null && current.status in Applications.WITHDRAWABLE) {
            StickyActionBar {
                PrimaryButton("Withdraw application", { withdrawing = true }, tone = ButtonTone.DANGER_OUTLINE, height = 52.dp)
            }
        }
    }
    if (withdrawing && a != null) {
        WithdrawDialog(a!!, fromTimeline = true, onDismiss = { withdrawing = false }, onDone = { updated -> withdrawing = false; a = updated })
    }
}

@Composable
private fun TimelineContent(a: JobApplication, onJob: (Long) -> Unit) {
    val j = a.job
    val events = a.timeline.sortedWith(compareBy<TimelineItem>({ it.displayOrder ?: Int.MAX_VALUE }, { it.stageDate ?: it.createdAt ?: "" }))
    val byStage = events.groupBy { stageIndexOf(it.stageLabel) }
    val current = when (a.status) {
        "APPLIED" -> 0; "UNDER_REVIEW" -> 1; "SHORTLISTED" -> 2; "INTERVIEW" -> 3; "SELECTED", "REJECTED" -> 4
        else -> stageIndexOf(a.currentStage) ?: events.lastOrNull { it.status == "DONE" }?.let { stageIndexOf(it.stageLabel) } ?: 0
    }
    val stageTitle = when (a.status) {
        "SELECTED" -> "Selected"
        "REJECTED" -> "Not selected"
        "WITHDRAWN" -> "Withdrawn"
        else -> a.currentStage?.takeIf { it.isNotBlank() } ?: Applications.label(a.status)
    }
    val round = a.currentRound?.let { r ->
        listOfNotNull(
            listOfNotNull(r.roundNumber?.let { "Round $it" }, r.roundName?.takeIf { it.isNotBlank() }).joinToString(": ").takeIf { it.isNotEmpty() },
            r.roundMode?.let { ProfileDraft.enumLabel(it) }, Dates.format(r.scheduledOn),
        ).joinToString(" · ").takeIf { it.isNotEmpty() }
    }
    val nextText = when (a.status) {
        "SELECTED" -> "Congratulations — you have been selected."
        "REJECTED" -> "The final decision for this drive is out."
        "WITHDRAWN" -> "This application was withdrawn."
        else -> round?.let { "Upcoming: $it" }
            ?: STAGES.getOrNull(current + 1)?.let { "Next up: $it. You’ll get a notification as soon as there is an update." }
    }
    val (stageBg, stageLabelColor, stageTextColor) = when (a.status) {
        "SELECTED" -> Triple(Brand.Success, Brand.SuccessLine, Brand.SuccessSoft)
        "REJECTED", "WITHDRAWN" -> Triple(Brand.Slate700, Brand.Line, Brand.Slate100)
        else -> Triple(Brand.Primary, Brand.NavyText, Brand.NavyTextSoft)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        // Summary
        AppCard(Modifier.padding(top = 16.dp), onClick = j?.id?.let { { onJob(it) } }, padding = 18.dp, radius = 24.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CompanyLogo(j?.let { Jobs.companyName(it) }, j?.company?.logoUrl, j?.company?.logoColor, 56.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(j?.jobRole ?: "Role", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink)
                    jobLine(j).takeIf { it.isNotEmpty() }?.let { Text(it, fontSize = 13.sp, color = Brand.Body, modifier = Modifier.padding(top = 2.dp)) }
                    val meta = listOfNotNull(Dates.formatShort(a.appliedOn)?.let { "Applied $it" }, "Application #${a.id}").joinToString(" · ")
                    Text(meta, fontSize = 12.sp, color = Brand.Muted, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }

        // Current stage
        Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(stageBg).padding(16.dp)) {
            Text("CURRENT STAGE", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp, color = stageLabelColor)
            Text(stageTitle, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, modifier = Modifier.padding(top = 4.dp))
            nextText?.let { Text(it, fontSize = 13.sp, lineHeight = 19.sp, color = stageTextColor, modifier = Modifier.padding(top = 6.dp)) }
        }

        Text("Timeline", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Brand.Ink, modifier = Modifier.padding(top = 22.dp, bottom = 12.dp))

        AppCard(radius = 24.dp, padding = 18.dp) {
            STAGES.forEachIndexed { i, stage ->
                val stageEvents = byStage[i].orEmpty()
                val failed = (i == current && a.status == "REJECTED") || stageEvents.any { it.status == "FAILED" }
                val done = a.status != "WITHDRAWN" && (i < current || (i == current && a.status == "SELECTED")) || stageEvents.any { it.status == "DONE" }
                val isCurrent = i == current && a.status in Applications.WITHDRAWABLE && !done && !failed
                val last = i == STAGES.lastIndex
                // Notes from the placement cell on this step (events' remarks; the application's own remarks on the current step).
                val notes = stageEvents.mapNotNull { it.remarks?.takeIf { r -> r.isNotBlank() } }
                    .ifEmpty { if (i == current && stageEvents.isEmpty() && !a.remarks.isNullOrBlank()) listOf(a.remarks!!) else emptyList() }
                val dates = if (stageEvents.isEmpty()) {
                    if (i == 0) listOfNotNull(Dates.formatShort(a.appliedOn)) else emptyList()
                } else stageEvents.mapNotNull { ev ->
                    val date = Dates.formatShort(ev.stageDate)
                    val label = ev.stageLabel?.takeIf { it.isNotBlank() && !it.equals(stage, ignoreCase = true) }
                    listOfNotNull(label, date).joinToString(" · ").takeIf { it.isNotEmpty() }
                }

                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    Column(Modifier.width(28.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        StepDot(i + 1, done = done && !failed, failed = failed, current = isCurrent)
                        if (!last) Box(Modifier.width(2.dp).weight(1f).defaultMinSize(minHeight = 28.dp).background(if (done && !failed) Brand.SuccessLine else Brand.Line))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f).padding(bottom = if (last) 6.dp else 18.dp)) {
                        Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stage, fontSize = 15.sp, modifier = Modifier.weight(1f, fill = false),
                                fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Bold,
                                color = when { failed -> Brand.Danger; isCurrent -> Brand.Primary; done -> Brand.Ink; else -> Brand.Body },
                            )
                            if (failed) { Spacer(Modifier.width(8.dp)); Pill("Not cleared", Brand.Danger, Brand.DangerSoft) }
                        }
                        dates.forEach { Text(it, fontSize = 12.sp, color = if (done || isCurrent || failed) Brand.Body else Brand.Muted, modifier = Modifier.padding(top = 2.dp)) }
                        notes.forEach { note ->
                            if (isCurrent) {
                                Text(note, fontSize = 13.sp, lineHeight = 19.sp, color = Brand.Slate700,
                                    modifier = Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.PrimaryWash).padding(horizontal = 12.dp, vertical = 10.dp))
                            } else {
                                Text(note, fontSize = 12.sp, color = Brand.Muted, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                }
            }
            if (events.isEmpty()) {
                Text("Dates and notes will appear here when the placement cell shares updates.", fontSize = 12.sp, color = Brand.Muted,
                    modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
            }
        }

        // Events the keyword buckets could not place.
        byStage[null]?.takeIf { it.isNotEmpty() }?.let { other ->
            Text("Other updates", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Brand.Ink, modifier = Modifier.padding(top = 22.dp, bottom = 12.dp))
            ListGroup {
                other.forEachIndexed { idx, ev ->
                    if (idx > 0) HorizontalDivider(color = Brand.Divider, thickness = 1.dp)
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(ev.stageLabel?.takeIf { it.isNotBlank() } ?: "Update", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Brand.Ink)
                        Dates.formatShort(ev.stageDate)?.let { Text(it, fontSize = 12.sp, color = Brand.Body, modifier = Modifier.padding(top = 2.dp)) }
                        ev.remarks?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 13.sp, color = Brand.Slate700, modifier = Modifier.padding(top = 4.dp)) }
                    }
                }
            }
        }

        if (!a.coverLetter.isNullOrBlank()) {
            Text("Your cover note", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Brand.Ink, modifier = Modifier.padding(top = 22.dp, bottom = 12.dp))
            AppCard(radius = 24.dp, padding = 18.dp) {
                Text(a.coverLetter!!, fontSize = 14.sp, lineHeight = 21.sp, color = Brand.Slate700)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** 28 dp step marker of the vertical timeline. */
@Composable
private fun StepDot(number: Int, done: Boolean, failed: Boolean, current: Boolean) {
    val base = Modifier.size(28.dp)
    when {
        failed -> Box(base.clip(CircleShape).background(Brand.Danger), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Close, null, tint = Color.White, modifier = Modifier.size(14.dp))
        }
        done -> Box(base.clip(CircleShape).background(Brand.Success), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
        }
        current -> Box(
            base.drawBehind { drawCircle(Brand.PrimaryRing, radius = size.minDimension / 2 + 5.dp.toPx()) }.clip(CircleShape).background(Brand.Primary),
            contentAlignment = Alignment.Center,
        ) { Text("$number", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color.White) }
        else -> Box(base.dashedCircle(), contentAlignment = Alignment.Center) {
            Text("$number", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Brand.Muted)
        }
    }
}

// ------------------------------------------------------------------ notifications

private val UnreadRow = Color(0xFFF5F8FF)

private fun category(type: String?) = when (type) {
    "JOB", "PLACEMENT_DRIVE", "DEADLINE" -> "job"
    "APPLICATION", "INTERVIEW" -> "application"
    "ANNOUNCEMENT", "GENERAL" -> "success"
    "VERIFICATION" -> "verification"
    else -> "alert"
}

private val ALERT_FILTERS = listOf("all", "unread", "application", "job", "verification")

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
    val today = Dates.today()
    val (todayList, earlierList) = shown.partition { Dates.dateTime(it.createdAt ?: it.publishedAt)?.toLocalDate() == today }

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

    fun dismiss(n: AppNotification) {
        val before = items
        items = items?.filterNot { it.id == n.id }
        scope.launch {
            try { api.dismiss(n.id); Toasts.success("Notification dismissed."); changed() }
            catch (e: ApiException) { items = before; Toasts.error("Failed to dismiss notification. Please try again.") }
        }
    }

    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { scope.launch { refreshing = true; load(); refreshing = false } }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "header") {
                Column {
                    ScreenTitle("Alerts", if (items == null) null else if (unread > 0) "$unread unread" else "All caught up") {
                        if (unread > 0) {
                            Spacer(Modifier.width(12.dp))
                            PrimaryButton("Mark all read", {
                                val before = items
                                items = items?.map { it.copy(isRead = true) }
                                scope.launch {
                                    try { api.markAllRead(); Toasts.success("All notifications marked as read."); changed() }
                                    catch (e: ApiException) { items = before; Toasts.error("Failed to mark all as read. Please try again.") }
                                }
                            }, tone = ButtonTone.SOFT, height = 44.dp, fill = false)
                        }
                    }
                    FilterChips(
                        ALERT_FILTERS, filter, { filter = it },
                        label = { when (it) { "unread" -> "Unread"; "application" -> "Applications"; "job" -> "Drives"; "verification" -> "Verification"; else -> "All" } },
                        modifier = Modifier.padding(top = 16.dp), selectedColor = Brand.Ink,
                    )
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
                else -> listOf("Today" to todayList, "Earlier" to earlierList).forEach { (label, group) ->
                    if (group.isEmpty()) return@forEach
                    item(key = "label-$label") { SectionLabel(label, Modifier.padding(horizontal = 20.dp)) }
                    itemsIndexed(group, key = { _, n -> n.id }) { i, n ->
                        NotificationRow(
                            n, first = i == 0, last = i == group.lastIndex,
                            onOpen = { open(n) }, onToggle = { setRead(n, !n.isRead) }, onDismiss = { dismiss(n) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationRow(n: AppNotification, first: Boolean, last: Boolean, onOpen: () -> Unit, onToggle: () -> Unit, onDismiss: () -> Unit) {
    val (icon, fg, bg) = when (category(n.notificationType)) {
        "job" -> Triple(Icons.Outlined.Work, Color(0xFF0F766E), Color(0xFFE0F2F1))
        "application" -> if (n.notificationType == "INTERVIEW") Triple(Icons.Outlined.Event, Brand.Violet, Brand.VioletSoft)
            else Triple(Icons.Outlined.AssignmentTurnedIn, Brand.Primary, Brand.PrimaryTint)
        "success" -> Triple(Icons.Outlined.Campaign, Brand.Success, Brand.SuccessSoft)
        "verification" -> Triple(Icons.Outlined.Shield, Brand.WarningDeep, Brand.WarningTile)
        else -> Triple(Icons.Outlined.Info, Brand.Danger, Brand.DangerSoft)
    }
    val target = Routes.forLink(n.actionUrl, n.notificationType, n.relatedJobId)
    // Quick action named after where the existing link goes.
    val linkLabel = when {
        target == null -> null
        target.startsWith("job/") -> "View drive"
        target == Routes.JOBS -> "View drives"
        target.startsWith("application") -> "Track"
        target.startsWith("verification") -> "Open request"
        else -> "Open"
    }
    val top = if (first) 22.dp else 0.dp
    val bottom = if (last) 22.dp else 0.dp
    val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)

    Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(shape).background(if (n.isRead) Color.White else UnreadRow)) {
        if (!first) HorizontalDivider(color = Brand.Divider, thickness = 1.dp)
        Column(Modifier.fillMaxWidth().clickable(enabled = target != null, onClick = onOpen).padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                IconTile(icon, bg, fg, 42.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(n.title?.takeIf { it.isNotBlank() } ?: "Notification", fontSize = 14.sp, lineHeight = 19.sp,
                        fontWeight = if (n.isRead) FontWeight.SemiBold else FontWeight.Bold, color = Brand.Ink)
                    n.message?.takeIf { it.isNotBlank() }?.let {
                        Text(it, fontSize = 13.sp, lineHeight = 19.sp, color = Brand.Body, modifier = Modifier.padding(top = 2.dp))
                    }
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(Dates.relative(n.createdAt ?: n.publishedAt), fontSize = 12.sp, color = Brand.Muted)
                        if (n.priority == "HIGH" || n.priority == "URGENT") { Spacer(Modifier.width(6.dp)); Pill(ProfileDraft.enumLabel(n.priority), Brand.Danger, Brand.DangerSoft) }
                    }
                }
                Box(Modifier.width(24.dp).padding(top = 6.dp), contentAlignment = Alignment.TopCenter) {
                    if (!n.isRead) Box(Modifier.size(9.dp).clip(CircleShape).background(Brand.Primary).semantics { contentDescription = "Unread" })
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                if (linkLabel != null) RowAction(linkLabel, Brand.Primary, onOpen)
                RowAction(if (n.isRead) "Mark unread" else "Mark read", Brand.Slate700, onToggle)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Outlined.Close, "Dismiss notification", tint = Brand.Muted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun RowAction(text: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color) }
}
