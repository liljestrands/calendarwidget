package se.agendawidget

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import se.agendawidget.Ui.dp
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One line in the changelog. [kind] is "new", "improve" or "fix"; [build] is the build it came from. */
class ChangeLine(val kind: String, val text: String, val build: Int)

/** Small updates pooled into one entry, from build [from] to build [to]. */
class ChangeEntry(val from: Int, val to: Int, val fromDate: String, val toDate: String, val title: String, val lines: List<ChangeLine>)

/**
 * Vad är nytt? – the changelog (assets/changelog.json), as in your other apps.
 * Small updates are pooled into one entry anchored on the next bigger change, so an entry can cover
 * several versions. The cloud build stamps the numbers and dates that are null with its own.
 * A popup at start lists everything newer than what you've read, oldest first, with 👍/👎 per line
 * and a comment per entry. The whole history is under Settings.
 */
object Changelog {

    fun currentBuild(ctx: Context): Int = try {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() - CODE_OFFSET else @Suppress("DEPRECATION") (pi.versionCode - CODE_OFFSET)
    } catch (e: Exception) { 0 }

    /** The version code is the build number plus this (see app/build.gradle.kts). */
    private const val CODE_OFFSET = 6

    /** 2.0 is the Glance version, from build 13. */
    fun label(v: Int) = if (v < 13) "1.5.$v" else "2.0.$v"
    fun versionLabel(e: ChangeEntry) = if (e.from == e.to) label(e.from) else "${label(e.from)} – ${label(e.to)}"

    private var cache: List<ChangeEntry>? = null

