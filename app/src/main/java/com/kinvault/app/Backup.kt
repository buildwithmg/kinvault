package com.kinvault.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Serverless backup/sync. The user picks ONE file (e.g. in Google Drive) through Android's file picker.
 * Every phone pointed at that file keeps itself in sync with it. No server and no Google API keys needed.
 */
object BackupPrefs {
    private fun p(c: Context) = c.getSharedPreferences("backup", Context.MODE_PRIVATE)
    fun uri(c: Context): String? = p(c).getString("uri", null)
    fun connect(c: Context, uri: String?) = p(c).edit().putString("uri", uri).putString("lastHash", "").putLong("lastRemote", 0).putString("msg", "").apply()
    fun auto(c: Context) = p(c).getBoolean("auto", true)
    fun setAuto(c: Context, v: Boolean) = p(c).edit().putBoolean("auto", v).apply()
    fun lastHash(c: Context) = p(c).getString("lastHash", "") ?: ""
    fun lastRemote(c: Context) = p(c).getLong("lastRemote", 0)
    fun lastSyncAt(c: Context) = p(c).getLong("lastSyncAt", 0)
    fun message(c: Context) = p(c).getString("msg", "") ?: ""
    fun setMessage(c: Context, m: String) = p(c).edit().putString("msg", m).apply()
    fun record(c: Context, hash: String, remote: Long) =
        p(c).edit().putString("lastHash", hash).putLong("lastRemote", remote).putLong("lastSyncAt", System.currentTimeMillis()).apply()
    fun deviceId(c: Context): String = p(c).getString("device", null) ?: UUID.randomUUID().toString().also { p(c).edit().putString("device", it).apply() }
    fun touchSync(c: Context) = p(c).edit().putLong("lastSyncAt", System.currentTimeMillis()).apply()

    fun displayName(c: Context): String? = uri(c)?.let { u ->
        runCatching {
            c.contentResolver.query(Uri.parse(u), null, null, null, null)?.use { cur ->
                if (cur.moveToFirst()) cur.getString(cur.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
            }
        }.getOrNull()
    }
}

enum class SyncMode { AUTO, BACKUP, UPLOAD_FORCE, DOWNLOAD_FORCE }
sealed interface SyncResult {
    data object NotConfigured : SyncResult
    data object UpToDate : SyncResult
    data object Uploaded : SyncResult
    data object Downloaded : SyncResult
    data object Conflict : SyncResult
    data class Error(val msg: String) : SyncResult
}

fun describe(r: SyncResult) = when (r) {
    SyncResult.NotConfigured -> "Backup isn't set up yet."
    SyncResult.UpToDate -> "Everything is up to date."
    SyncResult.Uploaded -> "Backed up to your file."
    SyncResult.Downloaded -> "Loaded the latest data from the backup."
    SyncResult.Conflict -> "Both this phone and the backup changed. Choose which one to keep."
    is SyncResult.Error -> "Sync failed: ${r.msg}"
}

private class Parsed(
    val persons: List<Person>, val docs: List<Doc>, val accounts: List<Account>, val expenses: List<Expense>,
    val vehicles: List<Vehicle>, val services: List<ServiceItem>, val fuel: List<FuelLog>, val logs: List<LogEntry>,
    val commitments: List<Commitment>, val payments: List<Payment>, val deposits: List<Deposit>,
    val files: Map<String, ByteArray>,
)

private class Meta(val exportedAt: Long, val deviceId: String)

private fun JSONObject.l(k: String): Long? = if (has(k)) getLong(k) else null

object Sync {
    private val lock = Mutex()

    private fun JSONArray.objs() = (0 until length()).map { getJSONObject(it) }

