package se.agendawidget

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsetsController
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * Settings, styled like the widget: same navy or pale background, rounded cards and the
 * widget's accent. Follows the widget's Theme setting (Auto / Dark / Light).
 * Everything is a draft until Save; the screen itself shows the drafted theme and background.
 */
class SettingsActivity : Activity() {

    private data class Cal(val id: Long, val name: String, val account: String, val color: Int, val visible: Boolean)

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var pal: Palette
    private var scroll: ScrollView? = null
    private var unsaved: View? = null
    private var permissionAtBuild = false

    /** All settings as one value, so a draft can be compared with what is saved. */
    private data class Draft(
        val calendars: Set<Long>?, val days: Int, val hideDeclined: Boolean, val endTimes: Boolean,
        val theme: String, val tone: String, val opacity: Int, val readable: Boolean,
    )

    private lateinit var saved: Draft
    private lateinit var draft: Draft

    private fun load() = Draft(
        Prefs.selectedCalendars(this), Prefs.daysAhead(this), Prefs.hideDeclined(this), Prefs.showEndTimes(this),
        Prefs.theme(this), Prefs.darkTone(this), Prefs.opacity(this), Prefs.lightReadable(this),
    )

    private fun change(d: Draft) {
        draft = d
        updateUnsaved()
    }

    private fun updateUnsaved() {
        unsaved?.visibility = if (draft != saved) View.VISIBLE else View.INVISIBLE
    }

    private fun save() {
        val d = draft
        if (d.calendars != null) Prefs.setSelectedCalendars(this, d.calendars)
        Prefs.setDaysAhead(this, d.days)
        Prefs.setHideDeclined(this, d.hideDeclined)
        Prefs.setShowEndTimes(this, d.endTimes)
        Prefs.setTheme(this, d.theme)
        Prefs.setDarkTone(this, d.tone)
        Prefs.setOpacity(this, d.opacity)
        Prefs.setLightReadable(this, d.readable)
        saved = d
        AgendaWidgetProvider.refreshAll(this)
        finish()
    }

