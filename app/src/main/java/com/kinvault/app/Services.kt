package com.kinvault.app

import android.content.Context

/**
 * Business operations with no UI in them. The intent handlers (Gemini, links, notifications, widgets)
 * call these; the screens keep using the ViewModel, which writes through the same DAO.
 */
class KinService(ctx: Context) {
    private val dao = AppDb.get(ctx.applicationContext).dao()

    suspend fun alerts(): List<Alert> = buildAlerts(
        dao.personsNow(), dao.docsNow(), dao.accountsNow(), dao.vehiclesNow(), dao.servicesNow(), dao.logsNow(),
        dao.commitmentsNow(), dao.paymentsNow(), dao.depositsNow(),
    )

    suspend fun findPerson(key: String): Person? {
        val all = dao.personsNow()
        return key.toLongOrNull()?.let { id -> all.firstOrNull { it.id == id } } ?: all.firstOrNull { it.name.equals(key, true) }
            ?: all.firstOrNull { it.name.contains(key, true) }
    }

    suspend fun findVehicle(key: String): Vehicle? {
        val all = dao.vehiclesNow()
        return key.toLongOrNull()?.let { id -> all.firstOrNull { it.id == id } } ?: all.firstOrNull { it.name.equals(key, true) || it.plate.equals(key, true) }
            ?: all.firstOrNull { it.name.contains(key, true) }
    }

    suspend fun searchDocs(q: String): List<Doc> = dao.docsNow().filter { listOf(it.type, it.notes).any { s -> s.contains(q, true) } }

    /** Short, plain-text answers. Never includes ID numbers, balances or amounts. */
    suspend fun answer(topic: String, key: String? = null): String = when (topic.lowercase()) {
        "next-expiry", "expiry" -> alerts().firstOrNull { it.daysLeft != null && it.daysLeft >= 0 && it.kind != AlertKind.PAYMENT && it.kind != AlertKind.DEPOSIT }
            ?.let { "Next expiry: ${alertText(it)}." } ?: "Nothing is expiring."
        "expiring", "attention" -> alerts().filter { it.inWindow }.let { l ->
            if (l.isEmpty()) "All clear — nothing needs attention." else "${l.size} need attention:\n" + l.take(5).joinToString("\n") { "• ${alertText(it)}" }
        }
        "next-payment", "payment", "bills" -> alerts().firstOrNull { it.kind == AlertKind.PAYMENT }?.let { "Next payment: ${alertText(it)}." } ?: "No bills scheduled."
        "score", "readiness" -> groupHealth(alerts()).let { g -> "Readiness score: %.1f / 10.".format(g.map { it.score }.average()) }
        "mileage" -> {
            val vs = dao.vehiclesNow(); val fuel = dao.fuelNow()
            val v = key?.let { findVehicle(it) } ?: vs.firstOrNull { averageKmPerL(fuel.filter { f -> f.vehicleId == it.id }) != null } ?: vs.firstOrNull()
            val avg = v?.let { averageKmPerL(fuel.filter { f -> f.vehicleId == v.id }) }
            if (v == null) "No vehicles yet." else if (avg == null) "${v.name}: log two fill-ups to see mileage." else "${v.name}: %.1f km/L, odometer %,d km.".format(avg, v.odometer)
        }
        "tyres", "tires" -> dao.vehiclesNow().let { vs ->
            val v = key?.let { findVehicle(it) } ?: vs.firstOrNull { it.tyreDate != null || it.tyreKm > 0 }
            val f = v?.let { tyreForecast(it, dao.fuelNow().filter { l -> l.vehicleId == v.id }) }
            if (v == null || f == null) "No tyre details saved yet." else "${v.name} tyres: ${f.kmLeft.coerceAtLeast(0)} km left" + (f.expected?.let { ", expected change ${fmtDate(it)}" } ?: "") + "."
        }
        "battery" -> dao.vehiclesNow().let { vs ->
            val v = key?.let { findVehicle(it) } ?: vs.firstOrNull { it.batteryWarrantyExpiry != null }
            if (v?.batteryWarrantyExpiry == null) "No battery warranty saved." else "${v.name} battery warranty ends ${fmtDate(v.batteryWarrantyExpiry)}."
        }
        else -> "I don't know how to answer \"$topic\" yet."
    }

    /** Marks a cheque / deposit as received (the caller must already have authenticated the user). */
    suspend fun acknowledgeDeposit(key: String): String {
        val d = dao.depositsNow().firstOrNull { !it.received && (it.id.toString() == key || it.title.contains(key, true)) }
            ?: return "I couldn't find a pending cheque matching \"$key\"."
        dao.save(d.copy(received = true, receivedDate = today()))
        return "Marked \"${d.title}\" as received."
    }
}