    private suspend fun dataJson(ctx: Context): String {
        val dao = AppDb.get(ctx).dao()
        val root = JSONObject()
        root.put("persons", JSONArray(dao.personsNow().map { JSONObject().put("id", it.id).put("name", it.name).put("colorIdx", it.colorIdx) }))
        root.put("docs", JSONArray(dao.docsNow().sortedBy { it.id }.map {
            JSONObject().put("id", it.id).put("personId", it.personId).put("type", it.type).put("number", it.number)
                .put("issueDate", it.issueDate).put("expiryDate", it.expiryDate).put("remindDays", it.remindDays)
                .put("notes", it.notes).put("attName", it.attachmentName).put("hasAtt", it.attachment != null)
        }))
        root.put("accounts", JSONArray(dao.accountsNow().map {
            JSONObject().put("id", it.id).put("name", it.name).put("kind", it.kind).put("number", it.number)
                .put("balance", it.balance).put("expiryDate", it.expiryDate).put("notes", it.notes)
        }))
        root.put("expenses", JSONArray(dao.expensesNow().sortedBy { it.id }.map {
            JSONObject().put("id", it.id).put("title", it.title).put("amount", it.amount).put("category", it.category)
                .put("date", it.date).put("accountId", it.accountId).put("vehicleId", it.vehicleId)
                .put("fuelLogId", it.fuelLogId).put("notes", it.notes).put("paymentId", it.paymentId)
        }))
        root.put("vehicles", JSONArray(dao.vehiclesNow().sortedBy { it.id }.map {
            JSONObject().put("id", it.id).put("name", it.name).put("plate", it.plate).put("odometer", it.odometer)
                .put("regExpiry", it.regExpiry).put("insuranceExpiry", it.insuranceExpiry).put("notes", it.notes)
                .put("batteryDate", it.batteryDate).put("batteryBrand", it.batteryBrand)
                .put("batteryWarrantyExpiry", it.batteryWarrantyExpiry)
                .put("batteryBillName", it.batteryBillName).put("hasBatteryBill", it.batteryBill != null)
                .put("tyreDate", it.tyreDate).put("tyreKm", it.tyreKm).put("tyreBrand", it.tyreBrand)
                .put("tyreLifeKm", it.tyreLifeKm).put("tyreRotateKm", it.tyreRotateKm)
                .put("tyreBillName", it.tyreBillName).put("hasTyreBill", it.tyreBill != null)
        }))
        root.put("services", JSONArray(dao.servicesNow().sortedBy { it.id }.map {
            JSONObject().put("id", it.id).put("vehicleId", it.vehicleId).put("name", it.name)
                .put("intervalKm", it.intervalKm).put("lastDoneKm", it.lastDoneKm)
        }))
        root.put("fuel", JSONArray(dao.fuelNow().map {
            JSONObject().put("id", it.id).put("vehicleId", it.vehicleId).put("date", it.date).put("odometer", it.odometer)
                .put("amount", it.amount).put("pricePerLiter", it.pricePerLiter).put("liters", it.liters)
        }))
        root.put("logs", JSONArray(dao.logsNow().sortedBy { it.id }.map {
            JSONObject().put("id", it.id).put("title", it.title).put("value", it.value).put("category", it.category)
                .put("expiryDate", it.expiryDate).put("notes", it.notes)
        }))
        root.put("commitments", JSONArray(dao.commitmentsNow().map {
            JSONObject().put("id", it.id).put("title", it.title).put("kind", it.kind).put("amount", it.amount)
                .put("everyMonths", it.everyMonths).put("startDate", it.startDate).put("endDate", it.endDate)
                .put("vehicleId", it.vehicleId).put("remindDays", it.remindDays).put("closed", it.closed).put("notes", it.notes)
        }))
        root.put("payments", JSONArray(dao.paymentsNow().map {
            JSONObject().put("id", it.id).put("commitmentId", it.commitmentId).put("paidDate", it.paidDate)
                .put("periodStart", it.periodStart).put("periodEnd", it.periodEnd).put("amount", it.amount).put("notes", it.notes)
        }))
        root.put("deposits", JSONArray(dao.depositsNow().map {
            JSONObject().put("id", it.id).put("title", it.title).put("kind", it.kind).put("amount", it.amount)
                .put("ref", it.ref).put("givenDate", it.givenDate).put("commitmentId", it.commitmentId)
                .put("returnDate", it.returnDate).put("received", it.received).put("receivedDate", it.receivedDate).put("notes", it.notes)
        }))
        return root.toString()
    }

    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun readMeta(ctx: Context, uri: Uri): Meta? {
        val first = ctx.contentResolver.openInputStream(uri)?.use { it.read() } ?: return null
        if (first == -1) return null // brand-new empty file
        ctx.contentResolver.openInputStream(uri)!!.use { raw ->
            ZipInputStream(raw).use { z ->
                var e = z.nextEntry
                while (e != null) {
                    if (e.name == "meta.json") {
                        val o = JSONObject(String(z.readBytes()))
                        return Meta(o.getLong("exportedAt"), o.optString("deviceId"))
                    }
                    e = z.nextEntry
                }
            }
        }
        return null
    }

