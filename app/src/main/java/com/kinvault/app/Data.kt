package com.kinvault.app

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

// ---------- Entities (all dates are stored as epoch-day Longs) ----------

@Entity
data class Person(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorIdx: Int = 0,
)

@Entity
data class Doc(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: Long,
    val type: String,
    val number: String,
    val issueDate: Long? = null,
    val expiryDate: Long? = null,
    val remindDays: Int = 30,
    val notes: String = "",
    val attachment: String? = null,
    val attachmentName: String? = null,
)

@Entity
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: String, // Bank account, Credit card, Debit card, Cash, Other
    val number: String = "",
    val balance: Double = 0.0,
    val expiryDate: Long? = null,
    val notes: String = "",
)

@Entity
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val amount: Double,
    val category: String,
    val date: Long,
    val accountId: Long? = null,
    val vehicleId: Long? = null,
    val fuelLogId: Long? = null,
    val notes: String = "",
    val paymentId: Long? = null,
)

@Entity
data class Vehicle(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val plate: String = "",
    val odometer: Int = 0,
    val regExpiry: Long? = null,
    val insuranceExpiry: Long? = null,
    val notes: String = "",
    // Battery
    val batteryDate: Long? = null,
    val batteryBrand: String = "",
    val batteryWarrantyExpiry: Long? = null,
    val batteryBill: String? = null,
    val batteryBillName: String? = null,
    // Tyres
    val tyreDate: Long? = null,
    val tyreKm: Int = 0,
    val tyreBrand: String = "",
    val tyreLifeKm: Int = 40000,
    val tyreRotateKm: Int = 10000,
    val tyreBill: String? = null,
    val tyreBillName: String? = null,
)

@Entity
data class ServiceItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val name: String,
    val intervalKm: Int,
    val lastDoneKm: Int,
)

@Entity
data class FuelLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val date: Long,
    val odometer: Int,
    val amount: Double,
    val pricePerLiter: Double,
    val liters: Double,
)

@Entity
data class LogEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val value: String,
    val category: String = "General",
    val expiryDate: Long? = null,
    val notes: String = "",
)

/** A bill you pay on a schedule (rent, car wash, subscription…). everyMonths = 0 means a one-off upcoming expense. */
@Entity
data class Commitment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val kind: String,
    val amount: Double,
    val everyMonths: Int = 1,
    val startDate: Long,          // first due date
    val endDate: Long? = null,    // end of the contract
    val vehicleId: Long? = null,
    val remindDays: Int = 5,
    val closed: Boolean = false,
    val notes: String = "",
)

/** One payment made against a [Commitment], and the period it covers. */
@Entity
data class Payment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val commitmentId: Long,
    val paidDate: Long,
    val periodStart: Long,
    val periodEnd: Long,
    val amount: Double,
    val notes: String = "",
)

/** Security cheque / deposit handed over; stays flagged until you acknowledge it came back. */
@Entity
data class Deposit(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val kind: String = "Security cheque",
    val amount: Double = 0.0,
    val ref: String = "",
    val givenDate: Long? = null,
    val commitmentId: Long? = null,
    val returnDate: Long? = null,
    val received: Boolean = false,
    val receivedDate: Long? = null,
    val notes: String = "",
)

// ---------- DAO ----------

@Dao
interface AppDao {
    @Query("SELECT * FROM Person ORDER BY id") fun persons(): Flow<List<Person>>
    @Query("SELECT * FROM Person ORDER BY id") suspend fun personsNow(): List<Person>
    @Query("SELECT * FROM Account ORDER BY id") suspend fun accountsNow(): List<Account>
    @Query("SELECT * FROM Expense ORDER BY id") suspend fun expensesNow(): List<Expense>
    @Query("SELECT * FROM FuelLog ORDER BY id") suspend fun fuelNow(): List<FuelLog>
    @Query("DELETE FROM Person") suspend fun wipePersons()
    @Query("DELETE FROM Doc") suspend fun wipeDocs()
    @Query("DELETE FROM Account") suspend fun wipeAccounts()
    @Query("DELETE FROM Expense") suspend fun wipeExpenses()
    @Query("DELETE FROM Vehicle") suspend fun wipeVehicles()
    @Query("DELETE FROM ServiceItem") suspend fun wipeServices()
    @Query("DELETE FROM FuelLog") suspend fun wipeFuel()
    @Query("DELETE FROM LogEntry") suspend fun wipeLogs()
    @Query("SELECT COUNT(*) FROM Person") suspend fun personCount(): Int
    @Upsert suspend fun save(p: Person): Long
    @Query("DELETE FROM Person WHERE id=:id") suspend fun deletePerson(id: Long)
    @Query("DELETE FROM Doc WHERE personId=:id") suspend fun deleteDocsOf(id: Long)

