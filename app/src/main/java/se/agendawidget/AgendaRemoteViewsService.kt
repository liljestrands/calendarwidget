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
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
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
        setOnClickFillInIntent(
            R.id.header,
            Intent().setData(Uri.parse("content://com.android.calendar/time/${r.dayStart}"))
        )
    }

    private fun allDay(r: Row.AllDay) = RemoteViews(ctx.packageName, R.layout.item_allday).apply {
        fun fill(chip: Row.Chip, root: Int, bg: Int, dot: Int, text: Int) {
            setViewVisibility(root, View.VISIBLE)
            setInt(bg, "setColorFilter", chip.ev.color)
            setInt(bg, "setImageAlpha", 26)
            setInt(dot, "setColorFilter", chip.ev.color)
            setTextViewText(text, chip.text)
            setTextColor(text, Colors.mix(chip.ev.color, Color.WHITE, 0.75f))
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
        val soft = Colors.mix(c, Color.WHITE, 0.2f)
        val muted = Colors.mix(c, Color.rgb(140, 140, 140), 0.55f)
        setInt(R.id.card_bg, "setColorFilter", c)
        setInt(R.id.card_bg, "setImageAlpha", if (r.compact) 36 else 41)
        setInt(R.id.pill_bg, "setColorFilter", soft)
        setTextColor(R.id.pill, Colors.mix(c, Color.BLACK, 0.7f))
        setTextViewText(R.id.now_title, r.ev.title)
        setTextViewTextSize(R.id.now_title, android.util.TypedValue.COMPLEX_UNIT_SP, if (r.compact) 13f else 15f)
        // "20 min left" in the event's color, then "· since Mon 23:00" in grey
        val since = if (r.sinceText != null && !r.compact) "  ·  ${r.sinceText}" else ""
        val info = SpannableString(r.leftText + since)
        info.setSpan(ForegroundColorSpan(soft), 0, r.leftText.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (since.isNotEmpty()) {
            info.setSpan(ForegroundColorSpan(muted), r.leftText.length, info.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        setTextViewText(R.id.now_left, info)
        setTextColor(R.id.now_left, soft)

        if (r.location != null) {
            setViewVisibility(R.id.now_location, View.VISIBLE)
            setTextViewText(R.id.now_location, r.location)
            setTextColor(R.id.now_location, muted)
        } else setViewVisibility(R.id.now_location, View.GONE)

        if (r.compact) {
            setViewVisibility(R.id.now_ends, View.GONE)
        } else {
            setViewVisibility(R.id.now_ends, View.VISIBLE)
            setTextViewText(R.id.now_ends, r.endsText)
            setTextColor(R.id.now_ends, muted)
        }
        setImageViewBitmap(R.id.now_progress, progressBitmap(soft, r.progress))
        setOnClickFillInIntent(R.id.item, openEvent(r.ev))
    }

    private fun event(r: Row.Event) = RemoteViews(ctx.packageName, R.layout.item_event).apply {
        val c = r.ev.color
        setInt(R.id.bar, "setColorFilter", c)
        setInt(R.id.bar, "setImageAlpha", if (r.continuation) 130 else 255)
        setTextViewText(R.id.start, r.startText)
        setTextColor(R.id.start, if (r.continuation) 0x99BBBBBB.toInt() else 0xFFBBBBBB.toInt())
        if (r.endText != null) {
            setViewVisibility(R.id.end, View.VISIBLE)
            setTextViewText(R.id.end, r.endText)
        } else setViewVisibility(R.id.end, View.GONE)
        setTextViewText(R.id.ev_title, r.ev.title)
        setTextColor(R.id.ev_title, if (r.continuation) 0x99EEEEEE.toInt() else 0xFFEEEEEE.toInt())
        if (r.location != null) {
            setViewVisibility(R.id.ev_location, View.VISIBLE)
            setTextViewText(R.id.ev_location, r.location)
        } else setViewVisibility(R.id.ev_location, View.GONE)

        val cd = r.countdown
        if (cd != null) {
            setViewVisibility(R.id.countdown, View.VISIBLE)
            val text = SpannableString(cd)
            if (r.countdownBold) {
                text.setSpan(StyleSpan(Typeface.BOLD), 0, cd.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            setTextViewText(R.id.countdown, text)
            setTextViewTextSize(R.id.countdown, android.util.TypedValue.COMPLEX_UNIT_SP, if (r.countdownBold) 12f else 11f)
            setTextColor(R.id.countdown, Colors.mix(c, Color.WHITE, 0.2f))
        } else setViewVisibility(R.id.countdown, View.GONE)
        setOnClickFillInIntent(R.id.item, openEvent(r.ev))
    }

    private fun openEvent(e: Ev): Intent =
        Intent()
            .setData(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.eventId))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end)

    private fun progressBitmap(color: Int, progress: Float): Bitmap {
        val w = 600
        val h = 8
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Colors.withAlpha(color, 64)
        canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), h / 2f, h / 2f, p)
        p.color = color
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
}
