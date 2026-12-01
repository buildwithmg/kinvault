@file:OptIn(ExperimentalMaterial3Api::class)

package com.kinvault.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

val VEHICLE_EXPENSE_CATS = listOf("Service", "Repair", "Tyres", "Battery", "Brakes", "AC", "Parking & Salik", "Insurance", "Registration", "Car wash", "Fine", "Accessories", "Other")
private val SERVICE_PRESETS = listOf(
    "Engine oil" to 5000, "Gear oil" to 40000, "Oil filter" to 10000, "Air filter" to 20000, "Brake pads" to 40000, "Brake fluid" to 40000,
    "Coolant" to 50000, "AC service" to 20000, "Spark plugs" to 60000, "Wipers" to 15000, "Wheel alignment" to 10000,
)

@Composable
fun VehiclesScreen(vm: AppViewModel, onOpen: (Long) -> Unit) {
    val vehicles by vm.vehicles.collectAsState()
    val fuel by vm.fuel.collectAsState()
    val alerts by vm.alerts.collectAsState()

    Screen("Vehicles") {
        LazyColumn(Modifier.padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (vehicles.isEmpty()) item { Empty("Tap the + button to add your first vehicle") }
            items(vehicles, key = { it.id }) { v ->
                val avg = averageKmPerL(fuel.filter { it.vehicleId == v.id })
                val due = alerts.count { it.kind == AlertKind.SERVICE && it.title.startsWith(v.name) && it.inWindow }
                Row(
                    Modifier.fillMaxWidth().fadeInUp().pressClick { onOpen(v.id) }.clip(RoundedCornerShape(28.dp)).background(InkBrush).glass(.10f).padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(LimeBrush), contentAlignment = Alignment.Center) { Icon(Icons.Filled.DirectionsCar, null, tint = Ink) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(v.name, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                        Text("${v.plate}  ·  ${"%,d".format(v.odometer)} km", color = Color(0xFFB5BAAE), fontSize = 12.sp)
                        Text(avg?.let { "%.1f km/L average".format(it) } ?: "Add 2 fuel fill-ups to see mileage", color = Lime, fontSize = 12.sp)
                    }
                    if (due > 0) Text("$due due", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Ink,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Amber).padding(horizontal = 8.dp, vertical = 3.dp))
                }
            }
        }
    }
}

@Composable
fun VehicleEditor(v: Vehicle, onDismiss: () -> Unit, onDelete: (() -> Unit)? = null, onSave: (Vehicle) -> Unit) {
    var name by remember { mutableStateOf(v.name) }
    var plate by remember { mutableStateOf(v.plate) }
    var odo by remember { mutableStateOf(if (v.id == 0L) "" else v.odometer.toString()) }
    var reg by remember { mutableStateOf(v.regExpiry) }
    var ins by remember { mutableStateOf(v.insuranceExpiry) }
    EditorDialog(if (v.id == 0L) "Add vehicle" else "Edit vehicle", onDismiss, name.isNotBlank(), {
        onSave(v.copy(name = name.trim(), plate = plate.trim(), odometer = odo.toIntOrNull() ?: 0, regExpiry = reg, insuranceExpiry = ins))
    }, onDelete) {
        Field("Name (e.g. Nissan Patrol)", name) { name = it }
        Field("Plate number", plate) { plate = it }
        Field("Odometer (km)", odo, { odo = it.filter(Char::isDigit) }, number = true, decimal = false)
        DateField("Registration expiry", reg) { reg = it }
        DateField("Insurance expiry", ins) { ins = it }
    }
}

