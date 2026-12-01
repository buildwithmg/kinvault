@file:OptIn(ExperimentalMaterial3Api::class)

package com.kinvault.app

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val DOC_TYPES = listOf(
    "Emirates ID", "Passport", "UAE Residence Visa", "Driving License", "Health Insurance",
    "Labour Card", "Vehicle Registration", "Birth Certificate", "Marriage Certificate", "Tenancy Contract (Ejari)",
    "Vaccination Card", "School ID", "Warranty / Receipt", "Other",
)
private val FOLDER_COLORS = listOf(Lime, Color(0xFFBFE3FF), Color(0xFFFFD6A5), Color(0xFFE2C8FF), Color(0xFFFFC2D1))

fun openAttachment(ctx: android.content.Context, uri: String?) {
    if (uri == null) return
    try {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setData(Uri.parse(uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (e: Exception) {
        Toast.makeText(ctx, "No app can open this file", Toast.LENGTH_SHORT).show()
    }
}

private fun matches(d: Doc, who: String, q: String) =
    listOf(d.type, d.number, d.notes, who).any { it.contains(q, ignoreCase = true) }

// ---------- Folders ----------
@Composable
fun DocsScreen(vm: AppViewModel, onPerson: (Long) -> Unit, onExpiry: () -> Unit, initialQuery: String = "") {
    val persons by vm.persons.collectAsState()
    val docs by vm.docs.collectAsState()
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }
    var addFolder by remember { mutableStateOf(false) }
    val ctx = LocalContext.current

    val alerts by vm.alerts.collectAsState()
    val needAttention = alerts.count { it.inWindow }
    Screen("Documents") {
        Column(Modifier.padding(horizontal = 16.dp)) {
            SearchBar(query, { query = it }, "Search ID, number or person")
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().fadeInUp().pressClick(onClick = onExpiry).clip(RoundedCornerShape(22.dp)).background(softBrush(Blush)).glass().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.EventBusy, null, tint = Ink)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Expiring documents", fontWeight = FontWeight.Bold, color = Ink)
                    Text(if (needAttention == 0) "Nothing needs attention" else "$needAttention need attention", fontSize = 12.sp, color = Ink.copy(alpha = .75f))
                }
                Icon(Icons.Filled.ChevronRight, null, tint = Ink)
            }
            Spacer(Modifier.height(10.dp))
            if (query.isNotBlank()) {
                val hits = docs.filter { d -> matches(d, persons.firstOrNull { it.id == d.personId }?.name ?: "", query) }
                LazyColumn(contentPadding = PaddingValues(bottom = 100.dp)) {
                    if (hits.isEmpty()) item { Empty("Nothing found") }
                    items(hits, key = { it.id }) { d ->
                        val who = persons.firstOrNull { it.id == d.personId }?.name
                        InfoBar(docIcon(d.type), d.type, d.number, who, d.expiryDate, d.remindDays, d.attachment != null,
                            { openAttachment(ctx, d.attachment) }, onEdit = { onPerson(d.personId) })
                    }
                }
            } else {
                LazyVerticalGrid(GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 100.dp)) {
                    items(persons, key = { it.id }) { p ->
                        val mine = docs.filter { it.personId == p.id }
                        val soon = mine.mapNotNull { it.expiryDate }.minOrNull()
                        Column(
                            Modifier.fadeInUp(60).pressClick { onPerson(p.id) }.clip(RoundedCornerShape(28.dp)).background(softBrush(FOLDER_COLORS[p.colorIdx % FOLDER_COLORS.size]))
                                .glass().padding(18.dp).heightIn(min = 130.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Icon(Icons.Filled.Folder, null, tint = Ink, modifier = Modifier.size(34.dp))
                            Spacer(Modifier.height(16.dp))
                            Column {
                                Text(p.name, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Ink)
                                Text("${mine.size} document${if (mine.size == 1) "" else "s"}", fontSize = 12.sp, color = Ink.copy(alpha = .7f))
                                if (soon != null) { Spacer(Modifier.height(6.dp)); ExpiryChip(soon) }
                            }
                        }
                    }
                    item {
                        Column(
                            Modifier.clip(RoundedCornerShape(28.dp)).background(WhiteBrush).clickable { addFolder = true }
                                .padding(18.dp).heightIn(min = 130.dp).fillMaxWidth(),
                            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(Icons.Filled.CreateNewFolder, null, modifier = Modifier.size(34.dp))
                            Text("New folder", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    if (addFolder) {
        var name by remember { mutableStateOf("") }
        EditorDialog("New folder", { addFolder = false }, name.isNotBlank(), {
            vm.save(Person(name = name.trim(), colorIdx = persons.size)); addFolder = false
        }) { Field("Name (e.g. Mother)", name) { name = it } }
    }
}

// ---------- One person's documents ----------
@Composable
fun PersonScreen(vm: AppViewModel, personId: Long, onBack: () -> Unit) {
    val persons by vm.persons.collectAsState()
    val docs by vm.docs.collectAsState()
    val person = persons.firstOrNull { it.id == personId }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Doc?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    if (person == null) { LaunchedEffect(Unit) { onBack() }; return }

    val list = docs.filter { it.personId == personId && (query.isBlank() || matches(it, person.name, query)) }

    Screen(person.name, onBack = onBack, actions = {
        IconButton({ renaming = true }) { Icon(Icons.Filled.DriveFileRenameOutline, "Rename folder") }
        IconButton({ confirmDelete = true }) { Icon(Icons.Filled.DeleteOutline, "Delete folder") }
    }) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            SearchBar(query, { query = it }, "Search in ${person.name}")
            Spacer(Modifier.height(8.dp))
            LazyColumn(contentPadding = PaddingValues(bottom = 100.dp)) {
                if (list.isEmpty()) item { Empty(if (query.isBlank()) "No documents yet — tap the + button below to add one" else "Nothing found") }
                items(list, key = { it.id }) { d ->
                    InfoBar(docIcon(d.type), d.type, d.number, d.notes.takeIf { it.isNotBlank() }, d.expiryDate, d.remindDays,
                        d.attachment != null, { openAttachment(ctx, d.attachment) }, onEdit = { editing = d })
                }
            }
        }
    }

    editing?.let { d -> DocEditor(d, onDismiss = { editing = null },
        onSave = { vm.save(it); editing = null },
        onDelete = if (d.id != 0L) ({ vm.delete(d); editing = null }) else null) }

    if (renaming) {
        var name by remember { mutableStateOf(person.name) }
        EditorDialog("Rename folder", { renaming = false }, name.isNotBlank(), { vm.save(person.copy(name = name.trim())); renaming = false }) {
            Field("Name", name) { name = it }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete \"${person.name}\"?") },
        text = { Text("This permanently deletes the folder and all ${docs.count { it.personId == personId }} documents in it.") },
        confirmButton = { TextButton({ vm.deletePerson(person); confirmDelete = false; onBack() }) { Text("Delete", color = Danger) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel", color = Ink) } },
    )
}

@Composable
fun DocEditor(initial: Doc, onDismiss: () -> Unit, onSave: (Doc) -> Unit, onDelete: (() -> Unit)?, persons: List<Person>? = null) {
    val ctx = LocalContext.current
    val isPreset = initial.type in DOC_TYPES
    var preset by remember { mutableStateOf(if (isPreset) initial.type else "Other") }
    var custom by remember { mutableStateOf(if (isPreset) "" else initial.type) }
    var number by remember { mutableStateOf(initial.number) }
    var issue by remember { mutableStateOf(initial.issueDate) }
    var expiry by remember { mutableStateOf(initial.expiryDate) }
    var remind by remember { mutableStateOf(initial.remindDays.toString()) }
    var notes by remember { mutableStateOf(initial.notes) }
    var attach by remember { mutableStateOf(initial.attachment) }
    var attachName by remember { mutableStateOf(initial.attachmentName) }
    var personId by remember { mutableStateOf(initial.personId) }

    val pick = rememberFilePicker { uri ->
        val name = runCatching {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
            }
        }.getOrNull() ?: "Attachment"
        runCatching { importAttachment(ctx, uri, name) }
            .onSuccess { attach = it; attachName = name }
            .onFailure { Toast.makeText(ctx, "Couldn't read that file", Toast.LENGTH_SHORT).show() }
    }
    val finalType = if (preset == "Other" && custom.isNotBlank()) custom.trim() else preset

    EditorDialog(
        if (initial.id == 0L) "Add document" else "Edit document", onDismiss, number.isNotBlank(),
        onSave = {
            onSave(initial.copy(personId = personId, type = finalType, number = number.trim(), issueDate = issue, expiryDate = expiry,
                remindDays = remind.toIntOrNull() ?: 30, notes = notes, attachment = attach, attachmentName = attachName))
        }, onDelete = onDelete,
    ) {
        if (persons != null) Dropdown("Folder", persons.firstOrNull { it.id == personId }?.name ?: "—", persons.map { it.name }) { n ->
            persons.firstOrNull { it.name == n }?.let { personId = it.id }
        }
        Dropdown("Document", preset, DOC_TYPES) { preset = it }
        if (preset == "Other") Field("Document name", custom) { custom = it }
        Field("Number", number, { number = it })
        DateField("Issue date", issue) { issue = it }
        DateField("Expiry date", expiry) { expiry = it }
        if (expiry != null) Field("Remind me (days before)", remind, { remind = it.filter(Char::isDigit) }, number = true, decimal = false)
        Field("Other info", notes, { notes = it }, lines = 2)
        OutlinedButton(onClick = pick, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.AttachFile, null); Spacer(Modifier.width(8.dp))
            Text(attachName ?: "Attach PDF / image", maxLines = 1, color = Ink)
        }
        if (attach != null) TextButton({ attach = null; attachName = null }) { Text("Remove attachment", color = Danger) }
    }
}

// ---------- All expiries ----------
@Composable
fun ExpiryScreen(vm: AppViewModel, onBack: () -> Unit) {
    val alerts by vm.alerts.collectAsState()
    val dated = alerts.filter { it.daysLeft != null }
    val serv = alerts.filter { it.kmLeft != null }
    Screen("Expiring soon", onBack = onBack) {
        LazyColumn(Modifier.padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 100.dp)) {
            if (dated.isEmpty() && serv.isEmpty()) item { Empty("Nothing to track yet. Add an expiry date to a document.") }
            fun group(title: String, items: List<Alert>) {
                if (items.isEmpty()) return
                item { SectionHeader(title) }
                item { WhiteCard { items.forEachIndexed { i, a -> if (i > 0) HorizontalDivider(color = Paper); AlertRow(a) } } }
            }
            group("Expired", dated.filter { it.daysLeft!! < 0 })
            group("Within 30 days", dated.filter { it.daysLeft!! in 0..30 })
            group("Within 90 days", dated.filter { it.daysLeft!! in 31..90 })
            group("Later", dated.filter { it.daysLeft!! > 90 })
            group("Vehicle servicing", serv)
        }
    }
}

/**
 * Opens the system file picker. Tries the modern document picker first and falls back to the classic
 * "get content" picker; if both fail it tells you why instead of crashing.
 */
@Composable
fun rememberFilePicker(onPicked: (Uri) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(onPicked) }
    val get = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { it?.let(onPicked) }
    return {
        runCatching { open.launch(arrayOf("*/*")) }
            .recoverCatching { get.launch("*/*") }
            .onFailure { Toast.makeText(ctx, "Couldn't open the file picker (${it.javaClass.simpleName}: ${it.message})", Toast.LENGTH_LONG).show() }
        Unit
    }
}
