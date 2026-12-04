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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.gces.placement.student.BuildConfig
import com.gces.placement.student.StudentApp
import com.gces.placement.student.core.*
import com.gces.placement.student.data.*
import com.gces.placement.student.ui.InnerTopBar
import com.gces.placement.student.ui.Routes
import com.gces.placement.student.ui.components.*
import com.gces.placement.student.ui.goTab
import com.gces.placement.student.ui.openLink
import com.gces.placement.student.ui.theme.Brand
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Last loaded drives, shown instantly while refreshing (the web keeps the same in-memory cache). */
private object JobsCache {
    var jobs: List<JobSummary>? = null
    var appliedJobIds: Set<Long> = emptySet()
}

// ------------------------------------------------------------------ dashboard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(nav: NavHostController) {
    val api = StudentApp.instance.api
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

    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { scope.launch { refreshing = true; load(); refreshing = false } }) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            HeroCard(profile)
            Spacer(Modifier.height(14.dp))

            val s = apps?.let { Applications.summarize(it) }
            val v = { n: Int? -> when { appsLoading -> "…"; appsError -> "—"; else -> "${n ?: 0}" } }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Applied", v(s?.total), Modifier.weight(1f)) { nav.openLink(Routes.applications("ALL")) }
                StatTile("In progress", v(s?.inProgress), Modifier.weight(1f), Brand.Warning) { nav.openLink(Routes.applications("IN_PROGRESS")) }
                StatTile("Offers", v(s?.offers), Modifier.weight(1f), Brand.Success) { nav.openLink(Routes.applications("OFFERS")) }
            }
            Spacer(Modifier.height(14.dp))

            VerificationBanner(draft) { target -> if (target == "profile") nav.goTab(Routes.PROFILE) else nav.navigate(Routes.verification()) }
            Spacer(Modifier.height(8.dp))

            SectionTitle("Open drives for you", action = "See all ${summary?.activeJobsCount ?: ""}".trim(), onAction = { nav.goTab(Routes.JOBS) })
            when {
                jobs == null && !jobsError -> LoadingBox()
                jobsError && jobs == null -> MessageState("Could not load job drives", icon = Icons.Outlined.WorkOff, error = true,
                    action = "Retry", onAction = { scope.launch { runCatching { api.jobsPage(0, 6) }.onSuccess { jobs = it.content; jobsError = false } } })
                jobs.isNullOrEmpty() -> MessageState("No active job drives yet", icon = Icons.Outlined.Work)
                else -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    jobs!!.take(6).forEach { j -> DriveMiniCard(j, profile) { nav.navigate(Routes.job(j.id)) } }
                }
            }

            Spacer(Modifier.height(8.dp))
            SectionTitle("Track applications", action = if ((apps?.size ?: 0) > 0) "View all" else null, onAction = { nav.openLink(Routes.applications("ALL")) })
            when {
                appsLoading && apps == null -> LoadingBox()
                appsError -> MessageState("Unable to load applications", icon = Icons.Outlined.ErrorOutline, error = true,
                    action = "Retry", onAction = { scope.launch { loadApps() } })
                apps.isNullOrEmpty() -> MessageState("No applications yet", icon = Icons.Outlined.Assignment,
                    action = "Explore Drives", onAction = { nav.goTab(Routes.JOBS) })
                else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    apps!!.take(3).forEach { a -> TrackCard(a) { nav.navigate(Routes.application(a.id)) } }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun HeroCard(p: StudentProfile?) {
    val placed = p?.placementStatus == "PLACED"
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(if (placed) listOf(Color(0xFF065F46), Brand.Success) else listOf(Brand.PrimaryDark, Brand.Primary)))
            .padding(18.dp)
    ) {
        if (placed) {
            Pill("Placed", Color.White, Color.White.copy(alpha = 0.2f), icon = Icons.Outlined.EmojiEvents)
            Spacer(Modifier.height(8.dp))
            Dates.format(p?.placedOn)?.let { Text("Recorded $it", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp) }
            Text(p?.placedCompany?.name ?: "Offer Recorded", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Ctc.format(p?.placedCtc)?.let { Text(it, color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp) }
            Spacer(Modifier.height(6.dp))
            Text("You can still apply to other drives you're eligible for.", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
        } else {
            Text("Placement Ready", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("CGPA ${p?.cgpa?.let { trimNumber(it) } ?: "—"}", Color.White, Color.White.copy(alpha = 0.18f))
                p?.semester?.let { Pill("Sem $it", Color.White, Color.White.copy(alpha = 0.18f)) }
            }
            Spacer(Modifier.height(8.dp))
            Text(listOfNotNull(p?.degree, p?.department).joinToString(" · ").ifEmpty { " " }, color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            val pct = (p?.profileCompletionPercent ?: 0).coerceIn(0, 100)
            Row(Modifier.fillMaxWidth()) {
                Text("Profile completion", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text("$pct%", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { pct / 100f }, color = Color.White, trackColor = Color.White.copy(alpha = 0.25f),
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            )
        }
    }
}

@Composable
private fun VerificationBanner(draft: DraftResponse?, onOpen: (String) -> Unit) {
    val status = when {
        draft?.status == "PENDING" -> "PENDING"
        draft?.profileVerificationStatus != null -> draft.profileVerificationStatus
        else -> "NOT_SUBMITTED"
    }
    val (title, sub, colors) = when (status) {
        "PENDING" -> Triple("Profile under review", "Personal details · sent to your advisor", Brand.Warning to Brand.WarningSoft)
        "REJECTED" -> Triple("Advisor requested changes", "Review feedback, edit profile & resubmit", Brand.Danger to Brand.DangerSoft)
        "VERIFIED" -> Triple("Profile verified", "Approved by your faculty advisor", Brand.Success to Brand.SuccessSoft)
        else -> Triple("Verify your profile", "Complete & submit details for advisor review", Brand.Primary to Brand.PrimarySoft)
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.second)
            .clickable { onOpen(if (status == "NOT_SUBMITTED") "profile" else "verification") }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.VerifiedUser, null, tint = colors.first)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.first, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(sub, color = colors.first.copy(alpha = 0.85f), fontSize = 12.sp)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = colors.first)
    }
}

@Composable
private fun DriveMiniCard(j: JobSummary, profile: StudentProfile?, onClick: () -> Unit) {
    Column(
        Modifier.width(220.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).border(1.dp, Brand.Line, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CompanyLogo(Jobs.companyName(j), j.company?.logoUrl, j.company?.logoColor, 40.dp)
            Spacer(Modifier.weight(1f))
            Jobs.daysLeftBadge(j.applicationDeadline)?.let { badge ->
                val d = Dates.daysUntil(j.applicationDeadline) ?: 99
                InfoChip(badge, highlight = d in 0..20)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(j.jobRole ?: "Role", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Brand.Ink)
        Text(Jobs.companyName(j), fontSize = 13.sp, color = Brand.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            InfoChip(Jobs.ctcShort(j))
            val chip = Eligibility.chip(j.minCgpa, profile?.cgpa)
            if (chip == "Eligible") Pill(chip, Brand.Success, Brand.SuccessSoft) else InfoChip(chip)
        }
    }
}

@Composable
private fun TrackCard(a: JobApplication, onClick: () -> Unit) {
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CompanyLogo(a.job?.let { Jobs.companyName(it) }, a.job?.company?.logoUrl, a.job?.company?.logoColor, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.job?.jobRole ?: "Role", fontWeight = FontWeight.SemiBold, color = Brand.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(a.job?.let { Jobs.companyName(it) } ?: "", fontSize = 13.sp, color = Brand.Body)
            }
            ApplicationStatusPill(a.status, dashboard = true)
        }
        Spacer(Modifier.height(12.dp))
        if (a.status == "REJECTED" || a.status == "WITHDRAWN") {
            Text("Applied ${Dates.format(a.appliedOn) ?: ""} · Tap to view timeline", fontSize = 12.sp, color = Brand.Muted)
        } else {
            ApplicationProgress(a.status, showLabels = false)
            Spacer(Modifier.height(6.dp))
            val step = Applications.step(a.status).coerceAtLeast(0)
            val next = Applications.PIPELINE_LABELS.getOrNull(step + 1)
            Text(
                "Step ${step + 1} of 5 · " + if (a.status == "SELECTED" || next == null) "Completed" else "Next: $next",
                fontSize = 12.sp, color = Brand.Muted,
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
                val list = j.await()
                jobs = list; JobsCache.jobs = list
                a.await()?.let { apps -> applied = apps.mapNotNull { it.job?.id }.toSet(); JobsCache.appliedJobIds = applied }
            }
        } catch (e: ApiException) {
            if (jobs == null) error = true else Toasts.error(e.message)
        }
        loading = false
    }
    LaunchedEffect(Unit) { load() }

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

    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { scope.launch { refreshing = true; load(); refreshing = false } }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it; page = 0 }, singleLine = true,
                    placeholder = { Text("Search company, role, or location...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = {
                        BadgedBox(badge = { if (filters.count > 0) Badge { Text("${filters.count}") } }) {
                            IconButton(onClick = { showFilters = true }) { Icon(Icons.Outlined.Tune, "Filters") }
                        }
                    },
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Color.White, focusedContainerColor = Color.White),
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("All", "Open", "Closing soon", "Internships").forEach { c ->
                        FilterChip(selected = quick == c, onClick = { quick = c; page = 0 }, label = { Text(c) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Brand.Primary, selectedLabelColor = Color.White, containerColor = Color.White))
                    }
                }
                if (!loading && !error) {
                    Spacer(Modifier.height(6.dp))
                    Text("${filtered.size} drives found", style = MaterialTheme.typography.bodySmall)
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
                        JobCard(j, j.id in applied,
                            onOpen = { nav.navigate(Routes.job(j.id)) },
                            onApplied = { nav.openLink(Routes.applications("ALL")) })
                    }
                    item {
                        val from = page * pageSize + 1
                        val to = minOf(filtered.size, (page + 1) * pageSize)
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Showing $from–$to of ${filtered.size}", style = MaterialTheme.typography.bodySmall)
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
private fun Pager(page: Int, pages: Int, onPage: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onPage(page - 1) }, enabled = page > 0) { Icon(Icons.Outlined.ChevronLeft, "Previous") }
        val start = (page - 2).coerceIn(0, maxOf(0, pages - 5))
        (start until minOf(pages, start + 5)).forEach { p ->
            val sel = p == page
            Box(
                Modifier.padding(2.dp).size(34.dp).clip(RoundedCornerShape(10.dp)).background(if (sel) Brand.Primary else Color.White)
                    .border(1.dp, if (sel) Brand.Primary else Brand.Line, RoundedCornerShape(10.dp)).clickable { onPage(p) },
                contentAlignment = Alignment.Center,
            ) { Text("${p + 1}", color = if (sel) Color.White else Brand.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        }
        IconButton(onClick = { onPage(page + 1) }, enabled = page < pages - 1) { Icon(Icons.Outlined.ChevronRight, "Next") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FiltersSheet(initial: JobFilters, onApply: (JobFilters) -> Unit, onDismiss: () -> Unit) {
    var f by remember { mutableStateOf(initial) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color.White) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text("Filters", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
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
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { f = JobFilters(); onApply(f) }, modifier = Modifier.weight(1f)) { Text("Clear") }
                Button(onClick = { onApply(f) }, modifier = Modifier.weight(1f)) { Text("Apply") }
            }
        }
    }
}

