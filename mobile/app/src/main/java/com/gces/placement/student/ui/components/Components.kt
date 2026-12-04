package com.gces.placement.student.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.gces.placement.student.StudentApp
import com.gces.placement.student.core.Applications
import com.gces.placement.student.core.Jobs
import com.gces.placement.student.core.parseHexColor
import com.gces.placement.student.ui.theme.Brand
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

// ------------------------------------------------------------------ toasts

enum class ToastKind { SUCCESS, ERROR, INFO }
data class Toast(val message: String, val kind: ToastKind)

/** App-wide toasts (the web's react-toastify). */
object Toasts {
    private val _flow = MutableSharedFlow<Toast>(extraBufferCapacity = 8)
    val flow: SharedFlow<Toast> = _flow
    fun success(m: String) { _flow.tryEmit(Toast(m, ToastKind.SUCCESS)) }
    fun error(m: String) { _flow.tryEmit(Toast(m, ToastKind.ERROR)) }
    fun info(m: String) { _flow.tryEmit(Toast(m, ToastKind.INFO)) }
}

@Composable
fun ToastHost(modifier: Modifier = Modifier) {
    var current by remember { mutableStateOf<Toast?>(null) }
    LaunchedEffect(Unit) {
        Toasts.flow.collect {
            current = it
            kotlinx.coroutines.delay(if (it.kind == ToastKind.ERROR) 4500 else 3000)
            if (current == it) current = null
        }
    }
    Box(modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(visible = current != null) {
            val t = current ?: return@AnimatedVisibility
            val (bg, fg, icon) = when (t.kind) {
                ToastKind.SUCCESS -> Triple(Brand.SuccessSoft, Brand.Success, Icons.Outlined.CheckCircle)
                ToastKind.ERROR -> Triple(Brand.DangerSoft, Brand.Danger, Icons.Outlined.ErrorOutline)
                ToastKind.INFO -> Triple(Brand.PrimarySoft, Brand.PrimaryDark, Icons.Outlined.Info)
            }
            Surface(
                shape = RoundedCornerShape(12.dp), color = bg, shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth().clickable { current = null },
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(t.message, color = fg, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ layout pieces

@Composable
fun AppCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brand.Surface)
            .border(1.dp, Brand.Line, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(action, color = Brand.Primary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clickable(onClick = onAction).padding(4.dp))
        }
    }
}

@Composable
fun Pill(text: String, fg: Color, bg: Color, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(12.dp)); Spacer(Modifier.width(4.dp)) }
        Text(text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun InfoChip(text: String, icon: ImageVector? = null, highlight: Boolean = false) {
    Pill(text, if (highlight) Brand.Warning else Brand.Body, if (highlight) Brand.WarningSoft else Brand.Slate100, icon = icon)
}

fun applicationColors(status: String?): Pair<Color, Color> = when (status) {
    "SELECTED" -> Brand.Success to Brand.SuccessSoft
    "REJECTED" -> Brand.Danger to Brand.DangerSoft
    "WITHDRAWN" -> Brand.Muted to Brand.Slate100
    "INTERVIEW" -> Color(0xFF7C3AED) to Color(0xFFF5F3FF)
    "SHORTLISTED" -> Brand.Warning to Brand.WarningSoft
    else -> Brand.Primary to Brand.PrimarySoft
}

@Composable
fun ApplicationStatusPill(status: String?, dashboard: Boolean = false) {
    val (fg, bg) = applicationColors(status)
    Pill(Applications.label(status, dashboard), fg, bg)
}

@Composable
fun JobStatusPill(label: String) {
    val (fg, bg) = when (label) {
        "Open" -> Brand.Success to Brand.SuccessSoft
        "Closing Soon" -> Brand.Warning to Brand.WarningSoft
        "Expired", "Closed" -> Brand.Danger to Brand.DangerSoft
        else -> Brand.Muted to Brand.Slate100
    }
    Pill(label, fg, bg)
}

/** Company logo (public URL) with the monogram fallback the web uses. */
@Composable
fun CompanyLogo(name: String?, logoUrl: String?, logoColor: String?, size: Dp = 44.dp) {
    val bg = parseHexColor(logoColor)?.let { Color(it) } ?: Brand.PrimarySoft
    val fg = if (parseHexColor(logoColor) != null) Color.White else Brand.Primary
    val shape = RoundedCornerShape(12.dp)
    val mono: @Composable () -> Unit = {
        Box(Modifier.size(size).clip(shape).background(bg), contentAlignment = Alignment.Center) {
            Text(Jobs.monogram(name), color = fg, fontWeight = FontWeight.Bold, fontSize = (size.value / 3).sp)
        }
    }
    if (logoUrl.isNullOrBlank()) { mono(); return }
    val url = StudentApp.instance.api.client.url(logoUrl)
    SubcomposeAsyncImage(
        model = url, contentDescription = name, contentScale = ContentScale.Fit,
        modifier = Modifier.size(size).clip(shape).background(Color.White).border(1.dp, Brand.Line, shape),
        loading = { mono() }, error = { mono() },
    )
}

@Composable
fun Avatar(name: String?, url: String?, size: Dp = 40.dp, onClick: (() -> Unit)? = null) {
    val mod = Modifier.size(size).clip(CircleShape).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    val initial: @Composable () -> Unit = {
        Box(mod.background(Brand.Primary), contentAlignment = Alignment.Center) {
            Text((name?.trim()?.firstOrNull() ?: 'S').uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value / 2.3).sp)
        }
    }
    if (url.isNullOrBlank()) { initial(); return }
    SubcomposeAsyncImage(
        model = StudentApp.instance.api.client.url(url), contentDescription = name, contentScale = ContentScale.Crop,
        modifier = mod, loading = { initial() }, error = { initial() },
    )
}

// ------------------------------------------------------------------ states

@Composable
fun LoadingBox(text: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(color = Brand.Primary, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
        if (text != null) { Spacer(Modifier.height(12.dp)); Text(text, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
fun MessageState(
    title: String, message: String? = null, icon: ImageVector = Icons.Outlined.Inbox,
    action: String? = null, onAction: (() -> Unit)? = null,
    secondary: String? = null, onSecondary: (() -> Unit)? = null, error: Boolean = false,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(if (error) Brand.DangerSoft else Brand.PrimarySoft), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (error) Brand.Danger else Brand.Primary)
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (message != null) {
            Spacer(Modifier.height(6.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
        if (action != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction) { Text(action) }
        }
        if (secondary != null && onSecondary != null) {
            TextButton(onClick = onSecondary) { Text(secondary) }
        }
    }
}

@Composable
fun ErrorBanner(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.DangerSoft).padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Outlined.ErrorOutline, null, tint = Brand.Danger, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = Brand.Danger, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun Banner(title: String, message: String?, fg: Color, bg: Color, icon: ImageVector, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(bg).padding(14.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                if (!message.isNullOrBlank()) Text(message, color = fg.copy(alpha = 0.85f), fontSize = 13.sp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End, content = actions)
    }
}

// ------------------------------------------------------------------ dialogs

@Composable
fun ConfirmDialog(
    title: String, message: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit,
    destructive: Boolean = true, busy: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            Button(
                onClick = onConfirm, enabled = !busy,
                colors = if (destructive) ButtonDefaults.buttonColors(containerColor = Brand.Danger) else ButtonDefaults.buttonColors(),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp) else Text(confirm)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
        containerColor = Color.White,
    )
}

// ------------------------------------------------------------------ inputs

@Composable
fun Field(
    value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    error: String? = null, placeholder: String? = null, singleLine: Boolean = true, minLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text, capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    enabled: Boolean = true, readOnly: Boolean = false, maxLength: Int? = null, supporting: String? = null,
    trailing: @Composable (() -> Unit)? = null, leading: ImageVector? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onValueChange(if (maxLength != null) v.take(maxLength) else v) },
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it, color = Brand.Muted) } },
        isError = error != null,
        supportingText = when {
            error != null -> ({ Text(error, color = Brand.Danger) })
            supporting != null -> ({ Text(supporting) })
            maxLength != null && !singleLine -> ({ Text("${value.length} / $maxLength", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End) })
            else -> null
        },
        singleLine = singleLine,
        minLines = minLines,
        enabled = enabled,
        readOnly = readOnly,
        leadingIcon = leading?.let { { Icon(it, null, tint = Brand.Muted) } },
        trailingIcon = trailing,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, capitalization = capitalization),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun PasswordField(value: String, onValueChange: (String) -> Unit, label: String, error: String? = null, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value, onValueChange = onValueChange, label = { Text(label) }, singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it, color = Brand.Danger) } },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        leadingIcon = { Icon(Icons.Outlined.Lock, null, tint = Brand.Muted) },
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (visible) "Hide password" else "Show password")
            }
        },
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Live password checklist (setup, change and reset password). */
@Composable
fun PasswordChecklist(rules: List<Pair<String, Boolean>>) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        rules.forEach { (label, ok) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.Cancel, null, tint = if (ok) Brand.Success else Brand.Line, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(label, fontSize = 13.sp, color = if (ok) Brand.Success else Brand.Muted)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> Dropdown(label: String, options: List<T>, selected: T?, onSelect: (T) -> Unit, display: (T) -> String, modifier: Modifier = Modifier, enabled: Boolean = true, error: String? = null) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { if (enabled) open = it }, modifier = modifier) {
        OutlinedTextField(
            value = selected?.let(display) ?: "", onValueChange = {}, readOnly = true, enabled = enabled,
            label = { Text(label) }, isError = error != null,
            supportingText = error?.let { { Text(it, color = Brand.Danger) } },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Color.White) {
            options.forEach { o ->
                DropdownMenuItem(text = { Text(display(o)) }, onClick = { onSelect(o); open = false })
            }
        }
    }
}

