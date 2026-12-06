package se.agendawidget

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil

data class Ev(
    val eventId: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val color: Int,
    val location: String?,
)

sealed class AgendaRow {
    data class Header(val text: String, val dayStart: Long) : AgendaRow()

    /** Thin line between today and the following days. */
    object TodayDivider : AgendaRow()

    /** Shown when today has nothing left but later days do. */
    object NothingToday : AgendaRow()

    data class Chip(val ev: Ev, val text: String)
    data class AllDay(val chips: List<Chip>) : AgendaRow()

    data class Now(
        val ev: Ev,
        val compact: Boolean,
        val location: String?,
        val leftText: String,
        val sinceText: String?,
        val endsText: String,
        val progress: Float,
    ) : AgendaRow()

    data class Event(
        val ev: Ev,
        val startText: String,
        val endText: String?,
        val continuation: Boolean,
        val location: String?,
        var countdown: String? = null,
        var countdownBold: Boolean = false,
    ) : AgendaRow()
}

data class AgendaResult(val rows: List<AgendaRow>, val nextRefresh: Long)

object Agenda {
    const val MIN = 60_000L
    const val HOUR = 60 * MIN

    /** Countdowns show minutes when an event starts within this time. */
    private const val MINUTES_WINDOW = 3 * HOUR

    // Swedish dates (mammas version)
    private val SV = Locale.forLanguageTag("sv-SE")
    private val dayShortFmt = DateTimeFormatter.ofPattern("EEE", SV)

    private fun cap(s: String) = s.replaceFirstChar { it.titlecase(SV) }

    /** "måndag 7 dec" */
    private fun dayLabel(d: LocalDate) =
        d.format(DateTimeFormatter.ofPattern("EEEE d", SV)) + " " +
            d.format(DateTimeFormatter.ofPattern("MMM", SV)).removeSuffix(".")

    fun hasPermission(c: Context) =
        c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Header line 1: the weekday in full, e.g. "Thursday". */
    fun todayTitle(): String = cap(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE", SV)))

    /** Header line 2, e.g. "Today · 3 Dec". */
    fun todaySubtitle(): String = "Idag · " + LocalDate.now().format(DateTimeFormatter.ofPattern("d MMMM", SV))

    private fun timeFmt(c: Context): DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", SV)

    private fun loadInstances(c: Context, from: Long, to: Long): List<Ev> {
        val selected = Prefs.selectedCalendars(c)
        val hideDeclined = Prefs.hideDeclined(c)
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS,
            CalendarContract.Instances.STATUS,
            CalendarContract.Instances.VISIBLE,
        )
        val out = ArrayList<Ev>()
        val cursor = try {
            CalendarContract.Instances.query(c.contentResolver, projection, from, to)
        } catch (e: SecurityException) {
            null
        } ?: return out
        cursor.use { cur ->
            while (cur.moveToNext()) {
                val calId = cur.getLong(6)
                val visible = cur.getInt(10) == 1
                if (selected == null) {
                    if (!visible) continue
                } else if (calId !in selected) continue
                if (cur.getInt(9) == CalendarContract.Events.STATUS_CANCELED) continue
                if (hideDeclined &&
                    cur.getInt(8) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED
                ) continue
                out += Ev(
                    eventId = cur.getLong(0),
                    title = cur.getString(1)?.takeIf { it.isNotBlank() } ?: "(Ingen titel)",
                    begin = cur.getLong(2),
                    end = cur.getLong(3),
                    allDay = cur.getInt(4) == 1,
                    color = cur.getInt(5) or 0xFF000000.toInt(),
                    location = cur.getString(7)?.trim()?.takeIf { it.isNotEmpty() },
                )
            }
        }
        return out
    }

