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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.semantics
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
import com.gces.placement.student.update.AppUpdater
import com.gces.placement.student.core.*
import com.gces.placement.student.core.ProfileDraft.list
import com.gces.placement.student.core.ProfileDraft.obj
import com.gces.placement.student.core.ProfileDraft.str
import com.gces.placement.student.core.ProfileDraft.with
import com.gces.placement.student.core.ProfileDraft.withList
import com.gces.placement.student.data.ApiException
import com.gces.placement.student.data.DraftResponse
import com.gces.placement.student.data.StudentProfile
import com.gces.placement.student.ui.LocalShell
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

private data class SectionRow(val key: String, val title: String, val subtitle: String, val icon: ImageVector, val short: String)

private val SECTIONS = listOf(
    SectionRow("PERSONAL", "Personal & Contact Details", "Name, contact details and profile links.", Icons.Outlined.Person, "Personal & contact"),
    SectionRow("ACADEMIC", "Academic Overview", "CGPA, backlogs and semester are verified by your faculty advisor.", Icons.Outlined.School, "Academic details"),
    SectionRow("SKILLS", "Technical Skills", "Languages, frameworks and tools you know.", Icons.Outlined.Code, "Skills"),
    SectionRow("PROJECTS", "Projects Showcase", "What you have built.", Icons.Outlined.Lightbulb, "Projects"),
    SectionRow("EXPERIENCE", "Internships & Experience", "Internships and work experience.", Icons.Outlined.BusinessCenter, "Internships & experience"),
    SectionRow("CERTIFICATIONS", "Certifications", "Courses and certificates.", Icons.Outlined.WorkspacePremium, "Certifications"),
    SectionRow("ACHIEVEMENTS", "Achievements", "Awards, hackathons and recognitions.", Icons.Outlined.EmojiEvents, "Achievements"),
    SectionRow("RESUME", "Resume", "PDF up to 10 MB. Recruiters see the resume once approved.", Icons.Outlined.Description, "Resume"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(nav: NavHostController) {
    val vm: ProfileViewModel = viewModel()
    val shell = LocalShell.current
    val scope = rememberCoroutineScope()
    var openSection by remember { mutableStateOf<String?>(null) }
    var settings by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmWithdraw by remember { mutableStateOf(false) }
    var changePassword by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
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
        when {
            vm.loading -> { ScreenTitle("My profile"); LoadingBox("Loading your profile…") }
            vm.loadError != null && vm.draft == null -> {
                ScreenTitle("My profile")
                MessageState("Failed to Load Profile", vm.loadError, icon = Icons.Outlined.ErrorOutline, error = true,
                    action = "Try Again", onAction = { vm.load() })
                AccountGroup(
                    Modifier.padding(horizontal = 20.dp), status = shell.draftStatus,
                    onVerification = { nav.navigate(Routes.verification()) },
                    onChangePassword = { changePassword = true }, onSignOut = { confirmSignOut = true },
                )
            }
            else -> PullToRefreshBox(isRefreshing = refreshing, onRefresh = {
                if (vm.hasUnsaved) { vm.refreshProfile(); return@PullToRefreshBox }
                scope.launch { refreshing = true; vm.load(); kotlinx.coroutines.delay(400); refreshing = false }
            }) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    ProfileHero(vm, onSettings = { settings = true })
                    SummaryCard(vm, Modifier.overlapUp(44.dp).padding(horizontal = 20.dp))
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        Spacer(Modifier.height(14.dp))
                        StatusBanner(
                            vm, onSubmit = { submitting = true }, onWithdraw = { confirmWithdraw = true },
                            onOpenVerification = { nav.navigate(Routes.verification()) },
                        )
                        if (vm.viewOfficial) {
                            Spacer(Modifier.height(14.dp))
                            NoticeCard(
                                "Viewing your verified profile", "This is what recruiters see. Tap to go back to your draft.", Icons.Outlined.Visibility,
                                bg = Brand.PrimaryWash, line = Brand.PrimaryBorder, tileBg = Brand.PrimaryTint, fg = Brand.Primary, text = Brand.PrimaryDark,
                                onClick = { vm.viewOfficial = false },
                            )
                        }
                        PlacementCard(vm)
                        SectionLabel("Profile sections")
                        ListGroup {
                            SECTIONS.forEachIndexed { i, s ->
                                SectionListRow(s, vm, first = i == 0) { openSection = s.key }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        AccountGroup(
                            status = vm.draft?.status ?: shell.draftStatus,
                            onVerification = { nav.navigate(Routes.verification()) },
                            onChangePassword = { changePassword = true }, onSignOut = { confirmSignOut = true },
                        )
                        Spacer(Modifier.height(24.dp))
                    }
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
                Text("Profile settings", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink, modifier = Modifier.padding(horizontal = 20.dp))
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
    if (confirmSignOut) {
        ConfirmDialog(
            title = "Sign out?",
            message = if (vm.hasUnsaved) "You have unsaved changes in your profile draft. They will be lost if you sign out now."
            else "You will need your register number and password to sign in again.",
            confirm = "Sign out",
            onDismiss = { confirmSignOut = false },
            onConfirm = { confirmSignOut = false; shell.logout() },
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

/** Pulls the element up by [by] (it draws over the one above and takes that much less room), like a negative top margin. */
private fun Modifier.overlapUp(by: androidx.compose.ui.unit.Dp): Modifier = layout { m, c ->
    val p = m.measure(c)
    val shift = by.roundToPx()
    layout(p.width, (p.height - shift).coerceAtLeast(0)) { p.place(0, -shift) }
}

@Composable
private fun SettingsItem(label: String, icon: ImageVector, danger: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (danger) Brand.Danger else Brand.Body, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, color = if (danger) Brand.Danger else Brand.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Navy header: title + settings, gold avatar (or photo), name, programme line and register number. */
@Composable
private fun ProfileHero(vm: ProfileViewModel, onSettings: () -> Unit) {
    val p = vm.profile
    val personal = vm.shown.obj("personal")
    val academic = vm.shown.obj("academic")
    val name = personal.str("fullName").ifEmpty { p?.fullName ?: "Student" }
    NavyHero(
        shape = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp), ringSize = 200.dp,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 64.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("My profile", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1f))
            SquareIconButton(Icons.Outlined.Settings, "Profile settings", onSettings, bg = Color.White.copy(alpha = 0.12f), tint = Color.White)
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            GoldAvatar(name, personal.str("avatarUrl").ifEmpty { p?.avatarUrl })
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(name, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 27.sp)
                val batch = p?.batch?.replace("-", "–")
                val line = listOfNotNull(
                    p?.degree ?: p?.department,
                    academic.str("semester").ifEmpty { null }?.let { "Sem ${it.substringBefore('.')}" },
                    batch?.let { "Batch $it" },
                ).joinToString(" · ")
                if (line.isNotEmpty()) Text(line, fontSize = 13.sp, color = Brand.NavyText, modifier = Modifier.padding(top = 2.dp))
                p?.rollNo?.let { Text("Reg. no. $it", fontSize = 13.sp, color = Brand.NavyText, modifier = Modifier.padding(top = 2.dp)) }
            }
        }
    }
}

@Composable
private fun GoldAvatar(name: String?, url: String?) {
    val mod = Modifier.size(72.dp).clip(CircleShape).border(3.dp, Color.White.copy(alpha = 0.3f), CircleShape)
    val initial: @Composable () -> Unit = {
        Box(mod.background(Brand.Gold), contentAlignment = Alignment.Center) {
            Text((name?.trim()?.firstOrNull() ?: 'S').uppercase(), color = Brand.OnGold, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp)
        }
    }
    if (url.isNullOrBlank()) { initial(); return }
    coil.compose.SubcomposeAsyncImage(
        model = StudentApp.instance.api.client.url(url), contentDescription = name,
        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = mod, loading = { initial() }, error = { initial() },
    )
}

/** White card overlapping the header: CGPA, active backlogs and profile completion. */
@Composable
private fun SummaryCard(vm: ProfileViewModel, modifier: Modifier = Modifier) {
    val p = vm.profile
    val academic = vm.shown.obj("academic")
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier.fillMaxWidth()
            .shadow(12.dp, shape, ambientColor = Brand.Navy.copy(alpha = 0.18f), spotColor = Brand.Navy.copy(alpha = 0.18f))
            .clip(shape).background(Color.White).padding(vertical = 16.dp, horizontal = 8.dp)
            .height(IntrinsicSize.Min),
    ) {
        SummaryStat("CGPA", academic.str("cgpa").ifEmpty { p?.cgpa?.let { trimNumber(it) } ?: "—" }, Brand.Ink, Modifier.weight(1f))
        VerticalDivider(color = Brand.Divider, thickness = 1.dp)
        SummaryStat("Backlogs", academic.str("activeBacklogs").ifEmpty { p?.activeBacklogs?.toString() ?: "0" }.substringBefore('.'), Brand.Ink, Modifier.weight(1f))
        VerticalDivider(color = Brand.Divider, thickness = 1.dp)
        SummaryStat("Complete", "${p?.profileCompletionPercent ?: 0}%", Brand.Primary, Modifier.weight(1f))
    }
}

@Composable
private fun SummaryStat(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, color = color, maxLines = 1)
        Text(label, fontSize = 12.sp, color = Brand.Body)
    }
}

/** A notice card with optional action buttons underneath (Save / Submit / Withdraw). */
@Composable
private fun StatusNotice(
    title: String, message: String?, icon: ImageVector,
    bg: Color, line: Color, tileBg: Color, fg: Color, text: Color,
    onClick: (() -> Unit)?, actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Column {
        NoticeCard(title, message, icon, bg = bg, line = line, tileBg = tileBg, fg = fg, text = text, onClick = onClick)
        if (actions != null) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), content = actions)
        }
    }
}

