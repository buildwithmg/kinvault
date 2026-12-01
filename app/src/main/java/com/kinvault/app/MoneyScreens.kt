@file:OptIn(ExperimentalMaterial3Api::class)

package com.kinvault.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

val ACCOUNT_KINDS = listOf("Bank account", "Credit card", "Debit card", "Cash", "Wallet", "Investment", "Other")
val EXPENSE_CATS = listOf(
    "Groceries", "Shopping", "Bills", "Dining", "Fuel", "Service", "Parking & Salik", "Insurance", "Health", "Travel",
    "Rent", "Car wash", "Subscriptions", "Education", "Kids", "Other",
)

fun accountIcon(kind: String) = when (kind) {
    "Credit card", "Debit card" -> Icons.Filled.CreditCard
    "Cash", "Wallet" -> Icons.Filled.Payments
    "Investment" -> Icons.Filled.TrendingUp
    else -> Icons.Filled.AccountBalance
}

/** Balance shown = starting balance minus everything charged to the account. */
fun currentBalance(a: Account, expenses: List<Expense>) = a.balance - expenses.filter { it.accountId == a.id }.sumOf { it.amount }

fun monthSpend(expenses: List<Expense>): Double {
    val now = LocalDate.now()
    return expenses.filter { val d = LocalDate.ofEpochDay(it.date); d.year == now.year && d.month == now.month }.sumOf { it.amount }
}

/** Spend per month for the last [n] months, oldest first, with short month labels. */
fun monthlySpend(expenses: List<Expense>, n: Int = 6): Pair<List<Float>, List<String>> {
    val now = YearMonth.now()
    val months = (n - 1 downTo 0).map { now.minusMonths(it.toLong()) }
    val values = months.map { ym -> expenses.filter { YearMonth.from(LocalDate.ofEpochDay(it.date)) == ym }.sumOf { it.amount }.toFloat() }
    return values to months.map { it.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) }
}

