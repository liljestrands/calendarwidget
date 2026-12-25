package se.agendawidget

import android.content.Context
import android.content.SharedPreferences

/** Settings shared by all agenda widgets. */
object Prefs {
    private const val KEY_CALENDARS = "calendars"
    private const val KEY_DAYS = "days_ahead"
    private const val KEY_HIDE_DECLINED = "hide_declined"
    private const val KEY_END_TIMES = "show_end_times"
    private const val KEY_OPACITY = "bg_opacity"
    private const val KEY_THEME = "theme"
    private const val KEY_TONE = "dark_tone"
    private const val KEY_READABLE = "light_readable"
    private const val KEY_TITLE_DATE = "title_date"

    private fun sp(c: Context): SharedPreferences =
        c.getSharedPreferences("agenda", Context.MODE_PRIVATE)

    /** Chosen calendar ids, or null when nothing has been chosen yet (= all visible calendars). */
    fun selectedCalendars(c: Context): Set<Long>? =
        sp(c).getStringSet(KEY_CALENDARS, null)?.mapNotNull { it.toLongOrNull() }?.toSet()

    fun setSelectedCalendars(c: Context, ids: Set<Long>) =
        sp(c).edit().putStringSet(KEY_CALENDARS, ids.map { it.toString() }.toSet()).apply()

    fun daysAhead(c: Context): Int = sp(c).getInt(KEY_DAYS, 7)
    fun setDaysAhead(c: Context, v: Int) = sp(c).edit().putInt(KEY_DAYS, v).apply()

    fun hideDeclined(c: Context): Boolean = sp(c).getBoolean(KEY_HIDE_DECLINED, true)
    fun setHideDeclined(c: Context, v: Boolean) = sp(c).edit().putBoolean(KEY_HIDE_DECLINED, v).apply()

    fun showEndTimes(c: Context): Boolean = sp(c).getBoolean(KEY_END_TIMES, true)
    fun setShowEndTimes(c: Context, v: Boolean) = sp(c).edit().putBoolean(KEY_END_TIMES, v).apply()

    /** Background opacity in percent, 30–100. */
    fun opacity(c: Context): Int = sp(c).getInt(KEY_OPACITY, 92)
    fun setOpacity(c: Context, v: Int) = sp(c).edit().putInt(KEY_OPACITY, v).apply()

    /** The dark background's tone: "graphite" (default), "blue" or "plum". */
    fun darkTone(c: Context): String = sp(c).getString(KEY_TONE, GlassEdge.GRAPHITE) ?: GlassEdge.GRAPHITE
    fun setDarkTone(c: Context, v: String) = sp(c).edit().putString(KEY_TONE, v).apply()

    /** Whether the light background is kept at least 80% solid. Off unless chosen. */
    fun lightReadable(c: Context): Boolean = sp(c).getBoolean(KEY_READABLE, false)
    fun setLightReadable(c: Context, v: Boolean) = sp(c).edit().putBoolean(KEY_READABLE, v).apply()

    /** The date the widget header was last drawn for. */
    fun titleDate(c: Context): String? = sp(c).getString(KEY_TITLE_DATE, null)
    fun setTitleDate(c: Context, v: String) = sp(c).edit().putString(KEY_TITLE_DATE, v).apply()

    /** "auto" (follow the phone), "dark" or "light". */
    fun theme(c: Context): String = sp(c).getString(KEY_THEME, "auto") ?: "auto"
    fun setTheme(c: Context, v: String) = sp(c).edit().putString(KEY_THEME, v).apply()

    /** What the widget frame last looked like, and which of the two identical layouts it used. */
    fun lookKey(c: Context, id: Int): String? = sp(c).getString("look_$id", null)
    fun layoutVariant(c: Context, id: Int): Int = sp(c).getInt("variant_$id", 0)
    fun setLook(c: Context, id: Int, key: String, variant: Int) =
        sp(c).edit().putString("look_$id", key).putInt("variant_$id", variant).apply()
}
