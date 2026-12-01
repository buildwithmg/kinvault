@file:OptIn(ExperimentalMaterial3Api::class)

package com.kinvault.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.delay
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// ---------- Palette (lime + ink, inspired by the Paytin reference) ----------
val Lime = Color(0xFFC6F04A)
val LimeSoft = Color(0xFFE9F8B8)
val Ink = Color(0xFF111312)
val Paper = Color(0xFFF3F4EE)
val Muted = Color(0xFF6B6F66)
val Danger = Color(0xFFE5484D)
val Amber = Color(0xFFF5A524)
val Ok = Color(0xFF2E9E5B)

// Soft pastels that sit next to the lime: used for charts, tiles and accents
val Butter = Color(0xFFF6E08A)
val Blush = Color(0xFFF5B9D4)
val Sky = Color(0xFFB8CCF3)
val Peach = Color(0xFFF8C8A4)
val Lilac = Color(0xFFD0C4F2)
val Mint = Color(0xFFA6E3CC)
val Olive = Color(0xFF9DB36A)
val Coral = Color(0xFFF28B82)
val Pastels = listOf(Sky, Blush, Butter, Mint, Peach, Lilac, Olive)
val IridescentBrush = Brush.sweepGradient(listOf(Sky, Blush, Butter, Lime, Mint, Sky))

// Gradients: the 'premium' layer on top of the flat palette
val LimeBrush = Brush.linearGradient(listOf(Color(0xFFE2FA85), Color(0xFFC6F04A), Color(0xFF9CD22B)))
val InkBrush = Brush.linearGradient(listOf(Color(0xFF2C3A18), Color(0xFF161A14), Color(0xFF0A0B0A)))
val PaperBrush = Brush.verticalGradient(listOf(Color(0xFFFAFBF5), Color(0xFFF1F3E8), Color(0xFFE9ECDD)))
val WhiteBrush = Brush.verticalGradient(listOf(Color.White, Color(0xFFF8F9F3)))
fun softBrush(c: Color) = Brush.linearGradient(listOf(lerp(c, Color.White, .5f), c, lerp(c, Color.Black, .14f)))

@Composable
fun KinTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Ink, onPrimary = Color.White, secondary = Lime, onSecondary = Ink,
            background = Paper, surface = Color.White, onSurface = Ink,
            surfaceVariant = LimeSoft, outline = Color(0xFFCBD0C2),
        ),
        content = content,
    )
}

// ---------- Helpers ----------
private val dateFmt = DateTimeFormatter.ofPattern("dd MMM yyyy")
fun fmtDate(day: Long?): String = day?.let { LocalDate.ofEpochDay(it).format(dateFmt) } ?: "—"
fun money(v: Double): String = "AED " + "%,.2f".format(v)

fun copyToClipboard(ctx: Context, label: String, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(ctx, "$label copied", Toast.LENGTH_SHORT).show()
}

fun docIcon(type: String): ImageVector = when {
    type.contains("passport", true) -> Icons.Filled.Book
    type.contains("emirates", true) -> Icons.Filled.Badge
    type.contains("visa", true) || type.contains("residence", true) -> Icons.Filled.Flight
    type.contains("licen", true) -> Icons.Filled.DirectionsCar
    type.contains("insur", true) || type.contains("health", true) -> Icons.Filled.HealthAndSafety
    type.contains("card", true) -> Icons.Filled.CreditCard
    else -> Icons.Filled.Description
}

/** Quiet section reveal; no zoom or overshoot. */
@Composable
fun Modifier.fadeInUp(delayMs: Int = 0): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(delayMs.coerceIn(0, 80).toLong()); a.animateTo(1f, tween(KinMotion.Transition, easing = KinMotion.Ease)) }
    return this.graphicsLayer {
        alpha = a.value.coerceIn(0f, 1f)
        translationY = (1f - a.value) * 6.dp.toPx()
    }
}

/** Subtle tactile feedback with a controlled return to rest. */
@Composable
fun Modifier.pressClick(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.985f else 1f, tween(if (pressed) KinMotion.Press else KinMotion.Feedback, easing = KinMotion.Ease), label = "press")
    return this.graphicsLayer { scaleX = sc; scaleY = sc }
        .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
}

/** A soft glassy highlight across the top-left, drawn above the content. */
fun Modifier.glass(strength: Float = .22f): Modifier = this.drawWithContent {
    drawContent()
    drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = strength), Color.Transparent), start = Offset.Zero, end = Offset(size.width * .75f, size.height * .75f)))
}

// ---------- Layout bits ----------
@Composable
fun Screen(
    title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {},
    fab: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize().background(PaperBrush)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.clip(CircleShape).background(Color.White)) {
                        Icon(Icons.Filled.ArrowBack, "Back")
                    }
                    Spacer(Modifier.width(12.dp))
                }
                Text(title, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f), maxLines = 1)
                actions()
            }
            content()
        }
        if (fab != null) Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 20.dp, bottom = 20.dp)) { fab() }
    }
}

