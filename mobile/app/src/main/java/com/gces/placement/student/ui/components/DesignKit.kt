package com.gces.placement.student.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gces.placement.student.ui.theme.Brand

/*
 * Building blocks of the student app design (navy + gold hero, 22 dp borderless cards, pill chips).
 * Screens compose these instead of styling Material widgets one by one, so every screen looks the same.
 */

// ------------------------------------------------------------------ text pieces

/** Small rounded tag (CTC, CGPA, deadline chips on a card). */
@Composable
fun Tag(text: String, fg: Color = Brand.Slate700, bg: Color = Brand.Slate100, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(13.dp)); Spacer(Modifier.width(4.dp)) }
        Text(text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Upper-case group label ("TODAY", "PROFILE SECTIONS"). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), modifier = modifier.padding(top = 22.dp, bottom = 10.dp),
        fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Brand.Muted,
    )
}

/** Large page title of a tab screen, with an optional subtitle and trailing action. */
@Composable
fun ScreenTitle(title: String, subtitle: String? = null, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineLarge)
            if (subtitle != null) Text(subtitle, fontSize = 14.sp, color = Brand.Body, modifier = Modifier.padding(top = 4.dp))
        }
        trailing()
    }
}

// ------------------------------------------------------------------ buttons

enum class ButtonTone { PRIMARY, DARK, SOFT, DANGER_OUTLINE, WARNING_OUTLINE, WHITE }

/** The app's button: 54 dp tall, 18 dp corners. `fill` makes it full width. */
@Composable
fun PrimaryButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    tone: ButtonTone = ButtonTone.PRIMARY, height: Dp = 54.dp, enabled: Boolean = true, busy: Boolean = false,
    fill: Boolean = true, leading: ImageVector? = null, trailing: ImageVector? = null,
) {
    val (bg, fg, line) = when (tone) {
        ButtonTone.PRIMARY -> Triple(Brand.Primary, Color.White, null)
        ButtonTone.DARK -> Triple(Brand.Ink, Color.White, null)
        ButtonTone.SOFT -> Triple(Brand.Slate100, Brand.Ink, null)
        ButtonTone.WHITE -> Triple(Color.White, Brand.Navy, null)
        ButtonTone.DANGER_OUTLINE -> Triple(Color.White, Brand.Danger, Brand.DangerLine)
        ButtonTone.WARNING_OUTLINE -> Triple(Color.White, Brand.WarningDeep, Brand.WarningLine)
    }
    val radius = if (height >= 52.dp) 18.dp else 14.dp
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        shape = RoundedCornerShape(radius),
        colors = ButtonDefaults.buttonColors(
            containerColor = bg, contentColor = fg,
            disabledContainerColor = if (line == null) bg.copy(alpha = 0.45f) else bg, disabledContentColor = fg.copy(alpha = 0.6f),
        ),
        border = line?.let { BorderStroke(1.5.dp, it) },
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        contentPadding = PaddingValues(horizontal = 18.dp),
        modifier = modifier.height(height).then(if (fill) Modifier.fillMaxWidth() else Modifier),
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), color = fg, strokeWidth = 2.dp)
        } else {
            if (leading != null) { Icon(leading, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
            Text(text, fontSize = if (height >= 52.dp) 16.sp else 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (trailing != null) { Spacer(Modifier.width(8.dp)); Icon(trailing, null, Modifier.size(18.dp)) }
        }
    }
}

/** 44 dp square icon button (back, bell, share, settings). */
@Composable
fun SquareIconButton(
    icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    bg: Color = Color.White, tint: Color = Brand.Ink, dot: Boolean = false, elevated: Boolean = false,
) {
    Box(
        modifier
            .size(44.dp)
            .then(if (elevated) Modifier.shadow(1.dp, RoundedCornerShape(14.dp), ambientColor = Brand.Ink.copy(alpha = 0.06f), spotColor = Brand.Ink.copy(alpha = 0.06f)) else Modifier)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        if (dot) Box(
            Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 10.dp).size(10.dp)
                .clip(CircleShape).background(Color.White).padding(2.dp).clip(CircleShape).background(Color(0xFFF59E0B))
        )
    }
}

/** Header of an inner screen: square back button and a title. */
@Composable
fun BackHeader(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SquareIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack)
        Spacer(Modifier.width(12.dp))
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Brand.Ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

// ------------------------------------------------------------------ chips & tabs

/** Horizontally scrolling filter chips; the selected one is solid. */
@Composable
fun <T> FilterChips(
    options: List<T>, selected: T, onSelect: (T) -> Unit, label: (T) -> String,
    modifier: Modifier = Modifier, selectedColor: Color = Brand.Primary,
) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            // 36 dp chip inside a 44 dp touch target.
            Box(
                Modifier
                    .height(44.dp)
                    .clickable(role = Role.Tab, indication = null, interactionSource = null) { onSelect(o) }
                    .semantics { this.selected = on },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (on) selectedColor else Color.White)
                        .then(if (on) Modifier else Modifier.border(1.dp, Brand.ChipLine, RoundedCornerShape(50)))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label(o), fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, color = if (on) Color.White else Brand.Slate700, maxLines = 1)
                }
            }
        }
    }
}

