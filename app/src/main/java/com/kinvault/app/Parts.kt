@file:OptIn(ExperimentalMaterial3Api::class)

package com.kinvault.app

import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Opens the file picker and copies the chosen file into the app's private storage. */
@Composable
private fun rememberBillPicker(onPicked: (uri: String, name: String) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    return rememberFilePicker { uri ->
        val name = runCatching {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
            }
        }.getOrNull() ?: "Bill"
        runCatching { importAttachment(ctx, uri, name) }
            .onSuccess { onPicked(it, name) }
            .onFailure { Toast.makeText(ctx, "Couldn't read that file", Toast.LENGTH_SHORT).show() }
    }
}

@Composable
private fun PartHeader(icon: ImageVector, title: String, sub: String?, action: String, onAction: () -> Unit, tint: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(softBrush(tint)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Ink) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            if (sub != null) Text(sub, fontSize = 12.sp, color = Muted, maxLines = 1)
        }
        TextButton(onAction) { Text(action, color = Ink, fontWeight = FontWeight.Bold) }
    }
}

// ---------- Battery ----------

@Composable
fun BatteryCard(v: Vehicle, onEdit: () -> Unit) {
    val ctx = LocalContext.current
    WhiteCard(Modifier.padding(vertical = 4.dp).fadeInUp()) {
        val has = v.batteryDate != null || v.batteryWarrantyExpiry != null
        PartHeader(
            Icons.Filled.BatteryChargingFull, "Battery",
            if (has) listOfNotNull(v.batteryBrand.takeIf { it.isNotBlank() }, v.batteryDate?.let { "fitted ${fmtDate(it)}" }).joinToString(" · ") else "No details yet",
            if (has) "Edit" else "Add", onEdit, Butter,
        )
        if (has) {
            Spacer(Modifier.height(6.dp))
            v.batteryWarrantyExpiry?.let {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    Text("Warranty until ${fmtDate(it)}", Modifier.weight(1f), fontSize = 13.sp); ExpiryChip(it)
                }
            }
            batteryReplaceDate(v)?.let {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    Text("Expected replacement ~${fmtDate(it)}", Modifier.weight(1f), fontSize = 13.sp); ExpiryChip(it, 45)
                }
            }
            if (v.batteryBill != null) {
                OutlinedButton({ openAttachment(ctx, v.batteryBill) }, Modifier.padding(top = 6.dp)) {
                    Icon(Icons.Filled.Receipt, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text(v.batteryBillName ?: "Open bill", color = Ink, maxLines = 1)
                }
            } else Text("Tip: attach the bill — the shop needs it to honour the warranty.", fontSize = 11.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
        } else Text("Record when it was changed, the warranty and the bill so you can claim if it fails early.", fontSize = 12.sp, color = Muted)
    }
}

// ---------- Tyres ----------

