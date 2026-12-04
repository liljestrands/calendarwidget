package se.agendawidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CalendarContract
import android.widget.RemoteViews

/** Ready-made rounded backgrounds in #0F1626, one per 5% opacity step (res/drawable/bg_op_*.xml). */
object Background {
    fun resId(c: Context): Int {
        val v = ((Prefs.opacity(c) + 2) / 5 * 5).coerceIn(30, 100)
        return c.resources.getIdentifier("bg_op_$v", "drawable", c.packageName)
            .takeIf { it != 0 } ?: R.drawable.bg_op_100
    }
}

class AgendaWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_REFRESH = "se.agendawidget.REFRESH"
        const val ACTION_TICK = "se.agendawidget.TICK"

        fun widgetIds(c: Context): IntArray =
            AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, AgendaWidgetProvider::class.java))

        /** Redraws every agenda widget and plans the next redraw. */
        fun refreshAll(c: Context, rescheduleJob: Boolean = true) {
            val mgr = AppWidgetManager.getInstance(c)
            val ids = widgetIds(c)
            if (ids.isEmpty()) {
                Scheduler.cancel(c)
                return
            }
            for (id in ids) updateWidget(c, mgr, id)
            @Suppress("DEPRECATION")
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.list)
            Scheduler.scheduleTick(c)
            Scheduler.scheduleMidnight(c)
            if (rescheduleJob) Scheduler.scheduleJob(c)
        }

        /** Redraws only the header, if the day has changed since it was drawn. */
        fun fixHeaderIfStale(c: Context) {
            val today = java.time.LocalDate.now().toString()
            if (Prefs.titleDate(c) == today) return
            Prefs.setTitleDate(c, today)
            val mgr = AppWidgetManager.getInstance(c)
            for (id in widgetIds(c)) {
                val v = RemoteViews(c.packageName, R.layout.widget_root)
                v.setTextViewText(R.id.title, Agenda.todayTitle())
                v.setTextViewText(R.id.subtitle, Agenda.todaySubtitle())
                mgr.partiallyUpdateAppWidget(id, v)
            }
        }

        private fun immutable() = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        @Suppress("DEPRECATION")
        fun updateWidget(c: Context, mgr: AppWidgetManager, id: Int) {
            val v = RemoteViews(c.packageName, R.layout.widget_root)

            v.setTextViewText(R.id.title, Agenda.todayTitle())
            v.setTextViewText(R.id.subtitle, Agenda.todaySubtitle())
            Prefs.setTitleDate(c, java.time.LocalDate.now().toString())
            // Small ready-made background with the opacity built in (no big bitmaps in updates)
            v.setInt(R.id.bg, "setColorFilter", 0)
            v.setInt(R.id.bg, "setImageAlpha", 255)
            v.setImageViewResource(R.id.bg, Background.resId(c))

            // List of rows, one adapter per widget
            val svc = Intent(c, AgendaRemoteViewsService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            svc.data = Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME))
            v.setRemoteAdapter(R.id.list, svc)
            v.setEmptyView(R.id.list, R.id.empty)

            val settingsPi = PendingIntent.getActivity(
                c, 10_000 + id,
                Intent(c, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                immutable()
            )
            if (Agenda.hasPermission(c)) {
                val n = Prefs.daysAhead(c)
                v.setTextViewText(R.id.empty, if (n == 1) "Nothing more today" else "No events in the next $n days")
            } else {
                v.setTextViewText(R.id.empty, "Tap to allow calendar access")
            }
            v.setOnClickPendingIntent(R.id.empty, settingsPi)

            // Row taps go through OpenActivity (explicit, so the template may be mutable)
            val tplFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            v.setPendingIntentTemplate(
                R.id.list,
                PendingIntent.getActivity(c, 20_000 + id, Intent(c, OpenActivity::class.java), tplFlags)
            )

            // Title opens today in the calendar
            val todayIntent = Intent(c, OpenActivity::class.java).setAction(OpenActivity.ACTION_TODAY)
            v.setOnClickPendingIntent(R.id.title_box, PendingIntent.getActivity(c, 30_000 + id, todayIntent, immutable()))

            val insert = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            v.setOnClickPendingIntent(R.id.add, PendingIntent.getActivity(c, 40_000 + id, insert, immutable()))

            val refresh = Intent(c, AgendaWidgetProvider::class.java).setAction(ACTION_REFRESH)
            v.setOnClickPendingIntent(R.id.refresh, PendingIntent.getBroadcast(c, 50_000 + id, refresh, immutable()))

            mgr.updateAppWidget(id, v)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_REFRESH, ACTION_TICK,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED, Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> refreshAll(context)
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        refreshAll(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, mgr: AppWidgetManager, id: Int, newOptions: Bundle) {
        updateWidget(context, mgr, id)
        @Suppress("DEPRECATION")
        mgr.notifyAppWidgetViewDataChanged(id, R.id.list)
    }

    override fun onEnabled(context: Context) {
        Scheduler.scheduleJob(context)
    }

    override fun onDisabled(context: Context) {
        Scheduler.cancel(context)
    }
}