@Composable
fun MoneyScreen(vm: AppViewModel, tab: Int, onTab: (Int) -> Unit) {
    val accounts by vm.accounts.collectAsState()
    val expenses by vm.expenses.collectAsState()
    val vehicles by vm.vehicles.collectAsState()
    val commitments by vm.commitments.collectAsState()
    val payments by vm.payments.collectAsState()
    val deposits by vm.deposits.collectAsState()
    var editAcc by remember { mutableStateOf<Account?>(null) }
    var editExp by remember { mutableStateOf<Expense?>(null) }
    var editC by remember { mutableStateOf<Commitment?>(null) }
    var payC by remember { mutableStateOf<Commitment?>(null) }
    var editD by remember { mutableStateOf<Deposit?>(null) }
    var ackD by remember { mutableStateOf<Deposit?>(null) }

    val month = monthSpend(expenses)
    val vehicleMonth = monthSpend(expenses.filter { it.vehicleId != null })
    val tabs = listOf("Overview", "Accounts", "Purchases", "Upcoming", "To collect")

    Screen("Money") {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tabs.forEachIndexed { i, t ->
                    val badge = when (i) { 4 -> deposits.count { !it.received }; else -> 0 }
                    Pill(if (badge > 0) "$t · $badge" else t, tab == i) { onTab(i) }
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(contentPadding = PaddingValues(bottom = 110.dp)) {
                when (tab) {
                    0 -> {
                        item {
                            InkCard(Modifier.fadeInUp()) {
                                Text("Net balance", color = Color(0xFFB5BAAE), fontSize = 12.sp)
                                Text(money(accounts.sumOf { currentBalance(it, expenses) }), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                                Spacer(Modifier.height(14.dp))
                                Row {
                                    Stat("Spent this month", money(month), dark = true, modifier = Modifier.weight(1f))
                                    Stat("…on vehicles", money(vehicleMonth), dark = true, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                        item {
                            val (vals, labels) = monthlySpend(expenses)
                            ChartCard("Spending", "Last 6 months", Modifier.padding(top = 8.dp)) {
                                BarChart(vals, labels, Modifier.fillMaxWidth().height(150.dp))
                            }
                        }
                        item {
                            val byCat = expenses.filter { monthSpend(listOf(it)) > 0 }.groupBy { it.category }
                                .mapValues { e -> e.value.sumOf { it.amount }.toFloat() }.toList().sortedByDescending { it.second }
                            val top = byCat.take(5)
                            val rest = byCat.drop(5).sumOf { it.second.toDouble() }.toFloat()
                            val parts = top + if (rest > 0) listOf("Other" to rest) else emptyList()
                            ChartCard("This month by category") {
                                if (parts.isEmpty()) Text("No purchases this month yet.", color = Muted, fontSize = 13.sp)
                                else Row(verticalAlignment = Alignment.CenterVertically) {
                                    DonutChart(parts.map { it.second }, Pastels, Modifier.size(130.dp)) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("${parts.size}", fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                                            Text("categories", fontSize = 10.sp, color = Muted)
                                        }
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        parts.forEachIndexed { i, (n, v) -> LegendDot(Pastels[i % Pastels.size], n, "%,.0f".format(v)) }
                                    }
                                }
                            }
                        }
                        item {
                            val dueSoon = commitments.filter { !it.closed }.mapNotNull { c -> nextDue(c, payments)?.takeIf { daysUntil(it) <= 30 }?.let { c } }
                            val toCollect = deposits.filter { !it.received }
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                SummaryTile("Due in 30 days", money(dueSoon.sumOf { it.amount }), "${dueSoon.size} payment${if (dueSoon.size == 1) "" else "s"}", Butter, Icons.Filled.Event, Modifier.weight(1f)) { onTab(3) }
                                SummaryTile("To collect back", "${toCollect.size}", "cheque${if (toCollect.size == 1) "" else "s"} / deposits", Mint, Icons.Filled.RequestQuote, Modifier.weight(1f)) { onTab(4) }
                            }
                        }
                    }
                    1 -> {
                        if (accounts.isEmpty()) item { Empty("Add your bank accounts and cards with the + button") }
                        items(accounts, key = { it.id }) { a ->
                            val sub = "${a.kind} · ${money(currentBalance(a, expenses))}"
                            InfoBar(accountIcon(a.kind), a.name, a.number, sub, a.expiryDate, 30, onEdit = { editAcc = a })
                        }
                    }
                    2 -> {
                        if (expenses.isEmpty()) item { Empty("No purchases logged yet — tap + to add one") }
                        val byCat = expenses.filter { monthSpend(listOf(it)) > 0 }.groupBy { it.category }
                            .mapValues { e -> e.value.sumOf { it.amount } }.toList().sortedByDescending { it.second }.take(4)
                        if (byCat.isNotEmpty()) item {
                            WhiteCard(Modifier.padding(vertical = 4.dp)) {
                                Text("This month by category", fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                val max = byCat.maxOf { it.second }
                                byCat.forEachIndexed { i, (c, v) ->
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                                        Text(c, fontSize = 12.sp, modifier = Modifier.width(96.dp))
                                        Box(Modifier.weight(1f).height(10.dp).clip(CircleShape).background(Paper)) {
                                            Box(Modifier.fillMaxHeight().fillMaxWidth((v / max).toFloat()).clip(CircleShape).background(softBrush(Pastels[i % Pastels.size])))
                                        }
                                        Text(" %,.0f".format(v), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                        items(expenses, key = { it.id }) { e ->
                            val veh = vehicles.firstOrNull { it.id == e.vehicleId }?.name
                            val acc = accounts.firstOrNull { it.id == e.accountId }?.name
                            val sub = listOfNotNull(fmtDate(e.date), e.category, veh?.let { "🚗 $it" }, acc).joinToString(" · ")
                            InfoBar(
                                if (e.vehicleId != null) Icons.Filled.DirectionsCar else Icons.Filled.ShoppingBag,
                                e.title, money(e.amount), sub,
                                onEdit = if (e.fuelLogId == null && e.paymentId == null) ({ editExp = e }) else null,
                            )
                        }
                    }
                    3 -> upcomingSection(commitments, payments, vehicles, { payC = it }, { editC = it }, { vm.deletePayment(it) })
                    else -> chequeSection(deposits, commitments, { ackD = it }, { editD = it })
                }
            }
        }
    }

    editAcc?.let { AccountEditor(vm, it) { editAcc = null } }
    editExp?.let { ExpenseEditor(vm, it, accounts, vehicles) { editExp = null } }
    editC?.let { CommitmentEditor(vm, it, vehicles) { editC = null } }
    editD?.let { DepositEditor(vm, it, commitments) { editD = null } }
    payC?.let { c -> PaymentDialog(c, payments, { payC = null }) { vm.addPayment(c, it); payC = null } }
    ackD?.let { d -> AckDepositDialog(d, { ackD = null }) { vm.acknowledge(d); ackD = null } }
}

@Composable
private fun SummaryTile(label: String, big: String, sub: String, color: Color, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.fadeInUp(60).pressClick(onClick = onClick).clip(RoundedCornerShape(24.dp)).background(softBrush(color)).glass().padding(14.dp),
    ) {
        Icon(icon, null, tint = Ink)
        Spacer(Modifier.height(8.dp))
        Text(label, fontSize = 12.sp, color = Ink.copy(alpha = .75f))
        Text(big, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1)
        Text(sub, fontSize = 11.sp, color = Ink.copy(alpha = .7f))
    }
}

@Composable
fun AccountEditor(vm: AppViewModel, a: Account, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(a.name) }
    var kind by remember { mutableStateOf(a.kind) }
    var number by remember { mutableStateOf(a.number) }
    var bal by remember { mutableStateOf(if (a.id == 0L) "" else a.balance.toString()) }
    var exp by remember { mutableStateOf(a.expiryDate) }
    var notes by remember { mutableStateOf(a.notes) }
    EditorDialog(if (a.id == 0L) "Add account" else "Edit account", onDismiss, name.isNotBlank(), {
        vm.save(a.copy(name = name.trim(), kind = kind, number = number.trim(), balance = bal.toDoubleOrNull() ?: 0.0, expiryDate = exp, notes = notes)); onDismiss()
    }, if (a.id != 0L) ({ vm.delete(a); onDismiss() }) else null) {
        Field("Name (e.g. ENBD Savings)", name) { name = it }
        Dropdown("Type", kind, ACCOUNT_KINDS) { kind = it }
        Field("Account / card number", number) { number = it }
        Field("Balance (AED)", bal, { bal = it }, number = true)
        if (kind.contains("card")) DateField("Card expiry", exp) { exp = it }
        Field("Other info", notes, { notes = it }, lines = 2)
    }
}

@Composable
fun ExpenseEditor(vm: AppViewModel, e: Expense, accounts: List<Account>, vehicles: List<Vehicle>, heading: String? = null, cats: List<String> = EXPENSE_CATS, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(e.title) }
    var amt by remember { mutableStateOf(if (e.id == 0L) "" else e.amount.toString()) }
    var cat by remember { mutableStateOf(e.category) }
    var date by remember { mutableStateOf<Long?>(e.date) }
    var accId by remember { mutableStateOf(e.accountId) }
    var vehId by remember { mutableStateOf(e.vehicleId) }
    var notes by remember { mutableStateOf(e.notes) }
    EditorDialog(heading ?: if (e.id == 0L) "Add purchase" else "Edit purchase", onDismiss, title.isNotBlank() && (amt.toDoubleOrNull() ?: 0.0) > 0, {
        vm.save(e.copy(title = title.trim(), amount = amt.toDouble(), category = cat, date = date ?: today(), accountId = accId, vehicleId = vehId, notes = notes)); onDismiss()
    }, if (e.id != 0L) ({ vm.delete(e); onDismiss() }) else null) {
        Field("What did you buy?", title) { title = it }
        Field("Amount (AED)", amt, { amt = it }, number = true)
        Dropdown("Category", cat, cats) { cat = it }
        DateField("Date", date) { date = it }
        Dropdown("Paid from", accounts.firstOrNull { it.id == accId }?.name ?: "—", listOf("—") + accounts.map { it.name }) { n ->
            accId = accounts.firstOrNull { it.name == n }?.id
        }
        if (vehicles.isNotEmpty()) Dropdown("For vehicle (optional)", vehicles.firstOrNull { it.id == vehId }?.name ?: "—", listOf("—") + vehicles.map { it.name }) { n ->
            vehId = vehicles.firstOrNull { it.name == n }?.id
        }
        Field("Notes", notes, { notes = it }, lines = 2)
    }
}