    private fun write(ctx: Context, uri: Uri, data: String, exportedAt: Long, docs: List<Doc>, vehicles: List<Vehicle>) {
        val out = ctx.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot write to the backup file")
        ZipOutputStream(out.buffered()).use { z ->
            z.putNextEntry(ZipEntry("meta.json"))
            z.write(JSONObject().put("exportedAt", exportedAt).put("deviceId", BackupPrefs.deviceId(ctx)).put("v", 1).toString().toByteArray())
            z.closeEntry()
            z.putNextEntry(ZipEntry("data.json")); z.write(data.toByteArray()); z.closeEntry()
            docs.filter { it.attachment != null }.forEach { d ->
                val bytes = runCatching { ctx.contentResolver.openInputStream(Uri.parse(d.attachment))?.use { it.readBytes() } }.getOrNull()
                if (bytes != null) { z.putNextEntry(ZipEntry("att/${d.id}")); z.write(bytes); z.closeEntry() }
            }
            fun bill(key: String, uriStr: String?) {
                if (uriStr == null) return
                val bytes = runCatching { ctx.contentResolver.openInputStream(Uri.parse(uriStr))?.use { it.readBytes() } }.getOrNull() ?: return
                z.putNextEntry(ZipEntry(key)); z.write(bytes); z.closeEntry()
            }
            vehicles.forEach { v -> bill("vb/${v.id}", v.batteryBill); bill("vt/${v.id}", v.tyreBill) }
        }
    }

    private fun readAll(ctx: Context, uri: Uri): Parsed {
        val files = mutableMapOf<String, ByteArray>()
        ctx.contentResolver.openInputStream(uri)!!.use { raw ->
            ZipInputStream(raw).use { z ->
                var e = z.nextEntry
                while (e != null) { files[e.name] = z.readBytes(); e = z.nextEntry }
            }
        }
        val root = JSONObject(String(files["data.json"] ?: error("This file is not a Kinvault backup")))
        return Parsed(
            root.getJSONArray("persons").objs().map { Person(it.getLong("id"), it.getString("name"), it.getInt("colorIdx")) },
            root.getJSONArray("docs").objs().map {
                Doc(it.getLong("id"), it.getLong("personId"), it.getString("type"), it.getString("number"), it.l("issueDate"), it.l("expiryDate"),
                    it.getInt("remindDays"), it.getString("notes"), if (it.optBoolean("hasAtt")) "pending" else null, it.optString("attName").ifEmpty { null })
            },
            root.getJSONArray("accounts").objs().map { Account(it.getLong("id"), it.getString("name"), it.getString("kind"), it.getString("number"), it.getDouble("balance"), it.l("expiryDate"), it.getString("notes")) },
            root.getJSONArray("expenses").objs().map { Expense(it.getLong("id"), it.getString("title"), it.getDouble("amount"), it.getString("category"), it.getLong("date"), it.l("accountId"), it.l("vehicleId"), it.l("fuelLogId"), it.getString("notes"), it.l("paymentId")) },
            root.getJSONArray("vehicles").objs().map {
                Vehicle(it.getLong("id"), it.getString("name"), it.getString("plate"), it.getInt("odometer"), it.l("regExpiry"), it.l("insuranceExpiry"), it.getString("notes"),
                    it.l("batteryDate"), it.optString("batteryBrand"), it.l("batteryWarrantyExpiry"),
                    if (it.optBoolean("hasBatteryBill")) "pending" else null, it.optString("batteryBillName").ifEmpty { null },
                    it.l("tyreDate"), it.optInt("tyreKm", 0), it.optString("tyreBrand"), it.optInt("tyreLifeKm", 40000), it.optInt("tyreRotateKm", 10000),
                    if (it.optBoolean("hasTyreBill")) "pending" else null, it.optString("tyreBillName").ifEmpty { null })
            },
            root.getJSONArray("services").objs().map { ServiceItem(it.getLong("id"), it.getLong("vehicleId"), it.getString("name"), it.getInt("intervalKm"), it.getInt("lastDoneKm")) },
            root.getJSONArray("fuel").objs().map { FuelLog(it.getLong("id"), it.getLong("vehicleId"), it.getLong("date"), it.getInt("odometer"), it.getDouble("amount"), it.getDouble("pricePerLiter"), it.getDouble("liters")) },
            root.getJSONArray("logs").objs().map { LogEntry(it.getLong("id"), it.getString("title"), it.getString("value"), it.getString("category"), it.l("expiryDate"), it.getString("notes")) },
            if (root.has("commitments")) root.getJSONArray("commitments").objs().map {
                Commitment(it.getLong("id"), it.getString("title"), it.getString("kind"), it.getDouble("amount"), it.getInt("everyMonths"),
                    it.getLong("startDate"), it.l("endDate"), it.l("vehicleId"), it.getInt("remindDays"), it.getBoolean("closed"), it.getString("notes"))
            } else emptyList(),
            if (root.has("payments")) root.getJSONArray("payments").objs().map {
                Payment(it.getLong("id"), it.getLong("commitmentId"), it.getLong("paidDate"), it.getLong("periodStart"), it.getLong("periodEnd"), it.getDouble("amount"), it.getString("notes"))
            } else emptyList(),
            if (root.has("deposits")) root.getJSONArray("deposits").objs().map {
                Deposit(it.getLong("id"), it.getString("title"), it.getString("kind"), it.getDouble("amount"), it.getString("ref"), it.l("givenDate"),
                    it.l("commitmentId"), it.l("returnDate"), it.getBoolean("received"), it.l("receivedDate"), it.getString("notes"))
            } else emptyList(),
            files,
        )
    }

