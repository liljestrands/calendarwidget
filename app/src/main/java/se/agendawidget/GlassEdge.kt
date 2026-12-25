package se.agendawidget

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import kotlin.math.roundToInt

/**
 * The glass look from the temperature widget (Glass.kt in the repo tempdelta): the dark background's
 * tones and the lit edge. The edge is a see-through picture that lies between background and content.
 */
object GlassEdge {
    const val GRAPHITE = "graphite"
    const val NIGHT_BLUE = "blue"
    const val PLUM = "plum"
    val TONES = listOf(GRAPHITE, NIGHT_BLUE, PLUM)
    val TONE_NAMES = listOf("Graphite", "Night blue", "Plum")

    const val CARD_LIGHT = 0xFFF8F9FE.toInt()
    const val RADIUS_DP = 22f

    /** How lit the edge is, 0 to 1. Steady here; in the temperature widget it follows the difference from yesterday. */
    private const val STRENGTH = 0.3f

    fun cardDark(tone: String): Int = when (tone) {
        NIGHT_BLUE -> 0xFF141F41.toInt()
        PLUM -> 0xFF221A3A.toInt()
        else -> 0xFF16181D.toInt()
    }

    private fun edgeColor(tone: String, light: Boolean): Int = when {
        light || tone == NIGHT_BLUE -> 0xFF8FB6D6.toInt()
        tone == PLUM -> 0xFFB3A4D6.toInt()
        else -> 0xFFB4B8C2.toInt()
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun m(x: Int, y: Int) = (x + (y - x) * t).roundToInt().coerceIn(0, 255)
        return Color.rgb(m(Color.red(a), Color.red(b)), m(Color.green(a), Color.green(b)), m(Color.blue(a), Color.blue(b)))
    }

    private fun alpha(color: Int, a: Float): Int = (color and 0x00FFFFFF) or ((a.coerceIn(0f, 1f) * 255f).roundToInt() shl 24)

    private fun line(width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    /** The edge for a widget of [widthDp] x [heightDp]. */
    fun bitmap(widthDp: Float, heightDp: Float, density: Float, tone: String, light: Boolean): Bitmap {
        // Large widgets get a slightly coarser picture, so it never becomes too big to hand over to the home screen
        val pixels = widthDp * heightDp * density * density
        val d = if (pixels > MAX_PIXELS) density * kotlin.math.sqrt(MAX_PIXELS / pixels) else density
        val w = (widthDp * d).roundToInt().coerceAtLeast(1)
        val h = (heightDp * d).roundToInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        draw(Canvas(bmp), w.toFloat(), h.toFloat(), RADIUS_DP * d, edgeColor(tone, light), d, light)
        return bmp
    }

    private const val MAX_PIXELS = 700_000f

    private fun draw(canvas: Canvas, w: Float, h: Float, radius: Float, color: Int, d: Float, light: Boolean) {
        // A soft glow inward from the edge
        val shape = Path().apply { addRoundRect(0f, 0f, w, h, radius, radius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(shape)
        for ((blur, share) in listOf(Pair(3.8f, 0.5f), Pair(11.2f, 0.75f))) {
            canvas.drawPath(shape, line(5.3f * d).apply {
                this.color = alpha(color, share * STRENGTH * if (light) 0.95f else 0.8f)
                maskFilter = BlurMaskFilter(blur * d, BlurMaskFilter.Blur.NORMAL)
            })
        }
        canvas.restore()

        val base = (if (light) 0.62f else 0.34f) * (0.6f + 1.1f * STRENGTH)
        val shine = 0.3f + 0.9f * STRENGTH
        val tint = if (light) Color.WHITE else mix(Color.rgb(0x8F, 0xB6, 0xD6), color, 0.45f)
        val lit = if (light) Color.WHITE else mix(color, Color.WHITE, 0.18f)
        val inset = 0.53f * d
        fun stroke(p: Paint) = canvas.drawRoundRect(inset, inset, w - inset, h - inset, radius - inset, radius - inset, p)
        stroke(line(d).apply { this.color = alpha(tint, base) })

        // Brighter along a part of the top and a part of the bottom, as if light falls on the glass
        fun half(top: Float, bottom: Float, at: FloatArray, alphas: FloatArray) {
            canvas.save()
            canvas.clipRect(0f, top, w, bottom)
            for ((width, share) in listOf(Pair(d * (1f + 0.5f * STRENGTH), 1f), Pair(3f * d, 0.16f), Pair(5.7f * d, 0.1f))) {
                stroke(line(width).apply {
                    shader = LinearGradient(
                        0f, 0f, w, 0f,
                        IntArray(at.size) { alpha(lit, minOf(1f, alphas[it] * shine) * share) }, at, Shader.TileMode.CLAMP,
                    )
                })
            }
            canvas.restore()
        }
        half(0f, h / 2f, floatArrayOf(0f, 0.12f, 0.36f, 0.5f, 0.68f, 1f), floatArrayOf(0.15f, 0.25f, 0.95f, 0.75f, 0.15f, 0.05f))
        half(h / 2f, h, floatArrayOf(0f, 0.3f, 0.55f, 0.7f, 0.9f, 1f), floatArrayOf(0f, 0.1f, 0.85f, 0.75f, 0.2f, 0.15f))
    }
}
