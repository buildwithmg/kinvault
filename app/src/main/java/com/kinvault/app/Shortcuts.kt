package com.kinvault.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/**
 * Publishes a shortcut for each folder and vehicle so Assistant can resolve names such as "Open Wife's folder"
 * or "Open Patrol". (Requires androidx.core:core-google-shortcuts.)
 */
fun publishShortcuts(ctx: Context, persons: List<Person>, vehicles: List<Vehicle>) {
    fun make(id: String, label: String, uri: String, alias: String) = ShortcutInfoCompat.Builder(ctx, id)
        .setShortLabel(label).setLongLabel("Open $label")
        .setIcon(IconCompat.createWithResource(ctx, R.mipmap.ic_launcher))
        .setIntent(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setClass(ctx, MainActivity::class.java))
        .addCapabilityBinding("actions.intent.OPEN_APP_FEATURE", "feature", listOf(alias, label))
        .build()
    val list = persons.take(4).map { make("person_${it.id}", "${it.name} folder", "kinvault://person/${it.id}", "${it.name} documents") } +
        vehicles.take(4).map { make("vehicle_${it.id}", it.name, "kinvault://vehicle/${it.id}", it.name) }
    runCatching { ShortcutManagerCompat.setDynamicShortcuts(ctx, list) }
}