@Composable
private fun JobCard(j: JobSummary, applied: Boolean, onOpen: () -> Unit, onApplied: () -> Unit) {
    AppCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CompanyLogo(Jobs.companyName(j), j.company?.logoUrl, j.company?.logoColor)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(j.jobRole ?: "Role", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Brand.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(Jobs.companyName(j), fontSize = 13.sp, color = Brand.Body)
                Text(j.location?.takeIf { it.isNotBlank() } ?: "Location Not Specified", fontSize = 12.sp, color = Brand.Muted)
            }
            Column(horizontalAlignment = Alignment.End) {
                JobStatusPill(Jobs.statusLabel(j))
                if (applied) { Spacer(Modifier.height(4.dp)); Pill("Applied", Brand.Success, Brand.SuccessSoft, icon = Icons.Outlined.Check) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            InfoChip(Jobs.ctc(j), Icons.Outlined.Payments)
            InfoChip("CGPA ${j.minCgpa?.let { "${trimNumber(it)}+" } ?: "Not Specified"}", Icons.Outlined.School)
            InfoChip(Dates.format(j.applicationDeadline) ?: "No Deadline", Icons.Outlined.Event)
            InfoChip(Jobs.typeLabel(j.jobType), Icons.Outlined.BusinessCenter)
        }
        Spacer(Modifier.height(8.dp))
        val info = Jobs.closingInfo(j)
        val days = Dates.daysUntil(j.applicationDeadline)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(info, fontSize = 12.sp, color = if (days != null && days in 0..5) Brand.Warning else Brand.Muted,
                fontWeight = if (days != null && days in 0..5) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f))
            if (applied) OutlinedButton(onClick = onApplied) { Text("View application") }
            else Button(onClick = onOpen) { Text("Apply Now") }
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

    Column(Modifier.fillMaxSize()) {
        InnerTopBar("Job Details", onBack = { nav.popBackStack() }) {
            val j = job
            if (j != null) {
                IconButton(onClick = {
                    val url = "https://${BuildConfig.WEB_HOST}/student/jobs/${j.id}"
                    val text = "${j.jobRole} at ${j.company?.name ?: ""} — $url"
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share job"))
                }) { Icon(Icons.Outlined.Share, "Share") }
                IconButton(onClick = {
                    val added = app.prefs.toggleBookmark(j.id)
                    val company = j.company?.name ?: "this company"
                    if (added) Toasts.success("Job drive at $company saved to bookmarks!") else Toasts.info("Job drive at $company removed from bookmarks.")
                }) {
                    Icon(if (j.id in bookmarks) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, "Bookmark", tint = if (j.id in bookmarks) Brand.Primary else Brand.Ink)
                }
            }
        }
        when {
            notAvailable -> {
                val a = application
                Column(Modifier.padding(16.dp)) {
                    MessageState("This drive is no longer available", "It has closed or was removed by the placement cell.",
                        icon = Icons.Outlined.EventBusy,
                        action = if (a != null) "View my application" else "Back to job drives",
                        onAction = { if (a != null) nav.navigate(Routes.application(a.id)) else nav.goTab(Routes.JOBS) })
                }
            }
            error != null -> MessageState("Could not load this drive", error, icon = Icons.Outlined.ErrorOutline, error = true,
                action = "Try Again", onAction = { scope.launch { load() } })
            job == null -> LoadingBox("Loading job details…")
            else -> JobDetailContent(job!!, profile, application, nav, Modifier.weight(1f)) { showApply = true }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JobDetailContent(j: Job, profile: StudentProfile?, application: JobApplication?, nav: NavHostController, modifier: Modifier, onApply: () -> Unit) {
    val reasons = Eligibility.reasons(j.minCgpa, j.backlogsAllowed, j.graduationYear, j.eligibleDepartments, j.eligibleDegrees, profile)
    val isOpen = Jobs.isOpen(j.status, j.expired)
    Column(modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CompanyLogo(j.company?.name, j.company?.logoUrl, j.company?.logoColor, 56.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(j.jobRole ?: "Role", style = MaterialTheme.typography.titleLarge)
                        Text(j.company?.name ?: "", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    JobStatusPill(Jobs.statusLabel(j.toSummary()))
                    InfoChip(Jobs.typeLabel(j.jobType))
                    (Dates.format(j.postedDate) ?: Dates.format(j.createdAt))?.let { InfoChip("Posted $it") }
                }
            }
            Spacer(Modifier.height(12.dp))
            val stats = buildList {
                add(Triple(Icons.Outlined.Payments, "Package", Jobs.ctc(j.toSummary())))
                add(Triple(Icons.Outlined.Place, "Location", j.location?.takeIf { it.isNotBlank() } ?: "Location Not Specified"))
                add(Triple(Icons.Outlined.Event, "Apply by", Dates.format(j.applicationDeadline) ?: "No Deadline"))
                add(Triple(Icons.Outlined.School, "Min. CGPA", j.minCgpa?.let { trimNumber(it) } ?: "Not Specified"))
                j.vacancies?.takeIf { it > 0 }?.let { add(Triple(Icons.Outlined.Groups, "Vacancies", "$it positions")) }
                add(Triple(Icons.Outlined.Gavel, "Bond", j.bond?.takeIf { it.isNotBlank() } ?: "None"))
            }
            stats.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                    row.forEach { (icon, label, value) ->
                        Row(
                            Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.White).border(1.dp, Brand.Line, RoundedCornerShape(14.dp)).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(icon, null, tint = Brand.Primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(label, fontSize = 11.sp, color = Brand.Muted)
                                Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Brand.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            // Eligibility
            val ok = profile != null && reasons.isEmpty()
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.Info, null, tint = if (ok) Brand.Success else Brand.Warning)
                    Spacer(Modifier.width(8.dp))
                    Text(if (ok) "You're eligible" else "Check your eligibility", style = MaterialTheme.typography.titleSmall)
                }
                if (!ok && reasons.isNotEmpty()) Text(reasons.first(), fontSize = 13.sp, color = Brand.Warning, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(8.dp))
                KeyValueRow("CGPA required", "${j.minCgpa?.let { trimNumber(it) } ?: "Any"} · You: ${profile?.cgpa?.let { trimNumber(it) } ?: "—"}")
                KeyValueRow("Backlogs", if (j.backlogsAllowed == true) "Backlogs allowed" else "No active backlogs")
                KeyValueRow("Dept", j.eligibleDepartments.joinToString(", ").ifEmpty { "All departments" })
            }
            Spacer(Modifier.height(12.dp))
            if (j.eligibleDepartments.isNotEmpty() || j.eligibleDegrees.isNotEmpty()) {
                Text("Open to", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (j.eligibleDepartments + j.eligibleDegrees).forEach { Pill(it, Brand.PrimaryDark, Brand.PrimarySoft) }
                }
                Spacer(Modifier.height(12.dp))
            }

            Accordion("Job description", true) {
                Text(j.jobDescription?.takeIf { it.isNotBlank() } ?: "The placement cell has not added a description for this drive yet.", style = MaterialTheme.typography.bodyMedium)
            }
            if (!j.company?.about.isNullOrBlank() || !j.company?.website.isNullOrBlank()) {
                Accordion("About ${j.company?.name ?: "the company"}") {
                    j.company?.about?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    j.company?.website?.takeIf { it.isNotBlank() }?.let { site ->
                        val ctx = LocalContext.current
                        TextButton(onClick = { runCatching { Files.openExternal(ctx, if (site.startsWith("http")) site else "https://$site") } }) { Text(site) }
                    }
                }
            }
            if (j.requirements.isNotEmpty()) Accordion("Eligibility & requirements") { Bullets(j.requirements) }
            if (j.responsibilities.isNotEmpty()) Accordion("Key responsibilities") { Bullets(j.responsibilities) }
            if (j.skills.isNotEmpty()) Accordion("Skills required") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    j.skills.forEach { Pill(it, Brand.PrimaryDark, Brand.PrimarySoft) }
                }
            }
            Accordion("Selection process") {
                if (j.selectionRounds.isEmpty()) Text("Selection details will be shared by the placement cell.", style = MaterialTheme.typography.bodyMedium)
                j.selectionRounds.sortedBy { it.roundNumber ?: 0 }.forEach { r ->
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(28.dp).clip(RoundedCornerShape(14.dp)).background(Brand.PrimarySoft), contentAlignment = Alignment.Center) {
                            Text("${r.roundNumber ?: ""}", color = Brand.Primary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(r.roundName ?: "Round", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Brand.Ink)
                            Text(listOfNotNull(r.roundMode?.let { ProfileDraft.enumLabel(it) }, Dates.format(r.scheduledOn)).joinToString(" · "), fontSize = 12.sp, color = Brand.Muted)
                        }
                    }
                }
            }
            if (j.perks.isNotEmpty()) Accordion("Perks & benefits") { Bullets(j.perks) }
            Spacer(Modifier.height(16.dp))
        }

        // Bottom bar
        Surface(color = Color.White, shadowElevation = 8.dp) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val days = Dates.daysUntil(j.applicationDeadline)
                Column(Modifier.weight(1f)) {
                    if (days != null && days >= 0) {
                        Text(if (days == 0L) "Closes today" else "Closes in $days days", fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                            color = if (days <= 5) Brand.Danger else Brand.Ink)
                    } else Text("Application deadline", fontSize = 12.sp, color = Brand.Muted)
                    Text(Dates.format(j.applicationDeadline) ?: "No Deadline", fontSize = 12.sp, color = Brand.Muted)
                }
                when {
                    application != null -> Button(onClick = { nav.navigate(Routes.application(application.id)) },
                        colors = ButtonDefaults.buttonColors(containerColor = Brand.Success)) {
                        val label = Applications.label(application.status)
                        Text(if (label.equals("Applied", ignoreCase = true)) "Applied" else "Applied · $label")
                    }
                    isOpen && profile != null && reasons.isNotEmpty() -> Button(onClick = {}, enabled = false) { Text("Not eligible") }
                    isOpen -> Button(onClick = onApply) { Text("Apply now") }
                    else -> Button(onClick = {}, enabled = false) { Text("Applications closed") }
                }
            }
        }
    }
}

