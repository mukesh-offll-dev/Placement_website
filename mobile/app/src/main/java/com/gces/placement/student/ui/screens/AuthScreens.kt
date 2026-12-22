package com.gces.placement.student.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gces.placement.student.R
import com.gces.placement.student.StudentApp
import com.gces.placement.student.core.Passwords
import com.gces.placement.student.data.ApiException
import com.gces.placement.student.push.Push
import com.gces.placement.student.ui.components.*
import com.gces.placement.student.ui.theme.Brand
import kotlinx.coroutines.launch

/**
 * Signed-out screens: navy top with the gold ring, the college crest and a headline, then a white sheet
 * (32 dp top corners) that holds the form. The sheet always reaches the bottom of the screen.
 */
@Composable
internal fun AuthScaffold(
    headline: String, subline: String?, sheetTitle: String? = null, onBack: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    var heroHeight by remember { mutableIntStateOf(0) }
    // White status-bar icons over the navy hero.
    val view = androidx.compose.ui.platform.LocalView.current
    if (!view.isInEditMode) SideEffect {
        (view.context as? android.app.Activity)?.window?.let {
            androidx.core.view.WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = false
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Brand.Navy)) {
        val viewport = maxHeight
        Box(
            Modifier.align(Alignment.TopEnd).offset(x = 90.dp, y = (-70).dp).size(300.dp)
                .border(46.dp, Brand.Gold.copy(alpha = 0.16f), CircleShape)
        )
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding()) {
            Column(
                Modifier.fillMaxWidth().onSizeChanged { heroHeight = it.height }
                    .statusBarsPadding().padding(start = 28.dp, end = 28.dp, top = if (onBack != null) 12.dp else 40.dp, bottom = 32.dp)
            ) {
                if (onBack != null) {
                    SquareIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack, bg = Color.White.copy(alpha = 0.12f), tint = Color.White)
                    Spacer(Modifier.height(20.dp))
                }
                Box(Modifier.size(76.dp).clip(RoundedCornerShape(22.dp)).background(Color.White), contentAlignment = Alignment.Center) {
                    Image(
                        painterResource(R.drawable.gces_crest), contentDescription = "GCE Srirangam crest",
                        contentScale = ContentScale.Fit, modifier = Modifier.size(width = 60.dp, height = 52.dp),
                    )
                }
                Spacer(Modifier.height(24.dp))
                Text("GCE SRIRANGAM", fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, color = Brand.Gold)
                Text(
                    headline, color = Color.White, fontSize = 30.sp, lineHeight = 35.sp, fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp, modifier = Modifier.padding(top = 6.dp),
                )
                if (subline != null) Text(subline, color = Brand.NavyText, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 10.dp))
            }
            val minSheet = (viewport - with(density) { heroHeight.toDp() }).coerceAtLeast(0.dp)
            Column(
                Modifier.fillMaxWidth().heightIn(min = minSheet)
                    .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(Color.White)
                    .navigationBarsPadding().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp),
            ) {
                if (sheetTitle != null) {
                    Text(sheetTitle, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink)
                    Spacer(Modifier.height(16.dp))
                }
                content()
            }
        }
    }
}