@Composable
fun VehicleDetailScreen(vm: AppViewModel, vehicleId: Long, onBack: () -> Unit) {
    val vehicles by vm.vehicles.collectAsState()
    val services by vm.services.collectAsState()
    val allFuel by vm.fuel.collectAsState()
    val allExp by vm.expenses.collectAsState()
    val v = vehicles.firstOrNull { it.id == vehicleId }
    var showFuel by remember { mutableStateOf(false) }
    var editExp by remember { mutableStateOf<Expense?>(null) }
    var editService by remember { mutableStateOf<ServiceItem?>(null) }
    var editVehicle by remember { mutableStateOf(false) }
    var setOdo by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleteFuelAsk by remember { mutableStateOf<FuelLog?>(null) }
    val commitments by vm.commitments.collectAsState()
    val payments by vm.payments.collectAsState()
    var editBattery by remember { mutableStateOf(false) }
    var editTyre by remember { mutableStateOf(false) }
    var editC by remember { mutableStateOf<Commitment?>(null) }
    var payC by remember { mutableStateOf<Commitment?>(null) }
    if (v == null) { LaunchedEffect(Unit) { onBack() }; return }

    val fuel = allFuel.filter { it.vehicleId == v.id }
    val stats = fuelStats(fuel)
    val exps = allExp.filter { it.vehicleId == v.id }
    val avg = averageKmPerL(fuel)
    val fuelCost = fuel.sumOf { it.amount }
    val otherCost = exps.filter { it.fuelLogId == null }.sumOf { it.amount }
    val svc = services.filter { it.vehicleId == v.id }

    Screen(v.name, onBack = onBack, actions = {
        IconButton({ editVehicle = true }) { Icon(Icons.Filled.Edit, "Edit vehicle") }
        IconButton({ confirmDelete = true }) { Icon(Icons.Filled.DeleteOutline, "Delete vehicle") }
    }) {
        LazyColumn(Modifier.padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 100.dp)) {
            item {
                InkCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Odometer", color = Color(0xFFB5BAAE), fontSize = 12.sp)
                            Text("${"%,d".format(v.odometer)} km", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                            if (v.plate.isNotBlank()) Text(v.plate, color = Color(0xFFB5BAAE), fontSize = 12.sp)
                        }
                        OutlinedButton({ setOdo = true }) { Text("Update", color = Lime) }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row {
                        Stat("Mileage", avg?.let { "%.1f km/L".format(it) } ?: "—", true, Modifier.weight(1f))
                        Stat("Fuel spent", money(fuelCost), true, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    Row {
                        Stat("Other expenses", money(otherCost), true, Modifier.weight(1f))
                        Stat("Total", money(fuelCost + otherCost), true, Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ showFuel = true }, Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Ink)) {
                        Icon(Icons.Filled.LocalGasStation, null); Spacer(Modifier.width(6.dp)); Text("Add fuel")
                    }
                    Button({ editExp = Expense(title = "", amount = 0.0, category = VEHICLE_EXPENSE_CATS[0], date = today(), vehicleId = v.id) },
                        Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Lime)) {
                        Icon(Icons.Filled.Receipt, null); Spacer(Modifier.width(6.dp)); Text("Add expense")
                    }
                }
            }
            if (v.regExpiry != null || v.insuranceExpiry != null) item {
                SectionHeader("Renewals")
                WhiteCard {
                    v.regExpiry?.let { Row(Modifier.padding(vertical = 4.dp)) { Text("Registration", Modifier.weight(1f)); Text(fmtDate(it)); Spacer(Modifier.width(8.dp)); ExpiryChip(it) } }
                    v.insuranceExpiry?.let { Row(Modifier.padding(vertical = 4.dp)) { Text("Insurance", Modifier.weight(1f)); Text(fmtDate(it)); Spacer(Modifier.width(8.dp)); ExpiryChip(it) } }
                }
            }
            item {
                val mileage = stats.mapNotNull { it.kmPerL?.toFloat() }.reversed()
                val (spend, labels) = monthlySpend(exps)
                if (mileage.size >= 2) ChartCard("Mileage trend", "km per litre, each fill-up") {
                    LineChart(mileage, Modifier.fillMaxWidth().height(130.dp))
                }
                if (spend.any { it > 0 }) ChartCard("Running costs", "Fuel + other, last 6 months") {
                    BarChart(spend, labels, Modifier.fillMaxWidth().height(130.dp))
                }
            }
            item { BatteryCard(v) { editBattery = true } }
            item { TyreCard(v, fuel, services) { editTyre = true } }
            item { SectionHeader("Car wash & plans", "+ Add") { editC = Commitment(title = "Car wash", kind = "Car wash", amount = 0.0, everyMonths = 1, startDate = today(), vehicleId = v.id) } }
            val plans = commitments.filter { it.vehicleId == v.id }
            if (plans.isEmpty()) item { Empty("Log a car-wash subscription to see what's due and the period you've paid for") }
            items(plans, key = { "pl${it.id}" }) { c ->
                CommitmentCard(c, payments, null, { payC = c }, { editC = c }, { vm.deletePayment(it) })
            }
            item { SectionHeader("Servicing", "+ Add") { editService = ServiceItem(vehicleId = v.id, name = "", intervalKm = 10000, lastDoneKm = v.odometer) } }
            items(svc, key = { "s${it.id}" }) { s ->
                val left = s.lastDoneKm + s.intervalKm - v.odometer
                val used = ((s.intervalKm - left).toFloat() / s.intervalKm).coerceIn(0f, 1f)
                val color = if (left < 0) Danger else if (left <= SERVICE_WARN_KM) Amber else Ok
                WhiteCard(Modifier.padding(vertical = 4.dp).clickable { editService = s }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.name, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(if (left < 0) "Overdue ${-left} km" else "Due in ${"%,d".format(left)} km", color = color, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    val animUsed by androidx.compose.animation.core.animateFloatAsState(used, androidx.compose.animation.core.tween(KinMotion.Data), label = "svc")
                    LinearProgressIndicator(progress = { animUsed }, color = color, trackColor = Paper, modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape))
                    Text("Every ${"%,d".format(s.intervalKm)} km · last at ${"%,d".format(s.lastDoneKm)} km", fontSize = 11.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
                }
            }
            item { SectionHeader("Fuel log") }
            if (stats.isEmpty()) item { Empty("No fill-ups yet") }
            items(stats, key = { "f${it.log.id}" }) { st ->
                val l = st.log
                InfoBar(
                    Icons.Filled.LocalGasStation, money(l.amount), "%.2f L @ %.2f".format(l.liters, l.pricePerLiter),
                    listOfNotNull(fmtDate(l.date), "${"%,d".format(l.odometer)} km", st.kmPerL?.let { "%.1f km/L".format(it) }).joinToString(" · "),
                    onEdit = { deleteFuelAsk = l },
                )
            }
            item { SectionHeader("Other expenses") }
            val other = exps.filter { it.fuelLogId == null }
            if (other.isEmpty()) item { Empty("No expenses yet") }
            items(other, key = { "e${it.id}" }) { e ->
                InfoBar(Icons.Filled.Receipt, e.title, money(e.amount), "${fmtDate(e.date)} · ${e.category}", onEdit = { editExp = e })
            }
        }
    }

    deleteFuelAsk?.let { f ->
        AlertDialog(
            onDismissRequest = { deleteFuelAsk = null },
            title = { Text("Delete this fill-up?") },
            text = { Text("${fmtDate(f.date)} · ${money(f.amount)}. Its linked expense is removed too.") },
            confirmButton = { TextButton({ vm.deleteFuel(f); deleteFuelAsk = null }) { Text("Delete", color = Danger) } },
            dismissButton = { TextButton({ deleteFuelAsk = null }) { Text("Cancel", color = Ink) } },
        )
    }
    if (showFuel) FuelDialog(v, fuel, { showFuel = false }) { vm.addFuel(v, it); showFuel = false }

    editExp?.let { e ->
        var title by remember { mutableStateOf(e.title) }
        var amt by remember { mutableStateOf(if (e.id == 0L) "" else e.amount.toString()) }
        var cat by remember { mutableStateOf(e.category) }
        var date by remember { mutableStateOf<Long?>(e.date) }
        EditorDialog(if (e.id == 0L) "Vehicle expense" else "Edit expense", { editExp = null }, title.isNotBlank() && (amt.toDoubleOrNull() ?: 0.0) > 0, {
            vm.save(e.copy(title = title.trim(), amount = amt.toDouble(), category = cat, date = date ?: today())); editExp = null
        }, if (e.id != 0L) ({ vm.delete(e); editExp = null }) else null) {
            Field("Description", title) { title = it }
            Field("Amount (AED)", amt, { amt = it }, number = true)
            Dropdown("Category", cat, VEHICLE_EXPENSE_CATS) { cat = it }
            DateField("Date", date) { date = it }
        }
    }

    editService?.let { ServiceEditor(vm, it, v) { editService = null } }
    if (editBattery) BatteryEditor(vm, v) { editBattery = false }
    if (editTyre) TyreEditor(vm, v) { editTyre = false }
    editC?.let { CommitmentEditor(vm, it, vehicles) { editC = null } }
    payC?.let { c -> PaymentDialog(c, payments, { payC = null }) { vm.addPayment(c, it); payC = null } }
    if (editVehicle) VehicleEditor(v, { editVehicle = false }) { vm.addVehicle(it); editVehicle = false }
    if (setOdo) {
        var odo by remember { mutableStateOf(v.odometer.toString()) }
        EditorDialog("Update odometer", { setOdo = false }, odo.toIntOrNull() != null, { vm.setOdometer(v, odo.toInt()); setOdo = false }) {
            Field("Odometer (km)", odo, { odo = it.filter(Char::isDigit) }, number = true, decimal = false)
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete ${v.name}?") },
        text = { Text("Removes the vehicle with its fuel logs, services and expenses.") },
        confirmButton = { TextButton({ vm.deleteVehicle(v); confirmDelete = false; onBack() }) { Text("Delete", color = Danger) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel", color = Ink) } },
    )
}

/** Enter odometer + amount paid + price/litre; litres is calculated automatically. */
@Composable
fun FuelDialog(v: Vehicle, previous: List<FuelLog>, onDismiss: () -> Unit, onSave: (FuelLog) -> Unit) {
    var odo by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var price by remember { mutableStateOf(previous.maxByOrNull { it.date }?.pricePerLiter?.toString() ?: "") }
    var date by remember { mutableStateOf<Long?>(today()) }
    val a = amount.toDoubleOrNull() ?: 0.0
    val p = price.toDoubleOrNull() ?: 0.0
    val liters = if (p > 0) a / p else 0.0
    val o = odo.toIntOrNull()
    val prevOdo = previous.maxOfOrNull { it.odometer }
    val km = if (o != null && prevOdo != null) o - prevOdo else null
    val kmpl = if (km != null && km > 0 && liters > 0) km / liters else null

    EditorDialog("Add fuel", onDismiss, o != null && o >= 0 && a > 0 && p > 0, {
        onSave(FuelLog(vehicleId = v.id, date = date ?: today(), odometer = o!!, amount = a, pricePerLiter = p, liters = liters))
    }) {
        DateField("Date", date) { date = it }
        Field("Odometer now (km)", odo, { odo = it.filter(Char::isDigit) }, number = true, decimal = false)
        Field("Amount paid (AED)", amount, { amount = it }, number = true)
        Field("Price per litre (AED)", price, { price = it }, number = true)
        Surface(shape = RoundedCornerShape(16.dp), color = LimeSoft) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Text("Litres: %.2f L".format(liters), fontWeight = FontWeight.Bold)
                if (kmpl != null) Text("This tank: %.1f km/L over $km km".format(kmpl), fontSize = 12.sp)
                else Text("Fill to full each time for accurate mileage", fontSize = 12.sp, color = Muted)
            }
        }
    }
}