    fun load(ctx: Context): List<ChangeEntry> {
        cache?.let { return it }
        val current = currentBuild(ctx)
        val list = try {
            val raw = ctx.assets.open("changelog.json").bufferedReader().use { it.readText() }
            val array = JSONObject(raw).getJSONArray("entries")
            fun num(o: JSONObject, key: String): Int = if (!o.has(key) || o.isNull(key)) current else o.optInt(key, current)
            fun rank(kind: String) = when (kind) { "new" -> 0; "improve" -> 1; else -> 2 }
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                val la = o.getJSONArray("lines")
                val lines = (0 until la.length()).map { j ->
                    val l = la.getJSONObject(j)
                    ChangeLine(l.optString("k", "new"), l.getString("t"), num(l, "b"))
                }.sortedBy { rank(it.kind) }
                ChangeEntry(num(o, "from"), num(o, "to"),
                    if (o.isNull("fromDate")) LocalDate.now().toString() else o.optString("fromDate"),
                    if (o.isNull("toDate")) LocalDate.now().toString() else o.optString("toDate"),
                    o.optString("title"), lines)
            }.filter { it.from <= current || current == 0 }.sortedBy { it.from }
        } catch (e: Exception) { emptyList() }
        return list.also { cache = it }
    }

    fun dateRange(e: ChangeEntry): String {
        val fmt = DateTimeFormatter.ofPattern("d MMM", Locale("sv"))
        fun f(s: String) = try { LocalDate.parse(s).format(fmt).replace(".", "") } catch (ex: Exception) { "" }
        val a = f(e.fromDate); val b = f(e.toDate)
        return when {
            a.isEmpty() -> b
            b.isEmpty() || e.fromDate == e.toDate -> a
            else -> "$a – $b"
        }
    }

    // ---------------- what's read, thumbs and comments ----------------

    private fun sp(ctx: Context) = ctx.getSharedPreferences("changelog", Context.MODE_PRIVATE)

    /** Entries up to this build are read. Everything before Vad är nytt? existed counts as read. */
    fun readUpTo(ctx: Context) = sp(ctx).getInt("read_up_to", DEFAULT_READ)
    fun markRead(ctx: Context) = sp(ctx).edit().putInt("read_up_to", currentBuild(ctx)).apply()
    fun unread(ctx: Context) = load(ctx).filter { it.to > readUpTo(ctx) }

    fun lineKey(e: ChangeEntry, i: Int) = "${e.from}_$i"
    fun rating(ctx: Context, key: String) = sp(ctx).getInt("r_$key", 0)
    fun setRating(ctx: Context, key: String, v: Int) = sp(ctx).edit().putInt("r_$key", v).apply()
    fun comment(ctx: Context, e: ChangeEntry) = sp(ctx).getString("c_${e.from}", "") ?: ""
    fun setComment(ctx: Context, e: ChangeEntry, v: String) = sp(ctx).edit().putString("c_${e.from}", v).apply()

    /** The version you had before this one, noted the first time each version runs. */
    private fun previousVersion(ctx: Context): Int {
        val s = sp(ctx); val cur = currentBuild(ctx)
        val last = s.getInt("last_run", 0)
        if (last != cur) s.edit().putInt("last_run", cur).putInt("had", if (last in 1 until cur) last else readUpTo(ctx)).apply()
        return s.getInt("had", readUpTo(ctx))
    }

    /** Text to copy: everything you've written, every thumb and every comment. */
    fun feedbackText(ctx: Context): String = buildString {
        append("Feedback på Agenda ").append(label(currentBuild(ctx))).append("\n")
        for (n in FeedbackLog.entries(ctx)) append("\n").append(n.stamp).append(" (").append(n.version).append(")\n").append(n.text).append("\n")
        for (e in load(ctx).sortedByDescending { it.from }) {
            val part = StringBuilder()
            e.lines.forEachIndexed { i, l ->
                when (rating(ctx, lineKey(e, i))) {
                    1 -> part.append("  Gillar: ").append(l.text).append("\n")
                    -1 -> part.append("  Gillar inte: ").append(l.text).append("\n")
                }
            }
            val c = comment(ctx, e)
            if (c.isNotBlank()) part.append("  Kommentar: ").append(c.trim()).append("\n")
            if (part.isNotEmpty()) append("\n").append(versionLabel(e)).append(" ").append(e.title).append("\n").append(part)
        }
    }

    private const val DEFAULT_READ = 19

    // ---------------- showing it ----------------

    /** Set when you chose Visa igen senare: the popup waits until the app is started again. */
    private var later = false
    private var showing = false

    /** At start: the popup with everything unread, oldest first. */
    fun showUnread(act: Activity, p: Pal) {
        if (later || showing) return
        val list = unread(act)
        if (list.isEmpty()) return
        val cur = currentBuild(act)
        val from = previousVersion(act)
        val read = readUpTo(act)
        val sub = if (from in 1 until cur) "Uppdaterad från ${label(from)} till ${label(cur)}" else "Det här har hänt sedan du läste senast"
        lateinit var d: AlertDialog
        val body = Ui.vbox(act, 12)
        list.forEach { body.addView(entryCard(act, p, it, read)) }
        val content = frame(act, p, "Vad är nytt?", sub, body,
            Ui.button(act, p, "Visa igen senare") { later = true; d.dismiss() },
            Ui.button(act, p, "Läst", filled = true) { markRead(act); d.dismiss() })
        d = Ui.dialog(act, p, content)
        d.setOnCancelListener { later = true }
        d.setOnDismissListener { showing = false }
        showing = true
        d.show()
    }

    /** From Settings: the whole history, newest first. */
    fun showHistory(act: Activity, p: Pal, onDone: () -> Unit = {}) {
        val all = load(act).reversed()
        val read = readUpTo(act)
        lateinit var d: AlertDialog
        val body = Ui.vbox(act, 12)
        if (all.isEmpty()) body.addView(Ui.text(act, "Inga ändringar än.", 14f, p.muted))
        all.forEach { body.addView(entryCard(act, p, it, read)) }
        val buttons = mutableListOf<View>(
            Ui.button(act, p, "Tyck till") { feedback(act, p) },
            Ui.button(act, p, "Stäng", filled = all.none { it.to > read }) { d.dismiss() })
        if (all.any { it.to > read }) buttons += Ui.button(act, p, "Läst", filled = true) { markRead(act); d.dismiss() }
        d = Ui.dialog(act, p, frame(act, p, "Vad är nytt?", "Du har version ${label(currentBuild(act))}", body, *buttons.toTypedArray()))
        d.setOnDismissListener { onDone() }
        d.show()
    }

    private fun frame(act: Activity, p: Pal, title: String, sub: String, body: View, vararg buttons: View): View {
        val outer = Ui.vbox(act).apply { setPadding(act.dp(20), act.dp(20), act.dp(20), act.dp(14)) }
        outer.addView(Ui.text(act, title, 22f, p.text, medium = true))
        outer.addView(Ui.text(act, sub, 13f, p.quiet), Ui.lp().apply { bottomMargin = act.dp(12) })
        // The list takes the space it needs, up to most of the screen, and scrolls beyond that
        val maxH = (act.resources.displayMetrics.heightPixels * 0.62).toInt()
        val scroll = object : ScrollView(act) {
            override fun onMeasure(widthSpec: Int, heightSpec: Int) =
                super.onMeasure(widthSpec, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST))
        }.apply { addView(body); isVerticalScrollBarEnabled = false }
        outer.addView(scroll, Ui.lp())
        outer.addView(Ui.buttonRow(act, *buttons), Ui.lp().apply { topMargin = act.dp(14) })
        return outer
    }

    private fun entryCard(act: Activity, p: Pal, e: ChangeEntry, read: Int): View {
        val card = Ui.vbox(act).apply {
            background = Ui.round(act, p.card, 16f)
            setPadding(act.dp(16), act.dp(14), act.dp(8), act.dp(6))
        }
        val head = Ui.hbox(act).apply { setPadding(0, 0, act.dp(8), 0) }
        head.addView(Ui.text(act, versionLabel(e), 13f, p.muted, medium = true))
        if (e.to > read) head.addView(Ui.badge(act, p), LinearLayout.LayoutParams(-2, -2).apply { marginStart = act.dp(8) })
        head.addView(View(act), Ui.lp(w = 0, weight = 1f))
        head.addView(Ui.text(act, dateRange(e), 12f, p.quiet))
        card.addView(head)
        card.addView(Ui.text(act, e.title, 17f, p.text, medium = true).apply { setPadding(0, act.dp(2), act.dp(8), act.dp(2)) })
        e.lines.forEachIndexed { i, l -> card.addView(lineRow(act, p, lineKey(e, i), l, l.build > read)) }
        val shown = Ui.text(act, "", 13f, p.muted, italic = true).apply { setPadding(0, act.dp(6), act.dp(8), 0) }
        fun showComment() { val c = comment(act, e).trim(); shown.text = c; shown.visibility = if (c.isEmpty()) View.GONE else View.VISIBLE }
        showComment()
        card.addView(shown)
        card.addView(Ui.link(act, p, "Kommentera") { commentDialog(act, p, e) { showComment() } })
        return card
    }

    private fun lineRow(act: Activity, p: Pal, key: String, l: ChangeLine, isNew: Boolean): View {
        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
        val left = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP; setPadding(0, act.dp(8), 0, 0) }
        if (isNew) left.addView(Ui.badge(act, p), LinearLayout.LayoutParams(-2, -2).apply { marginEnd = act.dp(8); topMargin = act.dp(1) })
        left.addView(Ui.text(act, l.text, 14f, p.text), Ui.lp(w = 0, weight = 1f))
        row.addView(left, Ui.lp(w = 0, weight = 1f))
        val thumbs = Ui.hbox(act)
        fun fill() {
            thumbs.removeAllViews()
            val r = rating(act, key)
            thumbs.addView(Ui.icon(act, if (r > 0) R.drawable.ic_thumb_up_filled else R.drawable.ic_thumb_up,
                if (r > 0) p.accent else p.quiet, if (r > 0) "Ta bort bra" else "Bra") { setRating(act, key, if (r == 1) 0 else 1); fill() })
            thumbs.addView(Ui.icon(act, if (r < 0) R.drawable.ic_thumb_down_filled else R.drawable.ic_thumb_down,
                if (r < 0) p.error else p.quiet, if (r < 0) "Ta bort mindre bra" else "Mindre bra") { setRating(act, key, if (r == -1) 0 else -1); fill() })
        }
        fill()
        row.addView(thumbs)
        return row
    }

    private fun textDialog(act: Activity, p: Pal, title: String, hint: String, initial: String, confirm: String, onConfirm: (String) -> Unit) {
        val box = Ui.vbox(act, 10).apply { setPadding(act.dp(22), act.dp(20), act.dp(22), act.dp(14)) }
        box.addView(Ui.text(act, title, 17f, p.text, medium = true))
        val input = EditText(act).apply {
            setText(initial); this.hint = hint
            setTextColor(p.text); setHintTextColor(p.quiet); textSize = 14.5f
            background = Ui.round(act, p.card, 12f)
            setPadding(act.dp(12), act.dp(10), act.dp(12), act.dp(10))
            minLines = 3; gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        box.addView(input)
        lateinit var d: AlertDialog
        box.addView(Ui.buttonRow(act,
            Ui.button(act, p, "Avbryt") { d.dismiss() },
            Ui.button(act, p, confirm, filled = true) { d.dismiss(); onConfirm(input.text.toString()) }))
        d = Ui.dialog(act, p, box)
        d.show()
    }

    private fun commentDialog(act: Activity, p: Pal, e: ChangeEntry, onSaved: () -> Unit) =
        textDialog(act, p, "Kommentera ${versionLabel(e)}", "Vad tycker du om det här?", comment(act, e), "Spara") {
            setComment(act, e, it); onSaved()
        }

    /** Tyck till: write something, which is kept in the feedback log in settings. */
    fun feedback(act: Activity, p: Pal, onSaved: () -> Unit = {}) =
        textDialog(act, p, "Tyck till", "Skriv vad du vill.", "", "Spara") {
            if (it.isNotBlank()) { FeedbackLog.add(act, it); onSaved() }
        }
}
