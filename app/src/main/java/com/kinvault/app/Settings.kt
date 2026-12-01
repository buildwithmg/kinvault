@file:OptIn(ExperimentalMaterial3Api::class)

package com.kinvault.app

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }     // bump to re-read prefs
    var busy by remember { mutableStateOf(false) }
    var pendingConnect by remember { mutableStateOf<Uri?>(null) }
    var conflict by remember { mutableStateOf(false) }
    var disconnect by remember { mutableStateOf(false) }
    var restoreAsk by remember { mutableStateOf(false) }

    val uri = remember(tick) { BackupPrefs.uri(ctx) }
    val name = remember(tick) { BackupPrefs.displayName(ctx) }
    val auto = remember(tick) { BackupPrefs.auto(ctx) }
    val last = remember(tick) { BackupPrefs.lastSyncAt(ctx) }
    val msg = remember(tick) { BackupPrefs.message(ctx) }

    fun run(mode: SyncMode) {
        scope.launch {
            busy = true
            val r = Sync.sync(ctx, mode)
            busy = false
            tick++
            if (r == SyncResult.Conflict) conflict = true
        }
    }

    fun persist(u: Uri) {
        runCatching { ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
    }

    // First phone: create the backup file (pick Google Drive in the picker)
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { u ->
        if (u != null) {
            persist(u); BackupPrefs.connect(ctx, u.toString()); scheduleBackup(ctx); tick++
            run(SyncMode.UPLOAD_FORCE)
        }
    }
    // Another phone: connect to the file the first phone created
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { persist(u); pendingConnect = u }
    }

    Screen("Settings", onBack = onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
            SectionHeader("Backup & sync")
            WhiteCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CloudSync, null, tint = Ink)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (uri == null) "Not set up" else "Connected", fontWeight = FontWeight.Bold)
                        if (uri != null) Text(name ?: "Backup file", fontSize = 12.sp, color = Muted, maxLines = 1)
                    }
                    if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = Ink)
                }
                if (uri != null) {
                    Spacer(Modifier.height(8.dp))
                    Text("Last sync: " + if (last == 0L) "never" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(last)), fontSize = 12.sp, color = Muted)
                    if (msg.isNotBlank()) Text(msg, fontSize = 12.sp, color = if (msg.startsWith("Sync failed") || msg.startsWith("Both")) Danger else Muted)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Automatic backup", fontWeight = FontWeight.SemiBold)
                            Text("Syncs every 6 hours and when you leave the app", fontSize = 11.sp, color = Muted)
                        }
                        Switch(auto, { BackupPrefs.setAuto(ctx, it); scheduleBackup(ctx); tick++ },
                            colors = SwitchDefaults.colors(checkedTrackColor = Ink, checkedThumbColor = Lime))
                    }
                    Spacer(Modifier.height(10.dp))
                    Button({ run(SyncMode.BACKUP) }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Lime)) { Text("Back up now") }
                    OutlinedButton({ restoreAsk = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Restore from backup", color = Ink) }
                    TextButton({ disconnect = true }, modifier = Modifier.fillMaxWidth()) { Text("Disconnect", color = Danger) }
                } else {
                    Spacer(Modifier.height(10.dp))
                    Button({ create.launch("Kinvault-backup.zip") }, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Lime)) { Text("Set up backup in Google Drive") }
                    OutlinedButton({ open.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Connect to an existing backup", color = Ink)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "How it works: in the file picker, open the menu and choose Google Drive, then pick a folder. " +
                    "On your other phone, install Kinvault, tap \"Connect to an existing backup\" and choose the same file. " +
                    "Each phone then keeps itself in sync with that file. There is no server: your data goes only to your own Drive. " +
                    "Attached documents are included.",
                fontSize = 12.sp, color = Muted,
            )

            SectionHeader("Notifications")
            WhiteCard {
                Text("Expiry reminders run daily in the background.", fontSize = 13.sp)
                OutlinedButton({
                    notifyAlerts(ctx, listOf(Alert(AlertKind.DOC, "Test reminder", "", 7, null, true)))
                }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Send a test reminder", color = Ink) }
            }

            var crash by remember { mutableStateOf(lastCrash(ctx)) }
            crash?.let { text ->
                SectionHeader("Last crash report")
                WhiteCard {
                    Text("The app closed unexpectedly. Copy this and send it to get it fixed.", fontSize = 12.sp, color = Muted)
                    Text(text.take(500), fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.padding(top = 6.dp)) {
                        TextButton({ copyToClipboard(ctx, "Crash report", text) }) { Text("Copy", color = Ink) }
                        TextButton({ clearCrash(ctx); crash = null }) { Text("Clear", color = Danger) }
                    }
                }
            }

            SectionHeader("About")
            WhiteCard {
                Text("Kinvault 1.0", fontWeight = FontWeight.Bold)
                Text("Your family's documents, money and vehicles, stored on your phone.", fontSize = 12.sp, color = Muted)
            }
        }
    }

    pendingConnect?.let { u ->
        AlertDialog(
            onDismissRequest = { pendingConnect = null },
            title = { Text("Load this backup?") },
            text = { Text("This replaces the data on this phone with the data in the backup file, and keeps them in sync from now on.") },
            confirmButton = {
                TextButton({
                    BackupPrefs.connect(ctx, u.toString()); scheduleBackup(ctx); pendingConnect = null; tick++
                    run(SyncMode.DOWNLOAD_FORCE)
                }) { Text("Load backup", color = Ink) }
            },
            dismissButton = { TextButton({ pendingConnect = null }) { Text("Cancel", color = Ink) } },
        )
    }
    if (restoreAsk) AlertDialog(
        onDismissRequest = { restoreAsk = false },
        title = { Text("Restore from backup?") },
        text = { Text("This replaces everything on this phone with the backup. Changes made here since the last sync will be lost.") },
        confirmButton = { TextButton({ restoreAsk = false; run(SyncMode.DOWNLOAD_FORCE) }) { Text("Restore", color = Danger) } },
        dismissButton = { TextButton({ restoreAsk = false }) { Text("Cancel", color = Ink) } },
    )
    if (conflict) AlertDialog(
        onDismissRequest = { conflict = false },
        title = { Text("Two versions found") },
        text = { Text("Another phone updated the backup, and this phone also has newer changes. Which one do you want to keep?") },
        confirmButton = { TextButton({ conflict = false; run(SyncMode.UPLOAD_FORCE) }) { Text("Keep this phone", color = Ink) } },
        dismissButton = { TextButton({ conflict = false; run(SyncMode.DOWNLOAD_FORCE) }) { Text("Use the backup", color = Danger) } },
    )
    if (disconnect) AlertDialog(
        onDismissRequest = { disconnect = false },
        title = { Text("Disconnect backup?") },
        text = { Text("Data stays on this phone and the backup file stays in Drive. Syncing stops.") },
        confirmButton = { TextButton({ BackupPrefs.connect(ctx, null); scheduleBackup(ctx); disconnect = false; tick++ }) { Text("Disconnect", color = Danger) } },
        dismissButton = { TextButton({ disconnect = false }) { Text("Cancel", color = Ink) } },
    )
}