    /** Leaves the screen, but asks first when there are unsaved changes. */
    private fun leave() {
        if (draft == saved) finish()
        else Ui.confirm(this, Ui.pal(pal), "Discard changes?", "Your changes have not been saved.",
            yes = "Discard", no = "Keep editing", danger = true) { finish() }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = leave()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            // Adding the widget should work even if the person backs out of settings.
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        }
        saved = load()
        draft = saved
        build()
    }

    override fun onResume() {
        super.onResume()
        // Calendar access may have been allowed in the phone's settings meanwhile
        if (Agenda.hasPermission(this) != permissionAtBuild) build()
        AgendaWidgetProvider.refreshAll(this)
        Changelog.showUnread(this, Ui.pal(pal))
    }

    // ---- Look ----

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun currentPalette(): Palette = when (draft.theme) {
        Theme.DARK -> Palette.dark(draft.tone)
        Theme.LIGHT -> Palette.LIGHT
        else -> if (Theme.systemDark(this)) Palette.dark(draft.tone) else Palette.LIGHT
    }

    private fun rounded(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

    private fun text(s: CharSequence, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun lp(top: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(top); bottomMargin = dp(bottom)
        }

    /** A section title above a rounded card; returns the card to put rows in. */
    private fun card(parent: LinearLayout, title: String): LinearLayout {
        parent.addView(text(title.uppercase(), 11f, pal.secondary, bold = true).apply {
            letterSpacing = 0.08f
            setPadding(dp(6), 0, 0, dp(6))
        }, lp(top = 22))
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(pal.surface, 16)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        parent.addView(c, lp())
        return c
    }

    private fun tint(c: Int) = ColorStateList.valueOf(c)

    private fun styleSeekBar(sb: SeekBar) {
        sb.progressTintList = tint(pal.accent)
        sb.thumbTintList = tint(pal.accent)
        sb.progressBackgroundTintList = tint(pal.divider)
    }

    private fun toggle(s: String, checked: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        text = s
        textSize = 15f
        setTextColor(pal.primary)
        isChecked = checked
        setPadding(0, dp(8), 0, dp(8))
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        thumbTintList = ColorStateList(states, intArrayOf(pal.accent, pal.secondary))
        trackTintList = ColorStateList(states, intArrayOf(Colors.withAlpha(pal.accent, 110), pal.divider))
        setOnCheckedChangeListener { _, v -> onChange(v) }
    }

    /** A pill switch between a few choices. The screen is redrawn after a choice, in case it changes the look. */
    private fun segments(names: List<String>, selected: Int, onPick: (Int) -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        background = rounded(pal.divider, 12)
        setPadding(dp(3), dp(3), dp(3), dp(3))
        names.forEachIndexed { i, name ->
            val on = i == selected
            addView(text(name, 14f, if (on) pal.onAccent else pal.primary, bold = on).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(9), 0, dp(9))
                if (on) background = rounded(pal.accent, 10)
                setOnClickListener {
                    if (!on) {
                        onPick(i)
                        build()
                    }
                }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun divider() = View(this).apply { setBackgroundColor(pal.divider) }

    // ---- Screen ----

    private fun build() {
        val keepScroll = scroll?.scrollY ?: 0
        pal = currentPalette()
        permissionAtBuild = Agenda.hasPermission(this)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(24), dp(18), dp(28))
        }

        // Header, like the widget's: big title, quiet line under it
        col.addView(text("Agenda", 26f, pal.primary, bold = true))
        col.addView(
            text("Upcoming events from the calendars synced on this phone. Read-only, and the app has no internet access.", 13f, pal.secondary),
            lp(top = 4)
        )

        if (!Agenda.hasPermission(this)) {
            val c = card(col, "Calendar access")
            c.addView(text("The widget needs permission to read your calendars.", 14f, pal.primary))
            c.addView(button("Allow calendar access", primary = true) {
                requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), 1)
            }, lp(top = 12))
            c.addView(button("Open app settings", primary = false) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }, lp(top = 8))
        } else {
            addCalendars(col)
        }

        // Days ahead
        run {
            val c = card(col, "Days ahead")
            val value = text("", 15f, pal.primary)
            fun show(n: Int) { value.text = if (n == 1) "Today only" else "$n days" }
            show(draft.days)
            c.addView(value)
            c.addView(SeekBar(this).apply {
                max = 13
                progress = draft.days - 1
                styleSeekBar(this)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                        show(p + 1)
                        if (fromUser) change(draft.copy(days = p + 1))
                    }
                    override fun onStartTrackingTouch(sb: SeekBar) {}
                    override fun onStopTrackingTouch(sb: SeekBar) {}
                })
            }, lp(top = 8))
        }

        // Show
        run {
            val c = card(col, "Show")
            c.addView(toggle("Hide events I've declined", draft.hideDeclined) { change(draft.copy(hideDeclined = it)) })
            c.addView(divider(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
            c.addView(toggle("Show end times", draft.endTimes) { change(draft.copy(endTimes = it)) })
        }

        // Theme: three segments, like a pill switch
        run {
            val c = card(col, "Theme")
            val themes = listOf(Theme.AUTO, Theme.DARK, Theme.LIGHT)
            c.addView(segments(listOf("Auto", "Dark", "Light"), themes.indexOf(draft.theme)) { draft = draft.copy(theme = themes[it]) })
            c.addView(text("Auto follows your phone's dark mode.", 12f, pal.secondary), lp(top = 8))
        }

        // Background opacity
        run {
            val c = card(col, "Background")
            if (draft.theme != Theme.LIGHT) {
                c.addView(text("Dark background", 15f, pal.primary))
                c.addView(segments(GlassEdge.TONE_NAMES, GlassEdge.TONES.indexOf(draft.tone).coerceAtLeast(0)) {
                    draft = draft.copy(tone = GlassEdge.TONES[it])
                }, lp(top = 8, bottom = 16))
            }
            val value = text("", 15f, pal.primary)
            fun show(v: Int) {
                val shown = if (!pal.dark && draft.readable) maxOf(v, Palette.LIGHT_MIN) else v
                value.text = "Opacity $shown%"
            }
            show(30 + ((draft.opacity - 30 + 2) / 5).coerceIn(0, 14) * 5)
            c.addView(value)
            c.addView(SeekBar(this).apply {
                // 5% steps from 30% to 100%
                max = 14
                progress = ((draft.opacity - 30 + 2) / 5).coerceIn(0, 14)
                styleSeekBar(this)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                        show(30 + p * 5)
                        if (fromUser) change(draft.copy(opacity = 30 + p * 5))
                    }
                    override fun onStartTrackingTouch(sb: SeekBar) {}
                    override fun onStopTrackingTouch(sb: SeekBar) {}
                })
            }, lp(top = 8))
            if (draft.theme != Theme.DARK) {
                c.addView(toggle("Keep light mode readable (at least 80%)", draft.readable) {
                    change(draft.copy(readable = it))
                    show(draft.opacity)
                }, lp(top = 4))
            }
        }

        addNews(col)

        // Installed version
        col.addView(text("Version ${installedVersion()}", 12f, pal.secondary).apply {
            gravity = Gravity.CENTER
        }, lp(top = 16))

        val view = ScrollView(this).apply { addView(col) }
        scroll = view
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pal.background)
            addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(bottomBar())
        }
        // Keep the content clear of the status bar (clock) and the navigation bar
        root.setOnApplyWindowInsetsListener { v, insets ->
            val top: Int
            val bottom: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                top = bars.top; bottom = bars.bottom
            } else {
                @Suppress("DEPRECATION")
                top = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottom = insets.systemWindowInsetBottom
            }
            v.setPadding(0, top, 0, bottom)
            insets
        }
        setContentView(root)
        updateUnsaved()
        // Only after the screen exists: changing the bars before that crashes on newer Android
        styleWindow()
        root.requestApplyInsets()
        view.post { view.scrollTo(0, keepScroll) }
    }

    /** Cancel and Save, always in reach below the settings. */
    private fun bottomBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(12))
        }
        val hint = text("● Unsaved changes", 12f, pal.accent).apply { gravity = Gravity.END }
        unsaved = hint
        bar.addView(hint, lp(bottom = 6))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("Cancel", primary = false) { leave() },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(button("Save", primary = true) { save() },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f).apply { marginStart = dp(10) })
        bar.addView(row)
        return bar
    }

    // ---- Vad är nytt? and Tyck till (these act straight away) ----

    private fun addNews(col: LinearLayout) {
        val p = Ui.pal(pal)
        val news = card(col, "Vad är nytt?")
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        row.addView(text("Alla ändringar", 15f, pal.primary), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val count = Ui.badge(this, p)
        fun showCount() { count.visibility = if (Changelog.unread(this).isEmpty()) View.GONE else View.VISIBLE }
        showCount()
        row.addView(count, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10) })
        row.addView(text("›", 20f, pal.secondary))
        news.addView(row)

        val talk = card(col, "Tyck till")
        lateinit var fill: () -> Unit
        fill = {
            talk.removeAllViews()
            val notes = FeedbackLog.entries(this)
            if (notes.isEmpty()) talk.addView(text("Inget skrivet än.", 14f, pal.secondary))
            notes.forEachIndexed { i, n ->
                talk.addView(text("${n.stamp} · ${n.version}", 11.5f, pal.secondary), lp(top = if (i > 0) 10 else 0))
                talk.addView(text(n.text, 14f, pal.primary), lp(top = 2))
            }
            talk.addView(button("Skriv", primary = true) { Changelog.feedback(this, p) { fill() } }, lp(top = 12))
            val more = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun half(v: View, start: Int = 0) = more.addView(v,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(start) })
            half(button("Kopiera allt", primary = false) {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Agenda", Changelog.feedbackText(this)))
                Toast.makeText(this, "Kopierat", Toast.LENGTH_SHORT).show()
            })
            if (notes.isNotEmpty()) half(button("Rensa", primary = false) { FeedbackLog.clear(this); fill() }, 8)
            else if (FeedbackLog.canUndo(this)) half(button("Ångra rensning", primary = false) { FeedbackLog.undo(this); fill() }, 8)
            talk.addView(more, lp(top = 8))
            talk.addView(text("Dina tummar och kommentarer från Vad är nytt? följer med när du kopierar.", 12f, pal.secondary), lp(top = 8))
        }
        fill()
        row.setOnClickListener { Changelog.showHistory(this, p) { showCount(); fill() } }
    }

    private fun button(label: String, primary: Boolean, onClick: () -> Unit) =
        text(label, 15f, if (primary) pal.onAccent else pal.primary, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(13), 0, dp(13))
            background = if (primary) rounded(pal.accent, 14) else rounded(pal.surface, 14, stroke = pal.divider)
            setOnClickListener { onClick() }
        }

    private fun installedVersion(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    @Suppress("DEPRECATION")
    private fun styleWindow() {
        window.statusBarColor = pal.background
        window.navigationBarColor = pal.background
        val lightBars = !pal.dark
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.decorView.windowInsetsController?.setSystemBarsAppearance(if (lightBars) mask else 0, mask)
        } else {
            window.decorView.systemUiVisibility = if (lightBars)
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        }
    }

    // ---- Calendars ----

    private fun loadCalendars(): List<Cal> {
        val out = ArrayList<Cal>()
        val proj = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.VISIBLE,
        )
        try {
            contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI, proj,
                "${CalendarContract.Calendars.SYNC_EVENTS} = 1", null,
                "${CalendarContract.Calendars.ACCOUNT_NAME}, ${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME}"
            )?.use { c ->
                while (c.moveToNext()) {
                    out += Cal(
                        c.getLong(0), c.getString(1) ?: "Calendar", c.getString(2) ?: "",
                        c.getInt(3) or 0xFF000000.toInt(), c.getInt(4) == 1
                    )
                }
            }
        } catch (_: SecurityException) {
        }
        return out
    }

    private fun addCalendars(col: LinearLayout) {
        val c = card(col, "Calendars")
        val cals = loadCalendars()
        if (cals.isEmpty()) {
            c.addView(text("No synced calendars found. In the Google Calendar app, open Settings, tap a calendar and turn on Sync.", 14f, pal.primary))
            return
        }
        val chosen = draft.calendars
        val boxes = ArrayList<Pair<Cal, CheckBox>>()
        var lastAccount: String? = null
        for (cal in cals) {
            if (cal.account != lastAccount) {
                c.addView(text(cal.account, 12f, pal.secondary).apply {
                    setPadding(0, if (lastAccount == null) 0 else dp(10), 0, dp(2))
                })
                lastAccount = cal.account
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            // Calendar color as a dot, like the widget's bars
            row.addView(View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(pal.bar(cal.color))
                }
            }, LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(10) })
            val box = CheckBox(this).apply {
                text = cal.name
                textSize = 15f
                setTextColor(pal.primary)
                layoutDirection = View.LAYOUT_DIRECTION_RTL // checkbox on the right
                textAlignment = View.TEXT_ALIGNMENT_VIEW_END
                buttonTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(pal.accent, pal.secondary)
                )
                isChecked = chosen?.contains(cal.id) ?: cal.visible
            }
            boxes += cal to box
            box.setOnCheckedChangeListener { _, _ ->
                val now = boxes.filter { it.second.isChecked }.map { it.first.id }.toSet()
                // Back to the untouched default counts as no change
                val untouched = saved.calendars == null && now == cals.filter { it.visible }.map { it.id }.toSet()
                change(draft.copy(calendars = if (untouched) null else now))
            }
            row.addView(box, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            c.addView(row)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        build()
        AgendaWidgetProvider.refreshAll(this)
    }
}