@Composable
fun TyreCard(v: Vehicle, fuel: List<FuelLog>, services: List<ServiceItem>, onEdit: () -> Unit) {
    val ctx = LocalContext.current
    val f = tyreForecast(v, fuel)
    WhiteCard(Modifier.padding(vertical = 4.dp).fadeInUp()) {
        PartHeader(
            Icons.Filled.TireRepair, "Tyres",
            if (f != null) listOfNotNull(v.tyreBrand.takeIf { it.isNotBlank() }, v.tyreDate?.let { "fitted ${fmtDate(it)}" }, "at ${"%,d".format(v.tyreKm)} km").joinToString(" · ") else "No details yet",
            if (f != null) "Edit" else "Add", onEdit, Sky,
        )
        if (f != null) {
            val used = (v.odometer - v.tyreKm).coerceAtLeast(0)
            val frac = (used.toFloat() / v.tyreLifeKm.coerceAtLeast(1)).coerceIn(0f, 1f)
            val color = if (f.kmLeft < 0) Danger else if (f.kmLeft <= 3000) Amber else Ok
            val anim by animateFloatAsState(frac, tween(KinMotion.Data), label = "tyre")
            Spacer(Modifier.height(8.dp))
            Row {
                Text("${"%,d".format(used)} km driven", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(if (f.kmLeft < 0) "${"%,d".format(-f.kmLeft)} km over life" else "${"%,d".format(f.kmLeft)} km left", fontSize = 13.sp, color = color, fontWeight = FontWeight.Bold)
            }
            LinearProgressIndicator(progress = { anim }, color = color, trackColor = Paper, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(8.dp).clip(CircleShape))
            Spacer(Modifier.height(10.dp))
            val exp = f.expected
            Surface(shape = RoundedCornerShape(16.dp), color = LimeSoft) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(if (exp != null) "Expected change: ${fmtDate(exp)}" else "Expected change: log 2+ fill-ups for a date", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    f.byWear?.let { Text("By wear (${"%,d".format(v.tyreLifeKm)} km life at your usage): ${fmtDate(it)}", fontSize = 11.sp) }
                    f.byAge?.let { Text("By age (replace by $TYRE_MAX_AGE_YEARS years, heat ages rubber): ${fmtDate(it)}", fontSize = 11.sp) }
                }
            }
            services.firstOrNull { it.vehicleId == v.id && it.name == "Tyre rotation" }?.let { s ->
                val left = s.lastDoneKm + s.intervalKm - v.odometer
                Text(
                    if (left < 0) "Rotation overdue by ${"%,d".format(-left)} km" else "Next rotation in ${"%,d".format(left)} km (every ${"%,d".format(s.intervalKm)} km)",
                    fontSize = 12.sp, color = if (left < 0) Danger else Ink, modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (v.tyreBill != null) OutlinedButton({ openAttachment(ctx, v.tyreBill) }, Modifier.padding(top = 6.dp)) {
                Icon(Icons.Filled.Receipt, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(v.tyreBillName ?: "Open bill", color = Ink, maxLines = 1)
            }
            Text(
                "When to change: tread at 3 mm or less (1.6 mm is the legal limit), cracks or bulges, or 5–6 years old whatever the tread. Check pressure monthly and rotate about every 10,000 km.",
                fontSize = 11.sp, color = Muted, modifier = Modifier.padding(top = 8.dp),
            )
        } else Text("Add when they were fitted to get a rotation reminder every 10,000 km and an expected change date.", fontSize = 12.sp, color = Muted)
    }
}

// ---------- Editors ----------

@Composable
fun BatteryEditor(vm: AppViewModel, v: Vehicle, onDismiss: () -> Unit) {
    var brand by remember { mutableStateOf(v.batteryBrand) }
    var date by remember { mutableStateOf(v.batteryDate) }
    var months by remember { mutableStateOf("") }
    var warranty by remember { mutableStateOf(v.batteryWarrantyExpiry) }
    var bill by remember { mutableStateOf(v.batteryBill) }
    var billName by remember { mutableStateOf(v.batteryBillName) }
    val pick = rememberBillPicker { u, n -> bill = u; billName = n }
    EditorDialog("Battery · ${v.name}", onDismiss, true, {
        vm.saveVehicleParts(v.copy(batteryBrand = brand.trim(), batteryDate = date, batteryWarrantyExpiry = warranty, batteryBill = bill, batteryBillName = billName)); onDismiss()
    }, if (v.batteryDate != null || v.batteryWarrantyExpiry != null || v.batteryBill != null) ({
        vm.saveVehicleParts(v.copy(batteryBrand = "", batteryDate = null, batteryWarrantyExpiry = null, batteryBill = null, batteryBillName = null)); onDismiss()
    }) else null) {
        Field("Brand / model (optional)", brand) { brand = it }
        DateField("Date changed", date) { date = it; val m = months.toIntOrNull(); if (it != null && m != null && m > 0) warranty = addMonths(it, m) }
        Field("Warranty length (months)", months, { months = it.filter(Char::isDigit); val m = months.toIntOrNull(); val d = date; if (d != null && m != null && m > 0) warranty = addMonths(d, m) }, number = true, decimal = false)
        DateField("Warranty ends", warranty) { warranty = it }
        OutlinedButton(pick, Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.AttachFile, null); Spacer(Modifier.width(8.dp)); Text(billName ?: "Attach bill / warranty card", maxLines = 1, color = Ink)
        }
        if (bill != null) TextButton({ bill = null; billName = null }) { Text("Remove bill", color = Danger) }
        Text("Car batteries typically last about $BATTERY_LIFE_YEARS years in Gulf heat. You'll be reminded to get it tested, and before the warranty ends.", fontSize = 11.sp, color = Muted)
    }
}

@Composable
fun TyreEditor(vm: AppViewModel, v: Vehicle, onDismiss: () -> Unit) {
    var brand by remember { mutableStateOf(v.tyreBrand) }
    var date by remember { mutableStateOf(v.tyreDate) }
    var km by remember { mutableStateOf(if (v.tyreKm > 0) v.tyreKm.toString() else v.odometer.toString()) }
    var life by remember { mutableStateOf(v.tyreLifeKm.toString()) }
    var rotate by remember { mutableStateOf(v.tyreRotateKm.toString()) }
    var bill by remember { mutableStateOf(v.tyreBill) }
    var billName by remember { mutableStateOf(v.tyreBillName) }
    val pick = rememberBillPicker { u, n -> bill = u; billName = n }
    EditorDialog("Tyres · ${v.name}", onDismiss, km.toIntOrNull() != null && (life.toIntOrNull() ?: 0) > 0, {
        vm.saveVehicleParts(v.copy(
            tyreBrand = brand.trim(), tyreDate = date, tyreKm = km.toInt(), tyreLifeKm = life.toInt(),
            tyreRotateKm = rotate.toIntOrNull() ?: 10000, tyreBill = bill, tyreBillName = billName,
        )); onDismiss()
    }) {
        Field("Brand / size (optional)", brand) { brand = it }
        DateField("Date fitted", date) { date = it }
        Field("Odometer when fitted (km)", km, { km = it.filter(Char::isDigit) }, number = true, decimal = false)
        Field("Expected life (km)", life, { life = it.filter(Char::isDigit) }, number = true, decimal = false)
        Text("Typical: 40,000–60,000 km. In UAE heat plan nearer 40,000 km or 4–5 years.", fontSize = 11.sp, color = Muted)
        Field("Rotate every (km)", rotate, { rotate = it.filter(Char::isDigit) }, number = true, decimal = false)
        OutlinedButton(pick, Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.AttachFile, null); Spacer(Modifier.width(8.dp)); Text(billName ?: "Attach bill / warranty", maxLines = 1, color = Ink)
        }
        if (bill != null) TextButton({ bill = null; billName = null }) { Text("Remove bill", color = Danger) }
    }
}
