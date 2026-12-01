package com.kinvault.app

import android.content.Context
import kotlinx.coroutines.delay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Home-screen deck. Deliberately contains NO balances, amounts or ID numbers. */
enum class DeckId(val label: String) {
    SCORE("Readiness score"), ATTENTION("Needs attention"), EXPIRED("Expired"), NEXT_EXPIRY("Next expiry"),
    PAYMENT("Next payment"), SERVICE("Next service"), MILEAGE("Mileage"), OVERVIEW("Overview"),
}

data class DeckCard(
    val id: DeckId, val icon: ImageVector, val title: String, val big: String, val sub: String, val dark: Boolean,
    val ring: List<RingSeg>? = null, val tint: Color? = null,
)

object DeckPrefs {
    private fun p(ctx: Context) = ctx.getSharedPreferences("deck", Context.MODE_PRIVATE)

    /** Full order of all cards (enabled or not). */
    fun order(ctx: Context): List<DeckId> {
        val saved = p(ctx).getString("order", null)?.split(",")?.mapNotNull { n -> DeckId.entries.firstOrNull { it.name == n } } ?: emptyList()
        val missing = DeckId.entries.filter { it !in saved }
        return missing.filter { it == DeckId.SCORE } + saved + missing.filter { it != DeckId.SCORE }
    }

    fun off(ctx: Context): Set<DeckId> =
        (p(ctx).getStringSet("off", emptySet()) ?: emptySet()).mapNotNull { n -> DeckId.entries.firstOrNull { it.name == n } }.toSet()

    fun save(ctx: Context, order: List<DeckId>, off: Set<DeckId>) {
        p(ctx).edit().putString("order", order.joinToString(",") { it.name }).putStringSet("off", off.map { it.name }.toSet()).apply()
        DeckWidget.refreshAll(ctx)
    }
}

fun buildDeck(
    alerts: List<Alert>, docs: Int, folders: Int, vehicles: List<Vehicle>, fuel: List<FuelLog>,
): Map<DeckId, DeckCard> {
    val attention = alerts.filter { it.inWindow }
    val expiring = alerts.filter { it.kind != AlertKind.PAYMENT && it.kind != AlertKind.DEPOSIT }
    val expired = expiring.filter { it.daysLeft != null && it.daysLeft < 0 }
    val next = expiring.firstOrNull { it.daysLeft != null && it.daysLeft >= 0 }
    val pay = alerts.filter { it.kind == AlertKind.PAYMENT && it.daysLeft != null }.minByOrNull { it.daysLeft!! }
    val health = groupHealth(alerts)
    val score = health.map { it.score }.average().toFloat()
    val service = alerts.filter { it.kind == AlertKind.SERVICE }.minByOrNull { it.kmLeft ?: Int.MAX_VALUE }
    val mileage = vehicles.mapNotNull { v -> averageKmPerL(fuel.filter { it.vehicleId == v.id })?.let { v to it } }.firstOrNull()

    return mapOf(
        DeckId.SCORE to DeckCard(
            DeckId.SCORE, Icons.Filled.Shield, "Readiness", "%.1f".format(score),
            when { score >= 9f -> "All good — you're on top of things"; attention.isEmpty() -> "Nothing urgent"; else -> "${attention.size} item${if (attention.size > 1) "s" else ""} to look at" },
            dark = true, ring = health.map { RingSeg(it.color, it.score / 10f) },
        ),
        DeckId.PAYMENT to DeckCard(
            DeckId.PAYMENT, Icons.Filled.Event, "Next payment",
            pay?.let { p -> val d = p.daysLeft!!; if (d < 0) "${-d}d overdue" else if (d == 0) "Today" else "in $d days" } ?: "—",
            pay?.title ?: "No bills scheduled", dark = false, tint = Butter,
        ),
        DeckId.ATTENTION to DeckCard(
            DeckId.ATTENTION, Icons.Filled.NotificationsActive, "Needs attention",
            if (attention.isEmpty()) "All clear" else "${attention.size} item${if (attention.size > 1) "s" else ""}",
            attention.firstOrNull()?.title ?: "Nothing is due soon", dark = true,
        ),
        DeckId.EXPIRED to DeckCard(
            DeckId.EXPIRED, Icons.Filled.EventBusy, "Expired",
            if (expired.isEmpty()) "None" else "${expired.size}",
            expired.firstOrNull()?.title ?: "No expired documents", dark = false,
        ),
        DeckId.NEXT_EXPIRY to DeckCard(
            DeckId.NEXT_EXPIRY, Icons.Filled.Event, "Next expiry",
            next?.let { "${it.daysLeft} days" } ?: "—", next?.title ?: "No upcoming expiries", dark = true,
        ),
        DeckId.SERVICE to DeckCard(
            DeckId.SERVICE, Icons.Filled.Build, "Next service",
            service?.kmLeft?.let { if (it < 0) "${-it} km over" else "%,d km".format(it) } ?: "—",
            service?.title ?: "No service reminders", dark = false,
        ),
        DeckId.MILEAGE to DeckCard(
            DeckId.MILEAGE, Icons.Filled.Speed, "Mileage",
            mileage?.let { "%.1f km/L".format(it.second) } ?: "—", mileage?.first?.name ?: "Log two fill-ups to see it", dark = true,
        ),
        DeckId.OVERVIEW to DeckCard(
            DeckId.OVERVIEW, Icons.Filled.Dashboard, "Overview",
            "$docs documents", "$folders folders · ${vehicles.size} vehicle${if (vehicles.size == 1) "" else "s"}", dark = false,
        ),
    )
}

