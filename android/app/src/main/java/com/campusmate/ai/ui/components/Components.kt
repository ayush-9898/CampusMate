package com.campusmate.ai.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.composed
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campusmate.ai.ui.theme.*
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

// ===================================================================== animation kit

/** Spring "press" feedback + haptic tick for any tappable surface. */
fun Modifier.bounceClick(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val s by animateFloatAsState(if (pressed) 0.95f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "press")
    this.scale(s).clickable(src, indication = null, enabled = enabled) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick()
    }
}

/** Fade + slide-up entrance. */
@Composable
fun StaggerIn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    StaggerIn(index = 0, modifier = modifier, content = content)
}

/** Fade + slide-up entrance, staggered by [index]. */

@Composable
fun StaggerIn(index: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay((60 * index.coerceAtMost(10)).milliseconds); shown = true }
    AnimatedVisibility(
        shown, modifier,
        enter = fadeIn(tween(380)) + slideInVertically(tween(420, easing = FastOutSlowInEasing)) { it / 5 } + scaleIn(tween(380), 0.96f),
    ) { content() }
}

/** Shimmering skeleton placeholder while data loads. */
@Composable
fun Shimmer(modifier: Modifier = Modifier, radius: Dp = 14.dp) {
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(-300f, 900f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "x")
    Box(modifier.clip(RoundedCornerShape(radius)).background(
        Brush.linearGradient(listOf(Color(0xFFE3E8F7), Color(0xFFF6F8FF), Color(0xFFE3E8F7)), Offset(x, 0f), Offset(x + 300f, 120f))))
}

/** Gentle infinite float (hero icons, mascot). */
fun Modifier.floating(amplitude: Float = 6f, millis: Int = 2200): Modifier = composed {
    val t = rememberInfiniteTransition(label = "float")
    val y by t.animateFloat(-amplitude, amplitude, infiniteRepeatable(tween(millis, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "y")
    this.graphicsLayer { translationY = y }
}

/** Soft breathing pulse (badges, CTAs that need attention). */
fun Modifier.pulse(from: Float = 1f, to: Float = 1.08f): Modifier = composed {
    val t = rememberInfiniteTransition(label = "pulse")
    val s by t.animateFloat(from, to, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "s")
    this.scale(s)
}

/** Animated count-up number. */
@Composable
fun CountUp(value: Int, style: androidx.compose.ui.text.TextStyle, color: Color = Ink) {
    val v by animateIntAsState(value, tween(900, easing = FastOutSlowInEasing), label = "count")
    Text(v.toString(), style = style, color = color)
}

/** Circular progress ring that sweeps in with a spring and counts up. */
@Composable
fun ProgressRing(percent: Int, size: Dp = 72.dp, stroke: Dp = 8.dp, label: String? = null) {
    val p by animateFloatAsState(percent / 100f, tween(1100, easing = FastOutSlowInEasing), label = "ring")
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(Modifier.size(size), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val d = Size(this.size.width - s, this.size.height - s)
            drawArc(track, 0f, 360f, false, Offset(s / 2, s / 2), d, style = Stroke(s, cap = StrokeCap.Round))
            drawArc(Brush.sweepGradient(listOf(Color(0xFF29C7B8), Blue, Color(0xFF29C7B8))), -90f, 360f * p, false,
                Offset(s / 2, s / 2), d, style = Stroke(s, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${(p * 100).toInt()}%", fontWeight = FontWeight.Bold, fontSize = (size.value / 4.2f).sp)
            label?.let { Text(it, fontSize = 9.sp, color = Muted) }
        }
    }
}

@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, color: Color = Blue) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(900, easing = FastOutSlowInEasing), label = "bar")
    Box(modifier.height(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(f).clip(CircleShape).background(color))
    }
}

/** Typing indicator (three bouncing dots) for the AI assistant. */
@Composable
fun TypingDots() {
    val t = rememberInfiniteTransition(label = "dots")
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(6.dp)) {
        repeat(3) { i ->
            val y by t.animateFloat(0f, -6f, infiniteRepeatable(tween(420, delayMillis = i * 130), RepeatMode.Reverse), label = "d$i")
            Box(Modifier.size(8.dp).graphicsLayer { translationY = y }.clip(CircleShape).background(Blue.copy(alpha = .7f)))
        }
    }
}

// ===================================================================== building blocks

