package com.gces.placement.student.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.gces.placement.student.StudentApp
import com.gces.placement.student.core.*
import com.gces.placement.student.core.ProfileDraft.list
import com.gces.placement.student.core.ProfileDraft.obj
import com.gces.placement.student.core.ProfileDraft.str
import com.gces.placement.student.core.ProfileDraft.with
import com.gces.placement.student.core.ProfileDraft.withList
import com.gces.placement.student.data.ApiException
import com.gces.placement.student.data.DraftResponse
import com.gces.placement.student.data.StudentProfile
import com.gces.placement.student.ui.InnerTopBar
import com.gces.placement.student.ui.Routes
import com.gces.placement.student.ui.components.*
import com.gces.placement.student.ui.theme.Brand
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val EMPTY = JsonObject(emptyMap())

/** Holds the profile draft across rotation and navigation (unsaved edits must not be lost). */
class ProfileViewModel : ViewModel() {
    private val api = StudentApp.instance.api

    var draft by mutableStateOf<DraftResponse?>(null); private set
    var profile by mutableStateOf<StudentProfile?>(null); private set
    var working by mutableStateOf(EMPTY)
    var loading by mutableStateOf(true); private set
    var loadError by mutableStateOf<String?>(null); private set
    var busy by mutableStateOf<String?>(null); private set
    var viewOfficial by mutableStateOf(false)

    val hasUnsaved get() = draft != null && !ProfileDraft.equal(working, draft?.data)
    val changed get() = ProfileDraft.changedSections(working, draft?.official)
    val editable get() = draft?.let { ProfileDraft.isEditable(it.canEdit, it.status, it.lifecycleStatus) } == true && !viewOfficial
    val shown: JsonObject get() = if (viewOfficial) draft?.official ?: EMPTY else working

    init { load() }

    fun load() {
        viewModelScope.launch {
            loading = draft == null; loadError = null
            val p = async { runCatching { api.profile() }.getOrNull() }
            try {
                apply(api.draft())
            } catch (e: ApiException) {
                loadError = e.message
            }
            p.await()?.let { profile = it }
            loading = false
        }
    }

    private fun apply(d: DraftResponse) {
        draft = d
        working = d.data ?: EMPTY
    }

    /** Re-reads the server state (another screen or the advisor may have changed it) unless edits are pending. */
    fun refreshIfClean() {
        if (!loading && busy == null && !hasUnsaved) load()
    }

    fun refreshProfile() = viewModelScope.launch { runCatching { api.profile() }.onSuccess { profile = it } }

    fun setSection(field: String, value: kotlinx.serialization.json.JsonElement) {
        working = working.with(field, value)
    }

    private suspend fun guarded(action: String, block: suspend () -> Unit) {
        busy = action
        try {
            block()
        } catch (e: ApiException) {
            Toasts.error(e.message)
            if (e.status == 409 || e.status == 403) load()
        } finally {
            busy = null
        }
    }

    /** Validates and saves; returns true on success. */
    suspend fun save(toast: Boolean = true): Boolean {
        val errors = ProfileDraft.validate(working)
        if (errors.isNotEmpty()) {
            val flat = ProfileDraft.flatten(errors)
            Toasts.error(if (flat.size == 1) flat.first() else "Please fix ${flat.size} problems first (marked in the sections below).")
            return false
        }
        var ok = false
        guarded("save") {
            apply(api.saveDraft(ProfileDraft.forServer(working)))
            if (toast) Toasts.success("Draft saved. Submit it for verification when you are ready.")
            AppEvents.emit(AppEvent.VerificationChanged)
            ok = true
        }
        return ok
    }

    fun submit(note: String, onDone: () -> Unit) = viewModelScope.launch {
        if (hasUnsaved && !save(toast = false)) return@launch
        guarded("submit") {
            apply(api.submitDraft(note))
            Toasts.success("Submitted for verification. Your faculty advisor has been notified.")
            AppEvents.emit(AppEvent.VerificationChanged)
            onDone()
        }
    }

    fun discard() = viewModelScope.launch {
        val d = draft ?: return@launch
        if (d.status == "DRAFT" && d.versionId != null || d.status == "REJECTED" && d.versionId != null) {
            guarded("discard") {
                api.discardDraft()
                apply(api.draft())
                Toasts.success("Draft discarded. Your profile shows the verified version again.")
                AppEvents.emit(AppEvent.VerificationChanged)
            }
        } else {
            working = d.data ?: EMPTY
            Toasts.info("Unsaved changes discarded.")
        }
    }

    fun withdraw() = viewModelScope.launch {
        guarded("withdraw") {
            apply(api.withdrawDraft())
            Toasts.success("Request withdrawn. You can edit your draft again.")
            AppEvents.emit(AppEvent.VerificationChanged)
        }
    }