/** Segmented control (grey track, white selected segment). */
@Composable
fun <T> SegmentedTabs(options: List<T>, selected: T, onSelect: (T) -> Unit, label: (T) -> String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.Track).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .then(if (on) Modifier.shadow(2.dp, RoundedCornerShape(12.dp), ambientColor = Brand.Ink.copy(alpha = 0.1f), spotColor = Brand.Ink.copy(alpha = 0.1f)) else Modifier)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) Color.White else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(o) }
                    .semantics { this.selected = on },
                contentAlignment = Alignment.Center,
            ) {
                Text(label(o), fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, color = if (on) Brand.Ink else Brand.Slate700, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ------------------------------------------------------------------ surfaces

/** Rounded square holding an icon (notification type, banners). */
@Composable
fun IconTile(icon: ImageVector, bg: Color, fg: Color, size: Dp = 42.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.31f)).background(bg), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(size * 0.5f))
    }
}

/** Navy hero block with the gold ring motif. Content sits on top. */
@Composable
fun NavyHero(
    modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(24.dp), ringSize: Dp = 160.dp,
    contentPadding: PaddingValues = PaddingValues(20.dp), content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxWidth().clip(shape).background(Brand.Navy)) {
        Box(
            Modifier.align(Alignment.TopEnd).offset(x = ringSize / 4, y = -ringSize / 4).size(ringSize)
                .border(ringSize * 0.175f, Brand.Gold.copy(alpha = 0.18f), CircleShape)
        )
        Column(Modifier.fillMaxWidth().padding(contentPadding), content = content)
    }
}

/** Tappable notice row (amber "profile under review", etc.). */
@Composable
fun NoticeCard(
    title: String, message: String?, icon: ImageVector, modifier: Modifier = Modifier,
    bg: Color = Brand.WarningWash, line: Color = Brand.WarningLine, tileBg: Color = Brand.WarningTile,
    fg: Color = Brand.WarningDeep, text: Color = Brand.WarningText, onClick: (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(bg).border(1.dp, line, RoundedCornerShape(18.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, tileBg, fg, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Brand.Ink)
            if (!message.isNullOrBlank()) Text(message, fontSize = 12.sp, color = text)
        }
        if (onClick != null) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = text, modifier = Modifier.size(20.dp))
    }
}

/** Soft blue note with an info icon. */
@Composable
fun InfoNote(text: String, modifier: Modifier = Modifier, bold: String? = null) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brand.PrimaryWash).padding(14.dp)) {
        Icon(Icons.Outlined.Info, null, tint = Brand.Primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                if (bold != null) {
                    pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = Brand.Ink)); append(bold); pop(); append(" ")
                }
                append(text)
            },
            fontSize = 13.sp, lineHeight = 19.sp, color = Brand.Slate700,
        )
    }
}

/** White rounded group of rows separated by hairlines (settings-style lists). */
@Composable
fun ListGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White), content = content)
}

/** One row of a ListGroup. `first` hides the top hairline. */
@Composable
fun ListRow(
    title: String, onClick: (() -> Unit)?, first: Boolean = false, titleColor: Color = Brand.Ink,
    bold: Boolean = false, leading: ImageVector? = null, trailing: @Composable RowScope.() -> Unit = {}, chevron: Boolean = true,
) {
    Column {
        if (!first) HorizontalDivider(color = Brand.Divider, thickness = 1.dp)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) { Icon(leading, null, tint = titleColor.takeIf { it != Brand.Ink } ?: Brand.Body, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(12.dp)) }
            Text(title, fontSize = 15.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold, color = titleColor, modifier = Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = trailing)
            if (chevron && onClick != null) { Spacer(Modifier.width(6.dp)); Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Brand.Faint, modifier = Modifier.size(20.dp)) }
        }
    }
}

/** White bar pinned to the bottom of a screen holding its main action. */
@Composable
fun StickyActionBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Column(modifier.fillMaxWidth().background(Color.White)) {
        HorizontalDivider(color = Color(0xFFE5E9F2), thickness = 1.dp)
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), content = content,
        )
    }
}

// ------------------------------------------------------------------ progress

/**
 * Numbered step tracker: done steps are solid with a tick, the current one is ringed, later ones are outlined.
 * `color` paints done + current (green once selected).
 */
@Composable
fun StepTracker(labels: List<String>, current: Int, modifier: Modifier = Modifier, color: Color = Brand.Primary, finished: Boolean = false) {
    Row(modifier.fillMaxWidth()) {
        labels.forEachIndexed { i, label ->
            val done = i < current || (finished && i == current)
            val active = i == current && !finished
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.fillMaxWidth().height(36.dp).drawBehind {
                        if (i < labels.lastIndex) {
                            val y = size.height / 2
                            drawLine(
                                if (i < current) color else Brand.Line, Offset(size.width / 2, y), Offset(size.width * 1.5f, y), 3.dp.toPx(),
                            )
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .then(if (active) Modifier.size(36.dp).clip(CircleShape).background(Brand.PrimaryRing).padding(5.dp) else Modifier.size(26.dp))
                            .clip(CircleShape)
                            .background(if (done || active) color else Color.White)
                            .then(if (!done && !active) Modifier.border(2.dp, Brand.Line, CircleShape) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (done) Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        else Text("${i + 1}", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = if (active) Color.White else Brand.Muted)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                    color = when { active -> color; done -> Brand.Ink; else -> Brand.Muted },
                )
            }
        }
    }
}

/** Dashed circle used for future steps in a vertical timeline. */
fun Modifier.dashedCircle(color: Color = Brand.Faint): Modifier = drawBehind {
    drawCircle(color, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f))))
}