    @Query("SELECT * FROM Doc ORDER BY type") fun docs(): Flow<List<Doc>>
    @Query("SELECT * FROM Doc") suspend fun docsNow(): List<Doc>
    @Upsert suspend fun save(d: Doc): Long
    @Delete suspend fun delete(d: Doc)

    @Query("SELECT * FROM Account ORDER BY id") fun accounts(): Flow<List<Account>>
    @Upsert suspend fun save(a: Account): Long
    @Delete suspend fun delete(a: Account)
    @Query("UPDATE Expense SET accountId=NULL WHERE accountId=:id") suspend fun unlinkAccount(id: Long)

    @Query("SELECT * FROM Expense ORDER BY date DESC, id DESC") fun expenses(): Flow<List<Expense>>
    @Upsert suspend fun save(e: Expense): Long
    @Delete suspend fun delete(e: Expense)
    @Query("DELETE FROM Expense WHERE fuelLogId=:fuelId") suspend fun deleteExpenseOfFuel(fuelId: Long)
    @Query("DELETE FROM Expense WHERE vehicleId=:vehicleId") suspend fun deleteExpensesOfVehicle(vehicleId: Long)

    @Query("SELECT * FROM Vehicle ORDER BY id") fun vehicles(): Flow<List<Vehicle>>
    @Query("SELECT * FROM Vehicle") suspend fun vehiclesNow(): List<Vehicle>
    @Upsert suspend fun save(v: Vehicle): Long
    @Query("DELETE FROM Vehicle WHERE id=:id") suspend fun deleteVehicle(id: Long)
    @Query("DELETE FROM FuelLog WHERE vehicleId=:id") suspend fun deleteFuelOf(id: Long)
    @Query("DELETE FROM ServiceItem WHERE vehicleId=:id") suspend fun deleteServicesOf(id: Long)
    @Query("UPDATE Vehicle SET odometer=:odo WHERE id=:id AND odometer<:odo") suspend fun bumpOdometer(id: Long, odo: Int)

    @Query("SELECT * FROM ServiceItem ORDER BY id") fun services(): Flow<List<ServiceItem>>
    @Query("SELECT * FROM ServiceItem") suspend fun servicesNow(): List<ServiceItem>
    @Upsert suspend fun save(s: ServiceItem): Long
    @Delete suspend fun delete(s: ServiceItem)

    @Query("SELECT * FROM FuelLog ORDER BY odometer DESC") fun fuelLogs(): Flow<List<FuelLog>>
    @Upsert suspend fun save(f: FuelLog): Long
    @Delete suspend fun delete(f: FuelLog)

    @Query("SELECT * FROM Commitment ORDER BY id") fun commitments(): Flow<List<Commitment>>
    @Query("SELECT * FROM Commitment ORDER BY id") suspend fun commitmentsNow(): List<Commitment>
    @Upsert suspend fun save(c: Commitment): Long
    @Delete suspend fun delete(c: Commitment)
    @Query("DELETE FROM Commitment") suspend fun wipeCommitments()
    @Query("SELECT * FROM Payment ORDER BY paidDate DESC, id DESC") fun payments(): Flow<List<Payment>>
    @Query("SELECT * FROM Payment ORDER BY id") suspend fun paymentsNow(): List<Payment>
    @Upsert suspend fun save(p: Payment): Long
    @Delete suspend fun delete(p: Payment)
    @Query("DELETE FROM Payment") suspend fun wipePayments()
    @Query("DELETE FROM Payment WHERE commitmentId=:id") suspend fun deletePaymentsOf(id: Long)
    @Query("DELETE FROM Expense WHERE paymentId=:paymentId") suspend fun deleteExpenseOfPayment(paymentId: Long)
    @Query("DELETE FROM Expense WHERE paymentId IN (SELECT id FROM Payment WHERE commitmentId=:id)") suspend fun deleteExpensesOfCommitment(id: Long)
    @Query("SELECT * FROM Deposit ORDER BY id") fun deposits(): Flow<List<Deposit>>
    @Query("SELECT * FROM Deposit ORDER BY id") suspend fun depositsNow(): List<Deposit>
    @Upsert suspend fun save(d: Deposit): Long
    @Delete suspend fun delete(d: Deposit)
    @Query("DELETE FROM Deposit") suspend fun wipeDeposits()
    @Query("UPDATE Deposit SET commitmentId=NULL WHERE commitmentId=:id") suspend fun unlinkDeposits(id: Long)