@Composable
fun GlassCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.shadow(6.dp, RoundedCornerShape(20.dp), ambientColor = Blue.copy(.15f), spotColor = Blue.copy(.15f))
        .clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = .94f))
        .let { if (onClick != null) it.bounceClick(onClick = onClick) else it }
    Column(m.padding(14.dp), content = content)
}

@Composable
fun GradientButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true,
                   loading: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().height(50.dp).alpha(if (enabled) 1f else .5f).clip(RoundedCornerShape(26.dp))
            .background(PrimaryGradient).bounceClick(enabled && !loading, onClick),
        Alignment.Center,
    ) {
        AnimatedContent(loading, label = "btn") { l ->
            if (l) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.5.dp)
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text, color = Color.White, fontWeight = FontWeight.SemiBold)
                icon?.let { Icon(it, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
            }
        }
    }
}

@Composable
fun OutlineButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.height(46.dp).clip(RoundedCornerShape(24.dp)).border(1.5.dp, Blue, RoundedCornerShape(24.dp)).bounceClick(onClick = onClick),
        Alignment.Center) { Text(text, color = Blue, fontWeight = FontWeight.SemiBold) }
}

/** Pill-shaped sub-navigation; the selected segment slides colour in. */
@Composable
fun SegmentedTabs(labels: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(BlueSoft).padding(4.dp)) {
        labels.forEachIndexed { i, l ->
            val on = i == selected
            val bg by animateColorAsState(if (on) Blue else Color.Transparent, label = "seg")
            val fg by animateColorAsState(if (on) Color.White else Blue, label = "segf")
            Box(Modifier.weight(1f).clip(RoundedCornerShape(50)).background(bg).bounceClick { onSelect(i) }.padding(vertical = 9.dp), Alignment.Center) {
                Text(l, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

@Composable
fun Chip(text: String, selected: Boolean = false, bg: Color = BlueSoft, fg: Color = Blue, onClick: (() -> Unit)? = null) {
    val c by animateColorAsState(if (selected) Blue else bg, label = "chip")
    val f by animateColorAsState(if (selected) Color.White else fg, label = "chipf")
    Box(Modifier.clip(RoundedCornerShape(50)).background(c).let { if (onClick != null) it.bounceClick(onClick = onClick) else it }
        .padding(horizontal = 12.dp, vertical = 6.dp)) { Text(text, color = f, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
}

@Composable
fun SectionTitle(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        action?.let { Text(it, color = Blue, fontSize = 12.sp, modifier = Modifier.clickable { onAction?.invoke() }) }
    }
}

@Composable
fun StatTile(icon: ImageVector, tint: Color, bg: Color, value: Int, label: String, modifier: Modifier = Modifier, onClick: () -> Unit = {}) {
    GlassCard(modifier, onClick) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(bg), Alignment.Center) { Icon(icon, null, tint = tint) }
        Spacer(Modifier.height(6.dp))
        CountUp(value, MaterialTheme.typography.titleLarge)
        Text(label, color = Muted, fontSize = 12.sp)
    }
}

@Composable
fun Avatar(url: String?, size: Dp, badge: Boolean = false, onBadge: (() -> Unit)? = null) {
    Box(Modifier.size(size)) {
        Box(Modifier.fillMaxSize().clip(CircleShape).background(BlueSoft).border(3.dp, Color.White, CircleShape), Alignment.Center) {
            if (url != null) coil.compose.AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            else Icon(Icons.Default.Person, null, tint = Blue, modifier = Modifier.size(size / 2))
        }
        if (badge) Box(Modifier.align(Alignment.BottomEnd).size(size / 3.2f).clip(CircleShape).background(Blue).border(2.dp, Color.White, CircleShape)
            .bounceClick { onBadge?.invoke() }, Alignment.Center) {
            Icon(Icons.Default.PhotoCamera, null, tint = Color.White, modifier = Modifier.size(size / 6))
        }
    }
}

@Composable
fun ErrorBanner(msg: String?, onDismiss: () -> Unit) {
    AnimatedVisibility(msg != null, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
        Row(Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFFFFE8E8)).clickable { onDismiss() }
            .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.ErrorOutline, null, tint = Red); Spacer(Modifier.width(8.dp))
            Text(msg ?: "", color = Red, fontSize = 13.sp, modifier = Modifier.weight(1f))
        }
    }
    LaunchedEffect(msg) { if (msg != null) { delay(4500.milliseconds); onDismiss() } }
}