@Composable
private fun StatusBanner(vm: ProfileViewModel, onSubmit: () -> Unit, onWithdraw: () -> Unit, onOpenVerification: () -> Unit) {
    val d = vm.draft ?: return
    val scope = rememberCoroutineScope()
    if (d.lifecycleStatus != null && d.lifecycleStatus != "ACTIVE") {
        StatusNotice(
            "Account ${d.lifecycleStatus.lowercase()}", "Your profile is read-only. Contact the placement cell if this is a mistake.", Icons.Outlined.Lock,
            Brand.WarningWash, Brand.WarningLine, Brand.WarningTile, Brand.WarningDeep, Brand.WarningText, onClick = null,
        )
        return
    }
    when (ProfileDraft.bannerState(d.status, d.profileVerificationStatus, vm.hasUnsaved, vm.changed)) {
        "PENDING" -> StatusNotice(
            "Editing locked while under review", "Withdraw the request to make more changes", Icons.Outlined.Lock,
            Brand.WarningWash, Brand.WarningLine, Brand.WarningTile, Brand.WarningDeep, Brand.WarningText, onClick = onOpenVerification,
        ) {
            PrimaryButton("Withdraw request", onWithdraw, Modifier.weight(1f), tone = ButtonTone.WARNING_OUTLINE, height = 44.dp, enabled = vm.busy == null)
        }
        "REJECTED" -> StatusNotice(
            "Changes requested by advisor", d.reviewComment ?: "Review the comments in each section, edit and resubmit.", Icons.Outlined.Feedback,
            Brand.DangerSoft, Brand.DangerLine, Brand.DangerLine.copy(alpha = 0.6f), Brand.Danger, Brand.Danger, onClick = onOpenVerification,
        ) {
            PrimaryButton("Submit for review", onSubmit, Modifier.weight(1f), height = 44.dp, enabled = vm.busy == null)
        }
        "CHANGES" -> StatusNotice(
            if (vm.hasUnsaved) "Unsaved draft changes" else "Draft ready to submit",
            Dates.formatDateTime(d.updatedAt)?.let { "Updated: $it" } ?: "Changed: ${vm.changed.joinToString(", ") { ProfileDraft.sectionLabel(it) }}",
            Icons.Outlined.EditNote,
            Brand.PrimaryWash, Brand.PrimaryBorder, Brand.PrimaryTint, Brand.Primary, Brand.PrimaryDark, onClick = null,
        ) {
            if (vm.hasUnsaved) PrimaryButton(
                "Save draft", { scope.launch { vm.save() } }, Modifier.weight(1f), tone = ButtonTone.SOFT, height = 44.dp,
                enabled = vm.busy == null, busy = vm.busy == "save",
            )
            PrimaryButton("Submit for review", onSubmit, Modifier.weight(1f), height = 44.dp, enabled = vm.busy == null && vm.editable)
        }
        "VERIFIED" -> StatusNotice(
            "Profile verified", "Approved by your faculty advisor.", Icons.Outlined.Verified,
            Brand.SuccessSoft, Brand.SuccessLine, Brand.SuccessLine.copy(alpha = 0.6f), Brand.Success, Brand.SuccessText, onClick = onOpenVerification,
        )
        else -> StatusNotice(
            "Not submitted for verification", "Fill in your details, then submit them for your advisor's review.", Icons.Outlined.Info,
            Color.White, Brand.Line, Brand.Slate100, Brand.Body, Brand.Muted, onClick = onOpenVerification,
        )
    }
}

