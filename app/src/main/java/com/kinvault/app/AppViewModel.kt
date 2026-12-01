package com.kinvault.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = AppDb.get(app).dao()

    private fun <T> Flow<T>.state(init: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), init)

    val persons = dao.persons().state(emptyList())
    val docs = dao.docs().state(emptyList())
    val accounts = dao.accounts().state(emptyList())
    val expenses = dao.expenses().state(emptyList())
    val vehicles = dao.vehicles().state(emptyList())
    val services = dao.services().state(emptyList())
    val fuel = dao.fuelLogs().state(emptyList())
    val logs = dao.logs().state(emptyList())
    val commitments = dao.commitments().state(emptyList())
    val payments = dao.payments().state(emptyList())
    val deposits = dao.deposits().state(emptyList())

    val alerts = combine(persons, docs, accounts, vehicles, services, logs, commitments, payments, deposits) { arr ->
        @Suppress("UNCHECKED_CAST")
        buildAlerts(
            arr[0] as List<Person>, arr[1] as List<Doc>, arr[2] as List<Account>,
            arr[3] as List<Vehicle>, arr[4] as List<ServiceItem>, arr[5] as List<LogEntry>,
            arr[6] as List<Commitment>, arr[7] as List<Payment>, arr[8] as List<Deposit>,
        )
    }.state(emptyList())

    init {
        viewModelScope.launch {
            if (dao.personCount() == 0) {
                dao.save(Person(name = "Me", colorIdx = 0))
            }
        }
    }

    private fun run(block: suspend () -> Unit) { viewModelScope.launch { block() } }

    fun save(p: Person) = run { dao.save(p) }
    fun deletePerson(p: Person) = run { dao.deleteDocsOf(p.id); dao.deletePerson(p.id) }
    fun save(d: Doc) = run { dao.save(d) }
    fun delete(d: Doc) = run { dao.delete(d) }
    fun save(a: Account) = run { dao.save(a) }
    fun delete(a: Account) = run { dao.unlinkAccount(a.id); dao.delete(a) }
    fun save(e: Expense) = run { dao.save(e) }
    fun delete(e: Expense) = run { dao.delete(e) }
    fun save(l: LogEntry) = run { dao.save(l) }
    fun delete(l: LogEntry) = run { dao.delete(l) }
    fun save(s: ServiceItem) = run { dao.save(s) }
    fun delete(s: ServiceItem) = run { dao.delete(s) }

    fun save(c: Commitment) = run { dao.save(c) }
    fun deleteCommitment(c: Commitment) = run {
        dao.deleteExpensesOfCommitment(c.id); dao.deletePaymentsOf(c.id); dao.unlinkDeposits(c.id); dao.delete(c)
    }
    fun addCommitment(c: Commitment, deposit: Deposit?) = run {
        val id = dao.save(c)
        deposit?.let { dao.save(it.copy(commitmentId = id, returnDate = c.endDate)) }
    }
    fun save(d: Deposit) = run { dao.save(d) }
    fun delete(d: Deposit) = run { dao.delete(d) }
    fun acknowledge(d: Deposit) = run { dao.save(d.copy(received = true, receivedDate = today())) }

    /** Logs a payment for the period it covers and mirrors it into Money as an expense. */
    fun addPayment(c: Commitment, p: Payment) = run {
        val id = dao.save(p.copy(commitmentId = c.id))
        dao.save(
            Expense(
                title = c.title, amount = p.amount, category = categoryFor(c.kind), date = p.paidDate,
                vehicleId = c.vehicleId, paymentId = id, notes = "Covers ${fmtDate(p.periodStart)} – ${fmtDate(p.periodEnd)}",
            ),
        )
    }
    fun deletePayment(p: Payment) = run { dao.deleteExpenseOfPayment(p.id); dao.delete(p) }

    fun addVehicle(v: Vehicle) = run {
        val id = dao.save(v)
        if (v.id == 0L) {
            dao.save(ServiceItem(vehicleId = id, name = "Engine oil", intervalKm = 5000, lastDoneKm = v.odometer))
            dao.save(ServiceItem(vehicleId = id, name = "Gear oil", intervalKm = 40000, lastDoneKm = v.odometer))
        }
    }

    /** Saves battery/tyre details and keeps a "Tyre rotation" reminder in step with the chosen interval. */
    fun saveVehicleParts(v: Vehicle) = run {
        dao.save(v)
        if (v.tyreRotateKm > 0 && (v.tyreDate != null || v.tyreKm > 0)) {
            val existing = dao.servicesNow().firstOrNull { it.vehicleId == v.id && it.name == "Tyre rotation" }
            if (existing == null) dao.save(ServiceItem(vehicleId = v.id, name = "Tyre rotation", intervalKm = v.tyreRotateKm, lastDoneKm = maxOf(v.tyreKm, 0)))
            else if (existing.intervalKm != v.tyreRotateKm) dao.save(existing.copy(intervalKm = v.tyreRotateKm))
        }
    }

    fun deleteVehicle(v: Vehicle) = run {
        dao.deleteExpensesOfVehicle(v.id); dao.deleteFuelOf(v.id)
        dao.commitmentsNow().filter { it.vehicleId == v.id }.forEach { c ->
            dao.deleteExpensesOfCommitment(c.id); dao.deletePaymentsOf(c.id); dao.unlinkDeposits(c.id); dao.delete(c)
        }
        dao.deleteServicesOf(v.id); dao.deleteVehicle(v.id)
    }

    fun setOdometer(v: Vehicle, odo: Int) = run { dao.save(v.copy(odometer = odo)) }

    /** Saves the fill-up, bumps the odometer, and cross-links an expense so it shows in Money totals. */
    fun addFuel(v: Vehicle, f: FuelLog) = run {
        val id = dao.save(f)
        dao.bumpOdometer(v.id, f.odometer)
        dao.save(
            Expense(
                title = "Fuel · ${v.name}", amount = f.amount, category = "Fuel",
                date = f.date, vehicleId = v.id, fuelLogId = id,
                notes = "%.2f L @ %.2f".format(f.liters, f.pricePerLiter),
            ),
        )
    }

    fun deleteFuel(f: FuelLog) = run { dao.deleteExpenseOfFuel(f.id); dao.delete(f) }

    private fun categoryFor(kind: String) = when (kind) {
        "Rent", "Car wash", "Insurance" -> kind
        "Subscription" -> "Subscriptions"
        "School fee" -> "Education"
        else -> "Bills"
    }
}
