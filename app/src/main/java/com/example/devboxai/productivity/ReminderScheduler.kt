package com.example.devboxai.productivity

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.devboxai.NotificationHelper
import com.example.devboxai.data.Reminder

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("title") ?: "Reminder"
        NotificationHelper.show(context, "Reminder", title)
    }
}

object ReminderScheduler {

    // Reminder aur Routine dono ReminderReceiver ko hi bulate hain — bina
    // alag action/requestCode ke ek hi id wala reminder aur routine ek
    // dusre ka PendingIntent overwrite kar dete the.
    const val ACTION = "com.example.devboxai.REMINDER"

    private fun pendingIntent(context: Context, id: Long, title: String?): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION)
        if (title != null) intent.putExtra("title", title)
        return PendingIntent.getBroadcast(
            context, id.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun schedule(context: Context, reminder: Reminder) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pendingIntent(context, reminder.id, reminder.title)
        try {
            // API 31+ par exact alarm permission na ho to SecurityException
            // aata tha — pehle check karke inexact par gir jao.
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                am.canScheduleExactAlarms()
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.triggerAt, pi)
            } else {
                am.set(AlarmManager.RTC_WAKEUP, reminder.triggerAt, pi)
            }
        } catch (_: SecurityException) {
            am.set(AlarmManager.RTC_WAKEUP, reminder.triggerAt, pi)
        }
    }

    fun cancel(context: Context, id: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pendingIntent(context, id, null))
    }
}