@Composable
fun ServiceEditor(vm: AppViewModel, s: ServiceItem, v: Vehicle, onDismiss: () -> Unit) {
        var name by remember { mutableStateOf(s.name) }
        var interval by remember { mutableStateOf(s.intervalKm.toString()) }
        var last by remember { mutableStateOf(s.lastDoneKm.toString()) }
        EditorDialog(if (s.id == 0L) "Add service reminder" else "Edit service", onDismiss, name.isNotBlank() && (interval.toIntOrNull() ?: 0) > 0, {
            vm.save(s.copy(name = name.trim(), intervalKm = interval.toInt(), lastDoneKm = last.toIntOrNull() ?: 0)); onDismiss()
        }, if (s.id != 0L) ({ vm.delete(s); onDismiss() }) else null) {
            if (s.id == 0L) {
                Text("Quick pick", fontSize = 12.sp, color = Muted)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SERVICE_PRESETS.forEach { (n, km) ->
                        Text(n, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(if (name == n) Lime else LimeSoft).clickable { name = n; interval = km.toString() }.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
            }
            Field("Name (e.g. Engine oil, Gear oil, Tyres)", name) { name = it }
            Field("Repeat every (km)", interval, { interval = it.filter(Char::isDigit) }, number = true, decimal = false)
            Field("Last done at (km)", last, { last = it.filter(Char::isDigit) }, number = true, decimal = false)
            if (s.id != 0L) TextButton({ last = v.odometer.toString() }) { Text("Done just now (${v.odometer} km)", color = Ink) }
        }
    }
