package se.agendawidget

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The look of the settings screen and its dialogs: the widget's own colours and shapes,
 * in dark or light, following the theme setting (Dark, Light or Auto).
 */
class Pal(
    val bg: Int, val card: Int, val sel: Int, val text: Int, val muted: Int, val quiet: Int,
    val line: Int, val accent: Int, val onAccent: Int, val error: Int, val light: Boolean,
)

object Ui {
    /** The settings screen's palette, as the dialogs need it. */
    fun pal(p: Palette) = Pal(
        p.background, p.surface, p.divider, p.primary, p.secondary, p.quiet, p.divider, p.accent, p.onAccent,
        if (p.dark) 0xFFE8806F.toInt() else 0xFFC0473A.toInt(), !p.dark,
    )

    fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    fun Context.dpf(v: Float) = v * resources.displayMetrics.density

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f) =
        LinearLayout.LayoutParams(w, h, weight)

    fun round(ctx: Context, color: Int, radiusDp: Float, stroke: Int = 0): GradientDrawable = GradientDrawable().apply {
        setColor(color); cornerRadius = ctx.dpf(radiusDp)
        if (stroke != 0) setStroke(ctx.dp(1), stroke)
    }

    fun vbox(ctx: Context, gapDp: Int = 0) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        if (gapDp > 0) {
            showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
            dividerDrawable = GradientDrawable().apply { setSize(1, ctx.dp(gapDp)); setColor(Color.TRANSPARENT) }
        }
    }

    fun hbox(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    fun text(ctx: Context, s: CharSequence, sizeSp: Float, color: Int, medium: Boolean = false, italic: Boolean = false) = TextView(ctx).apply {
        text = s; textSize = sizeSp; setTextColor(color)
        typeface = Typeface.create(if (medium) "sans-serif-medium" else "sans-serif", if (italic) Typeface.ITALIC else Typeface.NORMAL)
        setLineSpacing(0f, 1.15f)
    }

    /** Small grey heading above a group of settings. */
    fun label(ctx: Context, p: Pal, s: String) = text(ctx, s, 12.5f, p.quiet)

    /** A heading plus its content, as one block. */
    fun section(ctx: Context, p: Pal, title: String, vararg content: View) = vbox(ctx, 8).apply {
        addView(label(ctx, p, title))
        content.forEach { addView(it) }
    }

    /** A rounded button: filled in the accent colour for the main action, or quiet. */
    fun button(ctx: Context, p: Pal, s: String, filled: Boolean = false, danger: Boolean = false, onClick: () -> Unit) =
        text(ctx, s, 14f, if (filled) p.onAccent else if (danger) p.error else p.text, medium = true).apply {
            gravity = Gravity.CENTER
            background = round(ctx, if (filled) p.accent else p.card, 100f)
            setPadding(ctx.dp(18), ctx.dp(11), ctx.dp(18), ctx.dp(11))
            isClickable = true
            setOnClickListener { onClick() }
        }

    /** A text-only link in the accent colour. */
    fun link(ctx: Context, p: Pal, s: String, onClick: () -> Unit) = text(ctx, s, 13.5f, p.accent).apply {
        setPadding(0, ctx.dp(6), 0, ctx.dp(6))
        setOnClickListener { onClick() }
    }

    fun divider(ctx: Context, p: Pal) = View(ctx).apply {
        setBackgroundColor(p.line)
        layoutParams = lp(h = ctx.dp(1))
    }

    /** A round icon button (the outline thumbs). */
    fun icon(ctx: Context, res: Int, tint: Int, desc: String, sizeDp: Int = 34, iconDp: Int = 17, onClick: () -> Unit) = ImageView(ctx).apply {
        setImageResource(res)
        setColorFilter(tint, PorterDuff.Mode.SRC_IN)
        contentDescription = desc
        val pad = ctx.dp((sizeDp - iconDp) / 2)
        setPadding(pad, pad, pad, pad)
        layoutParams = LinearLayout.LayoutParams(ctx.dp(sizeDp), ctx.dp(sizeDp))
        setOnClickListener { onClick() }
    }

    /** "Ny" in a small filled pill. */
    fun badge(ctx: Context, p: Pal, s: String = "Ny") = text(ctx, s, 10.5f, p.onAccent, medium = true).apply {
        background = round(ctx, p.accent, 100f)
        setPadding(ctx.dp(7), ctx.dp(1), ctx.dp(7), ctx.dp(2))
    }

    /** A dialog in the app's own colours, with our own content and buttons (no system title bar). */
    fun dialog(act: Activity, p: Pal, content: View, cancelable: Boolean = true): AlertDialog {
        val d = AlertDialog.Builder(act, if (p.light) android.R.style.Theme_Material_Light_Dialog_Alert else android.R.style.Theme_Material_Dialog_Alert)
            .setView(content)
            .setCancelable(cancelable)
            .create()
        d.window?.setBackgroundDrawable(round(act, p.bg, 22f, stroke = p.line))
        return d
    }

    /** A row of dialog buttons, right-aligned (quiet first, main action last). */
    fun buttonRow(ctx: Context, vararg buttons: View) = hbox(ctx).apply {
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        buttons.forEachIndexed { i, b ->
            addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                if (i > 0) marginStart = ctx.dp(8)
            })
        }
    }

    /** A plain question with two answers, in the app's look. */
    fun confirm(act: Activity, p: Pal, title: String, message: String, yes: String, no: String, danger: Boolean = false, onYes: () -> Unit) {
        val box = vbox(act, 8).apply { setPadding(act.dp(22), act.dp(20), act.dp(22), act.dp(16)) }
        box.addView(text(act, title, 17f, p.text, medium = true))
        box.addView(text(act, message, 13.5f, p.muted))
        lateinit var d: AlertDialog
        box.addView(buttonRow(act,
            button(act, p, no) { d.dismiss() },
            button(act, p, yes, filled = !danger, danger = danger) { d.dismiss(); onYes() }),
            lp().apply { topMargin = act.dp(10) })
        d = dialog(act, p, box)
        d.show()
    }
}
