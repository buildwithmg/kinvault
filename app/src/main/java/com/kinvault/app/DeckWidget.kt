package com.kinvault.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Launcher widget showing the same non-sensitive deck cards as the Home screen. Tap the card to flip to the next one;
 * tap "Open" to go to the app. Like the deck, it never shows balances, amounts or ID numbers.
 */
class DeckWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = render(context, ids, goAsync())

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_NEXT) {
            val p = context.getSharedPreferences("widget", Context.MODE_PRIVATE)
            p.edit().putInt("idx", p.getInt("idx", 0) + 1).apply()
            val mgr = AppWidgetManager.getInstance(context)
            render(context, mgr.getAppWidgetIds(ComponentName(context, DeckWidget::class.java)), goAsync())
        } else super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_NEXT = "com.kinvault.app.WIDGET_NEXT"

        /** Redraw all placed widgets, e.g. after the data or the deck layout changed. */
        fun refreshAll(ctx: Context) {
            val ids = AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, DeckWidget::class.java))
            if (ids.isNotEmpty()) render(ctx.applicationContext, ids, null)
        }

        private fun render(ctx: Context, ids: IntArray, pending: android.content.BroadcastReceiver.PendingResult?) {
            CoroutineScope(Dispatchers.IO).launch {
                try {
                  runCatching {
                    val dao = AppDb.get(ctx).dao()
                    val alerts = KinService(ctx).alerts()
                    val all = buildDeck(alerts, dao.docsNow().size, dao.personsNow().size, dao.vehiclesNow(), dao.fuelNow())
                    val off = DeckPrefs.off(ctx)
                    val cards = DeckPrefs.order(ctx).filter { it !in off }.mapNotNull { all[it] }
                    val idx = ctx.getSharedPreferences("widget", Context.MODE_PRIVATE).getInt("idx", 0)
                    val mgr = AppWidgetManager.getInstance(ctx)
                    ids.forEach { mgr.updateAppWidget(it, views(ctx, cards, idx)) }
                  }
                } finally { pending?.finish() }
            }
        }

        private fun views(ctx: Context, cards: List<DeckCard>, idx: Int): RemoteViews {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_deck)
            val next = PendingIntent.getBroadcast(
                ctx, 0, Intent(ctx, DeckWidget::class.java).setAction(ACTION_NEXT), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val open = PendingIntent.getActivity(
                ctx, 1, Intent(Intent.ACTION_VIEW, Uri.parse("kinvault://home")).setClass(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            rv.setOnClickPendingIntent(R.id.w_root, next)
            rv.setOnClickPendingIntent(R.id.w_open, open)
            if (cards.isEmpty()) {
                rv.setTextViewText(R.id.w_title, "Kinvault"); rv.setTextViewText(R.id.w_big, "No cards")
                rv.setTextViewText(R.id.w_sub, "Choose cards with Edit deck in the app"); rv.setTextViewText(R.id.w_dots, "")
                return rv
            }
            val c = cards[idx.mod(cards.size)]
            val (bg, fg, accent) = when {
                c.tint != null -> Triple(R.drawable.widget_bg_butter, Color.parseColor("#111312"), Color.parseColor("#111312"))
                c.dark -> Triple(R.drawable.widget_bg_ink, Color.WHITE, Color.parseColor("#C6F04A"))
                else -> Triple(R.drawable.widget_bg_lime, Color.parseColor("#111312"), Color.parseColor("#111312"))
            }
            rv.setInt(R.id.w_root, "setBackgroundResource", bg)
            rv.setTextViewText(R.id.w_title, c.title)
            rv.setTextViewText(R.id.w_big, if (c.ring != null) "${c.big} / 10" else c.big)
            rv.setTextViewText(R.id.w_sub, c.sub)
            rv.setTextViewText(R.id.w_dots, cards.indices.joinToString(" ") { if (it == idx.mod(cards.size)) "●" else "○" })
            listOf(R.id.w_big).forEach { rv.setTextColor(it, fg) }
            rv.setTextColor(R.id.w_sub, (fg and 0x00FFFFFF) or 0xBF000000.toInt())
            rv.setTextColor(R.id.w_dots, (fg and 0x00FFFFFF) or 0x80000000.toInt())
            rv.setTextColor(R.id.w_title, accent); rv.setTextColor(R.id.w_open, accent)
            return rv
        }
    }
}
