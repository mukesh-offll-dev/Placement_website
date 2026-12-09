package com.gces.placement.student.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gces.placement.student.StudentApp
import com.gces.placement.student.core.Files
import com.gces.placement.student.core.Passwords
import com.gces.placement.student.core.ProfileDraft
import com.gces.placement.student.core.ProfileDraft.str
import com.gces.placement.student.core.ProfileDraft.strings
import com.gces.placement.student.core.ProfileDraft.bool
import com.gces.placement.student.data.ApiException
import com.gces.placement.student.ui.components.*
import com.gces.placement.student.ui.theme.Brand
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

// ------------------------------------------------------------------ generic item editor (ItemEditorModal)

enum class FieldType { TEXT, MULTILINE, URL, DATE, SELECT, CHECK, TAGS, FILE }

data class FieldSpec(
    val key: String,
    val label: String,
    val type: FieldType = FieldType.TEXT,
    val required: Boolean = false,
    val max: Int? = null,
    val options: List<String> = emptyList(),
    val fileSection: String? = null,
    val fileTypes: List<String> = Files.DEFAULT_EXTENSIONS,
    /** Disabled (and cleared) while this boolean field is true (endDate while isCurrent). */
    val disabledBy: String? = null,
    val default: String? = null,
)

data class ListSectionSpec(
    val key: String,
    val title: String,
    val addLabel: String,
    val fields: List<FieldSpec>,
    val validate: (JsonObject) -> Map<String, String>,
)

val EXPERIENCE_SPEC = ListSectionSpec(
    "EXPERIENCE", "Internships & Work Experience", "Add Internship",
    listOf(
        FieldSpec("jobRole", "Role / position", required = true, max = 120),
        FieldSpec("company", "Company", required = true, max = 150),
        FieldSpec("experienceType", "Type", FieldType.SELECT, options = ProfileDraft.EXPERIENCE_TYPES, default = "INTERNSHIP"),
        FieldSpec("location", "Location", max = 120),
        FieldSpec("startDate", "Start date", FieldType.DATE, required = true),
        FieldSpec("endDate", "End date", FieldType.DATE, disabledBy = "isCurrent"),
        FieldSpec("isCurrent", "I currently work / intern here", FieldType.CHECK),
        FieldSpec("description", "Description", FieldType.MULTILINE, max = 2000),
    ),
    ProfileDraft::validateExperience,
)

val PROJECT_SPEC = ListSectionSpec(
    "PROJECTS", "Projects Showcase", "Add Project",
    listOf(
        FieldSpec("title", "Title", required = true, max = 150),
        FieldSpec("description", "Description", FieldType.MULTILINE, max = 2000),
        FieldSpec("techStack", "Tech stack", FieldType.TAGS),
        FieldSpec("liveUrl", "Live URL", FieldType.URL, max = 1000),
        FieldSpec("repoUrl", "Repository URL", FieldType.URL, max = 1000),
        FieldSpec("mediaUrl", "Media (image or PDF)", FieldType.FILE, fileSection = "PROJECTS", fileTypes = Files.PROJECT_MEDIA),
    ),
    ProfileDraft::validateProject,
)

val CERTIFICATION_SPEC = ListSectionSpec(
    "CERTIFICATIONS", "Certifications", "Add Certification",
    listOf(
        FieldSpec("name", "Certification name", required = true, max = 150),
        FieldSpec("issuer", "Issuer", max = 150),
        FieldSpec("issueDate", "Issue date", FieldType.DATE),
        FieldSpec("expiryDate", "Expiry date", FieldType.DATE),
        FieldSpec("credentialId", "Credential ID", max = 100),
        FieldSpec("credentialUrl", "Credential URL", FieldType.URL, max = 1000),
        FieldSpec("fileUrl", "Certificate file", FieldType.FILE, fileSection = "CERTIFICATIONS"),
    ),
    ProfileDraft::validateCertification,
)

