package com.gces.placement.student.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gces.placement.student.StudentApp
import com.gces.placement.student.core.Passwords
import com.gces.placement.student.data.ApiException
import com.gces.placement.student.push.Push
import com.gces.placement.student.ui.components.*
import com.gces.placement.student.ui.theme.Brand
import kotlinx.coroutines.launch

@Composable
private fun AuthScaffold(title: String, subtitle: String?, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Brand.Background).verticalScroll(rememberScrollState()).imePadding()
    ) {
        Box(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(Brand.PrimaryDark, Brand.Primary)))
                .statusBarsPadding()
                .padding(horizontal = 24.dp, vertical = 28.dp)
        ) {
            Column {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp)) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = Color.White)
                    }
                }
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.School, null, tint = Color.White)
                }
                Spacer(Modifier.height(14.dp))
                Text("GCE Srirangam · Placement Cell", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                if (subtitle != null) Text(subtitle, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
            }
        }
        Column(Modifier.fillMaxWidth().padding(20.dp), content = content)
    }
}

// ------------------------------------------------------------------ notification permission gate

/**
 * Notifications are mandatory: the app stays on this screen until they are allowed. On Android 13+
 * the system permission is requested; when it was refused twice (no more system prompts) or the
 * notifications/channel were switched off in settings, the student is sent to the app's settings.
 */
