package com.gces.placement.student.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.gces.placement.student.StudentApp
import com.gces.placement.student.core.*
import com.gces.placement.student.core.ProfileDraft.list
import com.gces.placement.student.core.ProfileDraft.str
import com.gces.placement.student.core.ProfileDraft.withList
import com.gces.placement.student.data.*
import com.gces.placement.student.ui.InnerTopBar
import com.gces.placement.student.ui.Routes
import com.gces.placement.student.ui.components.*
import com.gces.placement.student.ui.goTab
import com.gces.placement.student.ui.theme.Brand
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// ------------------------------------------------------------------ add project (full form)

private val TECH_SUGGESTIONS = listOf(
    "React", "Node.js", "Python", "Java", "Spring Boot", "Kotlin", "Android", "Flutter", "JavaScript",
    "TypeScript", "MongoDB", "MySQL", "PostgreSQL", "Firebase", "Django", "Machine Learning", "TensorFlow", "AWS",
)

@Composable
fun AddProjectScreen(nav: NavHostController) {
    val api = StudentApp.instance.api
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf<DraftResponse?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var tech by remember { mutableStateOf(listOf<String>()) }
    var liveUrl by rememberSaveable { mutableStateOf("") }
    var repoUrl by rememberSaveable { mutableStateOf("") }
    var media by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var formError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var done by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { runCatching { api.draft() }.onSuccess { draft = it }.onFailure { loadError = it.message } }

    Column(Modifier.fillMaxSize()) {
        InnerTopBar("Add Project", onBack = { nav.popBackStack() })
        val d = draft
        when {
            loadError != null -> MessageState("Failed to Load Profile", loadError, icon = Icons.Outlined.ErrorOutline, error = true,
                action = "Back to profile", onAction = { nav.popBackStack() })
            d == null -> LoadingBox()
            d.status == "PENDING" -> MessageState("Profile under review",
                "Your profile is waiting for verification. Withdraw the request on your profile page before adding projects.",
                icon = Icons.Outlined.HourglassTop, action = "Back to profile", onAction = { nav.popBackStack() })
            !ProfileDraft.isEditable(d.canEdit, d.status, d.lifecycleStatus) -> MessageState("Profile is read-only",
                "Your account cannot be edited right now. Contact the placement cell.", icon = Icons.Outlined.Lock,
                action = "Back to profile", onAction = { nav.popBackStack() })
            done -> Column(Modifier.padding(16.dp)) {
                MessageState("Project added to your draft", "Submit your draft so your faculty advisor can verify it.", icon = Icons.Outlined.CheckCircle,
                    action = "Submit for verification", onAction = {
                        scope.launch {
                            busy = true
                            try {
                                api.submitDraft(null)
                                Toasts.success("Submitted for verification. Your faculty advisor has been notified.")
                                AppEvents.emit(AppEvent.VerificationChanged)
                                nav.navigate(Routes.verification()) { popUpTo(Routes.PROFILE) }
                            } catch (e: ApiException) { Toasts.error(e.message) } finally { busy = false }
                        }
                    },
                    secondary = "Back to profile", onSecondary = { nav.popBackStack() })
            }
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).imePadding()) {
                formError?.let { ErrorBanner(it); Spacer(Modifier.height(10.dp)) }
                Field(title, { title = it; errors = errors - "title" }, "Project title *", error = errors["title"], maxLength = 150)
                Field(description, { description = it; errors = errors - "description" }, "Description *", error = errors["description"], singleLine = false, minLines = 4, maxLength = 2000)
                TagsField(tech, { tech = it; errors = errors - "techStack" }, "Tech stack *", errors["techStack"], TECH_SUGGESTIONS)
                Spacer(Modifier.height(8.dp))
                Field(liveUrl, { liveUrl = it; errors = errors - "liveUrl" }, "Live URL", error = errors["liveUrl"], placeholder = "https://")
                Field(repoUrl, { repoUrl = it; errors = errors - "repoUrl" }, "Repository URL", error = errors["repoUrl"], placeholder = "https://github.com/…")
                FileField("Media (screenshot or PDF)", media?.first, media?.second, "PROJECTS", Files.PROJECT_MEDIA,
                    onChange = { url, name -> media = url?.let { it to name } })
                Spacer(Modifier.height(16.dp))
                Button(onClick = {
                    val e = linkedMapOf<String, String>()
                    if (title.isBlank()) e["title"] = "Project title is required."
                    if (description.isBlank()) e["description"] = "A project description is required."
                    if (tech.isEmpty()) e["techStack"] = "Add at least one technology stack item."
                    if (!ProfileDraft.isHttpUrl(liveUrl)) e["liveUrl"] = "Please enter a valid URL starting with http:// or https://"
                    if (!ProfileDraft.isHttpUrl(repoUrl)) e["repoUrl"] = "Please enter a valid URL starting with http:// or https://"
                    errors = e
                    if (e.isNotEmpty()) return@Button
                    busy = true; formError = null
                    scope.launch {
                        try {
                            val fresh = api.draft()
                            val data = fresh.data ?: JsonObject(emptyMap())
                            val projects = data.list("projects")
                            when {
                                projects.any { it.str("title").trim().equals(title.trim(), ignoreCase = true) } -> formError = "You already have a project with this title."
                                projects.size >= ProfileDraft.MAX_ITEMS -> formError = "You can add at most ${ProfileDraft.MAX_ITEMS} entries to Projects Showcase."
                                else -> {
                                    val project = ProfileDraft.obj(
                                        "id" to null, "title" to title, "description" to description,
                                        "techStack" to JsonArray(tech.map { JsonPrimitive(it) }),
                                        "liveUrl" to liveUrl, "repoUrl" to repoUrl, "mediaUrl" to media?.first,
                                    )
                                    api.saveDraft(ProfileDraft.forServer(data.withList("projects", projects + project)))
                                    AppEvents.emit(AppEvent.VerificationChanged)
                                    done = true
                                }
                            }
                        } catch (ex: ApiException) {
                            formError = ex.message
                        } finally { busy = false }
                    }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp) else Text("Add project to draft")
                }
            }
        }
    }
}

