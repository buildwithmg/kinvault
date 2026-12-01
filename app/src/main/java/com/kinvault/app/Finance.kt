@file:OptIn(ExperimentalMaterial3Api::class)

package com.kinvault.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.temporal.ChronoUnit

val COMMIT_KINDS = listOf("Rent", "Car wash", "Subscription", "Loan / EMI", "Utilities", "Insurance", "School fee", "Other")
val FREQS = listOf("One-off (upcoming)" to 0, "Monthly" to 1, "Every 2 months" to 2, "Every 3 months" to 3, "Every 6 months" to 6, "Yearly" to 12)
val DEPOSIT_KINDS = listOf("Security cheque", "Post-dated cheque", "Cash deposit", "Other")

fun freqLabel(m: Int) = FREQS.firstOrNull { it.second == m }?.first ?: "Every $m months"

fun commitIcon(kind: String): ImageVector = when (kind) {
    "Rent" -> Icons.Filled.Home
    "Car wash" -> Icons.Filled.LocalCarWash
    "Subscription" -> Icons.Filled.Subscriptions
    "Loan / EMI" -> Icons.Filled.AccountBalance
    "Utilities" -> Icons.Filled.Bolt
    "Insurance" -> Icons.Filled.HealthAndSafety
    "School fee" -> Icons.Filled.School
    else -> Icons.Filled.Receipt
}

private fun monthsBetween(start: Long, end: Long) = ChronoUnit.MONTHS.between(LocalDate.ofEpochDay(start), LocalDate.ofEpochDay(end).plusDays(1)).toInt()

private fun dueColor(left: Int, window: Int) = if (left < 0) Danger else if (left <= window) Amber else Ok

// ---------- Cards ----------

@Composable
fun CommitmentCard(
    c: Commitment, payments: List<Payment>, vehicleName: String?, onPay: () -> Unit, onEdit: () -> Unit,
    onDeletePayment: (Payment) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf<Payment?>(null) }
    val mine = payments.filter { it.commitmentId == c.id }.sortedByDescending { it.paidDate }
    val due = nextDue(c, payments)
    val paidTo = paidUpTo(c, payments)
    val left = due?.let { daysUntil(it) }
    val ended = !c.closed && due == null
    val total = mine.sumOf { it.amount }

    WhiteCard(Modifier.padding(vertical = 4.dp).fadeInUp().clickable { open = !open }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(softBrush(Pastels[c.kind.length % Pastels.size])), contentAlignment = Alignment.Center) {
                Icon(commitIcon(c.kind), null, tint = Ink)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(c.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
                Text(
                    listOfNotNull(
                        "AED ${"%,.0f".format(c.amount)}" + if (c.everyMonths > 0) " · ${freqLabel(c.everyMonths).lowercase()}" else "",
                        vehicleName,
                    ).joinToString(" · "),
                    fontSize = 12.sp, color = Muted, maxLines = 1,
                )
            }
            when {
                c.closed -> Chip("Closed", Paper, Muted)
                ended -> Chip(if (c.everyMonths == 0) "Paid" else "Contract complete", LimeSoft, Ink)
                left != null && left < 0 -> Chip("${-left}d overdue", Danger, Color.White)
                left != null && left <= c.remindDays -> Chip(if (left == 0) "Due today" else "Due in ${left}d", Amber, Ink)
                left != null -> Chip("In ${left}d", LimeSoft, Ink)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            buildString {
                if (paidTo != null) append("Paid up to ${fmtDate(paidTo)}")
                else append("Nothing paid yet")
                if (due != null) append("  ·  next due ${fmtDate(due)}")
            },
            fontSize = 12.sp, color = Ink,
        )
        if (c.endDate != null && c.everyMonths > 0) {
            val span = (c.endDate - c.startDate).coerceAtLeast(1)
            val frac = ((today() - c.startDate).toFloat() / span).coerceIn(0f, 1f)
            val anim by animateFloatAsState(frac, tween(KinMotion.Data), label = "contract")
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { anim }, color = Olive, trackColor = Paper, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
            Text("Contract ${fmtDate(c.startDate)} → ${fmtDate(c.endDate)}", fontSize = 11.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!c.closed && !ended) {
                Button(onPay, colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Ink), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                    Icon(Icons.Filled.CheckCircle, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Log payment")
                }
            }
            Spacer(Modifier.weight(1f))
            Text("${mine.size} paid · AED ${"%,.0f".format(total)}", fontSize = 11.sp, color = Muted)
            IconButton(onEdit, Modifier.size(36.dp)) { Icon(Icons.Filled.Edit, "Edit", Modifier.size(18.dp)) }
        }
        AnimatedVisibility(open && mine.isNotEmpty()) {
            Column {
                HorizontalDivider(color = Paper, modifier = Modifier.padding(vertical = 6.dp))
                mine.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("${fmtDate(p.periodStart)} – ${fmtDate(p.periodEnd)}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("Paid ${fmtDate(p.paidDate)}", fontSize = 11.sp, color = Muted)
                        }
                        Text("AED ${"%,.0f".format(p.amount)}", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        IconButton({ askDelete = p }, Modifier.size(32.dp)) { Icon(Icons.Filled.Close, "Remove payment", Modifier.size(16.dp), tint = Muted) }
                    }
                }
            }
        }
        if (mine.isNotEmpty()) Text(if (open) "Hide history" else "Tap to see payment history", fontSize = 11.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
    }
    askDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { askDelete = null },
            title = { Text("Remove this payment?") },
            text = { Text("${fmtDate(p.periodStart)} – ${fmtDate(p.periodEnd)}. Its expense is removed from Money too.") },
            confirmButton = { TextButton({ onDeletePayment(p); askDelete = null }) { Text("Remove", color = Danger) } },
            dismissButton = { TextButton({ askDelete = null }) { Text("Cancel", color = Ink) } },
        )
    }
}

