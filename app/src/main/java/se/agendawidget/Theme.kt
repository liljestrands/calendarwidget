package se.agendawidget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.widget.RemoteViews

/** Colors for one look (dark or light). Calendar colors are adjusted so they read well on each background. */
class Palette(val dark: Boolean) {
    val primary = if (dark) 0xFFEEEEEE.toInt() else 0xFF1B2230.toInt()
    val time = if (dark) 0xFFBBBBBB.toInt() else 0xFF4B5260.toInt()
    val endTime = if (dark) 0xFF6F6F6F.toInt() else 0xFF8A909C.toInt()
    val secondary = if (dark) 0xFF9A9A9A.toInt() else 0xFF6B7280.toInt()
    val location = if (dark) 0xFF8A8A8A.toInt() else 0xFF7A808C.toInt()

    /** Same color, faded (for events continuing from an earlier day). */
    fun dim(c: Int) = Colors.withAlpha(c, 0x99)

    /** Calendar color for text, countdowns and progress bars. */
    fun accent(c: Int) = if (dark) Colors.mix(c, Color.WHITE, 0.2f) else Colors.mix(c, Color.BLACK, 0.35f)

    /** Calendar color for the left bar and dots. */
    fun bar(c: Int) = if (dark) c else Colors.mix(c, Color.BLACK, 0.08f)

    /** Text on all-day chips. */
    fun chipText(c: Int) = if (dark) Colors.mix(c, Color.WHITE, 0.75f) else Colors.mix(c, Color.BLACK, 0.55f)

    /** Small grey-ish text on the Now card ("since", "ends"). */
    fun muted(c: Int) = if (dark) Colors.mix(c, Color.rgb(140, 140, 140), 0.55f)
    else Colors.mix(c, Color.rgb(110, 116, 128), 0.5f)

    fun pillBg(c: Int) = if (dark) Colors.mix(c, Color.WHITE, 0.2f) else Colors.mix(c, Color.BLACK, 0.1f)
    fun pillText(c: Int) = if (dark) Colors.mix(c, Color.BLACK, 0.7f) else Color.WHITE

    companion object {
        val DARK = Palette(true)
        val LIGHT = Palette(false)
    }
}

object Theme {
    const val AUTO = "auto"
    const val DARK = "dark"
    const val LIGHT = "light"

    private fun systemDark(c: Context) =
        (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    /** True when the home screen itself should pick light or dark (Auto on Android 12+). */
    fun hostDecides(c: Context) = Prefs.theme(c) == AUTO && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /** The palette to use when we have to choose one ourselves. */
    fun current(c: Context): Palette = when (Prefs.theme(c)) {
        DARK -> Palette.DARK
        LIGHT -> Palette.LIGHT
        else -> if (systemDark(c)) Palette.DARK else Palette.LIGHT
    }

    /**
     * Sets a color on a view: in Auto on Android 12+ both versions are sent and the
     * home screen switches between them instantly when the phone changes mode.
     */
    fun color(rv: RemoteViews, c: Context, viewId: Int, method: String, pick: (Palette) -> Int) {
        if (hostDecides(c)) {
            rv.setColorInt(viewId, method, pick(Palette.LIGHT), pick(Palette.DARK))
        } else {
            rv.setInt(viewId, method, pick(current(c)))
        }
    }

    fun text(rv: RemoteViews, c: Context, viewId: Int, pick: (Palette) -> Int) =
        color(rv, c, viewId, "setTextColor", pick)

    fun tint(rv: RemoteViews, c: Context, viewId: Int, pick: (Palette) -> Int) =
        color(rv, c, viewId, "setColorFilter", pick)

    /** Background shape for the current theme and opacity (res/drawable[-night]/bg_*). */
    fun backgroundRes(c: Context): Int {
        val v = ((Prefs.opacity(c) + 2) / 5 * 5).coerceIn(30, 100)
        val prefix = when {
            hostDecides(c) -> "bg_auto_"
            current(c).dark -> "bg_dark_"
            else -> "bg_light_"
        }
        return c.resources.getIdentifier("$prefix$v", "drawable", c.packageName)
            .takeIf { it != 0 } ?: R.drawable.bg_dark_100
    }
}
