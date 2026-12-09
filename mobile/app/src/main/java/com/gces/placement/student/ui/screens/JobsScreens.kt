package com.gces.placement.student.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.gces.placement.student.BuildConfig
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
import com.gces.placement.student.ui.theme.Jakarta
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Last loaded drives, shown instantly while refreshing (the web keeps the same in-memory cache). */
private object JobsCache {
    var jobs: List<JobSummary>? = null
    var appliedJobIds: Set<Long> = emptySet()
    /** Application status per applied job ("Applied · Shortlisted" on the list). */
    var appliedStatus: Map<Long, String?> = emptyMap()
    /** Student's CGPA, for the "Eligible" hint on the list. */
    var cgpa: Double? = null
}

private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.US)

/** "14 Dec"; null when missing. */
private fun dayMonth(s: String?): String? = Dates.localDate(s)?.format(dayMonth)

/** "Company · Location" (location left out when unknown). */
private fun companyLine(company: String?, location: String?): String =
    listOfNotNull(company?.takeIf { it.isNotBlank() }, location?.takeIf { it.isNotBlank() }).joinToString(" · ")

/** Pulls the element up by [by], overlapping the one above (job detail key-facts card). */
private fun Modifier.pullUp(by: Dp): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    val dy = by.roundToPx()
    layout(p.width, (p.height - dy).coerceAtLeast(0)) { p.place(0, -dy) }
}