@Composable
private fun PlacementCard(vm: ProfileViewModel) {
    val p = vm.profile ?: return
    Spacer(Modifier.height(14.dp))
    AppCard {
        val placed = p.placementStatus == "PLACED"
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (placed) IconTile(Icons.Outlined.WorkspacePremium, Brand.SuccessSoft, Brand.Success, 42.dp)
            else IconTile(Icons.Outlined.Work, Brand.PrimarySoft, Brand.Primary, 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (placed) {
                    Text("Placed at ${p.placedCompany?.name ?: "—"}", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Brand.SuccessDeep)
                    val sub = listOfNotNull(Ctc.format(p.placedCtc), Dates.format(p.placedOn)).joinToString(" · ")
                    if (sub.isNotEmpty()) Text(sub, fontSize = 13.sp, color = Brand.Body)
                } else {
                    Text("Not placed yet", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink)
                    Text(if (p.isOpenToOpportunities == true) "Open to active campus drives" else "Not seeking opportunities right now", fontSize = 13.sp, color = Brand.Body)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = Brand.Divider, thickness = 1.dp)
        val open = p.isOpenToOpportunities == true
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(
                value = open, enabled = vm.busy == null, role = androidx.compose.ui.semantics.Role.Switch,
                onValueChange = { vm.setOpen(it) },
            ).padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Open to opportunities", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Brand.Ink, modifier = Modifier.weight(1f))
            Switch(
                checked = open, enabled = vm.busy == null, onCheckedChange = null,
                colors = SwitchDefaults.colors(checkedTrackColor = Brand.Primary, uncheckedTrackColor = Brand.Track, uncheckedBorderColor = Brand.Track, uncheckedThumbColor = Color.White),
            )
        }
    }
}