/** Centered result block inside the sheet (email sent, link broken, password updated). */
@Composable
private fun SheetResult(icon: ImageVector, iconBg: Color, iconFg: Color, title: String, message: String) {
    IconTile(icon, iconBg, iconFg, 56.dp)
    Spacer(Modifier.height(14.dp))
    Text(title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink)
    Spacer(Modifier.height(6.dp))
    Text(message, fontSize = 14.sp, lineHeight = 21.sp, color = Brand.Body)
    Spacer(Modifier.height(20.dp))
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

    AuthScaffold("Turn on notifications", "Required to use the placement app", sheetTitle = "Why we need this") {
        listOf(
            Icons.Outlined.Work to "New job drives the moment the placement cell posts them",
            Icons.AutoMirrored.Outlined.Assignment to "Shortlists, interview calls and results for your applications",
            Icons.Outlined.VerifiedUser to "Your advisor's decision on profile verification",
            Icons.Outlined.Campaign to "Deadlines and announcements from the placement cell",
        ).forEach { (icon, text) ->
            Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTile(icon, Brand.PrimarySoft, Brand.Primary, 40.dp)
                Spacer(Modifier.width(12.dp))
                Text(text, fontSize = 14.sp, lineHeight = 20.sp, color = Brand.Slate700)
            }
        }
        Spacer(Modifier.height(16.dp))
        if (asked && !canAskSystem) {
            ErrorBanner("Notifications are blocked for this app. Open settings, allow notifications (including \"Placement updates\"), then come back.")
            Spacer(Modifier.height(12.dp))
        }
        PrimaryButton(
            if (canAskSystem) "Allow notifications" else "Open notification settings",
            { if (canAskSystem) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else openSettings() },
            height = 56.dp, leading = Icons.Outlined.NotificationsActive,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "You can't continue without notifications — placement updates are time-critical.",
            fontSize = 13.sp, color = Brand.Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ------------------------------------------------------------------ login

@Composable
fun LoginScreen(onForgot: () -> Unit, onDevelopers: () -> Unit) {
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

    AuthScaffold(
        "Your placement journey, in your pocket.",
        "Apply to drives, track every round and keep your profile verified.",
        sheetTitle = "Student sign in",
    ) {
        if (error != null) { ErrorBanner(error!!); Spacer(Modifier.height(12.dp)) }
        Field(
            reg, { reg = it.uppercase(); regError = null }, "Register number", error = regError,
            capitalization = KeyboardCapitalization.Characters, leading = Icons.Outlined.Badge, maxLength = 30,
        )
        Spacer(Modifier.height(8.dp))
        PasswordField(password, { password = it; pwError = null }, "Password", pwError)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onForgot, modifier = Modifier.heightIn(min = 44.dp)) { Text("Forgot password?", fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.height(4.dp))
        PrimaryButton("Sign in", ::submit, height = 56.dp, busy = loading, trailing = Icons.AutoMirrored.Outlined.ArrowForward)
        Spacer(Modifier.height(16.dp))
        InfoNote("Your password is your register number. You will set your own next.", bold = "First time here?")
        Spacer(Modifier.height(20.dp))
        Text(
            "Faculty and admins: use Institution login on the website.",
            fontSize = 13.sp, color = Brand.Body, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = onDevelopers, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 44.dp)) {
            Icon(Icons.Outlined.Code, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Meet the developers", fontWeight = FontWeight.Bold)
        }
    }
}

// ------------------------------------------------------------------ forgot password

/**
 * Forgot password, two steps on one screen:
 * 1. register number -> the server emails a 6-digit code and says where ("muk*****@gmail.com");
 * 2. code + new password -> done, back to sign in.
 */
@Composable
fun ForgotPasswordScreen(onBack: () -> Unit) {
    val app = StudentApp.instance
    val scope = rememberCoroutineScope()
    var reg by rememberSaveable { mutableStateOf("") }
    var maskedEmail by rememberSaveable { mutableStateOf<String?>(null) }
    var minutes by rememberSaveable { mutableIntStateOf(10) }
    var code by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var done by rememberSaveable { mutableStateOf(false) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    fun sendCode() {
        val r = reg.trim()
        val problem = when {
            r.isEmpty() -> "Enter your register number"
            !Regex("^[A-Za-z0-9-]{6,30}$").matches(r) -> "Enter a valid register number"
            else -> null
        }
        errors = if (problem != null) mapOf("reg" to problem) else emptyMap()
        if (problem != null) return
        val resend = maskedEmail != null
        loading = true; error = null; notice = null
        scope.launch {
            try {
                val sent = app.api.sendResetCode(r)
                maskedEmail = sent.maskedEmail
                minutes = sent.expiresInMinutes
                code = ""
                if (resend) notice = "New code sent to ${sent.maskedEmail}. Use the newest one."
                Toasts.success("Code sent to ${sent.maskedEmail}")
            } catch (e: ApiException) {
                error = e.message
            } finally { loading = false }
        }
    }

    fun submitReset() {
        val e = Passwords.validateNew(password, confirm, reg).toMutableMap()
        if (!Regex("^\\d{6}$").matches(code)) e["code"] = "Enter the 6-digit code from the email"
        errors = e
        if (e.isNotEmpty()) return
        loading = true; error = null; notice = null
        scope.launch {
            try {
                app.api.resetPasswordWithCode(reg.trim(), code, password)
                done = true
                Toasts.success("Password updated.")
            } catch (ex: ApiException) {
                error = ex.message
            } finally { loading = false }
        }
    }

    val step2 = maskedEmail != null
    AuthScaffold(
        "Forgot password",
        if (step2) "Check your email for the code" else "We'll email a code to your registered email",
        sheetTitle = when { done -> null; step2 -> "Enter the code"; else -> "Reset your password" },
        onBack = onBack,
    ) {
        if (done) {
            SheetResult(Icons.Outlined.CheckCircle, Brand.SuccessSoft, Brand.Success, "Password updated", "Sign in with your new password.")
            PrimaryButton("Go to sign in", onBack)
            return@AuthScaffold
        }
        if (error != null) { ErrorBanner(error!!); Spacer(Modifier.height(12.dp)) }
        if (!step2) {
            Field(
                reg, { reg = it.uppercase(); errors = emptyMap() }, "Register number", error = errors["reg"],
                capitalization = KeyboardCapitalization.Characters, leading = Icons.Outlined.Badge, maxLength = 30,
            )
            Spacer(Modifier.height(12.dp))
            PrimaryButton("Send code", ::sendCode, height = 56.dp, busy = loading, trailing = Icons.AutoMirrored.Outlined.ArrowForward)
            Spacer(Modifier.height(16.dp))
            InfoNote("We send a 6-digit code to the email you gave when you first set up your account.", bold = "How it works")
            return@AuthScaffold
        }
        InfoNote("We sent a 6-digit code to $maskedEmail. Open that inbox (check spam too). It expires in $minutes minutes.", bold = "Code sent")
        if (notice != null) { Spacer(Modifier.height(8.dp)); Text(notice!!, fontSize = 13.sp, color = Brand.Success) }
        Spacer(Modifier.height(12.dp))
        Field(
            code, { code = it.filter(Char::isDigit).take(6); errors = errors - "code" }, "6-digit code", error = errors["code"],
            keyboardType = KeyboardType.NumberPassword, leading = Icons.Outlined.Pin, maxLength = 6,
        )
        Spacer(Modifier.height(8.dp))
        PasswordField(password, { password = it; errors = errors - "password" }, "New password", errors["password"])
        PasswordChecklist(Passwords.rules(password, reg))
        PasswordField(confirm, { confirm = it; errors = errors - "confirm" }, "Confirm password", errors["confirm"])
        Spacer(Modifier.height(12.dp))
        PrimaryButton("Reset password", ::submitReset, height = 56.dp, busy = loading)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { maskedEmail = null; error = null; notice = null; errors = emptyMap() }, modifier = Modifier.heightIn(min = 44.dp)) {
                Text("Change register number")
            }
            TextButton(onClick = ::sendCode, enabled = !loading, modifier = Modifier.heightIn(min = 44.dp)) {
                Text("Resend code", fontWeight = FontWeight.Bold)
            }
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

    AuthScaffold("Set a new password", null, sheetTitle = if (!broken && !done) "Choose a new password" else null, onBack = onDone) {
        when {
            broken -> {
                SheetResult(Icons.Outlined.LinkOff, Brand.DangerSoft, Brand.Danger, "This link cannot be used",
                    "The reset link is invalid, has expired or was already used. Request a new one.")
                PrimaryButton("Back to sign in", onDone)
            }
            done -> {
                SheetResult(Icons.Outlined.CheckCircle, Brand.SuccessSoft, Brand.Success, "Password updated", "Sign in with your new password.")
                PrimaryButton("Go to sign in", onDone)
            }
            else -> {
                if (error != null) { ErrorBanner(error!!); Spacer(Modifier.height(12.dp)) }
                PasswordField(password, { password = it; errors = errors - "password" }, "New password", errors["password"])
                PasswordChecklist(Passwords.rules(password, null))
                PasswordField(confirm, { confirm = it; errors = errors - "confirm" }, "Confirm password", errors["confirm"])
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    "Update password",
                    {
                        errors = Passwords.validateNew(password, confirm, null)
                        if (errors.isNotEmpty()) return@PrimaryButton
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
                    height = 56.dp, busy = loading,
                )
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

    AuthScaffold(
        "Set up your account",
        regNo?.let { "Signed in with register number $it" } ?: "Choose your password and add your details",
        sheetTitle = "Your details",
    ) {
        if (error != null) { ErrorBanner(error!!); Spacer(Modifier.height(12.dp)) }
        Field(fullName, { fullName = it; errors = errors - "fullName" }, "Full name", error = errors["fullName"], capitalization = KeyboardCapitalization.Words, leading = Icons.Outlined.Person, maxLength = 120)
        Field(email, { email = it; errors = errors - "email" }, "Email", error = errors["email"], keyboardType = KeyboardType.Email, leading = Icons.Outlined.Email, maxLength = 150)
        Field(phone, { phone = it; errors = errors - "phone" }, "Phone", error = errors["phone"], keyboardType = KeyboardType.Phone, leading = Icons.Outlined.Phone, maxLength = 20)
        Text("Choose a password", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
        PasswordField(password, { password = it; errors = errors - "password" }, "New password", errors["password"])
        PasswordChecklist(Passwords.rules(password, regForRules))
        PasswordField(confirm, { confirm = it; errors = errors - "confirm" }, "Confirm password", errors["confirm"])
        Spacer(Modifier.height(12.dp))
        PrimaryButton(
            "Save and continue",
            {
                errors = validate()
                if (errors.isNotEmpty()) return@PrimaryButton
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
            height = 56.dp, busy = loading, trailing = Icons.AutoMirrored.Outlined.ArrowForward,
        )
        Spacer(Modifier.height(10.dp))
        PrimaryButton("Sign out", onSignOut, tone = ButtonTone.DANGER_OUTLINE, height = 48.dp)
        Spacer(Modifier.height(12.dp))
        InfoNote("You can add your CGPA, skills, resume and projects later from your profile.")
    }
}
