package com.gces.placement.student.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.gces.placement.student.StudentApp
import com.gces.placement.student.core.*
import com.gces.placement.student.core.ProfileDraft.list
import com.gces.placement.student.core.ProfileDraft.str
import com.gces.placement.student.core.ProfileDraft.withList
import com.gces.placement.student.data.*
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
        BackHeader("Add project", onBack = { nav.popBackStack() })
        Spacer(Modifier.height(8.dp))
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
            done -> Column(Modifier.padding(20.dp)) {
                AppCard(padding = 4.dp) {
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
            }
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp).imePadding()) {
                Text(
                    "Add it to your profile draft. Your faculty advisor verifies it after you submit.",
                    fontSize = 14.sp, color = Brand.Body, lineHeight = 20.sp,
                )
                Spacer(Modifier.height(14.dp))
                formError?.let { ErrorBanner(it); Spacer(Modifier.height(12.dp)) }
                AppCard(padding = 18.dp) {
                    FormLabel("Project details")
                    Field(title, { title = it; errors = errors - "title" }, "Project title *", error = errors["title"], maxLength = 150, leading = Icons.Outlined.Lightbulb)
                    Field(description, { description = it; errors = errors - "description" }, "Description *", error = errors["description"], singleLine = false, minLines = 4, maxLength = 2000)
                    Spacer(Modifier.height(4.dp))
                    TagsField(tech, { tech = it; errors = errors - "techStack" }, "Tech stack *", errors["techStack"], TECH_SUGGESTIONS)
                }
                Spacer(Modifier.height(14.dp))
                AppCard(padding = 18.dp) {
                    FormLabel("Links & media")
                    Field(liveUrl, { liveUrl = it; errors = errors - "liveUrl" }, "Live URL", error = errors["liveUrl"], placeholder = "https://", leading = Icons.Outlined.Language)
                    Field(repoUrl, { repoUrl = it; errors = errors - "repoUrl" }, "Repository URL", error = errors["repoUrl"], placeholder = "https://github.com/…", leading = Icons.Outlined.Code)
                    FileField("Media (screenshot or PDF)", media?.first, media?.second, "PROJECTS", Files.PROJECT_MEDIA,
                        onChange = { url, name -> media = url?.let { it to name } })
                }
                Spacer(Modifier.height(18.dp))
                PrimaryButton("Add project to draft", {
                    val e = linkedMapOf<String, String>()
                    if (title.isBlank()) e["title"] = "Project title is required."
                    if (description.isBlank()) e["description"] = "A project description is required."
                    if (tech.isEmpty()) e["techStack"] = "Add at least one technology stack item."
                    if (!ProfileDraft.isHttpUrl(liveUrl)) e["liveUrl"] = "Please enter a valid URL starting with http:// or https://"
                    if (!ProfileDraft.isHttpUrl(repoUrl)) e["repoUrl"] = "Please enter a valid URL starting with http:// or https://"
                    errors = e
                    if (e.isNotEmpty()) return@PrimaryButton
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
                }, busy = busy, leading = Icons.Outlined.Add)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun FormLabel(text: String) {
    Text(text.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = Brand.Muted, modifier = Modifier.padding(bottom = 8.dp))
}

// ------------------------------------------------------------------ verification status / history / detail

/** Label, text colour and tile colour of a request status. */
private fun historyBadge(status: String?): Triple<String, Color, Color> = when (status) {
    "PENDING" -> Triple("Pending", Brand.WarningDeep, Brand.WarningSoft)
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
    LiveRefresh(Topics.PROFILE) { load() }

    Column(Modifier.fillMaxSize()) {
        BackHeader("Profile verification", onBack = { nav.popBackStack() })
        val d = draft
        when {
            draftError != null && d == null -> MessageState("Could not load verification", draftError, icon = Icons.Outlined.ErrorOutline, error = true,
                action = "Try Again", onAction = { scope.launch { load() } })
            d == null -> LoadingBox()
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(16.dp))
                val status = if (d.status == "PENDING") "PENDING" else d.profileVerificationStatus ?: "NOT_SUBMITTED"
                val latestPending = history?.firstOrNull { it.status == "PENDING" } ?: history?.firstOrNull { it.status != "DRAFT" }
                CurrentRequestCard(
                    d, status, dept,
                    onWithdraw = { confirmWithdraw = true },
                    onEdit = { nav.goTab(Routes.PROFILE) },
                    onSeeChanges = latestPending?.let { v -> { nav.navigate(Routes.verification(v.id)) } },
                    busy = busy,
                )
                SectionLabel("History", Modifier.padding(top = 2.dp))
                val items = history?.filter { it.status != "DRAFT" }
                when {
                    historyError -> AppCard {
                        MessageState("Could not load verification history", icon = Icons.Outlined.ErrorOutline, error = true,
                            action = "Try Again", onAction = { scope.launch { load() } })
                    }
                    items == null -> LoadingBox()
                    items.isEmpty() -> AppCard {
                        Text("No verification requests yet.", fontSize = 14.sp, color = Brand.Body)
                    }
                    else -> ListGroup {
                        items.forEachIndexed { i, v -> HistoryRow(v, first = i == 0) { nav.navigate(Routes.verification(v.id)) } }
                    }
                }
                Spacer(Modifier.height(16.dp))
                InfoNote("If your advisor returns a request, their comment shows here. Fix it in your profile and submit again.")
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

/** Status pill, headline, three-step progress, sections chips, advisor feedback and actions. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurrentRequestCard(
    d: DraftResponse, status: String, dept: String?,
    onWithdraw: () -> Unit, onEdit: () -> Unit, onSeeChanges: (() -> Unit)?, busy: Boolean,
) {
    data class Look(val pill: String, val fg: Color, val bg: Color, val icon: ImageVector, val headline: String, val body: String)
    val look = when (status) {
        "PENDING" -> Look("Pending review", Brand.WarningDeep, Brand.WarningSoft, Icons.Outlined.HourglassTop,
            "Your changes are with your faculty advisor",
            "Recruiters and the placement cell keep seeing your last verified profile until these are approved.")
        "REJECTED" -> Look("Changes requested", Brand.Danger, Brand.DangerSoft, Icons.Outlined.Feedback,
            "Your advisor returned your changes",
            "Read the comments below, fix them in your profile and submit again.")
        "VERIFIED" -> Look("Verified", Brand.Success, Brand.SuccessSoft, Icons.Outlined.Verified,
            "Your profile is verified",
            "Recruiters and the placement cell see your verified profile. Any new change needs your advisor's approval again.")
        else -> Look("Not submitted", Brand.Muted, Brand.Slate100, Icons.Outlined.Info,
            "Not submitted for verification yet",
            "Fill in your details, then submit them for your advisor's review.")
    }
    AppCard(padding = 20.dp, radius = 24.dp) {
        Pill(look.pill, look.fg, look.bg, icon = look.icon)
        Text(look.headline, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 25.sp, color = Brand.Ink, modifier = Modifier.padding(top = 12.dp))
        Text(look.body, fontSize = 13.sp, lineHeight = 20.sp, color = Brand.Body, modifier = Modifier.padding(top = 6.dp))

        // Submitted -> With advisor -> Decision
        val submitted = status in setOf("PENDING", "REJECTED", "VERIFIED")
        val steps = listOf(
            Triple("Submitted", Dates.formatDateTime(d.submittedAt) ?: if (submitted) "Sent" else "Not yet",
                if (submitted) Brand.Primary else Brand.Line),
            Triple("With advisor", dept?.let { "$it advisor" } ?: "Faculty advisor",
                when (status) { "PENDING" -> Color(0xFFF59E0B); "REJECTED", "VERIFIED" -> Brand.Primary; else -> Brand.Line }),
            Triple("Decision", when (status) { "VERIFIED" -> "Approved"; "REJECTED" -> "Returned"; else -> "Approve or return" },
                when (status) { "VERIFIED" -> Brand.Success; "REJECTED" -> Brand.Danger; else -> Brand.Line }),
        )
        val current = when (status) { "PENDING" -> 1; "REJECTED", "VERIFIED" -> 2; else -> -1 }
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            steps.forEachIndexed { i, (label, sub, color) ->
                val reached = color != Brand.Line
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(color))
                    Text(
                        label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
                        fontWeight = if (reached) FontWeight.Bold else FontWeight.SemiBold,
                        color = when { i == current && status == "PENDING" -> Brand.WarningDeep; reached -> Brand.Ink; else -> Brand.Muted },
                    )
                    Text(sub, fontSize = 11.sp, color = Brand.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        val sections = if (d.status == "PENDING" || d.changedSections.isNotEmpty()) d.changedSections else emptyList()
        if (sections.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().padding(top = 18.dp).clip(RoundedCornerShape(16.dp)).background(Brand.Slate50).padding(14.dp)) {
                Text("SECTIONS IN THIS REQUEST", fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = Brand.Muted)
                FlowRow(
                    Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    sections.forEach { s ->
                        Text(
                            ProfileDraft.sectionLabel(s), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Brand.Ink,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White)
                                .border(1.dp, Brand.Line, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        if (!d.reviewComment.isNullOrBlank() || d.sectionComments.isNotEmpty()) {
            AdvisorComment(d.reviewComment, d.sectionComments, Modifier.padding(top = 14.dp))
        }

        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (status == "PENDING") {
                PrimaryButton("Withdraw request", onWithdraw, Modifier.weight(1f), tone = ButtonTone.WARNING_OUTLINE, height = 48.dp, enabled = !busy)
                onSeeChanges?.let { PrimaryButton("See my changes", it, Modifier.weight(1f), tone = ButtonTone.DARK, height = 48.dp) }
            } else {
                PrimaryButton(if (status == "REJECTED") "Fix in profile" else "Edit profile", onEdit, Modifier.weight(1f), height = 48.dp)
                onSeeChanges?.let { PrimaryButton("See my changes", it, Modifier.weight(1f), tone = ButtonTone.DARK, height = 48.dp) }
            }
        }
    }
}

/** Red box with the advisor's overall comment and per-section comments. */
@Composable
private fun AdvisorComment(comment: String?, sectionComments: Map<String, String>, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.DangerSoft)
            .border(1.dp, Brand.DangerLine, RoundedCornerShape(16.dp)).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Feedback, null, tint = Brand.Danger, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("ADVISOR'S COMMENT", fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = Brand.Danger)
        }
        comment?.takeIf { it.isNotBlank() }?.let {
            Text(it, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp, color = Brand.Ink, modifier = Modifier.padding(top = 8.dp))
        }
        sectionComments.forEach { (k, c) ->
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)); append(ProfileDraft.sectionLabel(k)); append(": "); pop()
                    append(c)
                },
                fontSize = 13.sp, lineHeight = 19.sp, color = Brand.Slate700, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun HistoryRow(v: VersionSummary, first: Boolean, onClick: () -> Unit) {
    val (label, fg, bg) = historyBadge(v.status)
    Column {
        if (!first) HorizontalDivider(color = Brand.Divider, thickness = 1.dp)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(bg), contentAlignment = Alignment.Center) {
                Text("#${v.versionNumber ?: v.id}", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = fg, maxLines = 1)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    v.changedSections.joinToString(", ") { ProfileDraft.sectionLabel(it) }.ifEmpty { "Request #${v.versionNumber ?: v.id}" },
                    fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Brand.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Dates.formatDateTime(v.submittedAt)?.let { Text("Submitted $it", fontSize = 12.sp, color = Brand.Muted) }
                v.reviewerName?.let { Text("Reviewed by $it", fontSize = 12.sp, color = Brand.Muted) }
            }
            Spacer(Modifier.width(8.dp))
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = fg)
            Spacer(Modifier.width(4.dp))
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Brand.Faint, modifier = Modifier.size(20.dp))
        }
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
        BackHeader("Verification request", onBack = { nav.popBackStack() })
        val v = detail
        when {
            error != null -> MessageState("Could not load the request", error, icon = Icons.Outlined.ErrorOutline, error = true,
                action = "Back to verification", onAction = { nav.popBackStack() })
            v == null -> LoadingBox()
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(16.dp))
                val (label, fg, bg) = historyBadge(v.status)
                AppCard(padding = 20.dp, radius = 24.dp) {
                    Pill(label, fg, bg)
                    Text("Request #${v.versionNumber ?: v.id}", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink, modifier = Modifier.padding(top = 12.dp))
                    Dates.formatDateTime(v.submittedAt)?.let { Text("Submitted $it", fontSize = 13.sp, color = Brand.Body, modifier = Modifier.padding(top = 4.dp)) }
                    Dates.formatDateTime(v.reviewedAt)?.let { Text("Reviewed $it${v.reviewerName?.let { n -> " by $n" } ?: ""}", fontSize = 13.sp, color = Brand.Body) }
                    v.reviewComment?.takeIf { it.isNotBlank() }?.let {
                        AdvisorComment(it, emptyMap(), Modifier.padding(top = 14.dp))
                    }
                    v.studentNote?.takeIf { it.isNotBlank() }?.let {
                        Column(Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(16.dp)).background(Brand.Slate50).padding(14.dp)) {
                            Text("YOUR NOTE", fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = Brand.Muted)
                            Text(it, fontSize = 14.sp, lineHeight = 20.sp, color = Brand.Ink, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
                val sections = v.changedSections.ifEmpty { ProfileDraft.changedSections(v.proposed, v.base) }
                if (sections.isNotEmpty()) SectionLabel("Changes")
                sections.forEach { key ->
                    SectionDiffCard(key, v.base, v.proposed, v.sectionComments[key], onOpenFile = { url ->
                        scope.launch { runCatching { Files.open(context, url) }.onFailure { Toasts.error(it.message ?: "Could not open the file.") } }
                    })
                    Spacer(Modifier.height(10.dp))
                }
                if (v.evidence.isNotEmpty()) {
                    SectionLabel("Evidence")
                    ListGroup {
                        v.evidence.forEachIndexed { i, e ->
                            if (i > 0) HorizontalDivider(color = Brand.Divider, thickness = 1.dp)
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconTile(Icons.Outlined.AttachFile, Brand.PrimarySoft, Brand.Primary, 36.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(e.fileName ?: Files.displayName(e.fileUrl), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Brand.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(listOfNotNull(e.section?.let { ProfileDraft.sectionLabel(it) }, formatBytes(e.size).ifEmpty { null }, e.note).joinToString(" · "), fontSize = 12.sp, color = Brand.Muted)
                                }
                                e.fileUrl?.let { url ->
                                    TextButton(
                                        onClick = { scope.launch { runCatching { Files.open(context, url, e.fileName) }.onFailure { Toasts.error(it.message ?: "") } } },
                                        modifier = Modifier.heightIn(min = 44.dp),
                                    ) { Text("View", fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                    }
                }
                if (v.events.isNotEmpty()) {
                    SectionLabel("History")
                    AppCard {
                        v.events.forEachIndexed { i, ev ->
                            Row(Modifier.padding(top = if (i == 0) 0.dp else 12.dp)) {
                                Box(Modifier.padding(top = 5.dp).size(10.dp).clip(CircleShape).background(if (i == 0) Brand.Primary else Brand.PrimaryBorder))
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(listOfNotNull(ev.action?.let { ProfileDraft.enumLabel(it) }, ev.actorName?.let { "by $it" }).joinToString(" "), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Brand.Ink)
                                    Dates.formatDateTime(ev.at)?.let { Text(it, fontSize = 12.sp, color = Brand.Muted) }
                                    ev.comment?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 13.sp, color = Brand.Body, modifier = Modifier.padding(top = 2.dp)) }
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
        Text(ProfileDraft.sectionLabel(key), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink)
        comment?.takeIf { it.isNotBlank() }?.let {
            Text(
                "Advisor: $it", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Brand.Danger,
                modifier = Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.DangerSoft).padding(10.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        diff.rows?.filter { it.changed }?.forEach { r ->
            Column(Modifier.padding(vertical = 6.dp)) {
                Text(r.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Brand.Muted)
                ValueLine(r.field, r.before, old = true, onOpenFile)
                ValueLine(r.field, r.after, old = false, onOpenFile)
            }
        }
        diff.rows?.let { rows -> if (rows.none { it.changed }) Text("No changes.", fontSize = 13.sp, color = Brand.Muted) }
        diff.list?.let { l ->
            l.added.forEach { DiffLine(Icons.Outlined.AddCircleOutline, "Added: $it", Brand.Success) }
            l.removed.forEach { DiffLine(Icons.Outlined.RemoveCircleOutline, "Removed: $it", Brand.Danger) }
            l.updated.forEach { (label, changes) ->
                DiffLine(Icons.Outlined.Edit, "Updated: $label", Brand.Warning)
                changes.forEach { c ->
                    Column(Modifier.padding(start = 26.dp, top = 2.dp)) {
                        Text(c.label, fontSize = 11.sp, color = Brand.Muted)
                        ValueLine(c.field, c.before, old = true, onOpenFile)
                        ValueLine(c.field, c.after, old = false, onOpenFile)
                    }
                }
            }
            if (l.unchanged > 0) Text("${l.unchanged} unchanged", fontSize = 12.sp, color = Brand.Muted, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun DiffLine(icon: ImageVector, text: String, color: Color) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
private fun ValueLine(field: String, value: JsonElement, old: Boolean, onOpenFile: (String) -> Unit) {
    val text = ProfileDraft.formatValue(value)
    val isFile = field in ProfileDraft.FILE_FIELDS && value is JsonPrimitive && value !is JsonNull && text != "—"
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (old) "Before: " else "After: ", fontSize = 12.sp, color = Brand.Muted)
        if (isFile) {
            TextButton(onClick = { onOpenFile((value as JsonPrimitive).content) }, contentPadding = PaddingValues(horizontal = 4.dp), modifier = Modifier.heightIn(min = 44.dp)) {
                Text(Files.displayName(text), fontSize = 12.sp, textDecoration = if (old) TextDecoration.LineThrough else null)
            }
        } else {
            Text(text, fontSize = 13.sp, color = if (old) Brand.Muted else Brand.Ink, fontWeight = if (old) FontWeight.Normal else FontWeight.SemiBold,
                textDecoration = if (old && text != "—") TextDecoration.LineThrough else null)
        }
    }
}