@Composable
fun InfoBanner(msg: String?, onDismiss: () -> Unit) {
    AnimatedVisibility(msg != null, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
        Row(Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(14.dp)).background(GreenSoft).clickable { onDismiss() }
            .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.CheckCircle, null, tint = Green); Spacer(Modifier.width(8.dp))
            Text(msg ?: "", color = Color(0xFF0E7A52), fontSize = 13.sp, modifier = Modifier.weight(1f))
        }
    }
    LaunchedEffect(msg) { if (msg != null) { delay(3500.milliseconds); onDismiss() } }
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, error: String? = null,
          password: Boolean = false, keyboard: androidx.compose.ui.text.input.KeyboardType = androidx.compose.ui.text.input.KeyboardType.Text,
          lines: Int = 1, leading: ImageVector? = null) {
    var hide by remember { mutableStateOf(password) }
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth(), label = { Text(label) }, isError = error != null, singleLine = lines == 1,
        minLines = lines, shape = RoundedCornerShape(16.dp),
        supportingText = { AnimatedVisibility(visible = error != null) { Text(error ?: "", color = Red) } },
        leadingIcon = leading?.let { { Icon(it, null) } },
        trailingIcon = if (password) { { IconButton({ hide = !hide }) { Icon(if (hide) Icons.Default.Visibility else Icons.Default.VisibilityOff, null) } } } else null,
        visualTransformation = if (hide) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = keyboard),
    )
}

/** Read-only field that opens a calendar. Value is always ISO `YYYY-MM-DD` (what the API expects) or empty. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
              error: String? = null, clearable: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    Column(modifier) {
        Box {
            OutlinedTextField(
                value, {}, Modifier.fillMaxWidth(), readOnly = true, singleLine = true, label = { Text(label) },
                isError = error != null, shape = RoundedCornerShape(16.dp),
                supportingText = { this@Column.AnimatedVisibility(visible = error != null) { Text(error ?: "", color = Red) } },
                leadingIcon = { Icon(Icons.Default.CalendarMonth, null) },
                placeholder = { Text("Tap to pick a date") },
            )
            Box(Modifier.matchParentSize().clickable { open = true })
        }
        if (clearable && value.isNotEmpty()) Text("Clear date", color = Blue, fontSize = 12.sp,
            modifier = Modifier.clickable { onChange("") }.padding(start = 6.dp, bottom = 6.dp))
    }
    if (open) {
        val initial = runCatching {
            java.time.LocalDate.parse(value).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        }.getOrNull()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let {
                        onChange(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString())
                    }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton({ open = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

/** Read-only field that opens a clock dialog. Value is 24h `HH:MM` (what the API expects) or empty. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, error: String? = null) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            value, {}, Modifier.fillMaxWidth(), readOnly = true, singleLine = true, label = { Text(label) },
            isError = error != null, shape = RoundedCornerShape(16.dp),
            supportingText = error?.let { { Text(it, color = Red) } },
            leadingIcon = { Icon(Icons.Default.Schedule, null) }, placeholder = { Text("Tap to pick a time") },
        )
        Box(Modifier.matchParentSize().clickable { open = true })
    }
    if (open) {
        val parts = value.split(":")
        val state = rememberTimePickerState(parts.getOrNull(0)?.toIntOrNull() ?: 10, parts.getOrNull(1)?.toIntOrNull() ?: 0, is24Hour = false)
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton({ onChange("%02d:%02d".format(state.hour, state.minute)); open = false }) { Text("OK") } },
            dismissButton = { TextButton({ open = false }) { Text("Cancel") } },
            text = { TimePicker(state) },
        )
    }
}

/** "14:30" -> "2:30 PM" for display. */
fun prettyTime(t: String): String {
    val h = t.substringBefore(":").toIntOrNull() ?: return t
    val m = t.substringAfter(":", "00")
    return "${if (h % 12 == 0) 12 else h % 12}:$m ${if (h < 12) "AM" else "PM"}"
}

/** "2026-12-05" -> "05 Dec 2026". */
fun prettyDate(d: String): String = runCatching {
    java.time.LocalDate.parse(d).format(java.time.format.DateTimeFormatter.ofPattern("EEE, dd MMM yyyy"))
}.getOrDefault(d)

@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = if (onBack == null) 8.dp else 0.dp))
        trailing()
    }
}

@Composable
fun EmptyState(icon: ImageVector, text: String) {
    Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = Blue.copy(.5f), modifier = Modifier.size(54.dp).floating())
        Spacer(Modifier.height(8.dp)); Text(text, color = Muted, textAlign = TextAlign.Center)
    }
}