@Composable
fun NotificationGateScreen(onGranted: () -> Unit) {
    val context = LocalContext.current
    var asked by rememberSaveable { mutableStateOf(false) }
    // Bumped after every system answer so the screen re-reads shouldShowRequestPermissionRationale.
    var answers by rememberSaveable { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        asked = true
        answers++
        if (granted && Push.notificationsEnabled(context)) onGranted()
    }
    val openSettings = {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
    val activity = context as? android.app.Activity
    val canAskSystem = remember(answers) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
            (!asked || (activity != null && activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)))
    }

    AuthScaffold("Turn on notifications", "Required to use the placement app") {
        AppCard {
            Text("Why we need this", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            listOf(
                Icons.Outlined.Work to "New job drives the moment the placement cell posts them",
                Icons.Outlined.Assignment to "Shortlists, interview calls and results for your applications",
                Icons.Outlined.VerifiedUser to "Your advisor's decision on profile verification",
                Icons.Outlined.Campaign to "Deadlines and announcements from the placement cell",
            ).forEach { (icon, text) ->
                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(Brand.PrimarySoft), contentAlignment = Alignment.Center) {
                        Icon(icon, null, tint = Brand.Primary, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        if (asked && !canAskSystem) {
            ErrorBanner("Notifications are blocked for this app. Open settings, allow notifications (including \"Placement updates\"), then come back.")
            Spacer(Modifier.height(12.dp))
        }
        Button(
            onClick = {
                if (canAskSystem) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else openSettings()
            },
            modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Outlined.NotificationsActive, null)
            Spacer(Modifier.width(8.dp))
            Text(if (canAskSystem) "Allow notifications" else "Open notification settings")
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "You can't continue without notifications — placement updates are time-critical.",
            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ------------------------------------------------------------------ login

@Composable
fun LoginScreen(onForgot: () -> Unit) {
    val app = StudentApp.instance
    val scope = rememberCoroutineScope()
    var reg by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var regError by remember { mutableStateOf<String?>(null) }
    var pwError by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    fun submit() {
        regError = if (reg.isBlank()) "Register number is required" else null
        pwError = if (password.isEmpty()) "Password is required" else null
        if (regError != null || pwError != null) return
        loading = true; error = null
        scope.launch {
            try {
                val auth = app.api.login(reg, password)
                if (auth.role != "STUDENT") {
                    error = "This login is for students only. Faculty and admins: use Institution login."
                    Toasts.error(error!!)
                } else {
                    app.session.save(auth)
                    if (auth.setupRequired) {
                        Toasts.info("Welcome! Please set a new password and complete your details.")
                    } else {
                        Toasts.success("Welcome back, ${auth.fullName?.takeIf { it.isNotBlank() } ?: "Student"}!")
                        Push.register(app)
                    }
                }
            } catch (e: ApiException) {
                error = e.message.ifBlank { "Login failed. Please check your credentials." }
                Toasts.error(error!!)
            } finally {
                loading = false
            }
        }
    }

    AuthScaffold("Student sign in", "Use your register number") {
        if (error != null) { ErrorBanner(error!!); Spacer(Modifier.height(12.dp)) }
        Field(
            reg, { reg = it.uppercase(); regError = null }, "Register number", error = regError,
            capitalization = KeyboardCapitalization.Characters, leading = Icons.Outlined.Badge, maxLength = 30,
        )
        Spacer(Modifier.height(8.dp))
        PasswordField(password, { password = it; pwError = null }, "Password", pwError)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onForgot) { Text("Forgot password?") }
        }
        Button(onClick = ::submit, enabled = !loading, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(12.dp)) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp) else Text("Sign in")
        }
        Spacer(Modifier.height(16.dp))
        Banner(
            "First time?", "Your password is your register number. You will set your own next.",
            Brand.PrimaryDark, Brand.PrimarySoft, Icons.Outlined.Info,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Faculty and admins: use Institution login on the website.",
            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ------------------------------------------------------------------ forgot password

@Composable
fun ForgotPasswordScreen(onBack: () -> Unit) {
    val app = StudentApp.instance
    val scope = rememberCoroutineScope()
    var identifier by rememberSaveable { mutableStateOf("") }
    var fieldError by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var sent by rememberSaveable { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    fun validate(v: String): String? {
        val s = v.trim()
        return when {
            s.isEmpty() -> "Enter your email address or register number"
            s.length > 150 -> "That is too long"
            !(Regex("^\\S+@\\S+\\.\\S+$").matches(s) || Regex("^[A-Za-z0-9-]{6,30}$").matches(s)) -> "Enter a valid email address or your register number"
            else -> null
        }
    }

    AuthScaffold("Forgot password", "We'll email you a reset link", onBack = onBack) {
        if (sent != null) {
            AppCard {
                Icon(Icons.Outlined.MarkEmailRead, null, tint = Brand.Success, modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(8.dp))
                Text("Check your email", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(sent!!, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = { sent = null; identifier = "" }, modifier = Modifier.fillMaxWidth()) { Text("Try another address") }
                Spacer(Modifier.height(8.dp))
                Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back to sign in") }
            }
            return@AuthScaffold
        }
        if (error != null) { ErrorBanner(error!!); Spacer(Modifier.height(12.dp)) }
        Field(identifier, { identifier = it; fieldError = null }, "Email address or register number", error = fieldError, leading = Icons.Outlined.AlternateEmail, maxLength = 150)
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                fieldError = validate(identifier)
                if (fieldError != null) return@Button
                loading = true; error = null
                scope.launch {
                    try {
                        sent = app.api.forgotPassword(identifier)
                            ?: "If an account matches, a password reset link has been sent to its email address. It expires in 30 minutes. If nothing arrives, contact the placement cell."
                    } catch (e: ApiException) {
                        error = e.message
                    } finally { loading = false }
                }
            },
            enabled = !loading, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(12.dp),
        ) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp) else Text("Send reset link")
        }
    }
}

// ------------------------------------------------------------------ reset password (link from email)

@Composable
fun ResetPasswordScreen(token: String?, onDone: () -> Unit) {
    val app = StudentApp.instance
    val scope = rememberCoroutineScope()
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var broken by rememberSaveable { mutableStateOf(token.isNullOrBlank()) }
    var done by rememberSaveable { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }

    AuthScaffold("Set a new password", null, onBack = onDone) {
        when {
            broken -> AppCard {
                Icon(Icons.Outlined.LinkOff, null, tint = Brand.Danger, modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(8.dp))
                Text("This link cannot be used", style = MaterialTheme.typography.titleMedium)
                Text("The reset link is invalid, has expired or was already used. Request a new one.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Back to sign in") }
            }
            done -> AppCard {
                Icon(Icons.Outlined.CheckCircle, null, tint = Brand.Success, modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(8.dp))
                Text("Password updated", style = MaterialTheme.typography.titleMedium)
                Text("Sign in with your new password.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Go to sign in") }
            }
            else -> {
                if (error != null) { ErrorBanner(error!!); Spacer(Modifier.height(12.dp)) }
                PasswordField(password, { password = it; errors = errors - "password" }, "New password", errors["password"])
                PasswordChecklist(Passwords.rules(password, null))
                PasswordField(confirm, { confirm = it; errors = errors - "confirm" }, "Confirm password", errors["confirm"])
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        errors = Passwords.validateNew(password, confirm, null)
                        if (errors.isNotEmpty()) return@Button
                        loading = true; error = null
                        scope.launch {
                            try {
                                app.api.resetPassword(token!!, password)
                                done = true
                                Toasts.success("Password updated.")
                            } catch (e: ApiException) {
                                if (e.message.contains("reset link", ignoreCase = true)) broken = true else error = e.message
                            } finally { loading = false }
                        }
                    },
                    enabled = !loading, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(12.dp),
                ) {
                    if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp) else Text("Update password")
                }
            }
        }
    }
}

