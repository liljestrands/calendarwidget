package se.agendawidget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.state.updateAppWidgetState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The widget's receiver (same class name as before, so widgets already on the home screen keep working).
 * Glance draws the widget; this just triggers refreshes.
 */
class AgendaWidgetProvider : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = AgendaWidget()

    companion object {
        const val ACTION_REFRESH = "se.agendawidget.REFRESH"
        const val ACTION_TICK = "se.agendawidget.TICK"

        fun widgetIds(c: Context): IntArray =
            AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, AgendaWidgetProvider::class.java))

        /** Redraws every agenda widget and plans the next redraw (fire and forget). */
        fun refreshAll(c: Context, rescheduleJob: Boolean = true) {
            Refresher.refreshAll(c.applicationContext, rescheduleJob)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_REFRESH, ACTION_TICK,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED, Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val pending = goAsync()
                Refresher.scope.launch {
                    try {
                        Refresher.refreshNow(context.applicationContext)
                    } finally {
                        pending.finish()
                    }
                }
            }
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        Scheduler.scheduleAll(context)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Scheduler.scheduleAll(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        Scheduler.cancel(context)
    }
}

object Refresher {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun refreshAll(c: Context, rescheduleJob: Boolean = true) {
        scope.launch { refreshNow(c, rescheduleJob) }
    }

    /** Bumps every widget's stamp so Glance redraws it with fresh data, then plans the next redraw. */
    suspend fun refreshNow(c: Context, rescheduleJob: Boolean = true) {
        val widget = AgendaWidget()
        val ids = GlanceAppWidgetManager(c).getGlanceIds(AgendaWidget::class.java)
        if (ids.isEmpty()) {
            Scheduler.cancel(c)
            return
        }
        val stamp = System.currentTimeMillis()
        for (id in ids) {
            updateAppWidgetState(c, id) { it[AgendaWidget.STAMP] = stamp }
            widget.update(c, id)
        }
        Scheduler.scheduleTick(c)
        Scheduler.scheduleMidnight(c)
        if (rescheduleJob) Scheduler.scheduleJob(c)
    }
}
