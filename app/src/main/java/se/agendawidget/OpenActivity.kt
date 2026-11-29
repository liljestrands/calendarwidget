package se.agendawidget

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/** Invisible hop from a widget tap to the calendar app (event, or a day). */
class OpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val data = intent?.data
        if (data != null) {
            val target = Intent(Intent.ACTION_VIEW, data).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            intent.extras?.let { target.putExtras(it) }
            try {
                startActivity(target)
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(this, "No calendar app found", Toast.LENGTH_SHORT).show()
            }
        }
        finish()
    }
}