    private suspend fun restore(ctx: Context, p: Parsed) {
        val dir = File(ctx.filesDir, "attachments").apply { mkdirs() }
        val docs = p.docs.map { d ->
            val bytes = p.files["att/${d.id}"]
            if (d.attachment != null && bytes != null) {
                val f = File(dir, "${d.id}_${(d.attachmentName ?: "file").replace(Regex("[^A-Za-z0-9._-]"), "_")}")
                f.writeBytes(bytes)
                d.copy(attachment = FileProvider.getUriForFile(ctx, "com.kinvault.app.files", f).toString())
            } else d.copy(attachment = null, attachmentName = null)
        }
        fun restoreBill(key: String, name: String?, id: Long, present: Boolean): String? {
            val bytes = p.files[key]
            if (!present || bytes == null) return null
            val f = File(dir, "${key.replace('/', '_')}_${(name ?: "file").replace(Regex("[^A-Za-z0-9._-]"), "_")}")
            f.writeBytes(bytes)
            return FileProvider.getUriForFile(ctx, "com.kinvault.app.files", f).toString()
        }
        val vehicles = p.vehicles.map { v ->
            val bb = restoreBill("vb/${v.id}", v.batteryBillName, v.id, v.batteryBill != null)
            val tb = restoreBill("vt/${v.id}", v.tyreBillName, v.id, v.tyreBill != null)
            v.copy(batteryBill = bb, batteryBillName = if (bb != null) v.batteryBillName else null,
                tyreBill = tb, tyreBillName = if (tb != null) v.tyreBillName else null)
        }
        val db = AppDb.get(ctx)
        val dao = db.dao()
        db.withTransaction {
            dao.wipePersons(); dao.wipeDocs(); dao.wipeAccounts(); dao.wipeExpenses()
            dao.wipeVehicles(); dao.wipeServices(); dao.wipeFuel(); dao.wipeLogs()
            dao.wipeCommitments(); dao.wipePayments(); dao.wipeDeposits()
            p.persons.forEach { dao.save(it) }; docs.forEach { dao.save(it) }; p.accounts.forEach { dao.save(it) }
            p.expenses.forEach { dao.save(it) }; vehicles.forEach { dao.save(it) }; p.services.forEach { dao.save(it) }
            p.fuel.forEach { dao.save(it) }; p.logs.forEach { dao.save(it) }
            p.commitments.forEach { dao.save(it) }; p.payments.forEach { dao.save(it) }; p.deposits.forEach { dao.save(it) }
        }
    }