val ACHIEVEMENT_SPEC = ListSectionSpec(
    "ACHIEVEMENTS", "Achievements", "Add Achievement",
    listOf(
        FieldSpec("title", "Title", required = true, max = 150),
        FieldSpec("achievedOn", "Date", FieldType.DATE),
        FieldSpec("description", "Description", FieldType.MULTILINE, max = 2000),
        FieldSpec("fileUrl", "Proof file", FieldType.FILE, fileSection = "ACHIEVEMENTS"),
    ),
    ProfileDraft::validateAchievement,
)

/** Edits one list entry; blank strings become null, endDate is cleared when isCurrent. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemEditorSheet(
    spec: ListSectionSpec, initial: JsonObject?, extraValidate: (JsonObject) -> String? = { null },
    onSave: (JsonObject) -> Unit, onDismiss: () -> Unit,
) {
    var item by remember {
        mutableStateOf(initial ?: JsonObject(spec.fields.mapNotNull { f -> f.default?.let { f.key to JsonPrimitive(it) } }.toMap()))
    }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var formError by remember { mutableStateOf<String?>(null) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = Color.White) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()).imePadding()) {
            Text(
                if (initial == null) spec.addLabel else "Edit ${ProfileDraft.itemLabel(spec.key, initial)}",
                fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(spec.title, fontSize = 13.sp, color = Brand.Muted)
            Spacer(Modifier.height(12.dp))
            spec.fields.forEach { f ->
                ItemField(f, item, errors[f.key]) { item = it; errors = errors - f.key }
            }
            formError?.let { ErrorBanner(it); Spacer(Modifier.height(8.dp)) }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Cancel", onDismiss, Modifier.weight(1f), tone = ButtonTone.SOFT, height = 48.dp)
                PrimaryButton(if (initial == null) "Add" else "Save", {
                    var cleaned = clean(item, spec)
                    errors = spec.validate(cleaned)
                    formError = if (errors.isEmpty()) extraValidate(cleaned) else null
                    if (errors.isEmpty() && formError == null) onSave(cleaned)
                }, Modifier.weight(1f), height = 48.dp)
            }
        }
    }
}

/** Blank strings → null; endDate/endYear null when isCurrent. Unknown keys (id, _fileName…) are kept. */
fun clean(item: JsonObject, spec: ListSectionSpec): JsonObject {
    val m = item.toMutableMap()
    spec.fields.forEach { f ->
        val v = m[f.key]
        if (v is JsonPrimitive && v.isString && v.content.isBlank()) m[f.key] = JsonNull
        if (f.disabledBy != null && (m[f.disabledBy] as? JsonPrimitive)?.content == "true") m[f.key] = JsonNull
    }
    return JsonObject(m)
}