// ------------------------------------------------------------------ application progress

/** The 5-segment pipeline bar (ApplicationProgress). */
@Composable
fun ApplicationProgress(status: String?, showLabels: Boolean = true) {
    when (status) {
        "REJECTED" -> Text("Not selected for this drive. Open the timeline for details.", fontSize = 12.sp, color = Brand.Danger)
        "WITHDRAWN" -> Text("You withdrew this application.", fontSize = 12.sp, color = Brand.Muted)
        else -> {
            val step = Applications.step(status).coerceAtLeast(0)
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    repeat(5) { i ->
                        Box(
                            Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))
                                .background(if (i <= step) (if (status == "SELECTED") Brand.Success else Brand.Primary) else Brand.Line)
                        )
                    }
                }
                if (showLabels) {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Applications.PIPELINE_LABELS.forEachIndexed { i, l ->
                            Text(
                                l, fontSize = 10.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (i <= step) Brand.Ink else Brand.Muted, fontWeight = if (i == step) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, accent: Color = Brand.Primary, onClick: (() -> Unit)? = null) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(Color.White).border(1.dp, Brand.Line, RoundedCornerShape(14.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(12.dp),
    ) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = accent)
        Text(label, fontSize = 12.sp, color = Brand.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun KeyValueRow(label: String, value: String?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, fontSize = 13.sp, color = Brand.Muted, modifier = Modifier.weight(0.42f))
        Text(value?.takeIf { it.isNotBlank() } ?: "Not provided", fontSize = 13.sp, color = Brand.Ink, fontWeight = FontWeight.Medium, modifier = Modifier.weight(0.58f))
    }
}