    @Query("SELECT * FROM LogEntry ORDER BY title") fun logs(): Flow<List<LogEntry>>
    @Query("SELECT * FROM LogEntry") suspend fun logsNow(): List<LogEntry>
    @Upsert suspend fun save(l: LogEntry): Long
    @Delete suspend fun delete(l: LogEntry)
}

@Database(
    entities = [Person::class, Doc::class, Account::class, Expense::class, Vehicle::class,
        ServiceItem::class, FuelLog::class, LogEntry::class, Commitment::class, Payment::class, Deposit::class],
    version = 3, exportSchema = false,
)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(ctx: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "kinvault.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build().also { inst = it }
        }
    }
}

private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        // Match the original starter IDs and colors. Later user-created names can repeat.
        db.execSQL("""
            DELETE FROM Person
            WHERE ((id = 2 AND name = 'Wife' AND colorIdx = 1)
                OR (id = 3 AND name = 'Child' AND colorIdx = 2))
              AND NOT EXISTS (SELECT 1 FROM Doc WHERE Doc.personId = Person.id)
        """.trimIndent())
    }
}

val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        listOf(
            "ALTER TABLE Vehicle ADD COLUMN batteryDate INTEGER",
            "ALTER TABLE Vehicle ADD COLUMN batteryBrand TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE Vehicle ADD COLUMN batteryWarrantyExpiry INTEGER",
            "ALTER TABLE Vehicle ADD COLUMN batteryBill TEXT",
            "ALTER TABLE Vehicle ADD COLUMN batteryBillName TEXT",
            "ALTER TABLE Vehicle ADD COLUMN tyreDate INTEGER",
            "ALTER TABLE Vehicle ADD COLUMN tyreKm INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE Vehicle ADD COLUMN tyreBrand TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE Vehicle ADD COLUMN tyreLifeKm INTEGER NOT NULL DEFAULT 40000",
            "ALTER TABLE Vehicle ADD COLUMN tyreRotateKm INTEGER NOT NULL DEFAULT 10000",
            "ALTER TABLE Vehicle ADD COLUMN tyreBill TEXT",
            "ALTER TABLE Vehicle ADD COLUMN tyreBillName TEXT",
            "ALTER TABLE Expense ADD COLUMN paymentId INTEGER",
            "CREATE TABLE IF NOT EXISTS `Commitment` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `kind` TEXT NOT NULL, `amount` REAL NOT NULL, `everyMonths` INTEGER NOT NULL, `startDate` INTEGER NOT NULL, `endDate` INTEGER, `vehicleId` INTEGER, `remindDays` INTEGER NOT NULL, `closed` INTEGER NOT NULL, `notes` TEXT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `Payment` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `commitmentId` INTEGER NOT NULL, `paidDate` INTEGER NOT NULL, `periodStart` INTEGER NOT NULL, `periodEnd` INTEGER NOT NULL, `amount` REAL NOT NULL, `notes` TEXT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `Deposit` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `kind` TEXT NOT NULL, `amount` REAL NOT NULL, `ref` TEXT NOT NULL, `givenDate` INTEGER, `commitmentId` INTEGER, `returnDate` INTEGER, `received` INTEGER NOT NULL, `receivedDate` INTEGER, `notes` TEXT NOT NULL)",
        ).forEach { db.execSQL(it) }
    }
}

