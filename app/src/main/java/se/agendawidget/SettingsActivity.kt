package se.agendawidget

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

class SettingsActivity : Activity() {

    private data class Cal(val id: Long, val name: String, val account: String, val color: Int, val visible: Boolean)

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private val textColor = 0xFFEEEEEE.toInt()
    private val muted = 0xFF9A9A9A.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF0F1626.toInt()
        window.navigationBarColor = 0xFF0F1626.toInt()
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

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun label(s: String, size: Float = 15f, color: Int = textColor, top: Int = 0) = TextView(this).apply {
        this.text = s
        textSize = size
        setTextColor(color)
        setPadding(0, dp(top), 0, dp(4))
    }

    private fun section(s: String) = label(s, 13f, muted, 24)

    private fun build() {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(28))
        }
        col.addView(label("Agenda widget", 22f))
        col.addView(label("Shows upcoming events from the calendars synced on this phone. Read-only, and the app has no internet access.", 13f, muted, 4))

        if (!Agenda.hasPermission(this)) {
            col.addView(section("Calendar access"))
            col.addView(label("The widget needs permission to read your calendars.", 14f, textColor))
            col.addView(Button(this).apply {
                this.text = "Allow calendar access"
                setOnClickListener { requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), 1) }
            })
            col.addView(Button(this).apply {
                this.text = "Open app settings"
                setOnClickListener {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
            })
        } else {
            addCalendars(col)
        }

        // Days ahead
        col.addView(section("Days ahead"))
        val daysLabel = label("", 15f)
        fun showDays(n: Int) { daysLabel.text = if (n == 1) "Today only" else "$n days" }
        showDays(Prefs.daysAhead(this))
        col.addView(daysLabel)
        col.addView(SeekBar(this).apply {
            max = 13
            progress = Prefs.daysAhead(this@SettingsActivity) - 1
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                    showDays(p + 1)
                    if (fromUser) Prefs.setDaysAhead(this@SettingsActivity, p + 1)
                }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) = AgendaWidgetProvider.refreshAll(this@SettingsActivity)
            })
        })

        // Toggles
        col.addView(section("Show"))
        col.addView(toggle("Hide events I've declined", Prefs.hideDeclined(this)) { Prefs.setHideDeclined(this, it) })
        col.addView(toggle("Show end times", Prefs.showEndTimes(this)) { Prefs.setShowEndTimes(this, it) })

        // Theme
        col.addView(section("Theme"))
        val options = listOf(Theme.AUTO to "Auto (follow the phone)", Theme.DARK to "Dark", Theme.LIGHT to "Light")
        col.addView(RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            val current = Prefs.theme(this@SettingsActivity)
            options.forEachIndexed { i, (key, name) ->
                addView(RadioButton(this@SettingsActivity).apply {
                    id = 1000 + i
                    text = name
                    textSize = 15f
                    setTextColor(this@SettingsActivity.textColor)
                    isChecked = key == current
                    setPadding(dp(4), dp(6), 0, dp(6))
                })
            }
            setOnCheckedChangeListener { _, checkedId ->
                val key = options.getOrNull(checkedId - 1000)?.first ?: return@setOnCheckedChangeListener
                Prefs.setTheme(this@SettingsActivity, key)
                AgendaWidgetProvider.refreshAll(this@SettingsActivity)
            }
        })

        // Background opacity
        col.addView(section("Background"))
        val opLabel = label("", 15f)
        fun showOp(v: Int) { opLabel.text = "Opacity $v%" }
        showOp(30 + ((Prefs.opacity(this) - 30 + 2) / 5).coerceIn(0, 14) * 5)
        col.addView(opLabel)
        col.addView(SeekBar(this).apply {
            // 5% steps from 30% to 100%
            max = 14
            progress = ((Prefs.opacity(this@SettingsActivity) - 30 + 2) / 5).coerceIn(0, 14)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                    showOp(30 + p * 5)
                    if (fromUser) Prefs.setOpacity(this@SettingsActivity, 30 + p * 5)
                }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) = AgendaWidgetProvider.refreshAll(this@SettingsActivity)
            })
        })

        col.addView(Button(this).apply {
            this.text = "Done"
            setOnClickListener {
                AgendaWidgetProvider.refreshAll(this@SettingsActivity)
                finish()
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(28)
        })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xFF0F1626.toInt())
            addView(col)
        })
    }

    private fun toggle(s: String, checked: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        text = s
        textSize = 15f
        setTextColor(this@SettingsActivity.textColor)
        isChecked = checked
        setPadding(0, dp(8), 0, dp(8))
        setOnCheckedChangeListener { _, v ->
            onChange(v)
            AgendaWidgetProvider.refreshAll(this@SettingsActivity)
        }
    }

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
        col.addView(section("Calendars"))
        val cals = loadCalendars()
        if (cals.isEmpty()) {
            col.addView(label("No synced calendars found. In the Google Calendar app, open Settings, tap a calendar and turn on Sync.", 14f, textColor))
            return
        }
        val saved = Prefs.selectedCalendars(this)
        val boxes = ArrayList<Pair<Cal, CheckBox>>()
        var lastAccount: String? = null
        for (cal in cals) {
            if (cal.account != lastAccount) {
                col.addView(label(cal.account, 12f, muted, 8))
                lastAccount = cal.account
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val box = CheckBox(this).apply {
                val name = SpannableString("●  ${cal.name}")
                name.setSpan(ForegroundColorSpan(cal.color), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                text = name
                textSize = 15f
                setTextColor(this@SettingsActivity.textColor)
                isChecked = saved?.contains(cal.id) ?: cal.visible
            }
            boxes += cal to box
            box.setOnCheckedChangeListener { _, _ ->
                Prefs.setSelectedCalendars(this, boxes.filter { it.second.isChecked }.map { it.first.id }.toSet())
                AgendaWidgetProvider.refreshAll(this)
            }
            row.addView(box)
            col.addView(row)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        build()
        AgendaWidgetProvider.refreshAll(this)
    }
}
