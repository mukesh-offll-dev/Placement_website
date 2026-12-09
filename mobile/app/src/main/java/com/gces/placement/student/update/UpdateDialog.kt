package com.gces.placement.student.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gces.placement.student.BuildConfig
import com.gces.placement.student.ui.components.PrimaryButton
import com.gces.placement.student.ui.theme.Brand
import kotlinx.coroutines.launch
import java.io.File

private sealed interface Step {
    data object Offer : Step
    data class Downloading(val progress: Float) : Step
    data class NeedsPermission(val apk: File) : Step
    data class Ready(val apk: File) : Step
    data class Failed(val message: String) : Step
}

/** Shows the "Update available" dialog while [AppUpdater.dialogOpen] is set. */
@Composable
fun UpdateHost() {
    val open by AppUpdater.dialogOpen.collectAsState()
    val info by AppUpdater.available.collectAsState()
    val current = info
    if (open && current != null) UpdateDialog(current, onDismiss = { AppUpdater.dialogOpen.value = false })
}

@Composable
private fun UpdateDialog(info: UpdateInfo, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember(info.versionCode) { mutableStateOf<Step>(Step.Offer) }
    val busy = step is Step.Downloading

    fun installOrAsk(apk: File) {
        if (AppUpdater.canInstall(context)) {
            step = Step.Ready(apk)
            AppUpdater.install(context, apk)
        } else {
            step = Step.NeedsPermission(apk)
        }
    }

    fun start() {
        step = Step.Downloading(0f)
        scope.launch {
            try {
                val apk = AppUpdater.download(context, info) { p -> step = Step.Downloading(p) }
                installOrAsk(apk)
            } catch (e: Exception) {
                step = Step.Failed("The download did not finish. Check your connection and try again.")
            }
        }
    }

    // Back from the "Install unknown apps" settings screen: carry on if it was allowed.
    LifecycleResumeEffect(step) {
        val s = step
        if (s is Step.NeedsPermission && AppUpdater.canInstall(context)) installOrAsk(s.apk)
        onPauseOrDispose { }
    }

    val size = if (info.sizeBytes > 0) " · %.1f MB".format(info.sizeBytes / 1_048_576f) else ""
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = Color.White,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Update available", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink) },
        text = {
            Column {
                Text(
                    "Version ${info.versionName}$size. You have ${BuildConfig.VERSION_NAME}.",
                    fontSize = 14.sp, color = Brand.Body,
                )
                if (info.notes.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        info.notes, fontSize = 13.sp, lineHeight = 19.sp, color = Brand.Slate700,
                        modifier = Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()),
                    )
                }
                when (val s = step) {
                    is Step.Downloading -> {
                        Spacer(Modifier.height(16.dp))
                        LinearProgressIndicator(
                            progress = { s.progress }, modifier = Modifier.fillMaxWidth(),
                            color = Brand.Primary, trackColor = Brand.Line,
                        )
                        Text("Downloading… ${(s.progress * 100).toInt()}%", fontSize = 12.sp, color = Brand.Muted,
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    }
                    is Step.NeedsPermission -> {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Android needs your OK once: turn on \"Allow from this source\" for the Placement app, then come back.",
                            fontSize = 13.sp, lineHeight = 19.sp, color = Brand.WarningDeep,
                        )
                    }
                    is Step.Ready -> {
                        Spacer(Modifier.height(12.dp))
                        Text("Tap \"Update\" on the next screen to finish.", fontSize = 13.sp, color = Brand.Body)
                    }
                    is Step.Failed -> {
                        Spacer(Modifier.height(12.dp))
                        Text(s.message, fontSize = 13.sp, color = Brand.Danger)
                    }
                    Step.Offer -> Unit
                }
            }
        },
        confirmButton = {
            when (val s = step) {
                Step.Offer, is Step.Failed -> PrimaryButton(if (s is Step.Failed) "Try again" else "Update now", ::start, height = 46.dp, fill = false)
                is Step.Downloading -> PrimaryButton("Downloading", {}, height = 46.dp, fill = false, busy = true, enabled = false)
                is Step.NeedsPermission -> PrimaryButton("Allow installs", { AppUpdater.openInstallPermission(context) }, height = 46.dp, fill = false)
                is Step.Ready -> PrimaryButton("Install", { installOrAsk(s.apk) }, height = 46.dp, fill = false)
            }
        },
        dismissButton = {
            if (!busy) TextButton(onClick = onDismiss) { Text("Later", color = Brand.Slate700, fontWeight = FontWeight.SemiBold) }
        },
    )
}