// ---------- Alerts (shared by UI and the daily reminder worker) ----------

enum class AlertKind { DOC, ACCOUNT, VEHICLE, SERVICE, LOG, PAYMENT, DEPOSIT }

data class Alert(
    val kind: AlertKind,
    val title: String,
    val detail: String,
    val daysLeft: Int?,   // for date-based alerts
    val kmLeft: Int?,     // for odometer-based alerts
    val inWindow: Boolean // true when the user's reminder window has been reached
) {
    val overdue get() = (daysLeft ?: 1) < 0 || (kmLeft ?: 1) < 0
    val sortKey get() = daysLeft ?: ((kmLeft ?: 0) / 40)
}

const val SERVICE_WARN_KM = 500

fun today(): Long = LocalDate.now().toEpochDay()

fun daysUntil(epochDay: Long): Int = (epochDay - today()).toInt()

fun buildAlerts(
    persons: List<Person>, docs: List<Doc>, accounts: List<Account>, vehicles: List<Vehicle>,
    services: List<ServiceItem>, logs: List<LogEntry>,
    commitments: List<Commitment> = emptyList(), payments: List<Payment> = emptyList(), deposits: List<Deposit> = emptyList(),
): List<Alert> {
    val out = mutableListOf<Alert>()
    docs.forEach { d ->
        val e = d.expiryDate ?: return@forEach
        val left = daysUntil(e)
        val who = persons.firstOrNull { it.id == d.personId }?.name ?: ""
        out += Alert(AlertKind.DOC, "${d.type} · $who", d.number, left, null, left <= d.remindDays)
    }
    accounts.forEach { a ->
        val e = a.expiryDate ?: return@forEach
        val left = daysUntil(e)
        out += Alert(AlertKind.ACCOUNT, "${a.name} expires", a.kind, left, null, left <= 30)
    }
    logs.forEach { l ->
        val e = l.expiryDate ?: return@forEach
        val left = daysUntil(e)
        out += Alert(AlertKind.LOG, l.title, l.category, left, null, left <= 30)
    }
    vehicles.forEach { v ->
        v.regExpiry?.let {
            val left = daysUntil(it)
            out += Alert(AlertKind.VEHICLE, "${v.name} registration", v.plate, left, null, left <= 30)
        }
        v.insuranceExpiry?.let {
            val left = daysUntil(it)
            out += Alert(AlertKind.VEHICLE, "${v.name} insurance", v.plate, left, null, left <= 30)
        }
        v.batteryWarrantyExpiry?.let {
            val left = daysUntil(it)
            out += Alert(AlertKind.VEHICLE, "${v.name} battery warranty", "Keep the bill to claim", left, null, left <= 30)
        }
        batteryReplaceDate(v)?.let {
            val left = daysUntil(it)
            out += Alert(AlertKind.VEHICLE, "${v.name} battery test", "Typical life $BATTERY_LIFE_YEARS years in UAE heat", left, null, left <= 45)
        }
        tyreAgeDate(v)?.let {
            val left = daysUntil(it)
            out += Alert(AlertKind.VEHICLE, "${v.name} tyre age", "Tyres older than $TYRE_MAX_AGE_YEARS years should be replaced", left, null, left <= 60)
        }
        if (v.tyreDate != null || v.tyreKm > 0) {
            val left = v.tyreKm + v.tyreLifeKm - v.odometer
            out += Alert(AlertKind.SERVICE, "${v.name} · Tyre change", "Odometer ${v.odometer} km", null, left, left <= 3000)
        }
    }
    commitments.filter { !it.closed }.forEach { c ->
        val due = nextDue(c, payments) ?: return@forEach
        val left = daysUntil(due)
        out += Alert(AlertKind.PAYMENT, "${c.title} due", "${c.kind} · AED ${"%,.0f".format(c.amount)}", left, null, left <= c.remindDays)
    }
    deposits.filter { !it.received }.forEach { d ->
        val back = d.returnDate ?: commitments.firstOrNull { it.id == d.commitmentId }?.endDate ?: return@forEach
        val left = daysUntil(back)
        out += Alert(AlertKind.DEPOSIT, "Collect ${d.kind.lowercase()}: ${d.title}", d.ref, left, null, left <= 30)
    }
    services.forEach { s ->
        val v = vehicles.firstOrNull { it.id == s.vehicleId } ?: return@forEach
        val left = s.lastDoneKm + s.intervalKm - v.odometer
        out += Alert(AlertKind.SERVICE, "${v.name} · ${s.name}", "Odometer ${v.odometer} km", null, left, left <= SERVICE_WARN_KM)
    }
    return out.sortedBy { it.sortKey }
}