@Composable
private fun Accordion(title: String, initiallyOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(initiallyOpen) }
    Column(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(14.dp)).background(Color.White)
            .border(1.dp, Brand.Line, RoundedCornerShape(14.dp))
    ) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = Brand.Muted)
        }
        AnimatedVisibility(open) { Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), content = content) }
    }
}

@Composable
private fun Bullets(items: List<String>) {
    items.forEach {
        Row(Modifier.padding(vertical = 3.dp)) {
            Text("•", color = Brand.Primary, modifier = Modifier.width(14.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium)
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
    val reasons = Eligibility.reasons(job.minCgpa, job.backlogsAllowed, job.graduationYear, job.eligibleDepartments, job.eligibleDegrees, profile)
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(step) {
        if (step == 2 && !resumeLoaded && profile?.id != null) {
            resume = runCatching { api.resume(profile.id) }.getOrNull()
            resumeLoaded = true
        }
    }

    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, sheetState = sheet, containerColor = Color.White) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text(if (step == 1) "Review Profile" else "Confirm & Submit", style = MaterialTheme.typography.titleLarge)
            Text("Step $step of 2 · ${job.jobRole} at ${job.company?.name ?: ""}", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            if (step == 1) {
                if (profile == null && profileFailed) {
                    Banner("Your profile could not be loaded.", "You can still apply; the placement cell will use your profile on file.", Brand.Warning, Brand.WarningSoft, Icons.Outlined.Info)
                } else {
                    AppCard {
                        KeyValueRow("Name", profile?.fullName)
                        KeyValueRow("Register No", profile?.rollNo)
                        KeyValueRow("CGPA", profile?.cgpa?.let { trimNumber(it) })
                        KeyValueRow("Department", profile?.departmentCode ?: profile?.department)
                        KeyValueRow("Degree", profile?.degree)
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
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                    Button(onClick = { step = 2 }, modifier = Modifier.weight(1f)) { Text("Next") }
                }
            } else {
                Text("Resume", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                AppCard {
                    when {
                        !resumeLoaded && profile?.id != null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        resume != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Description, null, tint = Brand.Primary)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(resume?.fileName ?: "Resume", fontWeight = FontWeight.SemiBold, color = Brand.Ink, fontSize = 14.sp)
                                Text(formatBytes(resume?.fileSize), fontSize = 12.sp, color = Brand.Muted)
                            }
                        }
                        else -> Text("No verified resume yet. Recruiters will see your resume once your advisor approves it.", style = MaterialTheme.typography.bodyMedium)
                    }
                    TextButton(onClick = { onDismiss(); nav.goTab(Routes.PROFILE) }) { Text(if (resume != null) "Update resume in My Profile" else "Add resume in My Profile") }
                }
                Spacer(Modifier.height(12.dp))
                Field(cover, { cover = it }, "Cover note (optional)", singleLine = false, minLines = 4, maxLength = 4000)
                Row(Modifier.fillMaxWidth().clickable { consent = !consent }, verticalAlignment = Alignment.Top) {
                    Checkbox(checked = consent, onCheckedChange = { consent = it })
                    Text("I confirm that all information in my profile is accurate and I meet the eligibility requirements for this position.",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
                }
                if (error != null) { Spacer(Modifier.height(8.dp)); ErrorBanner(error!!) }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { step = 1 }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Back") }
                    Button(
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
                        enabled = consent && !busy, modifier = Modifier.weight(1f),
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp) else Text("Submit")
                    }
                }
            }
        }
    }
}