/** Floating button, bottom-right, within thumb reach. */
@Composable
fun Fab(icon: ImageVector, desc: String, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.97f else 1f, tween(KinMotion.Press, easing = KinMotion.Ease), label = "fab")
    Box(
        Modifier.size(60.dp).graphicsLayer { scaleX = sc; scaleY = sc }.shadow(8.dp, CircleShape).clip(CircleShape)
            .background(InkBrush).clickable(src, LocalIndication.current, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = Lime, modifier = Modifier.size(28.dp)) }
}

@Composable
fun CircleAction(icon: ImageVector, desc: String, dark: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(if (dark) InkBrush else LimeBrush).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = if (dark) Lime else Ink) }
}

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) = SectionHeader(title, action, onAction, false)

@Composable
fun SectionHeader(title: String, action: String?, onAction: () -> Unit, wholeHeaderClickable: Boolean) {
    Row(Modifier.fillMaxWidth().then(if (wholeHeaderClickable) Modifier.clickable(onClick = onAction).heightIn(min = 48.dp) else Modifier).padding(top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
        if (action != null) Text(action, color = Muted, fontSize = 13.sp, modifier = if (wholeHeaderClickable) Modifier else Modifier.clickable(onClick = onAction))
    }
}

@Composable
fun SearchBar(value: String, onChange: (String) -> Unit, hint: String = "Search") {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        placeholder = { Text(hint) },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = { if (value.isNotEmpty()) IconButton({ onChange("") }) { Icon(Icons.Filled.Close, "Clear") } },
        shape = RoundedCornerShape(28.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
            unfocusedBorderColor = Color.Transparent, focusedBorderColor = Ink,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun Empty(text: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Muted)
    }
}

/** Colour-coded chip for "days left". */
@Composable
fun ExpiryChip(day: Long?, window: Int = 30) {
    if (day == null) return
    val left = daysUntil(day)
    val (bg, fg, label) = when {
        left < 0 -> Triple(Danger, Color.White, "Expired")
        left <= window -> Triple(Amber, Ink, "${left}d left")
        else -> Triple(LimeSoft, Ink, "${left}d left")
    }
    Text(
        label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = fg,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/**
 * The horizontal bar: tap LEFT side to copy [value]; tap RIGHT side (pencil) to edit.
 */
@Composable
fun InfoBar(
    icon: ImageVector, title: String, value: String, subtitle: String? = null,
    expiry: Long? = null, window: Int = 30, hasAttachment: Boolean = false,
    onOpenAttachment: () -> Unit = {}, onEdit: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.99f else 1f, tween(KinMotion.Press, easing = KinMotion.Ease), label = "bar")
    Surface(shape = RoundedCornerShape(22.dp), color = Color.White, shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).fadeInUp().graphicsLayer { scaleX = sc; scaleY = sc }) {
        Row(Modifier.background(WhiteBrush).height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clickable(src, LocalIndication.current, enabled = value.isNotBlank()) { copyToClipboard(ctx, title, value) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(42.dp).clip(CircleShape).background(LimeBrush), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Ink) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
                    Text(value.ifBlank { "—" }, fontFamily = FontFamily.Monospace, fontSize = 14.sp, color = Ink, maxLines = 1)
                    if (!subtitle.isNullOrBlank()) Text(subtitle, fontSize = 11.sp, color = Muted, maxLines = 1)
                }
                if (expiry != null) ExpiryChip(expiry, window)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Filled.ContentCopy, "Copy", tint = Muted, modifier = Modifier.size(16.dp))
            }
            if (hasAttachment) IconButton(onOpenAttachment) { Icon(Icons.Filled.AttachFile, "Open attachment", tint = Muted) }
            if (onEdit != null) {
                Box(Modifier.fillMaxHeight().width(1.dp).background(Paper))
                Box(Modifier.fillMaxHeight().width(56.dp).clickable(onClick = onEdit), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Edit, "Edit")
                }
            }
        }
    }
}

// ---------- Dialog & form fields ----------
val PanelBrush = Brush.verticalGradient(listOf(lerp(Olive, Color.White, .6f), lerp(Olive, Color.White, .3f)))

val LocalInlinePanel = compositionLocalOf { false }
val LocalPanelMaxHeight = compositionLocalOf { 520.dp }

@Composable
private fun ColumnScope.PanelBody(
    title: String, onDismiss: () -> Unit, saveEnabled: Boolean, onSave: () -> Unit, onDelete: (() -> Unit)?,
    scrollMax: androidx.compose.ui.unit.Dp?, content: @Composable ColumnScope.() -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, modifier = Modifier.weight(1f), maxLines = 1)
        Box(Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = .7f)).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Close, "Close", Modifier.size(18.dp))
        }
    }
    Spacer(Modifier.height(10.dp))
    Column(
        (if (scrollMax != null) Modifier.heightIn(max = scrollMax) else Modifier.weight(1f, fill = false)).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (onDelete != null) TextButton(onDelete) { Text("Delete", color = Danger) }
        Spacer(Modifier.weight(1f))
        Button(onClick = onSave, enabled = saveEnabled, colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Lime)) { Text("Save") }
    }
}

