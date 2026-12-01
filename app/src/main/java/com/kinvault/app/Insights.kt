@file:OptIn(ExperimentalMaterial3Api::class)

package com.kinvault.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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

data class Health(val label: String, val color: Color, val icon: ImageVector, val score: Float, val tracked: Int, val issues: Int)

private fun health(label: String, color: Color, icon: ImageVector, alerts: List<Alert>, kinds: Set<AlertKind>): Health {
    val mine = alerts.filter { it.kind in kinds }
    val overdue = mine.count { it.overdue }
    val soon = mine.count { it.inWindow && !it.overdue }
    return Health(label, color, icon, (10f - 3f * overdue - 1.2f * soon).coerceIn(0f, 10f), mine.size, overdue + soon)
}

/** Scores 0–10 for each area; 10 means nothing is due or overdue. */
fun groupHealth(alerts: List<Alert>): List<Health> = listOf(
    health("Documents", Sky, Icons.Filled.Folder, alerts, setOf(AlertKind.DOC)),
    health("Vehicles", Butter, Icons.Filled.DirectionsCar, alerts, setOf(AlertKind.VEHICLE, AlertKind.SERVICE)),
    health("Payments", Blush, Icons.Filled.Event, alerts, setOf(AlertKind.PAYMENT, AlertKind.DEPOSIT)),
    health("Cards & logs", Mint, Icons.Filled.CreditCard, alerts, setOf(AlertKind.ACCOUNT, AlertKind.LOG)),
)

@Composable
fun InsightsScreen(vm: AppViewModel, onBack: () -> Unit, onExpiry: () -> Unit) {
    val alerts by vm.alerts.collectAsState()
    val expenses by vm.expenses.collectAsState()
    val fuel by vm.fuel.collectAsState()
    val vehicles by vm.vehicles.collectAsState()
    val groups = groupHealth(alerts)
    val score = groups.map { it.score }.average().toFloat()
    val attention = alerts.filter { it.inWindow }

    Screen("Insights", onBack = onBack) {
        LazyColumn(Modifier.padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
            item {
                Column(Modifier.fillMaxWidth().fadeInUp(), horizontalAlignment = Alignment.CenterHorizontally) {
                    ScoreRing(groups.map { RingSeg(it.color, it.score / 10f) }, "%.1f".format(score), "your readiness score", Modifier.size(250.dp).padding(8.dp), stroke = 26.dp, trackAlpha = .45f)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        groups.forEach { g ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(g.color)); Spacer(Modifier.width(5.dp))
                                Text(g.label.substringBefore(' '), fontSize = 11.sp, color = Muted)
                            }
                        }
                    }
                }
            }
            item {
                val top = attention.firstOrNull()
                Column(
                    Modifier.padding(top = 16.dp).fillMaxWidth().fadeInUp(80).pressClick(onClick = onExpiry).clip(RoundedCornerShape(24.dp)).background(softBrush(Blush)).glass().padding(16.dp),
                ) {
                    Text(if (top == null) "All clear" else "Needs a look", fontSize = 12.sp, color = Ink.copy(alpha = .7f))
                    Text(top?.let { alertText(it) } ?: "Nothing is due or expiring soon. Nice work.", fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 15.sp)
                    if (attention.size > 1) Text("+ ${attention.size - 1} more · tap to see all", fontSize = 12.sp, color = Ink.copy(alpha = .75f), modifier = Modifier.padding(top = 6.dp))
                }
            }
            item { SectionHeader("How each area is doing") }
            items(groups.size) { i -> GroupRow(groups[i], i) }

            item {
                val (vals, labels) = monthlySpend(expenses)
                ChartCard("Spending", "Last 6 months", Modifier.padding(top = 10.dp)) { BarChart(vals, labels, Modifier.fillMaxWidth().height(150.dp)) }
            }
            item {
                val vehicleSpend = monthSpend(expenses.filter { it.vehicleId != null }).toFloat()
                val other = (monthSpend(expenses) - vehicleSpend).toFloat().coerceAtLeast(0f)
                ChartCard("This month: vehicles vs everything else") {
                    if (vehicleSpend + other <= 0f) Text("No spending logged this month.", color = Muted, fontSize = 13.sp)
                    else Row(verticalAlignment = Alignment.CenterVertically) {
                        DonutChart(listOf(vehicleSpend, other), listOf(Butter, Sky), Modifier.size(120.dp)) {
                            Text("%.0f%%".format(vehicleSpend / (vehicleSpend + other) * 100), fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            LegendDot(Butter, "Vehicles", "%,.0f".format(vehicleSpend))
                            LegendDot(Sky, "Everything else", "%,.0f".format(other))
                        }
                    }
                }
            }
            item {
                val v = vehicles.firstOrNull { veh -> fuelStats(fuel.filter { it.vehicleId == veh.id }).count { it.kmPerL != null } >= 2 }
                if (v != null) {
                    val pts = fuelStats(fuel.filter { it.vehicleId == v.id }).mapNotNull { it.kmPerL?.toFloat() }.reversed()
                    ChartCard("Mileage · ${v.name}", "km per litre, each fill-up") { LineChart(pts, Modifier.fillMaxWidth().height(130.dp)) }
                }
            }
            item {
                val prices = fuel.sortedBy { it.date }.map { it.pricePerLiter.toFloat() }
                if (prices.size >= 2) ChartCard("Fuel price paid", "AED per litre over time") { LineChart(prices, Modifier.fillMaxWidth().height(120.dp), color = Coral, fill = Peach) }
            }
        }
    }
}

@Composable
private fun GroupRow(g: Health, index: Int) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(g.score) { p.snapTo(0f); p.animateTo(g.score / 10f, tween(KinMotion.Data, 30 * index.coerceAtMost(4), KinMotion.Ease)) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).fadeInUp(index * 60).clip(RoundedCornerShape(22.dp)).background(WhiteBrush).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(softBrush(g.color)), contentAlignment = Alignment.Center) { Icon(g.icon, null, tint = Ink) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(g.label, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(Paper)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(p.value.coerceIn(0.02f, 1f)).clip(CircleShape).background(softBrush(g.color)))
            }
            Text(if (g.tracked == 0) "Nothing tracked yet" else if (g.issues == 0) "${g.tracked} tracked · all fine" else "${g.tracked} tracked · ${g.issues} need attention", fontSize = 11.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text("%.1f".format(g.score), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text(" /10", fontSize = 11.sp, color = Muted)
    }
}