// ---------- Mileage maths ----------

data class FuelStat(val log: FuelLog, val kmSincePrev: Int?, val kmPerL: Double?)

/** Full-tank-to-full-tank: km driven since the previous fill divided by litres put in now. */
fun fuelStats(logs: List<FuelLog>): List<FuelStat> {
    val asc = logs.sortedBy { it.odometer }
    return asc.mapIndexed { i, l ->
        if (i == 0) FuelStat(l, null, null) else {
            val km = l.odometer - asc[i - 1].odometer
            FuelStat(l, km, if (l.liters > 0 && km > 0) km / l.liters else null)
        }
    }.reversed()
}

fun averageKmPerL(logs: List<FuelLog>): Double? {
    val asc = logs.sortedBy { it.odometer }
    if (asc.size < 2) return null
    val km = asc.last().odometer - asc.first().odometer
    val liters = asc.drop(1).sumOf { it.liters }
    return if (liters > 0 && km > 0) km / liters else null
}

// ---------- Battery / tyre knowledge ----------

const val BATTERY_LIFE_YEARS = 3       // car batteries last ~2.5–3.5 years in Gulf heat
const val TYRE_MAX_AGE_YEARS = 5       // inspect yearly after 5 years, replace by 6 (heat ages rubber faster)

fun addMonths(epochDay: Long, months: Int): Long = LocalDate.ofEpochDay(epochDay).plusMonths(months.toLong()).toEpochDay()

fun batteryReplaceDate(v: Vehicle): Long? = v.batteryDate?.let { LocalDate.ofEpochDay(it).plusYears(BATTERY_LIFE_YEARS.toLong()).toEpochDay() }
fun tyreAgeDate(v: Vehicle): Long? = v.tyreDate?.let { LocalDate.ofEpochDay(it).plusYears(TYRE_MAX_AGE_YEARS.toLong()).toEpochDay() }

/** Average km driven per day, from the first and last fuel logs. */
fun kmPerDay(logs: List<FuelLog>): Double? {
    val asc = logs.sortedBy { it.odometer }
    if (asc.size < 2) return null
    val days = asc.last().date - asc.first().date
    val km = asc.last().odometer - asc.first().odometer
    return if (days >= 7 && km > 0) km.toDouble() / days else null
}

/** When the tyres are expected to need changing: whichever comes first, wear (km) or age. */
data class TyreForecast(val kmLeft: Int, val byWear: Long?, val byAge: Long?) {
    val expected: Long? get() = listOfNotNull(byWear, byAge).minOrNull()
}

fun tyreForecast(v: Vehicle, fuel: List<FuelLog>): TyreForecast? {
    if (v.tyreDate == null && v.tyreKm == 0) return null
    val left = v.tyreKm + v.tyreLifeKm - v.odometer
    val perDay = kmPerDay(fuel)
    val byWear = perDay?.let { today() + (maxOf(left, 0) / it).toLong() }
    return TyreForecast(left, byWear, tyreAgeDate(v))
}

// ---------- Recurring payments ----------

/** The next due date, or null if the contract has ended / a one-off has been paid. */
fun nextDue(c: Commitment, payments: List<Payment>): Long? {
    val mine = payments.filter { it.commitmentId == c.id }
    if (c.everyMonths <= 0) return if (mine.isEmpty()) c.startDate else null
    val d = mine.maxOfOrNull { it.periodEnd }?.plus(1) ?: c.startDate
    return if (c.endDate != null && d > c.endDate) null else d
}

fun paidUpTo(c: Commitment, payments: List<Payment>): Long? = payments.filter { it.commitmentId == c.id }.maxOfOrNull { it.periodEnd }