@Composable
fun ItemField(f: FieldSpec, item: JsonObject, error: String?, onChange: (JsonObject) -> Unit) {
    val disabled = f.disabledBy != null && item.bool(f.disabledBy)
    val label = f.label + if (f.required) " *" else ""
    // Text is stored exactly as typed (blank → null happens on save in clean()).
    fun set(v: Any?) = onChange(JsonObject(item.toMutableMap().apply { put(f.key, if (v is String) JsonPrimitive(v) else ProfileDraft.toJson(v)) }))
    when (f.type) {
        FieldType.TEXT, FieldType.URL -> Field(item.str(f.key), { set(it) }, label, error = error, maxLength = f.max,
            keyboardType = if (f.type == FieldType.URL) KeyboardType.Uri else KeyboardType.Text,
            placeholder = if (f.type == FieldType.URL) "https://" else null, enabled = !disabled)
        FieldType.MULTILINE -> Field(item.str(f.key), { set(it) }, label, error = error, singleLine = false, minLines = 3, maxLength = f.max)
        FieldType.DATE -> DateField(item.str(f.key), { set(it) }, label, error, enabled = !disabled)
        FieldType.SELECT -> Dropdown(label, f.options, item.str(f.key).ifEmpty { null }, { set(it) }, { ProfileDraft.enumLabel(it) }, error = error)
        FieldType.CHECK -> Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp))
                .toggleable(value = item.bool(f.key), role = Role.Checkbox) { set(it) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(item.bool(f.key), null, colors = CheckboxDefaults.colors(checkedColor = Brand.Primary, uncheckedColor = Brand.Faint))
            Spacer(Modifier.width(10.dp))
            Text(f.label, fontSize = 14.sp, color = Brand.Ink)
        }
        FieldType.TAGS -> TagsField(item.strings(f.key), { set(JsonArray(it.map { t -> JsonPrimitive(t) })) }, label, error)
        FieldType.FILE -> FileField(
            label = f.label, url = item.str(f.key).ifEmpty { null }, displayName = item.str("_" + f.key + "Name").ifEmpty { null },
            section = f.fileSection, allowed = f.fileTypes, error = error,
            onChange = { url, name ->
                onChange(JsonObject(item.toMutableMap().apply {
                    put(f.key, url?.let { JsonPrimitive(it) } ?: JsonNull)
                    if (name != null) put("_" + f.key + "Name", JsonPrimitive(name)) else remove("_" + f.key + "Name")
                }))
            },
        )
    }
    Spacer(Modifier.height(4.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(value: String, onChange: (String) -> Unit, label: String, error: String?, enabled: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    Field(
        value, onChange, label, error = error, placeholder = "YYYY-MM-DD", enabled = enabled, maxLength = 10,
        trailing = { IconButton(onClick = { open = true }, enabled = enabled) { Icon(Icons.Outlined.CalendarMonth, "Pick date") } },
    )
    if (open) {
        val initial = runCatching { LocalDate.parse(value).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagsField(tags: List<String>, onChange: (List<String>) -> Unit, label: String, error: String?, suggestions: List<String> = emptyList()) {
    var input by remember { mutableStateOf("") }
    fun add(raw: String) {
        val parts = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return
        val next = tags.toMutableList()
        parts.forEach { p -> if (next.none { it.equals(p, ignoreCase = true) } && next.size < ProfileDraft.MAX_TECH) next += p.take(60) }
        onChange(next); input = ""
    }
    OutlinedTextField(
        value = input,
        onValueChange = { v -> if (v.endsWith(",")) add(v) else input = v },
        label = { Text(label) }, singleLine = true, isError = error != null,
        supportingText = { Text(error ?: "Press Enter or comma to add · ${tags.size}/${ProfileDraft.MAX_TECH}", color = if (error != null) Brand.Danger else Brand.Muted) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { add(input) }),
        trailingIcon = { IconButton(onClick = { add(input) }) { Icon(Icons.Outlined.Add, "Add") } },
        shape = RoundedCornerShape(16.dp), colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
    )
    if (tags.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tags.forEach { t ->
                InputChip(
                    selected = false, onClick = { onChange(tags - t) }, label = { Text(t, fontWeight = FontWeight.SemiBold) },
                    trailingIcon = { Icon(Icons.Outlined.Close, "Remove $t", Modifier.size(16.dp)) },
                    shape = RoundedCornerShape(50),
                    colors = InputChipDefaults.inputChipColors(containerColor = Brand.PrimarySoft, labelColor = Brand.PrimaryDark, trailingIconColor = Brand.PrimaryDark),
                    border = null,
                )
            }
        }
    }
    val remaining = suggestions.filter { s -> tags.none { it.equals(s, ignoreCase = true) } }
    if (remaining.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        Text("Suggestions", style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            remaining.forEach { s ->
                SuggestionChip(
                    onClick = { add(s) }, label = { Text(s, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    shape = RoundedCornerShape(50), border = BorderStroke(1.dp, Brand.ChipLine),
                    colors = SuggestionChipDefaults.suggestionChipColors(containerColor = Color.White, labelColor = Brand.Slate700),
                )
            }
        }
    }
}

/**
 * VerificationFileField: uploads to POST /student/verification/files and puts the returned URL in the draft.
 * View opens it (with the bearer token); Replace uploads a new one; Remove only clears the draft reference.
 */
@Composable
fun FileField(
    label: String, url: String?, displayName: String?, section: String?, allowed: List<String>,
    onChange: (url: String?, name: String?) -> Unit, error: String? = null, readOnly: Boolean = false,
) {
    val context = LocalContext.current
    val api = StudentApp.instance.api
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val mimes = allowed.map {
        when (it) { "pdf" -> "application/pdf"; "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "webp" -> "image/webp"; else -> "*/*" }
    }.distinct().toTypedArray()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                val picked = Files.read(context, uri, allowed)
                val up = api.uploadVerificationFile(picked.name, picked.mimeType, picked.bytes, section)
                onChange(up.fileUrl, up.fileName ?: picked.name)
                Toasts.success("\"${up.fileName ?: picked.name}\" uploaded.")
            } catch (e: ApiException) {
                Toasts.error(e.message.ifBlank { "The file could not be uploaded. Please try again." })
            } catch (e: Exception) {
                Toasts.error("The file could not be uploaded. Please try again.")
            } finally { busy = false }
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Brand.Slate50)
            .border(1.dp, if (error != null) Brand.Danger else Brand.Line, RoundedCornerShape(16.dp)).padding(14.dp)
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Brand.Slate700)
        Spacer(Modifier.height(8.dp))
        if (url != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(Icons.Outlined.Description, Brand.PrimarySoft, Brand.Primary, 36.dp)
                Spacer(Modifier.width(10.dp))
                Text(displayName ?: Files.displayName(url), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Brand.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            Row {
                TextButton(onClick = { scope.launch { runCatching { Files.open(context, url, displayName) }.onFailure { Toasts.error(it.message ?: "Could not open the file.") } } }) { Text("View") }
                if (!readOnly) {
                    TextButton(onClick = { picker.launch(mimes) }, enabled = !busy) { Text("Replace") }
                    TextButton(onClick = { onChange(null, null) }, enabled = !busy, colors = ButtonDefaults.textButtonColors(contentColor = Brand.Danger)) { Text("Remove") }
                }
            }
        } else if (!readOnly) {
            PrimaryButton(
                if (busy) "Uploading…" else "Upload file", { picker.launch(mimes) }, tone = ButtonTone.WHITE, height = 44.dp,
                enabled = !busy, leading = Icons.Outlined.Upload, fill = false,
                modifier = Modifier.border(1.dp, Brand.ChipLine, RoundedCornerShape(14.dp)),
            )
            Text("${allowed.joinToString(", ") { it.uppercase() }} · up to 10 MB", fontSize = 12.sp, color = Brand.Muted, modifier = Modifier.padding(top = 6.dp))
        } else {
            Text("No file uploaded.", style = MaterialTheme.typography.bodySmall)
        }
        if (busy && url != null) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = Brand.Danger, fontSize = 12.sp) }
    }
}

// ------------------------------------------------------------------ change password

@Composable
fun ChangePasswordDialog(registerNumber: String?, onDismiss: () -> Unit) {
    val app = StudentApp.instance
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = Color.White,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Change password", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                error?.let { ErrorBanner(it); Spacer(Modifier.height(8.dp)) }
                PasswordField(current, { current = it; errors = errors - "current" }, "Current password", errors["current"])
                PasswordField(password, { password = it; errors = errors - "password" }, "New password", errors["password"])
                PasswordChecklist(Passwords.rules(password, registerNumber))
                PasswordField(confirm, { confirm = it; errors = errors - "confirm" }, "Confirm password", errors["confirm"])
            }
        },
        confirmButton = {
            Button(enabled = !busy, shape = RoundedCornerShape(14.dp), onClick = {
                val e = Passwords.validateNew(password, confirm, registerNumber).toMutableMap()
                if (current.isEmpty()) e["current"] = "Current password is required"
                else if (password.isNotEmpty() && password == current && !e.containsKey("password")) e["password"] = "Choose a password different from your current one"
                errors = e
                if (e.isNotEmpty()) return@Button
                busy = true; error = null
                scope.launch {
                    try {
                        val auth = app.api.changePassword(current, password)
                        // The old token no longer works: adopt the new one immediately.
                        app.session.save(auth, fallbackEmail = app.session.current()?.user?.email)
                        Toasts.success("Password changed successfully.")
                        onDismiss()
                    } catch (ex: ApiException) {
                        error = ex.message.ifBlank { "Could not change your password. Please try again." }
                    } finally { busy = false }
                }
            }) { if (busy) CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp) else Text("Change password") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel", color = Brand.Slate700) } },
    )
}