// ------------------------------------------------------------------ first-login setup

private val REG_NO_LIKE = Regex("^[A-Z0-9][A-Z0-9/_-]{4,19}$")

@Composable
fun SetupScreen(onSignOut: () -> Unit) {
    val app = StudentApp.instance
    val scope = rememberCoroutineScope()
    val user = app.session.current()?.user
    val storedName = user?.fullName.orEmpty()
    val regNo = storedName.takeIf { REG_NO_LIKE.matches(it.trim()) }
    var fullName by rememberSaveable { mutableStateOf(if (regNo != null) "" else storedName) }
    var email by rememberSaveable { mutableStateOf(user?.email?.takeIf { !it.endsWith("@pending.gces.local") }.orEmpty()) }
    var phone by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val regForRules = regNo ?: storedName.takeIf { it.isNotBlank() }

    fun validate(): Map<String, String> {
        val e = linkedMapOf<String, String>()
        val n = fullName.trim()
        if (n.isEmpty()) e["fullName"] = "Full name is required" else if (n.length > 120) e["fullName"] = "Name cannot exceed 120 characters"
        val m = email.trim()
        if (m.isEmpty()) e["email"] = "Email is required"
        else if (!Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(m)) e["email"] = "Enter a valid email address"
        else if (m.lowercase().endsWith("@pending.gces.local")) e["email"] = "Enter your own email address"
        val p = phone.trim()
        if (p.isEmpty()) e["phone"] = "Phone number is required"
        else if (!Regex("^\\+?[0-9 ()-]{10,20}$").matches(p)) e["phone"] = "Enter a valid phone number (10 to 20 digits)"
        e.putAll(Passwords.validateNew(password, confirm, regForRules))
        return e
    }

    AuthScaffold("Set up your account", regNo?.let { "Signed in with register number $it" } ?: "Choose your password and add your details") {
        if (error != null) { ErrorBanner(error!!); Spacer(Modifier.height(12.dp)) }
        Field(fullName, { fullName = it; errors = errors - "fullName" }, "Full name", error = errors["fullName"], capitalization = KeyboardCapitalization.Words, leading = Icons.Outlined.Person, maxLength = 120)
        Field(email, { email = it; errors = errors - "email" }, "Email", error = errors["email"], keyboardType = KeyboardType.Email, leading = Icons.Outlined.Email, maxLength = 150)
        Field(phone, { phone = it; errors = errors - "phone" }, "Phone", error = errors["phone"], keyboardType = KeyboardType.Phone, leading = Icons.Outlined.Phone, maxLength = 20)
        PasswordField(password, { password = it; errors = errors - "password" }, "New password", errors["password"])
        PasswordChecklist(Passwords.rules(password, regForRules))
        PasswordField(confirm, { confirm = it; errors = errors - "confirm" }, "Confirm password", errors["confirm"])
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                errors = validate()
                if (errors.isNotEmpty()) return@Button
                loading = true; error = null
                scope.launch {
                    try {
                        val auth = app.api.setup(password, fullName, email, phone)
                        app.session.save(auth, fallbackEmail = email.trim())
                        Toasts.success("You are all set! You can finish the rest of your profile any time.")
                        Push.register(app)
                    } catch (e: ApiException) {
                        error = e.message.ifBlank { "Could not save your details. Please try again." }
                        Toasts.error(error!!)
                    } finally { loading = false }
                }
            },
            enabled = !loading, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(12.dp),
        ) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp) else Text("Save and continue")
        }
        TextButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) { Text("Sign out") }
        Text(
            "You can add your CGPA, skills, resume and projects later from your profile.",
            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
    }
}