// ------------------------------------------------------------------ verification status / history / detail

private fun historyBadge(status: String?): Triple<String, Color, Color> = when (status) {
    "PENDING" -> Triple("Pending", Brand.Warning, Brand.WarningSoft)
    "APPROVED" -> Triple("Approved", Brand.Success, Brand.SuccessSoft)
    "REJECTED" -> Triple("Returned", Brand.Danger, Brand.DangerSoft)
    "WITHDRAWN" -> Triple("Withdrawn", Brand.Muted, Brand.Slate100)
    "DISCARDED" -> Triple("Discarded", Brand.Muted, Brand.Slate100)
    else -> Triple(status ?: "—", Brand.Muted, Brand.Slate100)
}

@Composable
fun VerificationScreen(nav: NavHostController, detailId: Long?) {
    if (detailId != null) { VerificationDetail(nav, detailId); return }
    val api = StudentApp.instance.api
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf<DraftResponse?>(null) }
    var draftError by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf<List<VersionSummary>?>(null) }
    var historyError by remember { mutableStateOf(false) }
    var dept by remember { mutableStateOf<String?>(null) }
    var confirmWithdraw by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    suspend fun load() {
        draftError = null; historyError = false
        runCatching { api.draft() }.onSuccess { draft = it }.onFailure { draftError = it.message }
        runCatching { api.verifications() }.onSuccess { history = it }.onFailure { historyError = true }
        runCatching { api.profile() }.onSuccess { dept = it.departmentCode }
    }
    LaunchedEffect(Unit) { load() }

    Column(Modifier.fillMaxSize()) {
        InnerTopBar("Profile Verification", onBack = { nav.popBackStack() })
        val d = draft
        when {
            draftError != null && d == null -> MessageState("Could not load verification", draftError, icon = Icons.Outlined.ErrorOutline, error = true,
                action = "Try Again", onAction = { scope.launch { load() } })
            d == null -> LoadingBox()
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                val status = if (d.status == "PENDING") "PENDING" else d.profileVerificationStatus ?: "NOT_SUBMITTED"
                val (title, fg, bg) = when (status) {
                    "PENDING" -> Triple("Pending review", Brand.Warning, Brand.WarningSoft)
                    "REJECTED" -> Triple("Changes requested", Brand.Danger, Brand.DangerSoft)
                    "VERIFIED" -> Triple("Verified", Brand.Success, Brand.SuccessSoft)
                    else -> Triple("Not submitted", Brand.Muted, Brand.Slate100)
                }
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.VerifiedUser, null, tint = fg)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(title, style = MaterialTheme.typography.titleMedium, color = fg)
                            Dates.formatDateTime(d.submittedAt)?.let { Text("Submitted $it", style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    val step = when (status) { "PENDING" -> 1; "REJECTED", "VERIFIED" -> 2; else -> -1 }
                    Row(Modifier.fillMaxWidth()) {
                        listOf("Submitted", "With advisor${dept?.let { " ($it advisor)" } ?: ""}", "Decision").forEachIndexed { i, s ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(22.dp).clip(CircleShape).background(if (i <= step) fg else Brand.Line), contentAlignment = Alignment.Center) {
                                    if (i <= step) Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                                }
                                Text(s, fontSize = 11.sp, color = if (i <= step) Brand.Ink else Brand.Muted, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                    val sections = if (d.status == "PENDING" || d.changedSections.isNotEmpty()) d.changedSections else emptyList()
                    if (sections.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.Slate100).padding(12.dp)) {
                            Text("Sections in this request", style = MaterialTheme.typography.labelMedium)
                            Text(sections.joinToString(", ") { ProfileDraft.sectionLabel(it) }, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    val latestPending = history?.firstOrNull { it.status == "PENDING" } ?: history?.firstOrNull { it.status != "DRAFT" }
                    if (status == "PENDING") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { confirmWithdraw = true }, colors = ButtonDefaults.outlinedButtonColors(contentColor = Brand.Danger), modifier = Modifier.weight(1f)) { Text("Withdraw request") }
                            latestPending?.let { v -> Button(onClick = { nav.navigate(Routes.verification(v.id)) }, modifier = Modifier.weight(1f)) { Text("See my changes") } }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { nav.goTab(Routes.PROFILE) }, modifier = Modifier.weight(1f)) { Text(if (status == "REJECTED") "Fix in profile" else "Edit profile") }
                            latestPending?.let { v -> OutlinedButton(onClick = { nav.navigate(Routes.verification(v.id)) }, modifier = Modifier.weight(1f)) { Text("See my changes") } }
                        }
                    }
                }
                if (!d.reviewComment.isNullOrBlank() || d.sectionComments.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    AppCard {
                        Text("Advisor feedback", style = MaterialTheme.typography.titleSmall)
                        d.reviewComment?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)) }
                        d.sectionComments.forEach { (k, c) ->
                            Text("${ProfileDraft.sectionLabel(k)}: $c", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("History", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                val items = history?.filter { it.status != "DRAFT" }
                when {
                    historyError -> MessageState("Could not load verification history", icon = Icons.Outlined.ErrorOutline, error = true,
                        action = "Try Again", onAction = { scope.launch { load() } })
                    items == null -> LoadingBox()
                    items.isEmpty() -> Text("No verification requests yet.", style = MaterialTheme.typography.bodyMedium)
                    else -> items.forEach { v ->
                        val (label, bfg, bbg) = historyBadge(v.status)
                        AppCard(onClick = { nav.navigate(Routes.verification(v.id)) }, padding = 14.dp, modifier = Modifier.padding(bottom = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(v.changedSections.joinToString(", ") { ProfileDraft.sectionLabel(it) }.ifEmpty { "Request #${v.versionNumber ?: v.id}" },
                                        style = MaterialTheme.typography.titleSmall)
                                    Dates.formatDateTime(v.submittedAt)?.let { Text("Submitted $it", style = MaterialTheme.typography.bodySmall) }
                                    v.reviewerName?.let { Text("Reviewed by $it", style = MaterialTheme.typography.bodySmall) }
                                }
                                Pill(label, bfg, bbg)
                                Icon(Icons.Outlined.ChevronRight, null, tint = Brand.Muted)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (confirmWithdraw) {
        ConfirmDialog(
            title = "Withdraw verification request?",
            message = "Your advisor will no longer see this request. Your changes stay in a draft so you can edit and resubmit them.",
            confirm = "Withdraw", busy = busy, onDismiss = { confirmWithdraw = false },
            onConfirm = {
                busy = true
                scope.launch {
                    try {
                        api.withdrawDraft()
                        Toasts.success("Request withdrawn. You can edit your draft again.")
                        AppEvents.emit(AppEvent.VerificationChanged)
                        load()
                    } catch (e: ApiException) {
                        Toasts.error(e.message); load()
                    } finally { busy = false; confirmWithdraw = false }
                }
            },
        )
    }
}

@Composable
private fun VerificationDetail(nav: NavHostController, id: Long) {
    val api = StudentApp.instance.api
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var detail by remember { mutableStateOf<VersionDetail?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(id) { runCatching { api.verification(id) }.onSuccess { detail = it }.onFailure { error = it.message } }

    Column(Modifier.fillMaxSize()) {
        InnerTopBar("Verification request", onBack = { nav.popBackStack() })
        val v = detail
        when {
            error != null -> MessageState("Could not load the request", error, icon = Icons.Outlined.ErrorOutline, error = true,
                action = "Back to verification", onAction = { nav.popBackStack() })
            v == null -> LoadingBox()
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                val (label, fg, bg) = historyBadge(v.status)
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Request #${v.versionNumber ?: v.id}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Pill(label, fg, bg)
                    }
                    Dates.formatDateTime(v.submittedAt)?.let { Text("Submitted $it", style = MaterialTheme.typography.bodySmall) }
                    Dates.formatDateTime(v.reviewedAt)?.let { Text("Reviewed $it${v.reviewerName?.let { n -> " by $n" } ?: ""}", style = MaterialTheme.typography.bodySmall) }
                    v.studentNote?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.height(8.dp))
                        Text("Your note", style = MaterialTheme.typography.labelMedium)
                        Text(it, style = MaterialTheme.typography.bodyMedium)
                    }
                    v.reviewComment?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.height(8.dp))
                        Text("Advisor's comment", style = MaterialTheme.typography.labelMedium, color = Brand.Danger)
                        Text(it, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(12.dp))
                val sections = v.changedSections.ifEmpty { ProfileDraft.changedSections(v.proposed, v.base) }
                sections.forEach { key ->
                    SectionDiffCard(key, v.base, v.proposed, v.sectionComments[key], onOpenFile = { url ->
                        scope.launch { runCatching { Files.open(context, url) }.onFailure { Toasts.error(it.message ?: "Could not open the file.") } }
                    })
                    Spacer(Modifier.height(10.dp))
                }
                if (v.evidence.isNotEmpty()) {
                    AppCard {
                        Text("Evidence", style = MaterialTheme.typography.titleSmall)
                        v.evidence.forEach { e ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                                Icon(Icons.Outlined.AttachFile, null, tint = Brand.Primary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(e.fileName ?: Files.displayName(e.fileUrl), fontSize = 13.sp, color = Brand.Ink)
                                    Text(listOfNotNull(e.section?.let { ProfileDraft.sectionLabel(it) }, formatBytes(e.size).ifEmpty { null }, e.note).joinToString(" · "), fontSize = 11.sp, color = Brand.Muted)
                                }
                                e.fileUrl?.let { url -> TextButton(onClick = { scope.launch { runCatching { Files.open(context, url, e.fileName) }.onFailure { Toasts.error(it.message ?: "") } } }) { Text("View") } }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (v.events.isNotEmpty()) {
                    AppCard {
                        Text("History", style = MaterialTheme.typography.titleSmall)
                        v.events.forEach { ev ->
                            Row(Modifier.padding(top = 8.dp)) {
                                Box(Modifier.padding(top = 5.dp).size(8.dp).clip(CircleShape).background(Brand.Primary))
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(listOfNotNull(ev.action?.let { ProfileDraft.enumLabel(it) }, ev.actorName?.let { "by $it" }).joinToString(" "), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Brand.Ink)
                                    Dates.formatDateTime(ev.at)?.let { Text(it, fontSize = 11.sp, color = Brand.Muted) }
                                    ev.comment?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 12.sp, color = Brand.Body) }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun SectionDiffCard(key: String, base: JsonObject?, proposed: JsonObject?, comment: String?, onOpenFile: (String) -> Unit) {
    val diff = ProfileDraft.diffSection(key, base, proposed)
    AppCard {
        Text(ProfileDraft.sectionLabel(key), style = MaterialTheme.typography.titleSmall)
        comment?.takeIf { it.isNotBlank() }?.let { Text("Advisor: $it", fontSize = 12.sp, color = Brand.Danger, modifier = Modifier.padding(top = 2.dp)) }
        Spacer(Modifier.height(6.dp))
        diff.rows?.filter { it.changed }?.forEach { r ->
            Column(Modifier.padding(vertical = 4.dp)) {
                Text(r.label, fontSize = 12.sp, color = Brand.Muted)
                ValueLine(r.field, r.before, old = true, onOpenFile)
                ValueLine(r.field, r.after, old = false, onOpenFile)
            }
        }
        diff.rows?.let { rows -> if (rows.none { it.changed }) Text("No changes.", style = MaterialTheme.typography.bodySmall) }
        diff.list?.let { l ->
            l.added.forEach { Text("+ Added: $it", fontSize = 13.sp, color = Brand.Success, modifier = Modifier.padding(vertical = 2.dp)) }
            l.removed.forEach { Text("− Removed: $it", fontSize = 13.sp, color = Brand.Danger, modifier = Modifier.padding(vertical = 2.dp)) }
            l.updated.forEach { (label, changes) ->
                Text("✎ Updated: $label", fontSize = 13.sp, color = Brand.Warning, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                changes.forEach { c ->
                    Column(Modifier.padding(start = 12.dp, top = 2.dp)) {
                        Text(c.label, fontSize = 11.sp, color = Brand.Muted)
                        ValueLine(c.field, c.before, old = true, onOpenFile)
                        ValueLine(c.field, c.after, old = false, onOpenFile)
                    }
                }
            }
            if (l.unchanged > 0) Text("${l.unchanged} unchanged", fontSize = 12.sp, color = Brand.Muted, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun ValueLine(field: String, value: JsonElement, old: Boolean, onOpenFile: (String) -> Unit) {
    val text = ProfileDraft.formatValue(value)
    val isFile = field in ProfileDraft.FILE_FIELDS && value is JsonPrimitive && value !is JsonNull && text != "—"
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (old) "Before: " else "After: ", fontSize = 12.sp, color = Brand.Muted)
        if (isFile) {
            TextButton(onClick = { onOpenFile((value as JsonPrimitive).content) }, contentPadding = PaddingValues(0.dp)) {
                Text(Files.displayName(text), fontSize = 12.sp, textDecoration = if (old) TextDecoration.LineThrough else null)
            }
        } else {
            Text(text, fontSize = 13.sp, color = if (old) Brand.Muted else Brand.Ink, textDecoration = if (old && text != "—") TextDecoration.LineThrough else null)
        }
    }
}