/** One row of the "Profile sections" list: title, status / count on the right, the advisor's comment underneath. */
@Composable
private fun SectionListRow(s: SectionRow, vm: ProfileViewModel, first: Boolean, onOpen: () -> Unit) {
    val d = vm.draft
    val field = ProfileDraft.SECTION_FIELDS.getValue(s.key)
    val count = when (s.key) { "PERSONAL", "ACADEMIC", "RESUME" -> null; else -> vm.shown.list(field).size }
    val sectionChanged = s.key in vm.changed || (d != null && ProfileDraft.sectionDiffers(s.key, vm.working, d.data))
    val comment = d?.sectionComments?.get(s.key)
    Column {
        if (!first) HorizontalDivider(color = Brand.Divider, thickness = 1.dp)
        Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(s.short, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Brand.Ink, modifier = Modifier.weight(1f))
                when {
                    d?.status == "PENDING" && s.key in d.changedSections -> Pill("In review", Brand.WarningDeep, Brand.WarningSoft)
                    sectionChanged && !vm.viewOfficial -> Pill("Changed", Brand.Primary, Brand.PrimarySoft)
                    s.key == "RESUME" -> when {
                        vm.shown.obj("resume").str("resumeUrl").isNotEmpty() -> StatusWord("Uploaded", Brand.Success)
                        vm.editable -> StatusWord("Add", Brand.Primary)
                        else -> StatusWord("View", Brand.Muted)
                    }
                    count != null && count > 0 -> Text("$count", fontSize = 13.sp, color = Brand.Body)
                    count == 0 -> if (vm.editable) StatusWord("Add", Brand.Primary) else StatusWord("View", Brand.Muted)
                    d?.profileVerificationStatus == "VERIFIED" && !sectionChanged -> StatusWord("Verified", Brand.Success)
                    else -> StatusWord(if (vm.editable) "Edit" else "View", Brand.Muted)
                }
                Spacer(Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Brand.Faint, modifier = Modifier.size(20.dp))
            }
            if (!comment.isNullOrBlank()) {
                Text("Advisor: $comment", fontSize = 12.sp, color = Brand.Danger, modifier = Modifier.padding(bottom = 4.dp))
            }
        }
    }
}

@Composable
private fun StatusWord(text: String, color: Color) {
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color)
}

