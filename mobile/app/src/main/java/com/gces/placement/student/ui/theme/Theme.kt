package com.gces.placement.student.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gces.placement.student.R

/** The student app's palette: the website's blues plus the navy + gold of the college crest. */
object Brand {
    val Primary = Color(0xFF1D4ED8)
    val PrimaryDark = Color(0xFF1E3A8A)
    val PrimarySoft = Color(0xFFEEF2FF)
    val PrimaryTint = Color(0xFFE0EAFF)
    val PrimaryRing = Color(0xFFDBE4FF)
    val PrimaryWash = Color(0xFFF1F5FF)
    val PrimaryBorder = Color(0xFFC7D2FE)

    /** Hero surfaces (home status card, job / profile headers, sign-in). */
    val Navy = Color(0xFF0F2A6B)
    val NavyText = Color(0xFFC7D2FE)
    val NavyTextSoft = Color(0xFFDBE4FF)
    val Gold = Color(0xFFF5B301)
    val OnGold = Color(0xFF1F1500)

    val Ink = Color(0xFF0F172A)
    val Slate700 = Color(0xFF334155)
    val Body = Color(0xFF475569)
    val Muted = Color(0xFF64748B)
    val Faint = Color(0xFF94A3B8)
    val Line = Color(0xFFE2E8F0)
    val Divider = Color(0xFFEEF1F6)
    val ChipLine = Color(0xFFDDE3EE)
    val Track = Color(0xFFE6EAF3)
    val Background = Color(0xFFF4F6FB)
    val Surface = Color.White
    val Slate100 = Color(0xFFF1F5F9)
    val Slate50 = Color(0xFFF8FAFC)

    val Success = Color(0xFF047857)
    val SuccessDeep = Color(0xFF064E3B)
    val SuccessText = Color(0xFF065F46)
    val SuccessSoft = Color(0xFFECFDF5)
    val SuccessLine = Color(0xFFA7F3D0)
    val Warning = Color(0xFFB45309)
    val WarningDeep = Color(0xFF92400E)
    val WarningText = Color(0xFF7C4A03)
    val WarningSoft = Color(0xFFFEF3C7)
    val WarningWash = Color(0xFFFFF7E6)
    val WarningLine = Color(0xFFFCD9A0)
    val WarningTile = Color(0xFFFDE7BF)
    val Danger = Color(0xFFB91C1C)
    val DangerSoft = Color(0xFFFEF2F2)
    val DangerLine = Color(0xFFFECACA)
    val Violet = Color(0xFF6D28D9)
    val VioletSoft = Color(0xFFEDE9FE)
}

/** Plus Jakarta Sans (variable font, OFL), bundled so the app looks the same offline. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun jakarta(weight: FontWeight) = Font(
    R.font.plus_jakarta_sans,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

val Jakarta = FontFamily(
    jakarta(FontWeight.Normal),
    jakarta(FontWeight.Medium),
    jakarta(FontWeight.SemiBold),
    jakarta(FontWeight.Bold),
    jakarta(FontWeight.ExtraBold),
)

private val colors = lightColorScheme(
    primary = Brand.Primary,
    onPrimary = Color.White,
    primaryContainer = Brand.PrimarySoft,
    onPrimaryContainer = Brand.PrimaryDark,
    secondary = Brand.Navy,
    onSecondary = Color.White,
    background = Brand.Background,
    onBackground = Brand.Ink,
    surface = Brand.Surface,
    onSurface = Brand.Ink,
    surfaceVariant = Brand.Slate100,
    onSurfaceVariant = Brand.Body,
    outline = Brand.Line,
    outlineVariant = Brand.Divider,
    error = Brand.Danger,
    errorContainer = Brand.DangerSoft,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Brand.Slate100,
)

private val base = Typography()

private val type = Typography(
    displayLarge = base.displayLarge.copy(fontFamily = Jakarta),
    displayMedium = base.displayMedium.copy(fontFamily = Jakarta),
    displaySmall = base.displaySmall.copy(fontFamily = Jakarta),
    headlineLarge = TextStyle(fontFamily = Jakarta, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp, color = Brand.Ink),
    headlineMedium = TextStyle(fontFamily = Jakarta, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp, color = Brand.Ink),
    headlineSmall = TextStyle(fontFamily = Jakarta, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink),
    titleLarge = TextStyle(fontFamily = Jakarta, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Brand.Ink),
    titleMedium = TextStyle(fontFamily = Jakarta, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Brand.Ink),
    titleSmall = TextStyle(fontFamily = Jakarta, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Brand.Ink),
    // No colour here: bodyLarge is the base text style that buttons, fields and chips merge into.
    bodyLarge = TextStyle(fontFamily = Jakarta, fontSize = 15.sp),
    bodyMedium = TextStyle(fontFamily = Jakarta, fontSize = 14.sp, lineHeight = 21.sp, color = Brand.Body),
    bodySmall = TextStyle(fontFamily = Jakarta, fontSize = 12.sp, color = Brand.Muted),
    labelLarge = TextStyle(fontFamily = Jakarta, fontSize = 14.sp, fontWeight = FontWeight.Bold),
    labelMedium = TextStyle(fontFamily = Jakarta, fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontFamily = Jakarta, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun StudentTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = colors,
        typography = type,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(22.dp),
            extraLarge = RoundedCornerShape(28.dp),
        ),
        content = content,
    )
}