/** Section heading with an optional link on the right ("See all", "View all"). */
@Composable
private fun SectionHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 18.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Brand.Ink, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            Box(
                Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) { Text(action, color = Brand.Primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

// ------------------------------------------------------------------ dashboard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(nav: NavHostController) {
    val api = StudentApp.instance.api
    val shell = LocalShell.current
    val scope = rememberCoroutineScope()
    var summary by remember { mutableStateOf<DashboardSummary?>(null) }
    var profile by remember { mutableStateOf<StudentProfile?>(null) }
    var jobs by remember { mutableStateOf<List<JobSummary>?>(null) }
    var jobsError by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<DraftResponse?>(null) }
    var apps by remember { mutableStateOf<List<JobApplication>?>(null) }
    var appsError by remember { mutableStateOf(false) }
    var appsLoading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }

    suspend fun loadApps() {
        appsLoading = true; appsError = false
        runCatching { api.allApplications() }.onSuccess { apps = it }.onFailure { appsError = true }
        appsLoading = false
    }

    suspend fun load() = coroutineScope {
        // Each widget loads independently (the web uses Promise.allSettled).
        launch { runCatching { api.dashboard() }.onSuccess { summary = it } }
        launch { runCatching { api.profile() }.onSuccess { profile = it } }
        launch { runCatching { api.jobsPage(0, 6) }.onSuccess { jobs = it.content; jobsError = false }.onFailure { jobsError = true } }
        launch { runCatching { api.draft() }.onSuccess { draft = it } }
        launch { loadApps() }
    }

    LaunchedEffect(Unit) { load() }
    LiveRefresh(Topics.APPLICATIONS, Topics.JOBS, Topics.PROFILE) { load() }

    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { scope.launch { refreshing = true; load(); refreshing = false } }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            // Header: avatar → profile, greeting, bell → alerts.
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val name = profile?.fullName?.takeIf { it.isNotBlank() } ?: summary?.studentName?.takeIf { it.isNotBlank() }
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) { nav.goTab(Routes.PROFILE) }
                        .semantics(mergeDescendants = true) { contentDescription = "Open profile" },
                ) { Avatar(name, profile?.avatarUrl, 44.dp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(greeting(), fontSize = 13.sp, color = Brand.Body)
                    Text(name ?: firstName(null), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Brand.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val unread = shell.unread
                SquareIconButton(
                    Icons.Outlined.Notifications, if (unread > 0) "Notifications, $unread unread" else "Notifications",
                    onClick = { nav.goTab(Routes.ALERTS) }, dot = unread > 0, elevated = true,
                )
            }

            HeroCard(profile, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp))

            val s = apps?.let { Applications.summarize(it) }
            val v = { n: Int? -> when { appsLoading -> "…"; appsError -> "—"; else -> "${n ?: 0}" } }
            Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Applied", v(s?.total), Modifier.weight(1f), Brand.Ink) { nav.openLink(Routes.applications("ALL")) }
                StatTile("In progress", v(s?.inProgress), Modifier.weight(1f), Brand.Primary) { nav.openLink(Routes.applications("IN_PROGRESS")) }
                StatTile("Offers", v(s?.offers), Modifier.weight(1f), Brand.Success) { nav.openLink(Routes.applications("OFFERS")) }
            }

            VerificationBanner(draft, Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)) { target ->
                if (target == "profile") nav.goTab(Routes.PROFILE) else nav.navigate(Routes.verification())
            }

            SectionHeader("Open drives for you", action = "See all ${summary?.activeJobsCount ?: ""}".trim(), onAction = { nav.goTab(Routes.JOBS) })
            when {
                jobs == null && !jobsError -> LoadingBox()
                jobsError && jobs == null -> MessageState("Could not load job drives", icon = Icons.Outlined.WorkOff, error = true,
                    action = "Retry", onAction = { scope.launch { runCatching { api.jobsPage(0, 6) }.onSuccess { jobs = it.content; jobsError = false } } })
                jobs.isNullOrEmpty() -> MessageState("No active job drives yet", icon = Icons.Outlined.Work)
                else -> Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    jobs!!.take(6).forEach { j -> DriveMiniCard(j, profile) { nav.navigate(Routes.job(j.id)) } }
                }
            }

            SectionHeader("Track applications", action = if ((apps?.size ?: 0) > 0) "View all" else null, onAction = { nav.openLink(Routes.applications("ALL")) })
            Box(Modifier.padding(horizontal = 20.dp)) {
                when {
                    appsLoading && apps == null -> LoadingBox()
                    appsError -> MessageState("Unable to load applications", icon = Icons.Outlined.ErrorOutline, error = true,
                        action = "Retry", onAction = { scope.launch { loadApps() } })
                    apps.isNullOrEmpty() -> MessageState("No applications yet", icon = Icons.Outlined.Assignment,
                        action = "Explore Drives", onAction = { nav.goTab(Routes.JOBS) })
                    else -> Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        apps!!.take(3).forEach { a -> TrackCard(a) { nav.navigate(Routes.application(a.id)) } }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Translucent chip on the navy hero. */
@Composable
private fun HeroChip(text: String) {
    Text(
        text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

@Composable
private fun HeroCard(p: StudentProfile?, modifier: Modifier = Modifier) {
    val placed = p?.placementStatus == "PLACED"
    NavyHero(modifier) {
        if (placed) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Brand.Gold).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Check, null, tint = Brand.OnGold, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Placed", color = Brand.OnGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Dates.formatShort(p?.placedOn)?.let {
                    Spacer(Modifier.width(8.dp))
                    Text("Recorded $it", color = Brand.NavyText, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(p?.placedCompany?.name ?: "Offer Recorded", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp)
            Ctc.format(p?.placedCtc)?.let { Text(it, color = Brand.NavyTextSoft, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp)) }
            Spacer(Modifier.height(14.dp))
            Text("You can still apply to other drives you're eligible for.", color = Brand.NavyText, fontSize = 13.sp, lineHeight = 19.sp)
        } else {
            Text("Placement Ready", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp)
            val line = listOfNotNull(p?.degree, p?.department).joinToString(" · ")
            if (line.isNotEmpty()) Text(line, color = Brand.NavyTextSoft, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HeroChip("CGPA ${p?.cgpa?.let { trimNumber(it) } ?: "—"}")
                p?.semester?.let { HeroChip("Sem $it") }
            }
            Spacer(Modifier.height(16.dp))
            val pct = (p?.profileCompletionPercent ?: 0).coerceIn(0, 100)
            Row(Modifier.fillMaxWidth()) {
                Text("Profile completion", color = Brand.NavyText, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("$pct%", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { pct / 100f }, color = Brand.Gold, trackColor = Color.White.copy(alpha = 0.18f),
                drawStopIndicator = {}, gapSize = 0.dp,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            )
        }
    }
}

@Composable
private fun VerificationBanner(draft: DraftResponse?, modifier: Modifier = Modifier, onOpen: (String) -> Unit) {
    val status = when {
        draft?.status == "PENDING" -> "PENDING"
        draft?.profileVerificationStatus != null -> draft.profileVerificationStatus
        else -> "NOT_SUBMITTED"
    }
    val onClick = { onOpen(if (status == "NOT_SUBMITTED") "profile" else "verification") }
    when (status) {
        "PENDING" -> NoticeCard("Profile under review", "Personal details · sent to your advisor", Icons.Outlined.Schedule, modifier, onClick = onClick)
        "REJECTED" -> NoticeCard(
            "Advisor requested changes", "Review feedback, edit profile & resubmit", Icons.Outlined.ErrorOutline, modifier,
            bg = Brand.DangerSoft, line = Brand.DangerLine, tileBg = Color(0xFFFEE2E2), fg = Brand.Danger, text = Brand.Danger, onClick = onClick,
        )
        "VERIFIED" -> NoticeCard(
            "Profile verified", "Approved by your faculty advisor", Icons.Outlined.VerifiedUser, modifier,
            bg = Brand.SuccessSoft, line = Brand.SuccessLine, tileBg = Color(0xFFD1FAE5), fg = Brand.Success, text = Brand.SuccessText, onClick = onClick,
        )
        else -> NoticeCard(
            "Verify your profile", "Complete & submit details for advisor review", Icons.Outlined.VerifiedUser, modifier,
            bg = Brand.PrimaryWash, line = Brand.PrimaryBorder, tileBg = Brand.PrimaryTint, fg = Brand.Primary, text = Brand.PrimaryDark, onClick = onClick,
        )
    }
}

private fun daysLeftText(deadline: String?): String? {
    val d = Dates.daysUntil(deadline) ?: return null
    return when {
        d < 0 -> "Closed"; d == 0L -> "Due today"; d == 1L -> "1 day left"; else -> "$d days left"
    }
}

@Composable
private fun DriveMiniCard(j: JobSummary, profile: StudentProfile?, onClick: () -> Unit) {
    Column(
        Modifier.width(236.dp)
            .shadow(1.dp, RoundedCornerShape(22.dp), ambientColor = Brand.Ink.copy(alpha = 0.05f), spotColor = Brand.Ink.copy(alpha = 0.05f))
            .clip(RoundedCornerShape(22.dp)).background(Color.White)
            .clickable(onClick = onClick).padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CompanyLogo(Jobs.companyName(j), j.company?.logoUrl, j.company?.logoColor, 44.dp)
            Spacer(Modifier.weight(1f))
            daysLeftText(j.applicationDeadline)?.let { badge ->
                val d = Dates.daysUntil(j.applicationDeadline) ?: 99
                val hi = d in 0..20
                Text(
                    badge, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (hi) Brand.Warning else Brand.Body,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (hi) Brand.WarningSoft else Brand.Slate100)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(j.jobRole ?: "Role", fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Brand.Ink)
        Text(companyLine(Jobs.companyName(j), j.location), fontSize = 13.sp, color = Brand.Body, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tag(Jobs.ctcShort(j), Brand.PrimaryDark, Brand.PrimarySoft)
            val chip = Eligibility.chip(j.minCgpa, profile?.cgpa)
            if (chip == "Eligible") Tag(chip, Brand.Success, Brand.SuccessSoft) else Tag(chip)
        }
    }
}

@Composable
private fun TrackCard(a: JobApplication, onClick: () -> Unit) {
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CompanyLogo(a.job?.let { Jobs.companyName(it) }, a.job?.company?.logoUrl, a.job?.company?.logoColor, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.job?.jobRole ?: "Role", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Brand.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(companyLine(a.job?.let { Jobs.companyName(it) }, a.job?.location), fontSize = 13.sp, color = Brand.Body,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            ApplicationStatusPill(a.status, dashboard = true)
        }
        Spacer(Modifier.height(14.dp))
        if (a.status == "REJECTED" || a.status == "WITHDRAWN") {
            Text("Applied ${Dates.format(a.appliedOn) ?: ""} · Tap to view timeline", fontSize = 12.sp, color = Brand.Body)
        } else {
            ApplicationProgress(a.status, showLabels = false)
            Spacer(Modifier.height(8.dp))
            val step = Applications.step(a.status).coerceAtLeast(0)
            val next = Applications.PIPELINE_LABELS.getOrNull(step + 1)
            Text(
                "Step ${step + 1} of 5 · " + if (a.status == "SELECTED" || next == null) "Completed" else "Next: $next",
                fontSize = 12.sp, color = Brand.Body,
            )
        }
    }
}

// ------------------------------------------------------------------ job drives list

private data class JobFilters(
    val type: String? = null, val minCtc: String = "", val maxCtc: String = "", val minCgpa: String = "", val applied: String = "all",
) {
    val count get() = listOf(type != null, minCtc.isNotBlank(), maxCtc.isNotBlank(), minCgpa.isNotBlank(), applied != "all").count { it }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobsScreen(nav: NavHostController) {
    val api = StudentApp.instance.api
    val scope = rememberCoroutineScope()
    var jobs by remember { mutableStateOf(JobsCache.jobs) }
    var applied by remember { mutableStateOf(JobsCache.appliedJobIds) }
    var appliedStatus by remember { mutableStateOf(JobsCache.appliedStatus) }
    var cgpa by remember { mutableStateOf(JobsCache.cgpa) }
    var loading by remember { mutableStateOf(JobsCache.jobs == null) }
    var error by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var quick by rememberSaveable { mutableStateOf("All") }
    var filters by remember { mutableStateOf(JobFilters()) }
    var showFilters by remember { mutableStateOf(false) }
    var page by rememberSaveable { mutableIntStateOf(0) }

    suspend fun load() {
        error = false
        try {
            coroutineScope {
                val j = async { api.allJobs() }
                val a = async { runCatching { api.allApplications() }.getOrNull() }
                // Only for the "Eligible" hint on each card; the list works without it.
                val p = async { runCatching { api.profile() }.getOrNull() }
                val list = j.await()
                jobs = list; JobsCache.jobs = list
                a.await()?.let { apps ->
                    applied = apps.mapNotNull { it.job?.id }.toSet(); JobsCache.appliedJobIds = applied
                    appliedStatus = apps.mapNotNull { x -> x.job?.id?.let { it to x.status } }.toMap(); JobsCache.appliedStatus = appliedStatus
                }
                p.await()?.let { cgpa = it.cgpa; JobsCache.cgpa = it.cgpa }
            }
        } catch (e: ApiException) {
            if (jobs == null) error = true else Toasts.error(e.message)
        }
        loading = false
    }
    LaunchedEffect(Unit) { load() }
    LiveRefresh(Topics.JOBS, Topics.APPLICATIONS) { load() }

    val filtered = remember(jobs, applied, query, quick, filters) {
        val q = query.trim().lowercase()
        (jobs ?: emptyList()).filter { j ->
            val status = Jobs.statusLabel(j)
            (q.isEmpty() || listOf(Jobs.companyName(j), j.jobRole.orEmpty(), j.location.orEmpty()).any { it.lowercase().contains(q) }) &&
                when (quick) {
                    "Open" -> status == "Open" || status == "Closing Soon"
                    "Closing soon" -> status == "Closing Soon"
                    "Internships" -> j.jobType == "INTERNSHIP"
                    else -> true
                } &&
                (filters.type == null || j.jobType == filters.type) &&
                run {
                    val min = filters.minCtc.toDoubleOrNull(); val max = filters.maxCtc.toDoubleOrNull()
                    if (min == null && max == null) true else {
                        val lpa = Ctc.lpa(j.ctcValue)
                        lpa != null && (min == null || lpa >= min) && (max == null || lpa <= max)
                    }
                } &&
                (filters.minCgpa.toDoubleOrNull()?.let { v -> (j.minCgpa ?: -1.0) >= v } ?: true) &&
                when (filters.applied) { "applied" -> j.id in applied; "not_applied" -> j.id !in applied; else -> true }
        }
    }
    val pageSize = 5
    val pages = maxOf(1, (filtered.size + pageSize - 1) / pageSize)
    if (page >= pages) page = pages - 1
    val visible = filtered.drop(page * pageSize).take(pageSize)
    val all = jobs
    val subtitle = when {
        all == null -> if (error) null else "Loading drives…"
        else -> {
            val open = all.count { Jobs.isOpen(it.status, it.expired) }
            val mine = all.count { it.id in applied }
            "$open open" + if (mine > 0) " · $mine applied" else ""
        }
    }
    val narrowed = query.isNotBlank() || quick != "All" || filters.count > 0

    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { scope.launch { refreshing = true; load(); refreshing = false } }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                ScreenTitle("Job drives", subtitle)
                Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    SearchField(query, { query = it; page = 0 }, Modifier.weight(1f))
                    Spacer(Modifier.width(10.dp))
                    FilterButton(filters.count) { showFilters = true }
                }
                Spacer(Modifier.height(14.dp))
                val options = listOf("All", "Open", "Closing soon", "Internships")
                FilterChips(options, quick, { quick = it; page = 0 }, { c -> if (c == "All" && all != null) "All · ${all.size}" else c })
                if (!loading && !error && narrowed) {
                    Text("${filtered.size} drives found", fontSize = 13.sp, color = Brand.Body, modifier = Modifier.padding(start = 20.dp, top = 10.dp))
                }
            }
            when {
                loading -> item { LoadingBox("Loading job drives…") }
                error -> item {
                    MessageState("Failed to load job drives", icon = Icons.Outlined.ErrorOutline, error = true,
                        action = "Try Again", onAction = { scope.launch { loading = true; load() } })
                }
                jobs.isNullOrEmpty() -> item {
                    MessageState("No job drives available yet", "New drives appear here when the placement cell posts them.",
                        icon = Icons.Outlined.Work, action = "Refresh Drives", onAction = { scope.launch { loading = true; load() } })
                }
                filtered.isEmpty() -> item {
                    MessageState("No matching job drives found", icon = Icons.Outlined.SearchOff, action = "Clear Filters",
                        onAction = { query = ""; quick = "All"; filters = JobFilters(); page = 0 })
                }
                else -> {
                    items(visible, key = { it.id }) { j ->
                        Box(Modifier.padding(horizontal = 20.dp)) {
                            JobCard(j, j.id in applied, appliedStatus[j.id], cgpa,
                                onOpen = { nav.navigate(Routes.job(j.id)) },
                                onApplied = { nav.openLink(Routes.applications("ALL")) })
                        }
                    }
                    item {
                        val from = page * pageSize + 1
                        val to = minOf(filtered.size, (page + 1) * pageSize)
                        Column(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Showing $from–$to of ${filtered.size}", fontSize = 12.sp, color = Brand.Muted)
                            if (pages > 1) Pager(page, pages) { page = it }
                        }
                    }
                }
            }
        }
    }

    if (showFilters) {
        FiltersSheet(filters, onApply = { filters = it; page = 0; showFilters = false }, onDismiss = { showFilters = false })
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.height(48.dp)
            .shadow(1.dp, RoundedCornerShape(16.dp), ambientColor = Brand.Ink.copy(alpha = 0.05f), spotColor = Brand.Ink.copy(alpha = 0.05f))
            .clip(RoundedCornerShape(16.dp)).background(Color.White).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, null, tint = Brand.Muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = TextStyle(fontFamily = Jakarta, fontSize = 15.sp, color = Brand.Ink),
            cursorBrush = SolidColor(Brand.Primary),
            modifier = Modifier.weight(1f).semantics { contentDescription = "Search company, role, or location" },
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text("Search company or role", fontSize = 15.sp, color = Brand.Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
            },
        )
        if (value.isNotEmpty()) {
            IconButton(onClick = { onChange("") }, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Outlined.Close, "Clear search", tint = Brand.Muted, modifier = Modifier.size(18.dp))
            }
        } else Spacer(Modifier.width(14.dp))
    }
}