@Composable
private fun Chip(text: String, bg: Color, fg: Color) {
    Text(text, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = fg,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp))
}

@Composable
fun DepositCard(d: Deposit, commitment: Commitment?, onAck: () -> Unit, onEdit: () -> Unit) {
    val back = d.returnDate ?: commitment?.endDate
    val left = back?.let { daysUntil(it) }
    WhiteCard(Modifier.padding(vertical = 4.dp).fadeInUp()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(softBrush(if (d.received) Mint else Butter)), contentAlignment = Alignment.Center) {
                Icon(if (d.received) Icons.Filled.TaskAlt else Icons.Filled.RequestQuote, null, tint = Ink)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
                Text(listOfNotNull(d.kind, d.ref.takeIf { it.isNotBlank() }, d.amount.takeIf { it > 0 }?.let { "AED ${"%,.0f".format(it)}" }).joinToString(" · "), fontSize = 12.sp, color = Muted, maxLines = 1)
            }
            when {
                d.received -> Chip("Received", LimeSoft, Ink)
                left == null -> {}
                left < 0 -> Chip("${-left}d overdue", Danger, Color.White)
                left <= 30 -> Chip("Back in ${left}d", Amber, Ink)
                else -> Chip("Back in ${left}d", LimeSoft, Ink)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            buildString {
                d.givenDate?.let { append("Given ${fmtDate(it)}") }
                if (!d.received && back != null) append(if (isNotEmpty()) "  ·  " else "").append("Return by ${fmtDate(back)}")
                if (d.received) append(if (isNotEmpty()) "  ·  " else "").append("Received ${fmtDate(d.receivedDate)}")
                if (commitment != null) append("  ·  ${commitment.title}")
            },
            fontSize = 12.sp, color = Ink,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!d.received) Button(onAck, colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Lime), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                Icon(Icons.Filled.TaskAlt, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Acknowledge received")
            }
            Spacer(Modifier.weight(1f))
            IconButton(onEdit, Modifier.size(36.dp)) { Icon(Icons.Filled.Edit, "Edit", Modifier.size(18.dp)) }
        }
    }
}

// ---------- Sections for LazyColumn ----------

fun LazyListScope.upcomingSection(
    commitments: List<Commitment>, payments: List<Payment>, vehicles: List<Vehicle>,
    onPay: (Commitment) -> Unit, onEdit: (Commitment) -> Unit, onDeletePayment: (Payment) -> Unit,
) {
    if (commitments.isEmpty()) item { Empty("Add rent, car wash, subscriptions or any bill you pay on a schedule — or an upcoming one-off expense.") }
    val active = commitments.filter { !it.closed && nextDue(it, payments) != null }.sortedBy { nextDue(it, payments) }
    val done = commitments.filter { it.closed || nextDue(it, payments) == null }
    if (active.isNotEmpty()) {
        item { SectionHeader("Coming up") }
        items(active.size, key = { "c${active[it].id}" }) { i ->
            val c = active[i]
            CommitmentCard(c, payments, vehicles.firstOrNull { it.id == c.vehicleId }?.name, { onPay(c) }, { onEdit(c) }, onDeletePayment)
        }
    }
    if (done.isNotEmpty()) {
        item { SectionHeader("Completed & closed") }
        items(done.size, key = { "d${done[it].id}" }) { i ->
            val c = done[i]
            CommitmentCard(c, payments, vehicles.firstOrNull { it.id == c.vehicleId }?.name, { onPay(c) }, { onEdit(c) }, onDeletePayment)
        }
    }
}