@Composable
private fun CardFace(c: DeckCard, contentAlpha: Float, modifier: Modifier = Modifier) {
    val bg = if (c.tint != null) softBrush(c.tint) else if (c.dark) InkBrush else LimeBrush
    val fg = if (c.dark) Color.White else Ink
    val accent = if (c.dark) Lime else Ink
    Row(
        modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).background(bg).glass(if (c.dark) .10f else .30f).padding(22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).fillMaxHeight().graphicsLayer { alpha = contentAlpha }, verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(c.icon, null, tint = accent)
                Spacer(Modifier.width(8.dp))
                Text(c.title, color = accent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Column {
                if (c.ring == null) Text(c.big, color = fg, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Text(c.sub, color = fg.copy(alpha = if (c.ring == null) .75f else 1f), fontSize = if (c.ring == null) 14.sp else 17.sp, fontWeight = if (c.ring == null) FontWeight.Normal else FontWeight.SemiBold, maxLines = 2)
            }
        }
        if (c.ring != null) ScoreRing(
            c.ring, c.big, "of 10", Modifier.size(112.dp).graphicsLayer { alpha = contentAlpha },
            bigColor = Color.White, smallColor = Color(0xFFB5BAAE), stroke = 11.dp, trackAlpha = .22f, bigSize = 24.sp, smallSize = 10.sp,
        )
    }
}

private const val DECK_INTERVAL_MS = 8000L

/** Stable card stack with a quiet crossfade; tap to advance without a flying-card effect. */
@Composable
fun FlipDeck(cards: List<DeckCard>, modifier: Modifier = Modifier) {
    if (cards.isEmpty()) {
        WhiteCard(modifier) { Text("No cards selected. Tap Edit deck to choose what shows here.", color = Muted) }
        return
    }
    var idx by remember { mutableIntStateOf(0) }
    val i = idx % cards.size
    LaunchedEffect(idx, cards.size) {
        if (cards.size > 1) {
            delay(DECK_INTERVAL_MS)
            idx = (idx + 1) % cards.size
        }
    }
    Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "Next summary card",
            ) { idx = (idx + 1) % cards.size }) {
            val depth = minOf(2, cards.size - 1)
            for (layer in depth downTo 1) {
                Box(Modifier.fillMaxSize().padding(top = (layer * 8).dp, bottom = ((depth - layer) * 8).dp,
                    start = (layer * 8).dp, end = (layer * 8).dp)
                    .clip(RoundedCornerShape(30.dp)).background(Ink.copy(alpha = .05f)))
            }
            androidx.compose.animation.Crossfade(cards[i],
                Modifier.fillMaxSize().padding(bottom = (depth * 8).dp),
                animationSpec = tween(KinMotion.Surface, easing = KinMotion.Ease), label = "summary card") { card ->
                CardFace(card, contentAlpha = 1f)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
            cards.indices.forEach { d ->
                val color by androidx.compose.animation.animateColorAsState(if (d == i) Ink else Color(0xFFCBD0C2),
                    tween(KinMotion.Feedback), label = "card indicator")
                Box(Modifier.padding(horizontal = 3.dp).size(6.dp).clip(CircleShape).background(color))
            }
        }
    }
}

@Composable
fun DeckEditor(order: List<DeckId>, off: Set<DeckId>, onDismiss: () -> Unit, onSave: (List<DeckId>, Set<DeckId>) -> Unit) {
    var o by remember { mutableStateOf(order) }
    var disabled by remember { mutableStateOf(off) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color.White, shape = RoundedCornerShape(28.dp),
        title = { Text("Edit your deck", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column {
                Text("Choose and order the cards. Balances and ID numbers never appear here.", fontSize = 12.sp, color = Muted)
                Spacer(Modifier.height(8.dp))
                o.forEachIndexed { idx, id ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(id !in disabled, { on -> disabled = if (on) disabled - id else disabled + id },
                            colors = CheckboxDefaults.colors(checkedColor = Ink, checkmarkColor = Lime))
                        Text(id.label, Modifier.weight(1f))
                        IconButton({ if (idx > 0) o = o.toMutableList().also { it.add(idx - 1, it.removeAt(idx)) } }, enabled = idx > 0) { Icon(Icons.Filled.KeyboardArrowUp, "Up") }
                        IconButton({ if (idx < o.lastIndex) o = o.toMutableList().also { it.add(idx + 1, it.removeAt(idx)) } }, enabled = idx < o.lastIndex) { Icon(Icons.Filled.KeyboardArrowDown, "Down") }
                    }
                }
            }
        },
        confirmButton = { Button({ onSave(o, disabled) }, colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Lime)) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel", color = Ink) } },
    )
}
