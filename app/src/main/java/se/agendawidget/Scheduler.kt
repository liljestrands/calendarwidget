package se.agendawidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract

/**
 * Two kinds of updates:
 *  - a clock alarm for countdowns, progress bars and midnight (every minute only when needed)
 *  - a job that fires whenever the phone's calendar data changes (new or edited events after sync)
 */
object Scheduler {
    private const val JOB_ID = 172

    private fun tickIntent(c: Context) = PendingIntent.getBroadcast(
        c, 1,
        Intent(c, AgendaWidgetProvider::class.java).setAction(AgendaWidgetProvider.ACTION_TICK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun scheduleTick(c: Context) {
        val next = Agenda.build(c, big = false).nextRefresh
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        // RTC (not wakeup): never wakes the phone; a missed tick is delivered when the screen turns on.
        am.setWindow(AlarmManager.RTC, next, 10_000L, tickIntent(c))
    }

    private fun midnightIntent(c: Context) = PendingIntent.getBroadcast(
        c, 2,
        Intent(c, AgendaWidgetProvider::class.java).setAction(AgendaWidgetProvider.ACTION_TICK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** One wake-up a day, just after midnight, so the date never lags behind. */
    fun scheduleMidnight(c: Context) {
        val zone = java.time.ZoneId.systemDefault()
        val next = java.time.LocalDate.now(zone).plusDays(1).atStartOfDay(zone)
            .toInstant().toEpochMilli() + 2_000
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        am.setWindow(AlarmManager.RTC_WAKEUP, next, 60_000L, midnightIntent(c))
    }

    fun scheduleJob(c: Context) {
        val js = c.getSystemService(JobScheduler::class.java) ?: return
        if (js.getPendingJob(JOB_ID) != null) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(c, CalendarChangeJob::class.java))
            .addTriggerContentUri(
                JobInfo.TriggerContentUri(
                    CalendarContract.CONTENT_URI,
                    JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS
                )
            )
            .setTriggerContentUpdateDelay(1_500)
            .setTriggerContentMaxDelay(10_000)
            .build()
        js.schedule(job)
    }

    /** Clock alarm, midnight wake-up and calendar-change listener. */
    fun scheduleAll(c: Context) {
        scheduleTick(c)
        scheduleMidnight(c)
        scheduleJob(c)
    }

    fun cancel(c: Context) {
        c.getSystemService(AlarmManager::class.java)?.cancel(tickIntent(c))
        c.getSystemService(AlarmManager::class.java)?.cancel(midnightIntent(c))
        c.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
    }
}

class CalendarChangeJob : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        val ctx = applicationContext
        AgendaWidgetProvider.refreshAll(ctx, rescheduleJob = false)
        // Content-trigger jobs fire once; listen again after this one has finished.
        Handler(Looper.getMainLooper()).post {
            if (AgendaWidgetProvider.widgetIds(ctx).isNotEmpty()) Scheduler.scheduleJob(ctx)
        }
        return false
    }

    override fun onStopJob(params: JobParameters?) = false
}