@Composable
private fun FilterButton(count: Int, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(Brand.Navy)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (count > 0) "Filters, $count active" else "Filters" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.Tune, null, tint = Color.White, modifier = Modifier.size(22.dp))
        if (count > 0) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp).size(16.dp).clip(CircleShape).background(Brand.Gold),
                contentAlignment = Alignment.Center,
            ) { Text("$count", color = Brand.OnGold, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 10.sp) }
        }
    }
}

@Composable
private fun Pager(page: Int, pages: Int, onPage: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onPage(page - 1) }, enabled = page > 0) { Icon(Icons.Outlined.ChevronLeft, "Previous page") }
        val start = (page - 2).coerceIn(0, maxOf(0, pages - 5))
        (start until minOf(pages, start + 5)).forEach { p ->
            val sel = p == page
            Box(
                Modifier.padding(2.dp).size(44.dp).clip(RoundedCornerShape(14.dp)).background(if (sel) Brand.Primary else Color.White)
                    .then(if (sel) Modifier else Modifier.border(1.dp, Brand.ChipLine, RoundedCornerShape(14.dp)))
                    .clickable(role = Role.Button) { onPage(p) }
                    .semantics { contentDescription = "Page ${p + 1}" + if (sel) ", current" else "" },
                contentAlignment = Alignment.Center,
            ) { Text("${p + 1}", color = if (sel) Color.White else Brand.Slate700, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
        IconButton(onClick = { onPage(page + 1) }, enabled = page < pages - 1) { Icon(Icons.Outlined.ChevronRight, "Next page") }
    }
}

/** Grey handle on top of a bottom sheet. */
@Composable
private fun SheetHandle() {
    Box(Modifier.padding(top = 10.dp, bottom = 6.dp).width(44.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFFCBD5E1)))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FiltersSheet(initial: JobFilters, onApply: (JobFilters) -> Unit, onDismiss: () -> Unit) {
    var f by remember { mutableStateOf(initial) }
    ModalBottomSheet(
        onDismissRequest = onDismiss, containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), dragHandle = { SheetHandle() },
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Filters", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink, modifier = Modifier.weight(1f))
                SquareIconButton(Icons.Outlined.Close, "Close", onDismiss, bg = Brand.Slate100, tint = Brand.Slate700)
            }
            Spacer(Modifier.height(16.dp))
            Dropdown("Job type", listOf<String?>(null, "FULL_TIME", "INTERNSHIP", "PART_TIME", "CONTRACT"), f.type,
                { f = f.copy(type = it) }, { it?.let(Jobs::typeLabel) ?: "All types" })
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(f.minCtc, { f = f.copy(minCtc = it) }, "Min CTC (LPA)", Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                Field(f.maxCtc, { f = f.copy(maxCtc = it) }, "Max CTC (LPA)", Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
            }
            Field(f.minCgpa, { f = f.copy(minCgpa = it) }, "Min CGPA", keyboardType = KeyboardType.Decimal)
            Dropdown("Application status", listOf("all", "applied", "not_applied"), f.applied, { f = f.copy(applied = it) },
                { when (it) { "applied" -> "Applied"; "not_applied" -> "Not applied"; else -> "All" } })
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Clear", onClick = { f = JobFilters(); onApply(f) }, modifier = Modifier.weight(1f), tone = ButtonTone.SOFT)
                PrimaryButton("Apply", onClick = { onApply(f) }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun JobCard(j: JobSummary, applied: Boolean, appliedStatus: String?, cgpa: Double?, onOpen: () -> Unit, onApplied: () -> Unit) {
    AppCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CompanyLogo(Jobs.companyName(j), j.company?.logoUrl, j.company?.logoColor, 48.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(j.jobRole ?: "Role", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Brand.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    companyLine(Jobs.companyName(j), j.location?.takeIf { it.isNotBlank() } ?: "Location Not Specified"),
                    fontSize = 13.sp, color = Brand.Body, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(Jobs.ctcShort(j), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Navy, maxLines = 1)
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val status = Jobs.statusLabel(j)
                val days = Dates.daysUntil(j.applicationDeadline)
                val open = Jobs.isOpen(j.status, j.expired) && (days == null || days >= 0)
                when {
                    !open -> Tag(Jobs.closingInfo(j), Brand.Danger, Brand.DangerSoft)
                    days == null -> Tag("No deadline")
                    days == 0L -> Tag("Closes today", Brand.Warning, Brand.WarningSoft)
                    else -> {
                        val soon = status == "Closing Soon"
                        Tag("Closes ${dayMonth(j.applicationDeadline)}", if (soon) Brand.Warning else Brand.Slate700, if (soon) Brand.WarningSoft else Brand.Slate100)
                    }
                }
                Tag("CGPA ${j.minCgpa?.let { "${trimNumber(it)}+" } ?: "Any"}")
                if (j.jobType != null && j.jobType != "FULL_TIME") Tag(Jobs.typeLabel(j.jobType))
            }
            Spacer(Modifier.width(8.dp))
            when {
                applied -> Row(
                    Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onApplied)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.CheckCircle, null, tint = Brand.Primary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    val label = appliedStatus?.let { Applications.label(it) }
                    Text(if (label == null || label == "Applied") "Applied" else "Applied · $label", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Brand.Primary)
                }
                !Jobs.isOpen(j.status, j.expired) -> Unit
                cgpa != null && j.minCgpa != null && j.minCgpa > 0 -> {
                    // CGPA only (list items carry no department rules); the detail screen does the full check.
                    val ok = cgpa >= j.minCgpa
                    Text(if (ok) "CGPA eligible" else "Below CGPA", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (ok) Brand.Success else Brand.Warning)
                }
                else -> Text(Jobs.statusLabel(j), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Brand.Success)
            }
        }
    }
}

// ------------------------------------------------------------------ job detail + apply

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobDetailScreen(nav: NavHostController, jobId: Long) {
    val app = StudentApp.instance
    val api = app.api
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var notAvailable by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var application by remember { mutableStateOf<JobApplication?>(null) }
    var profile by remember { mutableStateOf<StudentProfile?>(null) }
    var profileFailed by remember { mutableStateOf(false) }
    var showApply by remember { mutableStateOf(false) }
    val bookmarks by app.prefs.bookmarks.collectAsState()

    suspend fun load() {
        error = null
        coroutineScope {
            launch {
                try { job = api.job(jobId) } catch (e: ApiException) { if (e.status == 404) notAvailable = true else error = e.message }
            }
            launch { runCatching { api.allApplications() }.onSuccess { list -> application = list.firstOrNull { it.job?.id == jobId } } }
            launch { runCatching { api.profile() }.onSuccess { profile = it }.onFailure { profileFailed = true } }
        }
    }
    LaunchedEffect(jobId) { load() }
    LiveRefresh(Topics.JOBS, Topics.APPLICATIONS, Topics.PROFILE) { load() }

    Column(Modifier.fillMaxSize()) {
        when {
            notAvailable -> {
                InnerTopBar("Job Details", onBack = { nav.popBackStack() })
                val a = application
                Column(Modifier.padding(16.dp)) {
                    MessageState("This drive is no longer available", "It has closed or was removed by the placement cell.",
                        icon = Icons.Outlined.EventBusy,
                        action = if (a != null) "View my application" else "Back to job drives",
                        onAction = { if (a != null) nav.navigate(Routes.application(a.id)) else nav.goTab(Routes.JOBS) })
                }
            }
            error != null -> {
                InnerTopBar("Job Details", onBack = { nav.popBackStack() })
                MessageState("Could not load this drive", error, icon = Icons.Outlined.ErrorOutline, error = true,
                    action = "Try Again", onAction = { scope.launch { load() } })
            }
            job == null -> {
                InnerTopBar("Job Details", onBack = { nav.popBackStack() })
                LoadingBox("Loading job details…")
            }
            else -> {
                val j = job!!
                JobDetailContent(
                    j, profile, application, nav, Modifier.weight(1f),
                    bookmarked = j.id in bookmarks,
                    onBack = { nav.popBackStack() },
                    onShare = {
                        val url = "https://${BuildConfig.WEB_HOST}/student/jobs/${j.id}"
                        val text = "${j.jobRole} at ${j.company?.name ?: ""} — $url"
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share job"))
                    },
                    onBookmark = {
                        val added = app.prefs.toggleBookmark(j.id)
                        val company = j.company?.name ?: "this company"
                        if (added) Toasts.success("Job drive at $company saved to bookmarks!") else Toasts.info("Job drive at $company removed from bookmarks.")
                    },
                ) { showApply = true }
            }
        }
    }

    if (showApply && job != null) {
        ApplySheet(job!!, profile, profileFailed, onDismiss = { showApply = false }, onApplied = { a ->
            application = a
            JobsCache.appliedJobIds = JobsCache.appliedJobIds + jobId
            showApply = false
        }, onAlreadyApplied = {
            showApply = false
            scope.launch { runCatching { api.allApplications() }.onSuccess { list -> application = list.firstOrNull { it.job?.id == jobId } } }
        }, nav = nav)
    }
}

@Composable
private fun DetailHeader(j: Job, bookmarked: Boolean, onBack: () -> Unit, onShare: () -> Unit, onBookmark: () -> Unit) {
    val glass = Color.White.copy(alpha = 0.12f)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)).background(Brand.Navy)
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 72.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SquareIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back to job drives", onBack, bg = glass, tint = Color.White)
            Spacer(Modifier.weight(1f))
            SquareIconButton(Icons.Outlined.Share, "Share", onShare, bg = glass, tint = Color.White)
            Spacer(Modifier.width(8.dp))
            SquareIconButton(
                if (bookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                if (bookmarked) "Remove bookmark" else "Bookmark", onBookmark,
                bg = glass, tint = if (bookmarked) Brand.Gold else Color.White,
            )
        }
        Row(Modifier.padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            CompanyLogo(j.company?.name, j.company?.logoUrl, j.company?.logoColor, 60.dp, onDark = true)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(listOfNotNull(j.company?.name, j.jobType?.let { Jobs.typeLabel(it) }).joinToString(" · "), fontSize = 14.sp, color = Brand.NavyText)
                Text(j.jobRole ?: "Role", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp, color = Color.White,
                    lineHeight = 30.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
        val posted = Dates.format(j.postedDate) ?: Dates.format(j.createdAt)
        Text(
            listOfNotNull(Jobs.statusLabel(j.toSummary()), posted?.let { "Posted $it" }).joinToString(" · "),
            fontSize = 12.sp, color = Brand.NavyText, modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JobDetailContent(
    j: Job, profile: StudentProfile?, application: JobApplication?, nav: NavHostController, modifier: Modifier,
    bookmarked: Boolean, onBack: () -> Unit, onShare: () -> Unit, onBookmark: () -> Unit, onApply: () -> Unit,
) {
    val reasons = Eligibility.reasons(j.minCgpa, j.backlogsAllowed, j.graduationYear, j.eligibleDepartments, profile)
    val isOpen = Jobs.isOpen(j.status, j.expired)
    Column(modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            DetailHeader(j, bookmarked, onBack, onShare, onBookmark)

            // Key facts, overlapping the header.
            val facts = buildList {
                add(Triple("Package", Jobs.ctc(j.toSummary()), false))
                add(Triple("Location", j.location?.takeIf { it.isNotBlank() } ?: "Not specified", false))
                add(Triple("Apply by", Dates.formatShort(j.applicationDeadline) ?: "No deadline", true))
                add(Triple("Min. CGPA", j.minCgpa?.let { trimNumber(it) } ?: "Any", false))
                j.vacancies?.takeIf { it > 0 }?.let { add(Triple("Vacancies", "$it positions", false)) }
                add(Triple("Bond", j.bond?.takeIf { it.isNotBlank() } ?: "None", false))
            }
            Column(
                Modifier.pullUp(52.dp).padding(horizontal = 20.dp).fillMaxWidth()
                    .shadow(12.dp, RoundedCornerShape(24.dp), ambientColor = Brand.Navy.copy(alpha = 0.10f), spotColor = Brand.Navy.copy(alpha = 0.18f))
                    .clip(RoundedCornerShape(24.dp)).background(Color.White).padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                facts.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { (label, value, amber) ->
                            Column(
                                Modifier.weight(1f).fillMaxHeight()
                                    .then(if (amber) Modifier.clip(RoundedCornerShape(18.dp)).background(Brand.WarningWash) else Modifier)
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Text(label, fontSize = 12.sp, color = if (amber) Brand.WarningText else Brand.Body)
                                Text(value, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = if (amber) Brand.WarningText else Brand.Ink,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            Column(Modifier.padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(16.dp))
                EligibilityCard(j, profile, reasons)
                Spacer(Modifier.height(16.dp))

                // Expandable details, one white group.
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White)) {
                    var first = true
                    @Composable
                    fun section(title: String, open: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
                        Accordion(title, open, first, content); first = false
                    }
                    section("Job description", true) {
                        Text(j.jobDescription?.takeIf { it.isNotBlank() } ?: "The placement cell has not added a description for this drive yet.",
                            fontSize = 14.sp, lineHeight = 22.sp, color = Brand.Slate700)
                    }
                    if (!j.company?.about.isNullOrBlank() || !j.company?.website.isNullOrBlank()) {
                        section("About ${j.company?.name ?: "the company"}") {
                            j.company?.about?.let { Text(it, fontSize = 14.sp, lineHeight = 22.sp, color = Brand.Slate700) }
                            j.company?.website?.takeIf { it.isNotBlank() }?.let { site ->
                                val ctx = LocalContext.current
                                TextButton(onClick = { runCatching { Files.openExternal(ctx, if (site.startsWith("http")) site else "https://$site") } },
                                    contentPadding = PaddingValues(horizontal = 0.dp)) {
                                    Text(site, fontWeight = FontWeight.SemiBold, color = Brand.Primary)
                                }
                            }
                        }
                    }
                    if (j.requirements.isNotEmpty()) section("Eligibility & requirements") { Bullets(j.requirements) }
                    if (j.responsibilities.isNotEmpty()) section("Key responsibilities") { Bullets(j.responsibilities) }
                    if (j.skills.isNotEmpty()) section("Skills required") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            j.skills.forEach { Pill(it, Brand.PrimaryDark, Brand.PrimarySoft) }
                        }
                    }
                    section("Selection process") {
                        if (j.selectionRounds.isEmpty()) Text("Selection details will be shared by the placement cell.", fontSize = 14.sp, color = Brand.Slate700)
                        j.selectionRounds.sortedBy { it.roundNumber ?: 0 }.forEach { r ->
                            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(Brand.PrimarySoft), contentAlignment = Alignment.Center) {
                                    Text("${r.roundNumber ?: ""}", color = Brand.Primary, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(r.roundName ?: "Round", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Brand.Ink)
                                    val meta = listOfNotNull(r.roundMode?.let { ProfileDraft.enumLabel(it) }, Dates.format(r.scheduledOn)).joinToString(" · ")
                                    if (meta.isNotEmpty()) Text(meta, fontSize = 12.sp, color = Brand.Muted)
                                }
                            }
                        }
                    }
                    if (j.perks.isNotEmpty()) section("Perks & benefits") { Bullets(j.perks) }
                }

                if (j.eligibleDepartments.isNotEmpty() || j.eligibleDegrees.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    AppCard {
                        Text("Open to", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Brand.Ink)
                        Spacer(Modifier.height(12.dp))
                        val mine = profile?.departmentCode?.trim()
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            j.eligibleDegrees.forEach { OpenToChip(it, true) }
                            j.eligibleDepartments.forEach { d ->
                                // The student's own department is highlighted; with no profile all are.
                                OpenToChip(d, mine.isNullOrEmpty() || d.trim().equals(mine, ignoreCase = true))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }

        StickyActionBar {
            val days = Dates.daysUntil(j.applicationDeadline)
            Column(Modifier.weight(1f)) {
                val (label, value, color) = when {
                    !isOpen || (days != null && days < 0) -> Triple("Applications", "Closed", Brand.Danger)
                    days == null -> Triple("Apply by", "No deadline", Brand.Ink)
                    days == 0L -> Triple("Closes", "Today", Brand.Danger)
                    else -> Triple("Closes in", if (days == 1L) "1 day" else "$days days", if (days <= 5) Brand.Danger else Brand.Warning)
                }
                Text(label, fontSize = 12.sp, color = Brand.Body)
                Text(value, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = color, maxLines = 1)
                Dates.formatShort(j.applicationDeadline)?.let { Text(it, fontSize = 11.sp, color = Brand.Muted) }
            }
            val btn = Modifier.weight(2f)
            when {
                application != null -> {
                    val label = Applications.label(application.status)
                    Button(
                        onClick = { nav.navigate(Routes.application(application.id)) },
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Brand.Success, contentColor = Color.White),
                        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        modifier = btn.height(54.dp),
                    ) {
                        Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (label.equals("Applied", ignoreCase = true)) "Applied" else "Applied · $label",
                            fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                isOpen && profile != null && reasons.isNotEmpty() -> PrimaryButton("Not eligible", onClick = {}, modifier = btn, enabled = false)
                isOpen -> PrimaryButton("Apply now", onClick = onApply, modifier = btn, trailing = Icons.AutoMirrored.Outlined.ArrowForward)
                else -> PrimaryButton("Applications closed", onClick = {}, modifier = btn, enabled = false)
            }
        }
    }
}

@Composable
private fun OpenToChip(text: String, highlight: Boolean) {
    Text(
        text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (highlight) Brand.PrimaryDark else Brand.Slate700,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (highlight) Brand.PrimarySoft else Brand.Slate100)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun EligibilityCard(j: Job, profile: StudentProfile?, reasons: List<String>) {
    val ok = profile != null && reasons.isEmpty()
    val unknown = profile == null
    // (background, border, tile, title, rows)
    val bg = when { ok -> Brand.SuccessSoft; unknown -> Brand.WarningWash; else -> Brand.DangerSoft }
    val line = when { ok -> Brand.SuccessLine; unknown -> Brand.WarningLine; else -> Brand.DangerLine }
    val tile = when { ok -> Brand.Success; unknown -> Brand.Warning; else -> Brand.Danger }
    val title = when { ok -> Brand.SuccessDeep; unknown -> Brand.WarningDeep; else -> Color(0xFF7F1D1D) }
    val body = when { ok -> Brand.SuccessText; unknown -> Brand.WarningText; else -> Brand.Danger }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(bg).border(1.dp, line, RoundedCornerShape(22.dp)).padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(
                when { ok -> Icons.Outlined.Check; unknown -> Icons.Outlined.Info; else -> Icons.Outlined.Close },
                tile, Color.White, 36.dp,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                when { ok -> "You're eligible"; unknown -> "Check your eligibility"; else -> "You may not be eligible" },
                fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = title,
            )
        }
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EligibilityRow(j.minCgpa?.let { "CGPA ${trimNumber(it)} or above" } ?: "Any CGPA",
                profile?.cgpa?.let { "You: ${trimNumber(it)}" } ?: if (unknown) null else "You: —", body)
            EligibilityRow(if (j.backlogsAllowed == true) "Backlogs allowed" else "No active backlogs",
                profile?.let { "You: ${it.activeBacklogs ?: 0}" }, body)
            j.graduationYear?.let { y -> EligibilityRow("$y graduating batch", profile?.batch?.let { "You: $it" }, body) }
            EligibilityRow("Department", if (j.eligibleDepartments.isEmpty()) "All departments" else profile?.departmentCode?.let { "You: $it" }, body)
        }
        if (!ok && reasons.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            reasons.forEach { Text("• $it", fontSize = 13.sp, lineHeight = 19.sp, color = body, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun EligibilityRow(label: String, value: String?, color: Color) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, fontSize = 13.sp, color = color, modifier = Modifier.weight(1f))
        if (value != null) Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color, textAlign = TextAlign.End)
    }
}

@Composable
private fun Accordion(title: String, initiallyOpen: Boolean = false, first: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(initiallyOpen) }
    Column(Modifier.fillMaxWidth()) {
        if (!first) HorizontalDivider(color = Brand.Divider, thickness = 1.dp)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button) { open = !open }
                .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Brand.Ink, modifier = Modifier.weight(1f))
            Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = Brand.Muted)
        }
        AnimatedVisibility(open) { Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), content = content) }
    }
}

