package se.agendawidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * What you've written under Tyck till. Clearing the log only hides it, so it can be undone.
 * The hidden text is deleted for real when something new is written.
 */
object FeedbackLog {
    class Note(val stamp: String, val version: String, val text: String)

    private fun sp(c: Context) = c.getSharedPreferences("feedback", Context.MODE_PRIVATE)

    private fun read(c: Context, key: String): JSONArray = try {
        JSONArray(sp(c).getString(key, "[]") ?: "[]")
    } catch (_: Exception) {
        JSONArray()
    }

    /** Newest first. */
    fun entries(c: Context): List<Note> = read(c, "log").let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }
            .map { Note(it.optString("d"), it.optString("v"), it.optString("t")) }.reversed()
    }

    fun add(c: Context, text: String) {
        val a = read(c, "log")
        a.put(
            JSONObject().put("d", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")))
                .put("v", Changelog.label(Changelog.currentBuild(c))).put("t", text.trim())
        )
        sp(c).edit().putString("log", a.toString()).remove("hidden").apply()
    }

    fun clear(c: Context) = sp(c).edit().putString("hidden", read(c, "log").toString()).remove("log").apply()
    fun canUndo(c: Context) = read(c, "hidden").length() > 0
    fun undo(c: Context) = sp(c).edit().putString("log", read(c, "hidden").toString()).remove("hidden").apply()
}