fun LazyListScope.chequeSection(
    deposits: List<Deposit>, commitments: List<Commitment>, onAck: (Deposit) -> Unit, onEdit: (Deposit) -> Unit,
) {
    if (deposits.isEmpty()) item { Empty("Note any security cheque or deposit you hand over, and get reminded to collect it back.") }
    val pending = deposits.filter { !it.received }.sortedBy { it.returnDate ?: commitments.firstOrNull { c -> c.id == it.commitmentId }?.endDate ?: Long.MAX_VALUE }
    val cleared = deposits.filter { it.received }.sortedByDescending { it.receivedDate }
    if (pending.isNotEmpty()) {
        item { SectionHeader("To collect back (${pending.size})") }
        items(pending.size, key = { "p${pending[it].id}" }) { i ->
            val d = pending[i]; DepositCard(d, commitments.firstOrNull { it.id == d.commitmentId }, { onAck(d) }, { onEdit(d) })
        }
    }
    if (cleared.isNotEmpty()) {
        item { SectionHeader("Cleared") }
        items(cleared.size, key = { "r${cleared[it].id}" }) { i ->
            val d = cleared[i]; DepositCard(d, commitments.firstOrNull { it.id == d.commitmentId }, { onAck(d) }, { onEdit(d) })
        }
    }
}

// ---------- Editors ----------

@Composable
fun CommitmentEditor(vm: AppViewModel, c: Commitment, vehicles: List<Vehicle>, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(c.title) }
    var kind by remember { mutableStateOf(c.kind) }
    var vehicleId by remember { mutableStateOf(c.vehicleId) }
    var amount by remember { mutableStateOf(if (c.id == 0L) "" else c.amount.toString()) }
    var freq by remember { mutableIntStateOf(c.everyMonths) }
    var start by remember { mutableStateOf<Long?>(c.startDate) }
    var end by remember { mutableStateOf(c.endDate) }
    var months by remember { mutableStateOf(if (c.endDate != null) monthsBetween(c.startDate, c.endDate).toString() else "") }
    var remind by remember { mutableStateOf(c.remindDays.toString()) }
    var notes by remember { mutableStateOf(c.notes) }
    var closed by remember { mutableStateOf(c.closed) }
    var withCheque by remember { mutableStateOf(false) }
    var chequeAmt by remember { mutableStateOf("") }
    var chequeNo by remember { mutableStateOf("") }
    val isNew = c.id == 0L

    fun recomputeEnd(s: Long?, m: String) {
        val n = m.toIntOrNull()
        if (s != null && n != null && n > 0) end = addMonths(s, n) - 1
    }

    EditorDialog(
        if (isNew) "Add recurring / upcoming" else "Edit payment plan", onDismiss,
        title.isNotBlank() && (amount.toDoubleOrNull() ?: 0.0) > 0,
        onSave = {
            val cc = c.copy(
                title = title.trim(), kind = kind, amount = amount.toDouble(), everyMonths = freq, startDate = start ?: today(),
                endDate = if (freq > 0) end else null, vehicleId = vehicleId, remindDays = remind.toIntOrNull() ?: 5, closed = closed, notes = notes,
            )
            if (isNew) vm.addCommitment(cc, if (withCheque) Deposit(
                title = "${title.trim()} cheque", kind = "Security cheque", amount = chequeAmt.toDoubleOrNull() ?: 0.0,
                ref = chequeNo.trim(), givenDate = start,
            ) else null) else vm.save(cc)
            onDismiss()
        },
        onDelete = if (!isNew) ({ vm.deleteCommitment(c); onDismiss() }) else null,
    ) {
        Field("Name (e.g. Apartment rent)", title) { title = it }
        Dropdown("Type", kind, COMMIT_KINDS) { kind = it; if (it == "Car wash" && freq == 0) freq = 1 }
        Dropdown("Vehicle (optional)", vehicles.firstOrNull { it.id == vehicleId }?.name ?: "—", listOf("—") + vehicles.map { it.name }) { n ->
            vehicleId = vehicles.firstOrNull { it.name == n }?.id
        }
        Field("Amount each time (AED)", amount, { amount = it }, number = true)
        Dropdown("How often", freqLabel(freq), FREQS.map { it.first }) { l -> freq = FREQS.first { it.first == l }.second }
        DateField(if (freq == 0) "Due date" else "First due date", start) { start = it; recomputeEnd(it, months) }
        if (freq > 0) {
            Field("Contract length (months, optional)", months, { months = it.filter(Char::isDigit); recomputeEnd(start, months) }, number = true, decimal = false)
            DateField("Contract end date", end) { end = it }
        }
        Field("Remind me (days before due)", remind, { remind = it.filter(Char::isDigit) }, number = true, decimal = false)
        Field("Notes", notes, { notes = it }, lines = 2)
        if (isNew) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("I gave a security cheque / deposit", Modifier.weight(1f))
                Switch(withCheque, { withCheque = it }, colors = SwitchDefaults.colors(checkedTrackColor = Ink, checkedThumbColor = Lime))
            }
            if (withCheque) {
                Field("Cheque / deposit amount (AED)", chequeAmt, { chequeAmt = it }, number = true)
                Field("Cheque number", chequeNo) { chequeNo = it }
                Text("You'll be reminded to collect it back when the contract ends, until you acknowledge it.", fontSize = 12.sp, color = Muted)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Closed / terminated", Modifier.weight(1f))
                Switch(closed, { closed = it }, colors = SwitchDefaults.colors(checkedTrackColor = Ink, checkedThumbColor = Lime))
            }
        }
    }
}

