package com.kinvault.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

private const val CHANNEL = "expiry"

class ReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val dao = AppDb.get(applicationContext).dao()
        val alerts = buildAlerts(
            dao.persons().first(), dao.docsNow(), dao.accounts().first(),
            dao.vehiclesNow(), dao.servicesNow(), dao.logsNow(),
            dao.commitmentsNow(), dao.paymentsNow(), dao.depositsNow(),
        ).filter { it.inWindow }
        if (alerts.isNotEmpty()) notifyAlerts(applicationContext, alerts)
        return Result.success()
    }
}

fun scheduleReminders(ctx: Context) {
    val req = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS).build()
    WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("kinvault-reminders", ExistingPeriodicWorkPolicy.KEEP, req)
}

fun alertText(a: Alert): String = when {
    a.kind == AlertKind.PAYMENT && a.daysLeft != null -> when {
        a.daysLeft < 0 -> "${a.title} — ${-a.daysLeft} days overdue"
        a.daysLeft == 0 -> "${a.title} today"
        else -> "${a.title} in ${a.daysLeft} days"
    }
    a.kind == AlertKind.DEPOSIT && a.daysLeft != null -> when {
        a.daysLeft < 0 -> "${a.title} — ${-a.daysLeft} days overdue"
        else -> "${a.title} in ${a.daysLeft} days"
    }
    a.daysLeft != null && a.daysLeft < 0 -> "${a.title} expired ${-a.daysLeft} days ago"
    a.daysLeft != null && a.daysLeft == 0 -> "${a.title} expires today"
    a.daysLeft != null -> "${a.title} expires in ${a.daysLeft} days"
    a.kmLeft != null && a.kmLeft < 0 -> "${a.title} overdue by ${-a.kmLeft} km"
    else -> "${a.title} due in ${a.kmLeft} km"
}

fun notifyAlerts(ctx: Context, alerts: List<Alert>) {
    if (Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return
    val nm = ctx.getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel(CHANNEL, "Expiry reminders", NotificationManager.IMPORTANCE_DEFAULT))
    val open = PendingIntent.getActivity(
        ctx, 0, Intent(Intent.ACTION_VIEW, android.net.Uri.parse("kinvault://expiring")).setClass(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val style = NotificationCompat.InboxStyle().also { s -> alerts.take(6).forEach { s.addLine(alertText(it)) } }
    val n = NotificationCompat.Builder(ctx, CHANNEL)
        .setSmallIcon(android.R.drawable.ic_popup_reminder)
        .setContentTitle("${alerts.size} item${if (alerts.size > 1) "s" else ""} need attention")
        .setContentText(alertText(alerts.first()))
        .setStyle(style)
        .setContentIntent(open)
        .setAutoCancel(true)
        .build()
    NotificationManagerCompat.from(ctx).notify(1001, n)
}