    suspend fun sync(ctx: Context, mode: SyncMode = SyncMode.AUTO): SyncResult = lock.withLock {
        withContext(Dispatchers.IO) {
            val uriStr = BackupPrefs.uri(ctx) ?: return@withContext SyncResult.NotConfigured
            val uri = Uri.parse(uriStr)
            try {
                val remote = readMeta(ctx, uri)
                val local = dataJson(ctx)
                val hash = sha(local)
                val dirty = hash != BackupPrefs.lastHash(ctx)
                val remoteNewer = remote != null && remote.exportedAt > BackupPrefs.lastRemote(ctx)

                suspend fun upload(): SyncResult {
                    val at = System.currentTimeMillis()
                    write(ctx, uri, local, at, AppDb.get(ctx).dao().docsNow(), AppDb.get(ctx).dao().vehiclesNow())
                    BackupPrefs.record(ctx, hash, at)
                    return SyncResult.Uploaded
                }
                suspend fun download(): SyncResult {
                    restore(ctx, readAll(ctx, uri))
                    BackupPrefs.record(ctx, sha(dataJson(ctx)), remote!!.exportedAt)
                    return SyncResult.Downloaded
                }

                val r = when (mode) {
                    SyncMode.UPLOAD_FORCE -> upload()
                    SyncMode.DOWNLOAD_FORCE -> if (remote == null) SyncResult.Error("The backup file is empty") else download()
                    SyncMode.BACKUP -> if (remoteNewer) SyncResult.Conflict else upload()
                    SyncMode.AUTO -> when {
                        remote == null -> upload()
                        remoteNewer && dirty -> SyncResult.Conflict
                        remoteNewer -> download()
                        dirty -> upload()
                        else -> { BackupPrefs.touchSync(ctx); SyncResult.UpToDate }
                    }
                }
                BackupPrefs.setMessage(ctx, describe(r))
                r
            } catch (e: Exception) {
                val r = SyncResult.Error(e.message ?: e.javaClass.simpleName)
                BackupPrefs.setMessage(ctx, describe(r))
                r
            }
        }
    }
}

class BackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (BackupPrefs.uri(applicationContext) != null && BackupPrefs.auto(applicationContext)) Sync.sync(applicationContext, SyncMode.AUTO)
        return Result.success()
    }
}

private val netOk = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

fun scheduleBackup(ctx: Context) {
    val wm = WorkManager.getInstance(ctx)
    if (BackupPrefs.uri(ctx) != null && BackupPrefs.auto(ctx)) {
        wm.enqueueUniquePeriodicWork("kinvault-backup", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<BackupWorker>(6, TimeUnit.HOURS).setConstraints(netOk).build())
    } else wm.cancelUniqueWork("kinvault-backup")
}

/** Run one sync soon, e.g. when the app is closed. */
fun syncSoon(ctx: Context) {
    if (BackupPrefs.uri(ctx) == null || !BackupPrefs.auto(ctx)) return
    WorkManager.getInstance(ctx).enqueueUniqueWork("kinvault-backup-now", ExistingWorkPolicy.REPLACE,
        OneTimeWorkRequestBuilder<BackupWorker>().setConstraints(netOk).build())
}

/** Copy a picked file into the app's own storage so it is always available for opening and backup. */
fun importAttachment(ctx: Context, src: Uri, name: String): String {
    val dir = File(ctx.filesDir, "attachments").apply { mkdirs() }
    val f = File(dir, "${System.nanoTime()}_${name.replace(Regex("[^A-Za-z0-9._-]"), "_")}")
    ctx.contentResolver.openInputStream(src)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
    return FileProvider.getUriForFile(ctx, "com.kinvault.app.files", f).toString()
}