    fun setOpen(open: Boolean) = viewModelScope.launch {
        guarded("open") {
            api.setOpenToOpportunities(open)
            profile = profile?.copy(isOpenToOpportunities = open)
            Toasts.success(if (open) "You are now marked as open to opportunities." else "You are no longer marked as open to opportunities.")
        }
    }
}

private data class SectionRow(val key: String, val title: String, val subtitle: String, val icon: ImageVector)

private val SECTIONS = listOf(
    SectionRow("PERSONAL", "Personal & Contact Details", "Name, contact details and profile links.", Icons.Outlined.Person),
    SectionRow("ACADEMIC", "Academic Overview", "CGPA, backlogs and semester are verified by your faculty advisor.", Icons.Outlined.School),
    SectionRow("SKILLS", "Technical Skills", "Languages, frameworks and tools you know.", Icons.Outlined.Code),
    SectionRow("PROJECTS", "Projects Showcase", "What you have built.", Icons.Outlined.Lightbulb),
    SectionRow("EXPERIENCE", "Internships & Experience", "Internships and work experience.", Icons.Outlined.BusinessCenter),
    SectionRow("CERTIFICATIONS", "Certifications", "Courses and certificates.", Icons.Outlined.WorkspacePremium),
    SectionRow("ACHIEVEMENTS", "Achievements", "Awards, hackathons and recognitions.", Icons.Outlined.EmojiEvents),
    SectionRow("RESUME", "Resume", "PDF up to 10 MB. Recruiters see the resume once approved.", Icons.Outlined.Description),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(nav: NavHostController) {
    val vm: ProfileViewModel = viewModel()
    val scope = rememberCoroutineScope()
    var openSection by remember { mutableStateOf<String?>(null) }
    var settings by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmWithdraw by remember { mutableStateOf(false) }
    var changePassword by remember { mutableStateOf(false) }
    var leaveTarget by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }

    BackHandler(enabled = vm.hasUnsaved) { leaveTarget = true }

    // The view model outlives this screen (it is kept with the tab's back stack), so pick up changes made
    // elsewhere: on the verification screen, by the advisor (push), or in another session.
    LaunchedEffect(Unit) {
        vm.refreshIfClean()
        AppEvents.events.collect { if (it == AppEvent.VerificationChanged) vm.refreshIfClean() }
    }

    Column(Modifier.fillMaxSize()) {
        InnerTopBar("My Profile", onBack = null) {
            IconButton(onClick = { settings = true }) { Icon(Icons.Outlined.Settings, "Profile settings") }
        }
        when {
            vm.loading -> LoadingBox("Loading your profile…")
            vm.loadError != null && vm.draft == null -> MessageState("Failed to Load Profile", vm.loadError, icon = Icons.Outlined.ErrorOutline, error = true,
                action = "Try Again", onAction = { vm.load() })
            else -> PullToRefreshBox(isRefreshing = refreshing, onRefresh = {
                if (vm.hasUnsaved) { vm.refreshProfile(); return@PullToRefreshBox }
                scope.launch { refreshing = true; vm.load(); kotlinx.coroutines.delay(400); refreshing = false }
            }) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    ProfileHeader(vm)
                    Spacer(Modifier.height(12.dp))
                    StatusBanner(vm, onSubmit = { submitting = true }, onWithdraw = { confirmWithdraw = true })
                    Spacer(Modifier.height(12.dp))
                    PlacementCard(vm)
                    Spacer(Modifier.height(12.dp))
                    if (vm.viewOfficial) {
                        Banner("Viewing your verified profile", "This is what recruiters see.", Brand.PrimaryDark, Brand.PrimarySoft, Icons.Outlined.Visibility) {
                            TextButton(onClick = { vm.viewOfficial = false }) { Text("Back to my draft") }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    SECTIONS.forEach { s ->
                        SectionRowCard(s, vm) { openSection = s.key }
                        Spacer(Modifier.height(8.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { nav.navigate(Routes.verification()) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.VerifiedUser, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Profile verification & history")
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    openSection?.let { key ->
        SectionSheet(key, vm, nav, onDismiss = { openSection = null })
    }

    if (settings) {
        ModalBottomSheet(onDismissRequest = { settings = false }, containerColor = Color.White) {
            Column(Modifier.padding(bottom = 24.dp)) {
                Text("Profile settings", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
                Spacer(Modifier.height(8.dp))
                val d = vm.draft
                SettingsItem(if (vm.viewOfficial) "Back to my draft" else "View verified version", Icons.Outlined.Visibility) {
                    vm.viewOfficial = !vm.viewOfficial; settings = false
                }
                SettingsItem("Profile verification & history", Icons.Outlined.History) { settings = false; nav.navigate(Routes.verification()) }
                SettingsItem("Change password", Icons.Outlined.Password) { settings = false; changePassword = true }
                if (vm.editable && vm.hasUnsaved) SettingsItem("Save draft", Icons.Outlined.Save) { settings = false; scope.launch { vm.save() } }
                if (vm.editable && (vm.hasUnsaved || vm.changed.isNotEmpty())) SettingsItem("Submit for verification", Icons.Outlined.Send) { settings = false; submitting = true }
                if (d?.status == "PENDING") SettingsItem("Withdraw verification request", Icons.Outlined.Undo) { settings = false; confirmWithdraw = true }
                if (vm.editable && (vm.hasUnsaved || (d?.versionId != null && d.status in setOf("DRAFT", "REJECTED")))) {
                    SettingsItem("Discard draft changes", Icons.Outlined.DeleteOutline, danger = true) { settings = false; confirmDiscard = true }
                }
            }
        }
    }

    if (submitting) SubmitDialog(vm, onDismiss = { submitting = false })

    if (confirmDiscard) {
        val saved = vm.draft?.versionId != null && vm.draft?.status in setOf("DRAFT", "REJECTED")
        ConfirmDialog(
            title = if (saved) "Discard draft?" else "Discard unsaved changes?",
            message = if (saved) "All changes in your saved draft will be thrown away and your profile will show the verified version again. Uploaded files stay on the server but will no longer be referenced."
            else "Your unsaved edits will be lost.",
            confirm = "Discard", busy = vm.busy == "discard",
            onDismiss = { confirmDiscard = false },
            onConfirm = { vm.discard().invokeOnCompletion { confirmDiscard = false } },
        )
    }
    if (confirmWithdraw) {
        ConfirmDialog(
            title = "Withdraw verification request?",
            message = "Your advisor will no longer see this request. Your changes stay in a draft so you can edit and resubmit them.",
            confirm = "Withdraw", busy = vm.busy == "withdraw",
            onDismiss = { confirmWithdraw = false },
            onConfirm = { vm.withdraw().invokeOnCompletion { confirmWithdraw = false } },
        )
    }
    if (changePassword) ChangePasswordDialog(vm.profile?.rollNo) { changePassword = false }
    if (leaveTarget) {
        ConfirmDialog(
            title = "Leave without saving?", message = "You have unsaved changes in your profile draft. Save the draft to keep them.",
            confirm = "Leave", onDismiss = { leaveTarget = false },
            onConfirm = { leaveTarget = false; vm.working = vm.draft?.data ?: EMPTY; nav.popBackStack() },
        )
    }
}

@Composable
private fun SettingsItem(label: String, icon: ImageVector, danger: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (danger) Brand.Danger else Brand.Body)
        Spacer(Modifier.width(14.dp))
        Text(label, color = if (danger) Brand.Danger else Brand.Ink, fontSize = 15.sp)
    }
}

@Composable
private fun ProfileHeader(vm: ProfileViewModel) {
    val p = vm.profile
    val personal = vm.shown.obj("personal")
    val academic = vm.shown.obj("academic")
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(personal.str("fullName").ifEmpty { p?.fullName }, personal.str("avatarUrl").ifEmpty { p?.avatarUrl }, 64.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(personal.str("fullName").ifEmpty { p?.fullName ?: "Student" }, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val batch = p?.batch?.replace("-", "–")
                Text(
                    listOfNotNull(p?.degree ?: p?.department, academic.str("semester").ifEmpty { null }?.let { "Sem ${it.substringBefore('.')}" }, batch?.let { "Batch $it" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                )
                p?.rollNo?.let { Text("Reg. no. $it", style = MaterialTheme.typography.bodySmall) }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStat("CGPA", academic.str("cgpa").ifEmpty { p?.cgpa?.let { trimNumber(it) } ?: "—" }, Modifier.weight(1f))
            MiniStat("Backlogs", academic.str("activeBacklogs").ifEmpty { p?.activeBacklogs?.toString() ?: "0" }.substringBefore('.'), Modifier.weight(1f))
            MiniStat("Complete", "${p?.profileCompletionPercent ?: 0}%", Modifier.weight(1f))
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(Brand.Slate100).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Brand.Ink)
        Text(label, fontSize = 11.sp, color = Brand.Muted)
    }
}

@Composable
private fun StatusBanner(vm: ProfileViewModel, onSubmit: () -> Unit, onWithdraw: () -> Unit) {
    val d = vm.draft ?: return
    val scope = rememberCoroutineScope()
    if (d.lifecycleStatus != null && d.lifecycleStatus != "ACTIVE") {
        Banner("Account ${d.lifecycleStatus.lowercase()}", "Your profile is read-only. Contact the placement cell if this is a mistake.",
            Brand.Muted, Brand.Slate100, Icons.Outlined.Lock)
        return
    }
    when (ProfileDraft.bannerState(d.status, d.profileVerificationStatus, vm.hasUnsaved, vm.changed)) {
        "PENDING" -> Banner("Editing locked while under review", "Withdraw the request to make more changes", Brand.Warning, Brand.WarningSoft, Icons.Outlined.HourglassTop) {
            TextButton(onClick = onWithdraw, enabled = vm.busy == null) { Text("Withdraw") }
        }
        "REJECTED" -> Banner("Changes requested by advisor", d.reviewComment ?: "Review the comments in each section, edit and resubmit.", Brand.Danger, Brand.DangerSoft, Icons.Outlined.Feedback) {
            TextButton(onClick = onSubmit, enabled = vm.busy == null) { Text("Submit for review") }
        }
        "CHANGES" -> Banner(
            if (vm.hasUnsaved) "Unsaved draft changes" else "Draft ready to submit",
            Dates.formatDateTime(d.updatedAt)?.let { "Updated: $it" } ?: "Changed: ${vm.changed.joinToString(", ") { ProfileDraft.sectionLabel(it) }}",
            Brand.PrimaryDark, Brand.PrimarySoft, Icons.Outlined.EditNote,
        ) {
            if (vm.hasUnsaved) TextButton(onClick = { scope.launch { vm.save() } }, enabled = vm.busy == null) {
                if (vm.busy == "save") CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp) else Text("Save draft")
            }
            Button(onClick = onSubmit, enabled = vm.busy == null && vm.editable) { Text("Submit for review") }
        }
        "VERIFIED" -> Banner("Profile verified", "Approved by your faculty advisor.", Brand.Success, Brand.SuccessSoft, Icons.Outlined.Verified)
        else -> Banner("Not submitted for verification", "Fill in your details, then submit them for your advisor's review.", Brand.Muted, Brand.Slate100, Icons.Outlined.Info)
    }
}

@Composable
private fun PlacementCard(vm: ProfileViewModel) {
    val p = vm.profile ?: return
    AppCard {
        if (p.placementStatus == "PLACED") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.EmojiEvents, null, tint = Brand.Success)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Placed at ${p.placedCompany?.name ?: "—"}", style = MaterialTheme.typography.titleSmall)
                    Text(listOfNotNull(Ctc.format(p.placedCtc), Dates.format(p.placedOn)).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Not placed yet", style = MaterialTheme.typography.titleSmall)
                    Text(if (p.isOpenToOpportunities == true) "Open to active campus drives" else "Not seeking opportunities right now", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        val open = p.isOpenToOpportunities == true
        Row(
            Modifier.fillMaxWidth().toggleable(
                value = open, enabled = vm.busy == null, role = androidx.compose.ui.semantics.Role.Switch,
                onValueChange = { vm.setOpen(it) },
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Open to opportunities", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(checked = open, enabled = vm.busy == null, onCheckedChange = null)
        }
    }
}

@Composable
private fun SectionRowCard(s: SectionRow, vm: ProfileViewModel, onOpen: () -> Unit) {
    val d = vm.draft
    val field = ProfileDraft.SECTION_FIELDS.getValue(s.key)
    val count = when (s.key) { "PERSONAL", "ACADEMIC", "RESUME" -> null; else -> vm.shown.list(field).size }
    val sectionChanged = s.key in vm.changed || (d != null && ProfileDraft.sectionDiffers(s.key, vm.working, d.data))
    val badge: Pair<String, Pair<Color, Color>> = when {
        d?.status == "PENDING" && s.key in d.changedSections -> "In review" to (Brand.Warning to Brand.WarningSoft)
        sectionChanged && !vm.viewOfficial -> "Changed" to (Brand.Primary to Brand.PrimarySoft)
        s.key == "RESUME" -> (if (vm.shown.obj("resume").str("resumeUrl").isNotEmpty()) "Uploaded" else if (vm.editable) "Add" else "View") to (Brand.Body to Brand.Slate100)
        count != null && count > 0 -> "$count" to (Brand.Body to Brand.Slate100)
        count == 0 -> (if (vm.editable) "Add" else "View") to (Brand.Body to Brand.Slate100)
        d?.profileVerificationStatus == "VERIFIED" && !sectionChanged -> "Verified" to (Brand.Success to Brand.SuccessSoft)
        else -> (if (vm.editable) "Edit" else "View") to (Brand.Body to Brand.Slate100)
    }
    val comment = d?.sectionComments?.get(s.key)
    AppCard(onClick = onOpen, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Brand.PrimarySoft), contentAlignment = Alignment.Center) {
                Icon(s.icon, null, tint = Brand.Primary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title, style = MaterialTheme.typography.titleSmall)
                Text(s.subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Pill(badge.first, badge.second.first, badge.second.second)
            Icon(Icons.Outlined.ChevronRight, null, tint = Brand.Muted)
        }
        if (!comment.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text("Advisor: $comment", fontSize = 12.sp, color = Brand.Danger)
        }
    }
}

// ------------------------------------------------------------------ section sheets

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SectionSheet(key: String, vm: ProfileViewModel, nav: NavHostController, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val editable = vm.editable
    val data = vm.shown
    val comment = vm.draft?.sectionComments?.get(key)
    var editing by remember { mutableStateOf<Pair<ListSectionSpec, Int?>?>(null) } // spec + index (null = new)
    var personalEdit by remember { mutableStateOf(false) }
    var academicEdit by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = Color.White) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp).verticalScroll(rememberScrollState()).imePadding()) {
            val row = SECTIONS.first { it.key == key }
            Text(row.title, style = MaterialTheme.typography.titleLarge)
            Text(row.subtitle, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            if (!comment.isNullOrBlank()) {
                Banner("Advisor's comment", comment, Brand.Danger, Brand.DangerSoft, Icons.Outlined.Feedback)
                Spacer(Modifier.height(10.dp))
            }
            if (!editable && !vm.viewOfficial && vm.draft?.status == "PENDING") {
                Text("Editing is locked while your request is under review.", style = MaterialTheme.typography.bodySmall, color = Brand.Warning)
                Spacer(Modifier.height(8.dp))
            }
            when (key) {
                "PERSONAL" -> PersonalSection(vm, data, editable, onEdit = { personalEdit = true })
                "ACADEMIC" -> {
                    val a = data.obj("academic")
                    KeyValueRow("CGPA", a.str("cgpa"))
                    KeyValueRow("Semester", a.str("semester").substringBefore('.').ifEmpty { null })
                    KeyValueRow("Total backlogs", a.str("totalBacklogs").substringBefore('.').ifEmpty { null })
                    KeyValueRow("Active backlogs", a.str("activeBacklogs").substringBefore('.').ifEmpty { null })
                    if (editable) Button(onClick = { academicEdit = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Edit academic details") }
                }
                "SKILLS" -> SkillsSection(vm, data, editable)
                "PROJECTS" -> {
                    ListSection(PROJECT_SPEC, vm, data, editable, onEdit = { editing = PROJECT_SPEC to it }) { p ->
                        Text(p.str("title"), style = MaterialTheme.typography.titleSmall)
                        if (p.str("description").isNotEmpty()) Text(p.str("description"), style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        val tech = ProfileDraft.run { p.strings("techStack") }
                        if (tech.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                            tech.forEach { InfoChip(it) }
                        }
                        LinkRow(p, listOf("liveUrl" to "Live", "repoUrl" to "Code", "mediaUrl" to "Media"))
                    }
                    if (editable) {
                        OutlinedButton(onClick = { onDismiss(); nav.navigate(Routes.ADD_PROJECT) }, enabled = !vm.hasUnsaved, modifier = Modifier.fillMaxWidth()) {
                            Text(if (vm.hasUnsaved) "Full form (save your draft first)" else "Open full project form")
                        }
                    }
                }
                "EXPERIENCE" -> ListSection(EXPERIENCE_SPEC, vm, data, editable, onEdit = { editing = EXPERIENCE_SPEC to it }) { x ->
                    Text(ProfileDraft.itemLabel("EXPERIENCE", x), style = MaterialTheme.typography.titleSmall)
                    Text(listOfNotNull(x.str("experienceType").ifEmpty { null }?.let { ProfileDraft.enumLabel(it) }, x.str("location").ifEmpty { null },
                        "${Dates.formatShort(x.str("startDate")) ?: ""} – ${if (ProfileDraft.run { x.bool("isCurrent") }) "Present" else Dates.formatShort(x.str("endDate")) ?: ""}").joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall)
                    if (x.str("description").isNotEmpty()) Text(x.str("description"), style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                "CERTIFICATIONS" -> ListSection(CERTIFICATION_SPEC, vm, data, editable, onEdit = { editing = CERTIFICATION_SPEC to it }) { c ->
                    Text(c.str("name"), style = MaterialTheme.typography.titleSmall)
                    Text(listOfNotNull(c.str("issuer").ifEmpty { null }, Dates.formatShort(c.str("issueDate"))?.let { "Issued $it" }, Dates.formatShort(c.str("expiryDate"))?.let { "Expires $it" }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall)
                    if (c.str("credentialId").isNotEmpty()) Text("Credential ID: ${c.str("credentialId")}", style = MaterialTheme.typography.bodySmall)
                    LinkRow(c, listOf("credentialUrl" to "Credential", "fileUrl" to "File"))
                }
                "ACHIEVEMENTS" -> ListSection(ACHIEVEMENT_SPEC, vm, data, editable, onEdit = { editing = ACHIEVEMENT_SPEC to it }) { a ->
                    Text(a.str("title"), style = MaterialTheme.typography.titleSmall)
                    Dates.formatShort(a.str("achievedOn"))?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    if (a.str("description").isNotEmpty()) Text(a.str("description"), style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    LinkRow(a, listOf("fileUrl" to "File"))
                }
                "RESUME" -> {
                    val r = data.obj("resume")
                    FileField(
                        label = "Resume (PDF)", url = r.str("resumeUrl").ifEmpty { null }, displayName = r.str("fileName").ifEmpty { null },
                        section = "RESUME", allowed = Files.PDF_ONLY, readOnly = !editable,
                        onChange = { url, name ->
                            vm.setSection("resume", JsonObject(mapOf(
                                "resumeUrl" to (url?.let { JsonPrimitive(it) } ?: JsonNull),
                                "fileName" to (name?.let { JsonPrimitive(it) } ?: JsonNull),
                            )))
                        },
                    )
                }
            }
            if (editable && vm.hasUnsaved) {
                Spacer(Modifier.height(16.dp))
                val scope = rememberCoroutineScope()
                Button(onClick = { scope.launch { if (vm.save()) onDismiss() } }, enabled = vm.busy == null, modifier = Modifier.fillMaxWidth()) {
                    if (vm.busy == "save") CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp) else Text("Save draft")
                }
            }
        }
    }

    editing?.let { (spec, index) ->
        val field = ProfileDraft.SECTION_FIELDS.getValue(spec.key)
        val items = vm.working.list(field)
        ItemEditorSheet(
            spec, index?.let { items.getOrNull(it) },
            extraValidate = { item ->
                if (spec.key == "PROJECTS") {
                    val t = item.str("title").trim().lowercase()
                    if (items.withIndex().any { (i, p) -> i != index && p.str("title").trim().lowercase() == t }) "You already have a project with this title." else null
                } else null
            },
            onSave = { item ->
                val next = items.toMutableList()
                if (index == null) {
                    if (next.size >= ProfileDraft.MAX_ITEMS) { Toasts.error("You can add at most ${ProfileDraft.MAX_ITEMS} entries to ${spec.title}."); return@ItemEditorSheet }
                    next += item
                } else next[index] = item
                vm.working = vm.working.withList(field, next)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
    if (personalEdit) PersonalDetailsSheet(vm) { personalEdit = false }
    if (academicEdit) AcademicSheet(vm) { academicEdit = false }
}

@Composable
private fun LinkRow(item: JsonObject, links: List<Pair<String, String>>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val present = links.filter { item.str(it.first).isNotEmpty() }
    if (present.isEmpty()) return
    Row {
        present.forEach { (k, label) ->
            TextButton(onClick = {
                scope.launch { runCatching { Files.open(context, item.str(k)) }.onFailure { Toasts.error(it.message ?: "Could not open this link.") } }
            }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(label, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun ListSection(
    spec: ListSectionSpec, vm: ProfileViewModel, data: JsonObject, editable: Boolean,
    onEdit: (Int?) -> Unit, render: @Composable ColumnScope.(JsonObject) -> Unit,
) {
    val field = ProfileDraft.SECTION_FIELDS.getValue(spec.key)
    val items = data.list(field)
    if (items.isEmpty()) {
        MessageState(if (spec.key == "PROJECTS") "No projects yet" else "Nothing added yet", icon = Icons.Outlined.Inbox,
            action = if (editable) (if (spec.key == "PROJECTS") "Add First Project" else spec.addLabel) else null, onAction = { onEdit(null) })
        return
    }
    items.forEachIndexed { i, item ->
        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Brand.Line, RoundedCornerShape(12.dp)).padding(12.dp)) {
            render(item)
            if (editable) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onEdit(i) }) { Text("Edit") }
                TextButton(onClick = {
                    vm.working = vm.working.withList(field, items.filterIndexed { j, _ -> j != i })
                    Toasts.info("\"${ProfileDraft.itemLabel(spec.key, item)}\" removed from your draft. Save the draft to keep this change.")
                }, colors = ButtonDefaults.textButtonColors(contentColor = Brand.Danger)) { Text("Remove") }
            }
        }
    }
    if (editable) OutlinedButton(onClick = { onEdit(null) }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(spec.addLabel)
    }
}

@Composable
private fun PersonalSection(vm: ProfileViewModel, data: JsonObject, editable: Boolean, onEdit: () -> Unit) {
    val p = data.obj("personal")
    val context = LocalContext.current
    KeyValueRow("Full name", p.str("fullName"))
    KeyValueRow("Phone", p.str("phone"))
    KeyValueRow("Email", vm.profile?.email)
    KeyValueRow("Address", p.str("address"))
    listOf("githubUrl" to "GitHub", "linkedinUrl" to "LinkedIn", "portfolioUrl" to "Portfolio").forEach { (k, l) ->
        val v = p.str(k)
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text(l, fontSize = 13.sp, color = Brand.Muted, modifier = Modifier.weight(0.42f))
            Text(v.ifEmpty { "Not provided" }, fontSize = 13.sp, color = if (v.isNotEmpty()) Brand.Primary else Brand.Ink, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(0.58f).then(if (v.isNotEmpty()) Modifier.clickable { runCatching { Files.openExternal(context, v) } } else Modifier))
        }
    }
    Spacer(Modifier.height(10.dp))
    Text("About Me", style = MaterialTheme.typography.titleSmall)
    var about by remember(p.str("about")) { mutableStateOf(p.str("about")) }
    if (editable) {
        Field(about, { about = it }, "About", singleLine = false, minLines = 3, maxLength = 2000,
            error = if (about.length > 2000) "About cannot exceed 2000 characters." else null)
        OutlinedButton(onClick = {
            vm.setSection("personal", vm.working.obj("personal").with("about", JsonPrimitive(about)))
            Toasts.info("About updated in your draft. Save the draft to keep this change.")
        }, enabled = about != p.str("about")) { Text("Update draft") }
    } else {
        Text(p.str("about").ifEmpty { "Not provided" }, style = MaterialTheme.typography.bodyMedium)
    }
    if (editable) Button(onClick = onEdit, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Edit personal details") }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkillsSection(vm: ProfileViewModel, data: JsonObject, editable: Boolean) {
    val skills = data.list("skills")
    var name by remember { mutableStateOf("") }
    var level by remember { mutableStateOf("INTERMEDIATE") }
    var error by remember { mutableStateOf<String?>(null) }
    if (skills.isEmpty()) Text("No skills added yet.", style = MaterialTheme.typography.bodyMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        skills.forEachIndexed { i, s ->
            val label = "${s.str("skillName")} · ${ProfileDraft.enumLabel(s.str("proficiency").ifEmpty { "INTERMEDIATE" })}"
            if (editable) InputChip(selected = false, onClick = {
                vm.working = vm.working.withList("skills", skills.filterIndexed { j, _ -> j != i })
                Toasts.info("\"${s.str("skillName")}\" removed from your draft. Save the draft to keep this change.")
            }, label = { Text(label) }, trailingIcon = { Icon(Icons.Outlined.Close, "Remove", Modifier.size(16.dp)) })
            else Pill(label, Brand.PrimaryDark, Brand.PrimarySoft)
        }
    }
    if (editable) {
        Spacer(Modifier.height(12.dp))
        Field(name, { name = it; error = null }, "Skill name", error = error, maxLength = 60)
        Dropdown("Proficiency", ProfileDraft.PROFICIENCIES, level, { level = it }, { ProfileDraft.enumLabel(it) })
        Spacer(Modifier.height(8.dp))
        Button(onClick = {
            val n = name.trim()
            error = when {
                n.isEmpty() -> "Skill name is required."
                skills.any { it.str("skillName").trim().equals(n, ignoreCase = true) } -> "\"$n\" is already in your skills."
                skills.size >= ProfileDraft.MAX_ITEMS -> "You can add at most ${ProfileDraft.MAX_ITEMS} skills."
                else -> null
            }
            if (error != null) return@Button
            vm.working = vm.working.withList("skills", skills + ProfileDraft.obj("id" to null, "skillName" to n, "proficiency" to level))
            name = ""
        }, modifier = Modifier.fillMaxWidth()) { Text("Add skill") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PersonalDetailsSheet(vm: ProfileViewModel, onDismiss: () -> Unit) {
    val start = vm.working.obj("personal")
    var p by remember { mutableStateOf(start) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val prof = vm.profile
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Color.White) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()).imePadding()) {
            Text("Personal details", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            fun set(k: String, v: String) { p = p.with(k, JsonPrimitive(v)); errors = errors - k }
            Field(p.str("fullName"), { set("fullName", it) }, "Full name *", error = errors["fullName"], maxLength = 120)
            Field(p.str("phone"), { set("phone", it) }, "Phone", error = errors["phone"], keyboardType = KeyboardType.Phone, maxLength = 20)
            Field(p.str("address"), { set("address", it) }, "Address", error = errors["address"], singleLine = false, minLines = 2, maxLength = 255)
            Field(p.str("githubUrl"), { set("githubUrl", it) }, "GitHub URL", error = errors["githubUrl"], keyboardType = KeyboardType.Uri, placeholder = "https://github.com/…")
            Field(p.str("linkedinUrl"), { set("linkedinUrl", it) }, "LinkedIn URL", error = errors["linkedinUrl"], keyboardType = KeyboardType.Uri, placeholder = "https://linkedin.com/in/…")
            Field(p.str("portfolioUrl"), { set("portfolioUrl", it) }, "Portfolio URL", error = errors["portfolioUrl"], keyboardType = KeyboardType.Uri, placeholder = "https://")
            Spacer(Modifier.height(8.dp))
            Text("Managed by the placement cell — contact them to correct it.", style = MaterialTheme.typography.bodySmall)
            KeyValueRow("Register number", prof?.rollNo)
            KeyValueRow("Email", prof?.email)
            KeyValueRow("Department", prof?.department)
            KeyValueRow("Batch", prof?.batch)
            KeyValueRow("Degree", prof?.degree)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(onClick = {
                    errors = ProfileDraft.validatePersonal(p)
                    if (errors.isNotEmpty()) return@Button
                    vm.setSection("personal", p); onDismiss()
                }, modifier = Modifier.weight(1f)) { Text("Update draft") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AcademicSheet(vm: ProfileViewModel, onDismiss: () -> Unit) {
    val start = vm.working.obj("academic")
    var cgpa by remember { mutableStateOf(start.str("cgpa")) }
    var semester by remember { mutableStateOf(start.str("semester").substringBefore('.').ifEmpty { null }) }
    var total by remember { mutableStateOf(start.str("totalBacklogs").substringBefore('.')) }
    var active by remember { mutableStateOf(start.str("activeBacklogs").substringBefore('.')) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Color.White) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()).imePadding()) {
            Text("Academic details", style = MaterialTheme.typography.titleLarge)
            Text("Your faculty advisor verifies these against your records.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            Field(cgpa, { cgpa = it; errors = errors - "cgpa" }, "CGPA", error = errors["cgpa"], keyboardType = KeyboardType.Decimal, maxLength = 5)
            Dropdown("Semester", (1..8).map { "$it" }, semester, { semester = it }, { "Semester $it" }, error = errors["semester"])
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(total, { total = it.filter(Char::isDigit); errors = errors - "totalBacklogs" }, "Total backlogs", Modifier.weight(1f), error = errors["totalBacklogs"], keyboardType = KeyboardType.Number, maxLength = 2)
                Field(active, { active = it.filter(Char::isDigit); errors = errors - "activeBacklogs" }, "Active backlogs", Modifier.weight(1f), error = errors["activeBacklogs"], keyboardType = KeyboardType.Number, maxLength = 2)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(onClick = {
                    val num = { s: String -> s.trim().takeIf { it.isNotEmpty() }?.let { v -> v.toDoubleOrNull()?.let { JsonPrimitive(it) } ?: JsonPrimitive(v) } ?: JsonNull }
                    val int = { s: String? -> s?.trim()?.takeIf { it.isNotEmpty() }?.toIntOrNull()?.let { JsonPrimitive(it) } ?: JsonNull }
                    val a = start.with("cgpa", num(cgpa)).with("semester", int(semester)).with("totalBacklogs", int(total)).with("activeBacklogs", int(active))
                    val forCheck = start.with("cgpa", JsonPrimitive(cgpa.trim())).with("semester", JsonPrimitive(semester ?: ""))
                        .with("totalBacklogs", JsonPrimitive(total)).with("activeBacklogs", JsonPrimitive(active))
                    errors = ProfileDraft.validateAcademic(forCheck)
                    if (errors.isNotEmpty()) return@Button
                    vm.setSection("academic", a); onDismiss()
                }, modifier = Modifier.weight(1f)) { Text("Update draft") }
            }
        }
    }
}

@Composable
private fun SubmitDialog(vm: ProfileViewModel, onDismiss: () -> Unit) {
    var note by remember { mutableStateOf("") }
    val sections = vm.changed
    if (sections.isEmpty() && !vm.hasUnsaved) {
        LaunchedEffect(Unit) { Toasts.info("Nothing to submit — your draft matches your verified profile."); onDismiss() }
        return
    }
    AlertDialog(
        onDismissRequest = { if (vm.busy == null) onDismiss() },
        containerColor = Color.White,
        title = { Text("Submit for verification") },
        text = {
            Column {
                Text("Your faculty advisor will review these sections: ${sections.joinToString(", ") { ProfileDraft.sectionLabel(it) }}.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Text("Editing is locked until they decide. You can withdraw the request at any time to make more changes.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                Field(note, { note = it }, "Note to your advisor (optional)", singleLine = false, minLines = 3, maxLength = 1000,
                    placeholder = "e.g. CGPA updated after semester 6 results; marksheet attached.",
                    error = if (note.length > 1000) "The note to your advisor cannot exceed 1000 characters." else null)
            }
        },
        confirmButton = {
            Button(onClick = { vm.submit(note) { onDismiss() } }, enabled = vm.busy == null) {
                if (vm.busy != null) CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp) else Text("Submit")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = vm.busy == null) { Text("Cancel") } },
    )
}
