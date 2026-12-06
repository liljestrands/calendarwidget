package se.agendawidget

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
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

/**
 * Settings, styled like the widget: same navy or pale background, rounded cards and the
 * widget's accent. Follows the widget's Theme setting (Auto / Dark / Light).
 */
class SettingsActivity : Activity() {

    private data class Cal(val id: Long, val name: String, val account: String, val color: Int, val visible: Boolean)

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var pal: Palette

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            // Adding the widget should work even if the person backs out of settings.
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        }
        build()
    }

    override fun onResume() {
        super.onResume()
        AgendaWidgetProvider.refreshAll(this)
    }

    // ---- Look ----

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun currentPalette(): Palette = when (Prefs.theme(this)) {
        Theme.DARK -> Palette.DARK
        Theme.LIGHT -> Palette.LIGHT
        else -> if (Theme.systemDark(this)) Palette.DARK else Palette.LIGHT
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
        setOnCheckedChangeListener { _, v ->
            onChange(v)
            AgendaWidgetProvider.refreshAll(this@SettingsActivity)
        }
    }

    private fun divider() = View(this).apply { setBackgroundColor(pal.divider) }

    // ---- Screen ----

    private fun build() {
        pal = currentPalette()

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(24), dp(18), dp(28))
        }

        // Header, like the widget's: big title, quiet line under it
        col.addView(text("Kalender", 26f, pal.primary, bold = true))
        col.addView(
            text("Visar kommande händelser från kalendrarna i telefonen. Appen kan bara läsa, och den använder inte internet.", 13f, pal.secondary),
            lp(top = 4)
        )

        if (!Agenda.hasPermission(this)) {
            val c = card(col, "Kalenderåtkomst")
            c.addView(text("Widgeten behöver lov att läsa dina kalendrar.", 14f, pal.primary))
            c.addView(button("Tillåt kalenderåtkomst", primary = true) {
                requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), 1)
            }, lp(top = 12))
            c.addView(button("Öppna appinställningar", primary = false) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }, lp(top = 8))
        } else {
            addCalendars(col)
        }

        // Days ahead
        run {
            val c = card(col, "Dagar framåt")
            val value = text("", 15f, pal.primary)
            fun show(n: Int) { value.text = if (n == 1) "Bara idag" else "$n dagar" }
            show(Prefs.daysAhead(this))
            c.addView(value)
            c.addView(SeekBar(this).apply {
                max = 13
                progress = Prefs.daysAhead(this@SettingsActivity) - 1
                styleSeekBar(this)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                        show(p + 1)
                        if (fromUser) Prefs.setDaysAhead(this@SettingsActivity, p + 1)
                    }
                    override fun onStartTrackingTouch(sb: SeekBar) {}
                    override fun onStopTrackingTouch(sb: SeekBar) = AgendaWidgetProvider.refreshAll(this@SettingsActivity)
                })
            }, lp(top = 8))
        }

        // Show
        run {
            val c = card(col, "Visa")
            c.addView(toggle("Dölj händelser jag har tackat nej till", Prefs.hideDeclined(this)) { Prefs.setHideDeclined(this, it) })
            c.addView(divider(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
            c.addView(toggle("Visa sluttider", Prefs.showEndTimes(this)) { Prefs.setShowEndTimes(this, it) })
        }

        // Theme: three segments, like a pill switch
        run {
            val c = card(col, "Tema")
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = rounded(pal.divider, 12)
                setPadding(dp(3), dp(3), dp(3), dp(3))
            }
            val current = Prefs.theme(this)
            listOf(Theme.AUTO to "Auto", Theme.DARK to "Mörkt", Theme.LIGHT to "Ljust").forEach { (key, name) ->
                val selected = key == current
                row.addView(text(name, 14f, if (selected) pal.onAccent else pal.primary, bold = selected).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(9), 0, dp(9))
                    if (selected) background = rounded(pal.accent, 10)
                    setOnClickListener {
                        if (!selected) {
                            Prefs.setTheme(this@SettingsActivity, key)
                            AgendaWidgetProvider.refreshAll(this@SettingsActivity)
                            build() // redraw settings in the new theme
                        }
                    }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            c.addView(row)
            c.addView(text("Auto följer telefonens mörka läge.", 12f, pal.secondary), lp(top = 8))
        }

        // Background opacity
        run {
            val c = card(col, "Bakgrund")
            val value = text("", 15f, pal.primary)
            fun show(v: Int) { value.text = "Täckning $v %" }
            show(30 + ((Prefs.opacity(this) - 30 + 2) / 5).coerceIn(0, 14) * 5)
            c.addView(value)
            c.addView(SeekBar(this).apply {
                // 5% steps from 30% to 100%
                max = 14
                progress = ((Prefs.opacity(this@SettingsActivity) - 30 + 2) / 5).coerceIn(0, 14)
                styleSeekBar(this)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                        show(30 + p * 5)
                        if (fromUser) Prefs.setOpacity(this@SettingsActivity, 30 + p * 5)
                    }
                    override fun onStartTrackingTouch(sb: SeekBar) {}
                    override fun onStopTrackingTouch(sb: SeekBar) = AgendaWidgetProvider.refreshAll(this@SettingsActivity)
                })
            }, lp(top = 8))
            c.addView(text("I ljust läge blir den aldrig lägre än 80 %, så att texten syns.", 12f, pal.secondary), lp(top = 4))
        }

        col.addView(button("Klar", primary = true) {
            AgendaWidgetProvider.refreshAll(this)
            finish()
        }, lp(top = 26))

        // Installed version
        col.addView(text("Version ${installedVersion()}", 12f, pal.secondary).apply {
            gravity = Gravity.CENTER
        }, lp(top = 16))

        val scroll = ScrollView(this).apply {
            setBackgroundColor(pal.background)
            addView(col)
        }
        // Keep the content clear of the status bar (clock) and the navigation bar
        val basePadTop = col.paddingTop
        val basePadBottom = col.paddingBottom
        scroll.setOnApplyWindowInsetsListener { _, insets ->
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
            col.setPadding(col.paddingLeft, basePadTop + top, col.paddingRight, basePadBottom + bottom)
            insets
        }
        setContentView(scroll)
        // Only after the screen exists: changing the bars before that crashes on newer Android
        styleWindow()
        scroll.requestApplyInsets()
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
                        c.getLong(0), c.getString(1) ?: "Kalender", c.getString(2) ?: "",
                        c.getInt(3) or 0xFF000000.toInt(), c.getInt(4) == 1
                    )
                }
            }
        } catch (_: SecurityException) {
        }
        return out
    }

    private fun addCalendars(col: LinearLayout) {
        val c = card(col, "Kalendrar")
        val cals = loadCalendars()
        if (cals.isEmpty()) {
            c.addView(text("Hittade inga kalendrar. Öppna Google Kalender, gå till Inställningar, tryck på en kalender och slå på Synkronisera.", 14f, pal.primary))
            return
        }
        val saved = Prefs.selectedCalendars(this)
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
                isChecked = saved?.contains(cal.id) ?: cal.visible
            }
            boxes += cal to box
            box.setOnCheckedChangeListener { _, _ ->
                Prefs.setSelectedCalendars(this, boxes.filter { it.second.isChecked }.map { it.first.id }.toSet())
                AgendaWidgetProvider.refreshAll(this)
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