/** Account rows at the bottom: verification, change password, sign out. */
@Composable
private fun AccountGroup(
    modifier: Modifier = Modifier, status: String?,
    onVerification: () -> Unit, onChangePassword: () -> Unit, onSignOut: () -> Unit,
) {
    ListGroup(modifier) {
        ListRow("Profile verification", onVerification, first = true, leading = Icons.Outlined.VerifiedUser, trailing = {
            when (status) {
                "PENDING" -> StatusWord("Pending", Brand.WarningDeep)
                "REJECTED" -> StatusWord("Returned", Brand.Danger)
                "DRAFT" -> StatusWord("Draft", Brand.Primary)
                else -> Unit
            }
        })
        ListRow("Change password", onChangePassword, leading = Icons.Outlined.Password)
        AppUpdateRow()
        ListRow("Sign out", onSignOut, titleColor = Brand.Danger, bold = true, leading = Icons.AutoMirrored.Outlined.Logout, chevron = false)
    }
}


/** "App version" row: shows the installed version and checks GitHub Releases for a newer build. */
@Composable
private fun AppUpdateRow() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val available by AppUpdater.available.collectAsState()
    var checking by remember { mutableStateOf(false) }
    ListRow("App version ${com.gces.placement.student.BuildConfig.VERSION_NAME}", {
        if (available != null) { AppUpdater.dialogOpen.value = true; return@ListRow }
        if (checking) return@ListRow
        if (!AppUpdater.enabled) {
            if (com.gces.placement.student.BuildConfig.DEBUG) {
                android.widget.Toast.makeText(context, "Updates are checked in release builds only.", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                AppUpdater.openStore(context) // Google Play build: Play delivers updates
            }
            return@ListRow
        }
        checking = true
        scope.launch {
            val message = try {
                if (AppUpdater.check(quiet = false) != null) { AppUpdater.dialogOpen.value = true; null } else "You have the latest version."
            } catch (e: Exception) {
                "Could not check for updates. Try again later."
            }
            checking = false
            message?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() }
        }
    }, leading = Icons.Outlined.SystemUpdate, trailing = {
        when {
            checking -> CircularProgressIndicator(Modifier.size(16.dp), color = Brand.Primary, strokeWidth = 2.dp)
            available != null -> StatusWord("Update available", Brand.Primary)
            else -> StatusWord("Check for updates", Brand.Muted)
        }
    })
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(row.icon, Brand.PrimarySoft, Brand.Primary, 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(row.title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink)
                    Text(row.subtitle, fontSize = 13.sp, color = Brand.Muted)
                }
            }
            Spacer(Modifier.height(16.dp))
            if (!comment.isNullOrBlank()) {
                NoticeCard(
                    "Advisor's comment", comment, Icons.Outlined.Feedback,
                    bg = Brand.DangerSoft, line = Brand.DangerLine, tileBg = Brand.DangerLine.copy(alpha = 0.6f), fg = Brand.Danger, text = Brand.Danger,
                )
                Spacer(Modifier.height(12.dp))
            }
            if (!editable && !vm.viewOfficial && vm.draft?.status == "PENDING") {
                NoticeCard("Editing is locked while your request is under review.", null, Icons.Outlined.Lock)
                Spacer(Modifier.height(12.dp))
            }
            when (key) {
                "PERSONAL" -> PersonalSection(vm, data, editable, onEdit = { personalEdit = true })
                "ACADEMIC" -> {
                    val a = data.obj("academic")
                    KeyValueRow("CGPA", a.str("cgpa"))
                    KeyValueRow("Semester", a.str("semester").substringBefore('.').ifEmpty { null })
                    KeyValueRow("Total backlogs", a.str("totalBacklogs").substringBefore('.').ifEmpty { null })
                    KeyValueRow("Active backlogs", a.str("activeBacklogs").substringBefore('.').ifEmpty { null })
                    if (editable) PrimaryButton("Edit academic details", { academicEdit = true }, Modifier.padding(top = 12.dp), height = 48.dp, leading = Icons.Outlined.Edit)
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
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton(
                            if (vm.hasUnsaved) "Full form (save your draft first)" else "Open full project form",
                            { onDismiss(); nav.navigate(Routes.ADD_PROJECT) }, tone = ButtonTone.SOFT, height = 48.dp, enabled = !vm.hasUnsaved,
                        )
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
                PrimaryButton("Save draft", { scope.launch { if (vm.save()) onDismiss() } }, enabled = vm.busy == null, busy = vm.busy == "save")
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
        Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(18.dp)).background(Brand.Slate50).border(1.dp, Brand.Divider, RoundedCornerShape(18.dp)).padding(14.dp)) {
            render(item)
            if (editable) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onEdit(i) }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Edit", fontWeight = FontWeight.Bold) }
                TextButton(onClick = {
                    vm.working = vm.working.withList(field, items.filterIndexed { j, _ -> j != i })
                    Toasts.info("\"${ProfileDraft.itemLabel(spec.key, item)}\" removed from your draft. Save the draft to keep this change.")
                }, colors = ButtonDefaults.textButtonColors(contentColor = Brand.Danger), modifier = Modifier.heightIn(min = 44.dp)) { Text("Remove", fontWeight = FontWeight.Bold) }
            }
        }
    }
    if (editable) PrimaryButton(spec.addLabel, { onEdit(null) }, tone = ButtonTone.SOFT, height = 48.dp, leading = Icons.Outlined.Add)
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
        PrimaryButton("Update draft", {
            vm.setSection("personal", vm.working.obj("personal").with("about", JsonPrimitive(about)))
            Toasts.info("About updated in your draft. Save the draft to keep this change.")
        }, tone = ButtonTone.SOFT, height = 44.dp, fill = false, enabled = about != p.str("about"))
    } else {
        Text(p.str("about").ifEmpty { "Not provided" }, style = MaterialTheme.typography.bodyMedium)
    }
    if (editable) PrimaryButton("Edit personal details", onEdit, Modifier.padding(top = 12.dp), height = 48.dp, leading = Icons.Outlined.Edit)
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
        PrimaryButton("Add skill", {
            val n = name.trim()
            error = when {
                n.isEmpty() -> "Skill name is required."
                skills.any { it.str("skillName").trim().equals(n, ignoreCase = true) } -> "\"$n\" is already in your skills."
                skills.size >= ProfileDraft.MAX_ITEMS -> "You can add at most ${ProfileDraft.MAX_ITEMS} skills."
                else -> null
            }
            if (error != null) return@PrimaryButton
            vm.working = vm.working.withList("skills", skills + ProfileDraft.obj("id" to null, "skillName" to n, "proficiency" to level))
            name = ""
        }, height = 48.dp, leading = Icons.Outlined.Add)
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
            Text("Personal details", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink)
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
                PrimaryButton("Cancel", onDismiss, Modifier.weight(1f), tone = ButtonTone.SOFT, height = 48.dp)
                PrimaryButton("Update draft", {
                    errors = ProfileDraft.validatePersonal(p)
                    if (errors.isNotEmpty()) return@PrimaryButton
                    vm.setSection("personal", p); onDismiss()
                }, Modifier.weight(1f), height = 48.dp)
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
            Text("Academic details", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink)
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
                PrimaryButton("Cancel", onDismiss, Modifier.weight(1f), tone = ButtonTone.SOFT, height = 48.dp)
                PrimaryButton("Update draft", {
                    val num = { s: String -> s.trim().takeIf { it.isNotEmpty() }?.let { v -> v.toDoubleOrNull()?.let { JsonPrimitive(it) } ?: JsonPrimitive(v) } ?: JsonNull }
                    val int = { s: String? -> s?.trim()?.takeIf { it.isNotEmpty() }?.toIntOrNull()?.let { JsonPrimitive(it) } ?: JsonNull }
                    val a = start.with("cgpa", num(cgpa)).with("semester", int(semester)).with("totalBacklogs", int(total)).with("activeBacklogs", int(active))
                    val forCheck = start.with("cgpa", JsonPrimitive(cgpa.trim())).with("semester", JsonPrimitive(semester ?: ""))
                        .with("totalBacklogs", JsonPrimitive(total)).with("activeBacklogs", JsonPrimitive(active))
                    errors = ProfileDraft.validateAcademic(forCheck)
                    if (errors.isNotEmpty()) return@PrimaryButton
                    vm.setSection("academic", a); onDismiss()
                }, Modifier.weight(1f), height = 48.dp)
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
        shape = RoundedCornerShape(24.dp),
        title = { Text("Submit for verification", style = MaterialTheme.typography.titleMedium) },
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
            Button(onClick = { vm.submit(note) { onDismiss() } }, enabled = vm.busy == null, shape = RoundedCornerShape(14.dp)) {
                if (vm.busy != null) CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp) else Text("Submit")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = vm.busy == null) { Text("Cancel") } },
    )
}
