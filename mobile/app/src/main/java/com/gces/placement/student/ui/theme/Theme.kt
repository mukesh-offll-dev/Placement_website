package com.gces.placement.student.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape

/** Same palette as the student website. */
object Brand {
    val Primary = Color(0xFF1D4ED8)
    val PrimaryDark = Color(0xFF1E3A8A)
    val PrimarySoft = Color(0xFFEEF2FF)
    val PrimaryBorder = Color(0xFFC7D2FE)
    val Ink = Color(0xFF0F172A)
    val Body = Color(0xFF475569)
    val Muted = Color(0xFF64748B)
    val Line = Color(0xFFE2E8F0)
    val Background = Color(0xFFF8F9FC)
    val Surface = Color.White
    val Success = Color(0xFF047857)
    val SuccessSoft = Color(0xFFECFDF5)
    val Warning = Color(0xFFB45309)
    val WarningSoft = Color(0xFFFEF3C7)
    val Danger = Color(0xFFB91C1C)
    val DangerSoft = Color(0xFFFEF2F2)
    val Slate100 = Color(0xFFF1F5F9)
}

private val colors = lightColorScheme(
    primary = Brand.Primary,
    onPrimary = Color.White,
    primaryContainer = Brand.PrimarySoft,
    onPrimaryContainer = Brand.PrimaryDark,
    secondary = Brand.PrimaryDark,
    onSecondary = Color.White,
    background = Brand.Background,
    onBackground = Brand.Ink,
    surface = Brand.Surface,
    onSurface = Brand.Ink,
    surfaceVariant = Brand.Slate100,
    onSurfaceVariant = Brand.Body,
    outline = Brand.Line,
    outlineVariant = Brand.Line,
    error = Brand.Danger,
    errorContainer = Brand.DangerSoft,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Brand.Slate100,
)

private val type = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Brand.Ink),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Brand.Ink),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Brand.Ink),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Brand.Ink),
    // No colour here: bodyLarge is the base text style that buttons, fields and chips merge into.
    bodyLarge = TextStyle(fontSize = 15.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, color = Brand.Body),
    bodySmall = TextStyle(fontSize = 12.sp, color = Brand.Muted),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun StudentTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = colors,
        typography = type,
        shapes = Shapes(
            small = RoundedCornerShape(8.dp),
            medium = RoundedCornerShape(12.dp),
            large = RoundedCornerShape(16.dp),
        ),
        content = content,
    )
}