@Composable
fun PaymentDialog(c: Commitment, payments: List<Payment>, onDismiss: () -> Unit, onSave: (Payment) -> Unit) {
    val every = maxOf(c.everyMonths, 1)
    val firstStart = nextDue(c, payments) ?: today()
    var paid by remember { mutableStateOf<Long?>(today()) }
    var from by remember { mutableStateOf<Long?>(firstStart) }
    var to by remember { mutableStateOf<Long?>(addMonths(firstStart, every) - 1) }
    var amount by remember { mutableStateOf(c.amount.toString().removeSuffix(".0")) }
    var notes by remember { mutableStateOf("") }
    EditorDialog("Log payment · ${c.title}", onDismiss, (amount.toDoubleOrNull() ?: 0.0) > 0 && from != null && to != null && to!! >= from!!, {
        onSave(Payment(commitmentId = c.id, paidDate = paid ?: today(), periodStart = from!!, periodEnd = to!!, amount = amount.toDouble(), notes = notes))
    }) {
        DateField("Paid on", paid) { paid = it }
        DateField("Covers from", from) { from = it; if (it != null) to = addMonths(it, every) - 1 }
        DateField("Covers until", to) { to = it }
        Field("Amount paid (AED)", amount, { amount = it }, number = true)
        Field("Notes", notes, { notes = it }, lines = 1)
        Surface(shape = RoundedCornerShape(16.dp), color = LimeSoft) {
            Text(
                if (from != null && to != null) "Covers ${fmtDate(from)} – ${fmtDate(to)}. It's added to your expenses." else "Pick the period this payment covers.",
                fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(12.dp),
            )
        }
    }
}

@Composable
fun DepositEditor(vm: AppViewModel, d: Deposit, commitments: List<Commitment>, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(d.title) }
    var kind by remember { mutableStateOf(d.kind) }
    var amount by remember { mutableStateOf(if (d.amount > 0) d.amount.toString().removeSuffix(".0") else "") }
    var ref by remember { mutableStateOf(d.ref) }
    var given by remember { mutableStateOf(d.givenDate) }
    var linked by remember { mutableStateOf(d.commitmentId) }
    var back by remember { mutableStateOf(d.returnDate) }
    var notes by remember { mutableStateOf(d.notes) }
    EditorDialog(if (d.id == 0L) "Add cheque / deposit" else "Edit cheque / deposit", onDismiss, title.isNotBlank(), {
        vm.save(d.copy(title = title.trim(), kind = kind, amount = amount.toDoubleOrNull() ?: 0.0, ref = ref.trim(), givenDate = given,
            commitmentId = linked, returnDate = back, notes = notes)); onDismiss()
    }, if (d.id != 0L) ({ vm.delete(d); onDismiss() }) else null) {
        Field("What is it for? (e.g. Rent security cheque)", title) { title = it }
        Dropdown("Type", kind, DEPOSIT_KINDS) { kind = it }
        Field("Amount (AED)", amount, { amount = it }, number = true)
        Field("Cheque number / reference", ref) { ref = it }
        DateField("Given on", given) { given = it }
        Dropdown("Linked contract (optional)", commitments.firstOrNull { it.id == linked }?.title ?: "—", listOf("—") + commitments.map { it.title }) { n ->
            val c = commitments.firstOrNull { it.title == n }
            linked = c?.id
            if (c?.endDate != null && back == null) back = c.endDate
        }
        DateField("Expected back on", back) { back = it }
        Text("Leave empty to use the linked contract's end date.", fontSize = 11.sp, color = Muted)
        Field("Notes", notes, { notes = it }, lines = 2)
    }
}

@Composable
fun AckDepositDialog(d: Deposit, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Mark as received?") },
    text = { Text("Confirm you got \"${d.title}\" back. The reminder is cleared and it moves to Cleared.") },
    confirmButton = { TextButton(onConfirm) { Text("Yes, received", color = Ink, fontWeight = FontWeight.Bold) } },
    dismissButton = { TextButton(onDismiss) { Text("Not yet", color = Ink) } },
)
