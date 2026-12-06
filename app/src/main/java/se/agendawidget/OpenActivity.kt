package se.agendawidget

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/** Invisible hop from a widget tap to the calendar app (event, or a day). */
class OpenActivity : Activity() {
    companion object {
        const val ACTION_TODAY = "se.agendawidget.OPEN_TODAY"
        const val ACTION_NEW_EVENT = "se.agendawidget.NEW_EVENT"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == ACTION_NEW_EVENT) {
            try {
                startActivity(
                    Intent(Intent.ACTION_INSERT, android.provider.CalendarContract.Events.CONTENT_URI)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(this, "Hittade ingen kalenderapp", Toast.LENGTH_SHORT).show()
            }
            finish()
            return
        }
        val data = if (intent?.action == ACTION_TODAY) {
            android.net.Uri.parse("content://com.android.calendar/time/${System.currentTimeMillis()}")
        } else intent?.data
        if (data != null) {
            val target = Intent(Intent.ACTION_VIEW, data).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            intent.extras?.let { target.putExtras(it) }
            try {
                startActivity(target)
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(this, "Hittade ingen kalenderapp", Toast.LENGTH_SHORT).show()
            }
        }
        finish()
    }
}
