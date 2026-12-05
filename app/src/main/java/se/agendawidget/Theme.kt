package se.agendawidget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import androidx.glance.unit.ColorProvider
import androidx.compose.ui.graphics.Color as GColor
import androidx.glance.color.ColorProvider as DayNightColorProvider

/** Colors for one look (dark or light). Calendar colors are adjusted so they read well on each background. */
class Palette(val dark: Boolean) {
    // Light colors are kept dark enough to read even when the background is see-through over a dark wallpaper.
    val background = if (dark) 0xFF0F1626.toInt() else 0xFFF4F6FA.toInt()
    val primary = if (dark) 0xFFEEEEEE.toInt() else 0xFF161C28.toInt()
    val time = if (dark) 0xFFBBBBBB.toInt() else 0xFF2A303C.toInt()
    val endTime = if (dark) 0xFF7A7A7A.toInt() else 0xFF4E5564.toInt()
    val secondary = if (dark) 0xFF9A9A9A.toInt() else 0xFF3F4654.toInt()
    val location = if (dark) 0xFF8A8A8A.toInt() else 0xFF4E5564.toInt()
    val icon = if (dark) 0xFF8A8A8A.toInt() else 0xFF5A6170.toInt()
    val divider = if (dark) 0x1FFFFFFF else 0x1F161C28
    val quiet = if (dark) 0xFF6F7A8C.toInt() else 0xFF5A6170.toInt()

    // Settings screen
    val surface = if (dark) 0xFF182136.toInt() else 0xFFFFFFFF.toInt()
    val accent = if (dark) 0xFF7FD4B6.toInt() else 0xFF1D8A68.toInt()
    val onAccent = if (dark) 0xFF04342C.toInt() else 0xFFFFFFFF.toInt()

    /** Background opacity (0-255) for this look: light mode never goes below 80%, so it stays readable. */
    fun backgroundAlpha(percent: Int): Int =
        ((if (dark) percent else maxOf(percent, 80)) * 255 / 100).coerceIn(0, 255)

    /** Same color, faded (for events continuing from an earlier day). */
    fun dim(c: Int) = Colors.withAlpha(c, if (dark) 0x99 else 0xB3)

    /** Calendar color for text, countdowns and progress bars. Very light or very dark calendar colors are adjusted. */
    fun accent(c: Int) = if (dark) Colors.lightenTo(Colors.mix(c, Color.WHITE, 0.2f), 0.55)
    else Colors.darkenTo(Colors.mix(c, Color.BLACK, 0.25f), 0.30)

    /** Calendar color for the left bar and dots. */
    fun bar(c: Int) = if (dark) Colors.lightenTo(c, 0.30) else Colors.darkenTo(c, 0.50)

    /** Faint calendar-colored fill behind all-day chips and Now cards. */
    fun tintFill(c: Int, strong: Boolean) = Colors.withAlpha(bar(c), if (strong) 41 else 28)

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

/**
 * Picks colors for the chosen theme. In Auto, Glance gets both a light and a dark color,
 * and the home screen switches between them the moment the phone changes mode.
 */
class Colorizer(c: Context) {
    private val mode = Prefs.theme(c)

    /** A color that follows the theme setting. */
    fun of(pick: (Palette) -> Int): ColorProvider = when (mode) {
        Theme.DARK -> ColorProvider(GColor(pick(Palette.DARK)))
        Theme.LIGHT -> ColorProvider(GColor(pick(Palette.LIGHT)))
        else -> DayNightColorProvider(day = GColor(pick(Palette.LIGHT)), night = GColor(pick(Palette.DARK)))
    }
}

object Theme {
    const val AUTO = "auto"
    const val DARK = "dark"
    const val LIGHT = "light"

    fun systemDark(c: Context) =
        (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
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

    fun withAlpha(c: Int, alpha: Int) = (c and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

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