/**
 * Forms use the same rounded panel as the + menu. From the + button the form morphs inside the menu panel
 * (inline); everywhere else it opens as a bottom panel with a springy entrance.
 */
@Composable
fun EditorDialog(
    title: String, onDismiss: () -> Unit, saveEnabled: Boolean = true,
    onSave: () -> Unit, onDelete: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalInlinePanel.current) {
        Column(Modifier.fillMaxWidth()) {
            PanelBody(title, onDismiss, saveEnabled, onSave, onDelete, (LocalPanelMaxHeight.current - 150.dp).coerceAtLeast(160.dp), content)
        }
        return
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val a = remember { Animatable(0f) }
        LaunchedEffect(Unit) { a.animateTo(1f, tween(KinMotion.Surface, easing = KinMotion.Ease)) }
        Box(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 14.dp).padding(bottom = 14.dp, top = 24.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                Modifier.fillMaxWidth().graphicsLayer {
                    alpha = a.value; translationY = (1f - a.value) * 16.dp.toPx()
                }.shadow(18.dp, RoundedCornerShape(32.dp)).clip(RoundedCornerShape(32.dp)).background(PanelBrush).glass(.25f).padding(16.dp),
            ) { PanelBody(title, onDismiss, saveEnabled, onSave, onDelete, null, content) }
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
    unfocusedBorderColor = Color(0xFFD9DDCF), focusedBorderColor = Ink,
)

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit, number: Boolean = false, decimal: Boolean = true, lines: Int = 1) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        singleLine = lines == 1, minLines = lines,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) (if (decimal) KeyboardType.Decimal else KeyboardType.Number) else KeyboardType.Text),
        shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(), colors = fieldColors(),
    )
}

/** Overload so `Field("Label", value) { value = it }` (trailing lambda) works too. */
@Composable
fun Field(label: String, value: String, number: Boolean = false, decimal: Boolean = true, lines: Int = 1, onChange: (String) -> Unit) =
    Field(label, value, onChange, number, decimal, lines)

@Composable
fun DateField(label: String, value: Long?, onChange: (Long?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedTextField(
            value = if (value == null) "" else fmtDate(value), onValueChange = {}, readOnly = true,
            label = { Text(label) }, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(), colors = fieldColors(),
            trailingIcon = {
                if (value != null) IconButton({ onChange(null) }) { Icon(Icons.Filled.Close, "Clear") }
                else Icon(Icons.Filled.CalendarMonth, null)
            },
        )
        Box(Modifier.matchParentSize().clickable { open = true })
    }
    if (open) {
        val st = rememberDatePickerState(initialSelectedDateMillis = (value ?: today()) * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton({ st.selectedDateMillis?.let { onChange(it / 86_400_000L) }; open = false }) { Text("OK", color = Ink) } },
            dismissButton = { TextButton({ open = false }) { Text("Cancel", color = Ink) } },
        ) { DatePicker(st) }
    }
}

@Composable
fun Dropdown(label: String, value: String, options: List<String>, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = value, onValueChange = {}, readOnly = true, label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            shape = RoundedCornerShape(16.dp), modifier = Modifier.menuAnchor().fillMaxWidth(), colors = fieldColors(),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(o) }, onClick = { onChange(o); open = false }) }
        }
    }
}

@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
        color = if (selected) Ink else Muted,
        modifier = Modifier.pressClick(onClick = onClick).clip(RoundedCornerShape(24.dp))
            .background(if (selected) LimeBrush else WhiteBrush)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    )
}

@Composable
fun InkCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(InkBrush).glass(.10f).padding(20.dp),
        content = content,
    )
}

@Composable
fun WhiteCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(WhiteBrush).padding(16.dp),
        content = content,
    )
}

@Composable
fun Stat(label: String, value: String, dark: Boolean = false, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, fontSize = 12.sp, color = if (dark) Color(0xFFB5BAAE) else Muted)
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = if (dark) Color.White else Ink)
    }
}

@Composable
fun AlertRow(a: Alert, showDetail: Boolean = true) {
    val color = when {
        a.overdue -> Danger
        a.inWindow -> Amber
        else -> Ok
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(a.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
            if (showDetail) Text(a.detail, fontSize = 12.sp, color = Muted, maxLines = 1)
        }
        Text(
            when {
                a.daysLeft != null && a.daysLeft < 0 -> "${-a.daysLeft}d ago"
                a.daysLeft != null -> "${a.daysLeft}d"
                a.kmLeft != null && a.kmLeft < 0 -> "${-a.kmLeft} km over"
                else -> "${a.kmLeft} km"
            },
            fontWeight = FontWeight.Bold, color = color, fontSize = 13.sp,
        )
    }
}
