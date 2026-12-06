package se.agendawidget

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontStyle
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle

/** The agenda widget, drawn with Jetpack Glance. */
class AgendaWidget : GlanceAppWidget() {

    companion object {
        /** Bumped on every refresh so the widget redraws with fresh calendar data. */
        val STAMP = longPreferencesKey("stamp")
    }

    override val sizeMode = SizeMode.Exact
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { Content(context) }
    }

    @Composable
    private fun Content(c: Context) {
        currentState(STAMP) // re-runs this when a refresh bumps the stamp
        val size = LocalSize.current
        val big = size.height >= 220.dp
        val narrow = size.width < 200.dp
        val col = Colorizer(c)
        val opacity = Prefs.opacity(c)
        val bg = col.of { Colors.withAlpha(it.background, it.backgroundAlpha(opacity)) }
        val hasPermission = Agenda.hasPermission(c)
        val rows = if (hasPermission) Agenda.build(c, big = true).rows else emptyList()

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(bg)
                .cornerRadius(22.dp)
                .padding(start = 14.dp, top = 10.dp, end = 8.dp, bottom = 4.dp)
        ) {
            // Header: weekday, date line, + and refresh
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(modifier = GlanceModifier.defaultWeight().clickable(openToday(c))) {
                    Text(
                        Agenda.todayTitle(), maxLines = 1,
                        style = TextStyle(color = col.of { it.primary }, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                    )
                    Text(
                        Agenda.todaySubtitle(), maxLines = 1,
                        style = TextStyle(color = col.of { it.secondary }, fontSize = 14.sp)
                    )
                }
                Image(
                    provider = ImageProvider(R.drawable.ic_add),
                    contentDescription = "Ny händelse",
                    colorFilter = ColorFilter.tint(col.of { it.icon }),
                    modifier = GlanceModifier.size(32.dp).padding(7.dp).clickable(newEvent(c))
                )
                Image(
                    provider = ImageProvider(R.drawable.ic_refresh),
                    contentDescription = "Uppdatera",
                    colorFilter = ColorFilter.tint(col.of { it.icon }),
                    modifier = GlanceModifier.size(32.dp).padding(7.dp).clickable(actionRunCallback<RefreshAction>())
                )
            }

            if (rows.isEmpty()) {
                val msg = when {
                    !hasPermission -> "Tryck för att ge tillgång till kalendern"
                    Prefs.daysAhead(c) == 1 -> "Inget mer idag"
                    else -> "Inget i kalendern de närmaste ${Prefs.daysAhead(c)} dagarna"
                }
                Box(
                    modifier = GlanceModifier.fillMaxSize().clickable(openSettings(c)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(msg, style = TextStyle(color = col.of { it.secondary }, fontSize = 15.sp))
                }
            } else {
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(rows) { row ->
                        when (row) {
                            is AgendaRow.Header -> DayHeader(c, col, row)
                            is AgendaRow.AllDay -> AllDayRow(c, col, row)
                            is AgendaRow.Now -> NowCard(c, col, row, big, narrow)
                            is AgendaRow.Event -> EventRow(c, col, row, big)
                            AgendaRow.TodayDivider -> TodayDivider(col)
                            AgendaRow.NothingToday -> NothingToday(col)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun TodayDivider(col: Colorizer) {
        Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 7.dp, bottom = 1.dp, end = 4.dp)) {
            Box(GlanceModifier.fillMaxWidth().height(1.dp).background(col.of { it.divider })) {}
        }
    }

    @Composable
    private fun NothingToday(col: Colorizer) {
        Text(
            "Inget mer idag", maxLines = 1,
            style = TextStyle(color = col.of { it.quiet }, fontSize = 14.sp, fontStyle = FontStyle.Italic),
            modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp)
        )
    }

    @Composable
    private fun DayHeader(c: Context, col: Colorizer, r: AgendaRow.Header) {
        Text(
            r.text, maxLines = 1,
            style = TextStyle(color = col.of { it.secondary }, fontSize = 14.sp),
            modifier = GlanceModifier.fillMaxWidth().padding(top = 13.dp, bottom = 4.dp).clickable(openDay(c, r.dayStart))
        )
    }

    @Composable
    private fun AllDayRow(c: Context, col: Colorizer, r: AgendaRow.AllDay) {
        Row(modifier = GlanceModifier.fillMaxWidth().padding(end = 4.dp, bottom = 4.dp)) {
            r.chips.forEachIndexed { i, chip ->
                if (i > 0) Spacer(GlanceModifier.width(4.dp))
                val k = chip.ev.color
                Row(
                    modifier = GlanceModifier.defaultWeight()
                        .background(col.of { it.tintFill(k, strong = false) })
                        .cornerRadius(8.dp)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .clickable(openEvent(c, chip.ev)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        GlanceModifier.size(8.dp).background(col.of { it.bar(k) }).cornerRadius(4.dp)
                    ) {}
                    Spacer(GlanceModifier.width(7.dp))
                    Text(chip.text, maxLines = 2, style = TextStyle(color = col.of { it.chipText(k) }, fontSize = 14.sp))
                }
            }
        }
    }

    @Composable
    private fun NowCard(c: Context, col: Colorizer, r: AgendaRow.Now, big: Boolean, narrow: Boolean) {
        val k = r.ev.color
        Box(modifier = GlanceModifier.fillMaxWidth().padding(end = 4.dp, top = 3.dp, bottom = 3.dp)) {
            Column(
                modifier = GlanceModifier.fillMaxWidth()
                    .background(col.of { it.tintFill(k, strong = true) })
                    .cornerRadius(12.dp)
                    .padding(horizontal = 10.dp, vertical = 7.dp)
                    .clickable(openEvent(c, r.ev))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = GlanceModifier.background(col.of { it.pillBg(k) }).cornerRadius(10.dp)
                            .padding(horizontal = 7.dp, vertical = 1.dp)
                    ) {
                        Text("Nu", style = TextStyle(color = col.of { it.pillText(k) }, fontSize = 13.sp, fontWeight = FontWeight.Medium))
                    }
                    Spacer(GlanceModifier.width(7.dp))
                    Text(
                        r.ev.title, maxLines = 2,
                        style = TextStyle(
                            color = col.of { it.primary },
                            fontSize = if (r.compact) 15.sp else 17.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                }
                Row(modifier = GlanceModifier.padding(top = 2.dp)) {
                    Text(r.leftText, maxLines = 1, style = TextStyle(color = col.of { it.accent(k) }, fontSize = 14.sp))
                    if (r.sinceText != null && !r.compact) {
                        Text("  ·  ${r.sinceText}", maxLines = 1, style = TextStyle(color = col.of { it.muted(k) }, fontSize = 14.sp))
                    }
                }
                if (big && r.location != null) {
                    Text(r.location, maxLines = 1, style = TextStyle(color = col.of { it.muted(k) }, fontSize = 13.sp))
                }
                Row(modifier = GlanceModifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    LinearProgressIndicator(
                        progress = r.progress,
                        modifier = GlanceModifier.defaultWeight().height(3.dp),
                        color = col.of { it.accent(k) },
                        backgroundColor = col.of { Colors.withAlpha(it.accent(k), 64) }
                    )
                    if (!r.compact) {
                        Spacer(GlanceModifier.width(7.dp))
                        Text(
                            if (narrow) r.endsText.removePrefix("slutar ") else r.endsText, maxLines = 1,
                            style = TextStyle(color = col.of { it.muted(k) }, fontSize = 13.sp)
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun EventRow(c: Context, col: Colorizer, r: AgendaRow.Event, big: Boolean) {
        val k = r.ev.color
        val cont = r.continuation
        Row(modifier = GlanceModifier.fillMaxWidth().padding(top = 5.dp, bottom = 5.dp, end = 4.dp).clickable(openEvent(c, r.ev))) {
            Box(
                GlanceModifier.width(4.dp).fillMaxHeight()
                    .background(col.of { if (cont) Colors.withAlpha(it.bar(k), 130) else it.bar(k) })
                    .cornerRadius(2.dp)
            ) {}
            Spacer(GlanceModifier.width(9.dp))
            Column(modifier = GlanceModifier.width(50.dp)) {
                Text(
                    r.startText, maxLines = 1,
                    style = TextStyle(color = col.of { if (cont) it.dim(it.time) else it.time }, fontSize = 14.sp)
                )
                if (r.endText != null) {
                    Text(r.endText, maxLines = 1, style = TextStyle(color = col.of { it.endTime }, fontSize = 13.sp))
                }
            }
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    r.ev.title, maxLines = 2,
                    style = TextStyle(color = col.of { if (cont) it.dim(it.primary) else it.primary }, fontSize = 15.sp)
                )
                val cd = r.countdown
                if (cd != null) {
                    Text(
                        cd, maxLines = 1,
                        style = TextStyle(
                            color = col.of { it.accent(k) },
                            fontSize = if (r.countdownBold) 14.sp else 13.sp,
                            fontWeight = if (r.countdownBold) FontWeight.Bold else FontWeight.Normal
                        )
                    )
                }
                if (big && r.location != null) {
                    Text(r.location, maxLines = 1, style = TextStyle(color = col.of { it.location }, fontSize = 13.sp))
                }
            }
        }
    }

    // ---- Taps (explicit intents to our own activities) ----

    private fun openEvent(c: Context, e: Ev): Action = actionStartActivity(
        Intent(c, OpenActivity::class.java)
            .setData(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.eventId))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end)
    )

    private fun openDay(c: Context, dayStart: Long): Action = actionStartActivity(
        Intent(c, OpenActivity::class.java).setData(Uri.parse("content://com.android.calendar/time/$dayStart"))
    )

    private fun openToday(c: Context): Action =
        actionStartActivity(Intent(c, OpenActivity::class.java).setAction(OpenActivity.ACTION_TODAY))

    private fun newEvent(c: Context): Action =
        actionStartActivity(Intent(c, OpenActivity::class.java).setAction(OpenActivity.ACTION_NEW_EVENT))

    private fun openSettings(c: Context): Action =
        actionStartActivity(Intent(c, SettingsActivity::class.java))
}

/** The refresh button. */
class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Refresher.refreshNow(context)
    }
}
