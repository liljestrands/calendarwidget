package se.agendawidget

import android.appwidget.AppWidgetManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.provider.CalendarContract
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService

class AgendaRemoteViewsService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        Factory(
            applicationContext,
            intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        )
}

private class Factory(private val ctx: Context, private val widgetId: Int) :
    RemoteViewsService.RemoteViewsFactory {

    private var rows: List<Row> = emptyList()

    override fun onCreate() {}
    override fun onDestroy() {}

    override fun onDataSetChanged() {
        val opts = AppWidgetManager.getInstance(ctx).getAppWidgetOptions(widgetId)
        val maxH = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
        rows = Agenda.build(ctx, big = maxH >= 220).rows
        AgendaWidgetProvider.fixHeaderIfStale(ctx)
    }

    override fun getCount() = rows.size
    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount() = 4
    override fun getItemId(position: Int) = position.toLong()
    override fun hasStableIds() = false

    override fun getViewAt(position: Int): RemoteViews {
        val row = rows.getOrNull(position)
            ?: return RemoteViews(ctx.packageName, R.layout.item_header)
        return when (row) {
            is Row.Header -> header(row)
            is Row.AllDay -> allDay(row)
            is Row.Now -> nowCard(row)
            is Row.Event -> event(row)
        }
    }

    private fun header(r: Row.Header) = RemoteViews(ctx.packageName, R.layout.item_header).apply {
        setTextViewText(R.id.header, r.text)
        Theme.text(this, ctx, R.id.header) { it.secondary }
        setOnClickFillInIntent(
            R.id.header,
            Intent().setData(Uri.parse("content://com.android.calendar/time/${r.dayStart}"))
        )
    }

    private fun allDay(r: Row.AllDay) = RemoteViews(ctx.packageName, R.layout.item_allday).apply {
        fun fill(chip: Row.Chip, root: Int, bg: Int, dot: Int, text: Int) {
            val c = chip.ev.color
            setViewVisibility(root, View.VISIBLE)
            Theme.tint(this, ctx, bg) { it.bar(c) }
            setInt(bg, "setImageAlpha", 28)
            Theme.tint(this, ctx, dot) { it.bar(c) }
            setTextViewText(text, chip.text)
            Theme.text(this, ctx, text) { it.chipText(c) }
            setOnClickFillInIntent(root, openEvent(chip.ev))
        }
        fill(r.chips[0], R.id.chip1, R.id.chip1_bg, R.id.chip1_dot, R.id.chip1_text)
        val second = r.chips.getOrNull(1)
        if (second != null) {
            fill(second, R.id.chip2, R.id.chip2_bg, R.id.chip2_dot, R.id.chip2_text)
        } else {
            setViewVisibility(R.id.chip2, View.GONE)
        }
    }

    private fun nowCard(r: Row.Now) = RemoteViews(ctx.packageName, R.layout.item_now).apply {
        val c = r.ev.color
        Theme.tint(this, ctx, R.id.card_bg) { it.bar(c) }
        setInt(R.id.card_bg, "setImageAlpha", if (r.compact) 36 else 41)
        Theme.tint(this, ctx, R.id.pill_bg) { it.pillBg(c) }
        Theme.text(this, ctx, R.id.pill) { it.pillText(c) }
        setTextViewText(R.id.now_title, r.ev.title)
        Theme.text(this, ctx, R.id.now_title) { it.primary }
        setTextViewTextSize(R.id.now_title, TypedValue.COMPLEX_UNIT_SP, if (r.compact) 13f else 15f)

        // "20 min left" in the event's color, then "· since Mon 23:00" in grey
        setTextViewText(R.id.now_left, r.leftText)
        Theme.text(this, ctx, R.id.now_left) { it.accent(c) }
        if (r.sinceText != null && !r.compact) {
            setViewVisibility(R.id.now_since, View.VISIBLE)
            setTextViewText(R.id.now_since, "  ·  ${r.sinceText}")
            Theme.text(this, ctx, R.id.now_since) { it.muted(c) }
        } else setViewVisibility(R.id.now_since, View.GONE)

        if (r.location != null) {
            setViewVisibility(R.id.now_location, View.VISIBLE)
            setTextViewText(R.id.now_location, r.location)
            Theme.text(this, ctx, R.id.now_location) { it.muted(c) }
        } else setViewVisibility(R.id.now_location, View.GONE)

        if (r.compact) {
            setViewVisibility(R.id.now_ends, View.GONE)
        } else {
            setViewVisibility(R.id.now_ends, View.VISIBLE)
            setTextViewText(R.id.now_ends, r.endsText)
            Theme.text(this, ctx, R.id.now_ends) { it.muted(c) }
        }
        // White bar, colored by tint so it can follow light/dark
        setImageViewBitmap(R.id.now_progress, progressBitmap(r.progress))
        Theme.tint(this, ctx, R.id.now_progress) { it.accent(c) }
        setOnClickFillInIntent(R.id.item, openEvent(r.ev))
    }

    private fun event(r: Row.Event) = RemoteViews(ctx.packageName, R.layout.item_event).apply {
        val c = r.ev.color
        val cont = r.continuation
        Theme.tint(this, ctx, R.id.bar) { it.bar(c) }
        setInt(R.id.bar, "setImageAlpha", if (cont) 130 else 255)
        setTextViewText(R.id.start, r.startText)
        Theme.text(this, ctx, R.id.start) { if (cont) it.dim(it.time) else it.time }
        if (r.endText != null) {
            setViewVisibility(R.id.end, View.VISIBLE)
            setTextViewText(R.id.end, r.endText)
            Theme.text(this, ctx, R.id.end) { it.endTime }
        } else setViewVisibility(R.id.end, View.GONE)
        setTextViewText(R.id.ev_title, r.ev.title)
        Theme.text(this, ctx, R.id.ev_title) { if (cont) it.dim(it.primary) else it.primary }
        if (r.location != null) {
            setViewVisibility(R.id.ev_location, View.VISIBLE)
            setTextViewText(R.id.ev_location, r.location)
            Theme.text(this, ctx, R.id.ev_location) { it.location }
        } else setViewVisibility(R.id.ev_location, View.GONE)

        val cd = r.countdown
        if (cd != null) {
            setViewVisibility(R.id.countdown, View.VISIBLE)
            val text = SpannableString(cd)
            if (r.countdownBold) {
                text.setSpan(StyleSpan(Typeface.BOLD), 0, cd.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            setTextViewText(R.id.countdown, text)
            setTextViewTextSize(R.id.countdown, TypedValue.COMPLEX_UNIT_SP, if (r.countdownBold) 12f else 11f)
            Theme.text(this, ctx, R.id.countdown) { it.accent(c) }
        } else setViewVisibility(R.id.countdown, View.GONE)
        setOnClickFillInIntent(R.id.item, openEvent(r.ev))
    }

    private fun openEvent(e: Ev): Intent =
        Intent()
            .setData(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.eventId))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end)

    /** Progress bar in white (faint track, solid fill); the theme tint colors it. */
    private fun progressBitmap(progress: Float): Bitmap {
        val w = 600
        val h = 8
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Colors.withAlpha(Color.WHITE, 64)
        canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), h / 2f, h / 2f, p)
        p.color = Color.WHITE
        val fw = (w * progress).coerceAtLeast(h.toFloat())
        canvas.drawRoundRect(RectF(0f, 0f, fw, h.toFloat()), h / 2f, h / 2f, p)
        return bmp
    }
}

object Colors {
    fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(x: Int, y: Int) = (x + (y - x) * t).toInt().coerceIn(0, 255)
        return Color.rgb(
            ch(Color.red(a), Color.red(b)),
            ch(Color.green(a), Color.green(b)),
            ch(Color.blue(a), Color.blue(b)),
        )
    }

    fun withAlpha(c: Int, alpha: Int) = (c and 0x00FFFFFF) or (alpha shl 24)

    /** Perceived brightness, 0 (black) to 1 (white). */
    fun lum(c: Int) = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0

    /** Darken step by step until the color is no brighter than [max]. */
    fun darkenTo(c: Int, max: Double): Int {
        var x = c
        var i = 0
        while (lum(x) > max && i++ < 20) x = mix(x, Color.BLACK, 0.12f)
        return x
    }

    /** Lighten step by step until the color is at least as bright as [min]. */
    fun lightenTo(c: Int, min: Double): Int {
        var x = c
        var i = 0
        while (lum(x) < min && i++ < 20) x = mix(x, Color.WHITE, 0.12f)
        return x
    }
}
