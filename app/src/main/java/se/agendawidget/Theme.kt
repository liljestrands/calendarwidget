package se.agendawidget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.widget.RemoteViews

/** Colors for one look (dark or light). Calendar colors are adjusted so they read well on each background. */
class Palette(val dark: Boolean) {
    // Light colors are kept dark enough to read even when the background is see-through over a dark wallpaper.
    val primary = if (dark) 0xFFEEEEEE.toInt() else 0xFF161C28.toInt()
    val time = if (dark) 0xFFBBBBBB.toInt() else 0xFF2A303C.toInt()
    val endTime = if (dark) 0xFF7A7A7A.toInt() else 0xFF4E5564.toInt()
    val secondary = if (dark) 0xFF9A9A9A.toInt() else 0xFF3F4654.toInt()
    val location = if (dark) 0xFF8A8A8A.toInt() else 0xFF4E5564.toInt()

    /** Same color, faded (for events continuing from an earlier day). */
    fun dim(c: Int) = Colors.withAlpha(c, if (dark) 0x99 else 0xB3)

    /** Calendar color for text, countdowns and progress bars. Very light or very dark calendar colors are adjusted. */
    fun accent(c: Int) = if (dark) Colors.lightenTo(Colors.mix(c, Color.WHITE, 0.2f), 0.55)
    else Colors.darkenTo(Colors.mix(c, Color.BLACK, 0.25f), 0.30)

    /** Calendar color for the left bar and dots. */
    fun bar(c: Int) = if (dark) Colors.lightenTo(c, 0.30) else Colors.darkenTo(c, 0.50)

    /** Text on all-day chips. */
    fun chipText(c: Int) = if (dark) Colors.lightenTo(Colors.mix(c, Color.WHITE, 0.75f), 0.70)
    else Colors.darkenTo(Colors.mix(c, Color.BLACK, 0.45f), 0.25)

    /** Small grey-ish text on the Now card ("since", "ends"). */
    fun muted(c: Int) = if (dark) Colors.lightenTo(Colors.mix(c, Color.rgb(140, 140, 140), 0.55f), 0.45)
    else Colors.darkenTo(Colors.mix(c, Color.rgb(70, 76, 88), 0.5f), 0.32)

    fun pillBg(c: Int) = if (dark) Colors.lightenTo(Colors.mix(c, Color.WHITE, 0.2f), 0.55)
    else Colors.darkenTo(Colors.mix(c, Color.BLACK, 0.1f), 0.42)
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

    /**
     * Background: in Auto on Android 12+, a white shape tinted with both colors, so the home
     * screen switches it instantly with the phone's mode (same mechanism as the text colors).
     * Otherwise a ready-made dark or light shape.
     */
    fun applyBackground(rv: RemoteViews, c: Context, viewId: Int) {
        val v = ((Prefs.opacity(c) + 2) / 5 * 5).coerceIn(30, 100)
        rv.setInt(viewId, "setImageAlpha", 255)
        if (hostDecides(c)) {
            rv.setImageViewResource(viewId, res(c, "bg_white_$v"))
            rv.setColorInt(viewId, "setColorFilter", BG_LIGHT, BG_DARK)
        } else {
            rv.setInt(viewId, "setColorFilter", 0)
            rv.setImageViewResource(viewId, res(c, if (current(c).dark) "bg_dark_$v" else "bg_light_$v"))
        }
    }

    private const val BG_DARK = 0xFF0F1626.toInt()
    private const val BG_LIGHT = 0xFFF4F6FA.toInt()

    private fun res(c: Context, name: String) =
        c.resources.getIdentifier(name, "drawable", c.packageName).takeIf { it != 0 } ?: R.drawable.bg_dark_100
}