    fun build(c: Context, big: Boolean, now: Long = System.currentTimeMillis()): AgendaResult {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val days = Prefs.daysAhead(c)
        val showEnd = Prefs.showEndTimes(c)
        val tf = timeFmt(c)
        fun startOf(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
        fun localDate(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        fun time(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(tf)
        fun dayShort(d: LocalDate) = d.format(dayShortFmt).removeSuffix(".")

        val todayStart = startOf(today)
        val nextMidnight = startOf(today.plusDays(1))
        if (!hasPermission(c)) return AgendaResult(emptyList(), nextMidnight)

        // Query a day extra on each side: all-day events are stored in UTC.
        val all = loadInstances(c, todayStart - 24 * HOUR, startOf(today.plusDays(days.toLong())) + 24 * HOUR)
        val allDay = all.filter { it.allDay }
        val timed = all.filter { !it.allDay }

        val rows = ArrayList<AgendaRow>()
        val nowEvents = ArrayList<Ev>()
        var dividerAdded = false

        for (i in 0 until days) {
            val date = today.plusDays(i.toLong())
            val ds = startOf(date)
            val de = startOf(date.plusDays(1))

            // All-day chips
            val chips = allDay.mapNotNull { e ->
                val s = Instant.ofEpochMilli(e.begin).atZone(ZoneOffset.UTC).toLocalDate()
                var en = Instant.ofEpochMilli(e.end).atZone(ZoneOffset.UTC).toLocalDate()
                if (!en.isAfter(s)) en = s.plusDays(1)
                if (date.isBefore(s) || !date.isBefore(en)) return@mapNotNull null
                val span = (en.toEpochDay() - s.toEpochDay()).toInt()
                val text = if (span > 1) {
                    "${e.title}, dag ${date.toEpochDay() - s.toEpochDay() + 1} av $span"
                } else e.title
                AgendaRow.Chip(e, text)
            }.sortedBy { it.text.lowercase() }

            val overlapping = timed.filter { e ->
                if (e.begin == e.end) e.begin in ds until de else e.begin < de && e.end > ds
            }.filter { e ->
                i > 0 || (if (e.begin == e.end) e.begin >= now else e.end > now)
            }
            val nowList = if (i == 0) overlapping.filter { it.begin <= now && now < it.end } else emptyList()
            val rest = overlapping - nowList.toSet()
            val cont = rest.filter { it.begin < ds }.sortedBy { it.end }
            val regular = rest.filter { it.begin >= ds }.sortedWith(compareBy({ it.begin }, { it.end }))

            if (chips.isEmpty() && nowList.isEmpty() && cont.isEmpty() && regular.isEmpty()) continue

            if (i > 0 && !dividerAdded) {
                // Keep today apart from the following days
                if (rows.isEmpty()) rows += AgendaRow.NothingToday
                rows += AgendaRow.TodayDivider
                dividerAdded = true
            }
            if (i > 0) rows += AgendaRow.Header(dayHeader(today, date), ds)

            // Pair short chips two per row
            var k = 0
            while (k < chips.size) {
                val a = chips[k]
                val b = chips.getOrNull(k + 1)
                if (false && b != null) { // mammas version: one all-day item per row
                    rows += AgendaRow.AllDay(listOf(a, b)); k += 2
                } else {
                    rows += AgendaRow.AllDay(listOf(a)); k += 1
                }
            }

            val compact = nowList.size >= 2
            for (e in nowList) {
                nowEvents += e
                val endDate = localDate(e.end - 1)
                rows += AgendaRow.Now(
                    ev = e,
                    compact = compact,
                    location = if (!compact) e.location else null,
                    leftText = leftText(e.end - now),
                    sinceText = if (e.begin < todayStart) {
                        "sedan ${dayShort(localDate(e.begin))} ${time(e.begin)}"
                    } else null,
                    endsText = if (endDate == today) "slutar ${time(e.end)}"
                    else "slutar ${dayShort(endDate)} ${time(e.end)}",
                    progress = ((now - e.begin).toFloat() / (e.end - e.begin)).coerceIn(0f, 1f),
                )
            }

            fun endText(e: Ev, always: Boolean): String? {
                if (e.begin == e.end || (!showEnd && !always)) return null
                val endDate = localDate(e.end - 1)
                return if (endDate.isAfter(date)) "→ ${dayShort(endDate)}" else time(e.end)
            }
            for (e in cont) {
                rows += AgendaRow.Event(e, "← ${dayShort(localDate(e.begin))}", endText(e, true), true,
                    if (big) e.location else null)
            }
            for (e in regular) {
                rows += AgendaRow.Event(e, time(e.begin), endText(e, false), false,
                    if (big) e.location else null)
            }
        }

        // Countdown on the next event that hasn't started yet
        val next = rows.asSequence().filterIsInstance<AgendaRow.Event>()
            .filter { !it.continuation && it.ev.begin > now }
            .minByOrNull { it.ev.begin }
        if (next != null && next.ev.begin - now < 24 * HOUR) {
            next.countdown = inText(next.ev.begin - now)
            next.countdownBold = next.ev.begin - now < HOUR
        }

        // When to redraw next: every minute while something is running or starts soon
        val nextBegin = next?.ev?.begin
        val needMinute = nowEvents.isNotEmpty() || (nextBegin != null && nextBegin - now < MINUTES_WINDOW)
        val nextRefresh = if (needMinute) {
            (now / MIN + 1) * MIN + 500
        } else {
            var t = minOf(nextMidnight, now + 15 * MIN)
            if (nextBegin != null) t = minOf(t, nextBegin - MINUTES_WINDOW)
            maxOf(t, now + MIN)
        }
        return AgendaResult(rows, nextRefresh)
    }

    private fun dayHeader(today: LocalDate, date: LocalDate): String {
        val diff = date.toEpochDay() - today.toEpochDay()
        val label = dayLabel(date)
        // Weeks start on Monday: "next week" is from the coming Monday to the Sunday after it.
        val nextMonday = today.with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.MONDAY))
        return when {
            diff == 1L -> "Imorgon · $label"
            !date.isBefore(nextMonday.plusWeeks(1)) -> "${cap(label)} · om 2 veckor"
            !date.isBefore(nextMonday) -> "${cap(label)} · nästa vecka"
            else -> cap(label)
        }
    }

    private fun minutesCeil(ms: Long) = ceil(ms / MIN.toDouble()).toLong().coerceAtLeast(1)

    private fun hm(m: Long): String {
        val h = m / 60
        val r = m % 60
        return if (r == 0L) "$h tim" else "$h tim $r min"
    }

    fun inText(ms: Long): String {
        val m = minutesCeil(ms)
        return when {
            m < 60 -> "om $m min"
            m < 180 -> "om ${hm(m)}"
            else -> "om ${(m + 30) / 60} tim"
        }
    }

    fun leftText(ms: Long): String {
        val m = minutesCeil(ms)
        return when {
            m < 60 -> "$m min kvar"
            m < 180 -> "${hm(m)} kvar"
            m < 48 * 60 -> "${(m + 30) / 60} tim kvar"
            else -> "${(m + 720) / 1440} dagar kvar"
        }
    }
}