@Composable
private fun Bullets(items: List<String>) {
    items.forEach {
        Row(Modifier.padding(vertical = 3.dp)) {
            Text("•", color = Brand.Primary, fontWeight = FontWeight.Bold, modifier = Modifier.width(14.dp))
            Text(it, fontSize = 14.sp, lineHeight = 21.sp, color = Brand.Slate700)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApplySheet(
    job: Job, profile: StudentProfile?, profileFailed: Boolean, onDismiss: () -> Unit,
    onApplied: (JobApplication) -> Unit, onAlreadyApplied: () -> Unit, nav: NavHostController,
) {
    val api = StudentApp.instance.api
    val scope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(1) }
    var cover by rememberSaveable { mutableStateOf("") }
    var consent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var resume by remember { mutableStateOf<ResumeInfo?>(null) }
    var resumeLoaded by remember { mutableStateOf(false) }
    val reasons = Eligibility.reasons(job.minCgpa, job.backlogsAllowed, job.graduationYear, job.eligibleDepartments, profile)
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val company = job.company?.name

    LaunchedEffect(step) {
        if (step == 2 && !resumeLoaded && profile?.id != null) {
            resume = runCatching { api.resume(profile.id) }.getOrNull()
            resumeLoaded = true
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() }, sheetState = sheet, containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), dragHandle = { SheetHandle() },
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp).verticalScroll(rememberScrollState())) {
            // Header: logo, "Apply to <company>", role · CTC, close.
            Row(verticalAlignment = Alignment.CenterVertically) {
                CompanyLogo(company, job.company?.logoUrl, job.company?.logoColor, 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (company != null) "Apply to $company" else "Apply", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(job.jobRole, Jobs.ctcShort(job.toSummary()).takeIf { it != "CTC TBD" }).joinToString(" · "),
                        fontSize = 13.sp, color = Brand.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SquareIconButton(Icons.Outlined.Close, "Close", { if (!busy) onDismiss() }, bg = Brand.Slate100, tint = Brand.Slate700)
            }
            Spacer(Modifier.height(14.dp))
            // Two steps: review profile, then confirm & submit.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(2) { i ->
                    Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (i < step) Brand.Primary else Brand.Line))
                }
            }
            Text("Step $step of 2 · " + if (step == 1) "Review profile" else "Confirm & submit",
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Brand.Muted, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(16.dp))

            if (step == 1) {
                if (profile == null && profileFailed) {
                    Banner("Your profile could not be loaded.", "You can still apply; the placement cell will use your profile on file.", Brand.Warning, Brand.WarningSoft, Icons.Outlined.Info)
                } else {
                    Text("Profile sent with this application", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Brand.Slate700)
                    Spacer(Modifier.height(8.dp))
                    AppCard(border = Brand.Line, radius = 18.dp, padding = 14.dp) {
                        KeyValueRow("Name", profile?.fullName)
                        KeyValueRow("Register No", profile?.rollNo)
                        KeyValueRow("CGPA", profile?.cgpa?.let { trimNumber(it) })
                        KeyValueRow("Department", profile?.departmentCode ?: profile?.department)
                        KeyValueRow("Batch", profile?.batch)
                        KeyValueRow("Email", profile?.email)
                    }
                    Spacer(Modifier.height(12.dp))
                    if (reasons.isEmpty()) {
                        Banner("Your profile meets the stated criteria for this drive.", null, Brand.Success, Brand.SuccessSoft, Icons.Outlined.CheckCircle)
                    } else {
                        Banner("You may not be eligible:", reasons.joinToString("\n") { "• $it" } + "\nIf your details are wrong, contact the placement cell.",
                            Brand.Warning, Brand.WarningSoft, Icons.Outlined.Info)
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton("Cancel", onClick = onDismiss, modifier = Modifier.weight(1f), tone = ButtonTone.SOFT)
                    PrimaryButton("Next", onClick = { step = 2 }, modifier = Modifier.weight(2f), trailing = Icons.AutoMirrored.Outlined.ArrowForward)
                }
            } else {
                Text("Resume sent with this application", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Brand.Slate700)
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).border(1.dp, Brand.Line, RoundedCornerShape(18.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when {
                        !resumeLoaded && profile?.id != null -> LinearProgressIndicator(Modifier.weight(1f).padding(vertical = 20.dp), color = Brand.Primary, trackColor = Brand.Track)
                        resume != null -> {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFFEE2E2)), contentAlignment = Alignment.Center) {
                                Text(
                                    resume?.fileName?.substringAfterLast('.', "")?.takeIf { it.length in 2..4 }?.uppercase() ?: "DOC",
                                    color = Brand.Danger, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(resume?.fileName ?: "Resume", fontWeight = FontWeight.Bold, color = Brand.Ink, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val size = formatBytes(resume?.fileSize)
                                if (size.isNotEmpty()) Text(size, fontSize = 12.sp, color = Brand.Muted)
                            }
                        }
                        else -> {
                            IconTile(Icons.Outlined.Description, Brand.Slate100, Brand.Muted, 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Text("No verified resume yet. Recruiters will see your resume once your advisor approves it.",
                                fontSize = 13.sp, lineHeight = 19.sp, color = Brand.Body, modifier = Modifier.weight(1f))
                        }
                    }
                    TextButton(onClick = { onDismiss(); nav.goTab(Routes.PROFILE) }, modifier = Modifier.heightIn(min = 44.dp)) {
                        Text(if (resume != null) "Change" else "Add", fontWeight = FontWeight.Bold, color = Brand.Primary, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row {
                    Text("Cover note ", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Brand.Slate700)
                    Text("(optional)", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Brand.Muted)
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = cover, onValueChange = { cover = it.take(4000) },
                    placeholder = { Text("Why are you a good fit for this role?", color = Brand.Faint) },
                    minLines = 3, shape = RoundedCornerShape(16.dp), colors = fieldColors(),
                    supportingText = { Text("${cover.length} / 4000", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End) },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Cover note (optional)" },
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.PrimaryWash)
                        .clickable(role = Role.Checkbox) { consent = !consent }.padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Checkbox(checked = consent, onCheckedChange = { consent = it }, colors = CheckboxDefaults.colors(checkedColor = Brand.Primary))
                    Text("I confirm that all information in my profile is accurate and I meet the eligibility requirements for this position.",
                        fontSize = 13.sp, lineHeight = 19.sp, color = Brand.Slate700, modifier = Modifier.padding(top = 12.dp, end = 10.dp, bottom = 10.dp))
                }
                if (error != null) { Spacer(Modifier.height(12.dp)); ErrorBanner(error!!) }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton("Back", onClick = { step = 1 }, enabled = !busy, modifier = Modifier.weight(1f), tone = ButtonTone.SOFT, height = 56.dp)
                    PrimaryButton(
                        "Submit application",
                        onClick = {
                            busy = true; error = null
                            scope.launch {
                                try {
                                    val a = api.apply(ApplyRequest(job.id, cover.trim().ifEmpty { null }, resume?.resumeUrl ?: profile?.resumeUrl, true))
                                    Toasts.success("Application submitted for ${job.jobRole} at ${job.company?.name ?: "the company"}!")
                                    com.gces.placement.student.core.AppEvents.emit(com.gces.placement.student.core.AppEvent.NotificationsChanged)
                                    onApplied(a)
                                } catch (e: ApiException) {
                                    if (e.status == 409) {
                                        Toasts.info(e.message)
                                        onAlreadyApplied()
                                    } else {
                                        error = e.message.ifBlank { "Could not submit your application. Please try again." }
                                    }
                                } finally { busy = false }
                            }
                        },
                        enabled = consent, busy = busy, modifier = Modifier.weight(2f), height = 56.dp,
                    )
                }
                Text("You can withdraw any time before a final decision.", fontSize = 12.sp, color = Brand.Muted, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
            }
        }
    }
}
