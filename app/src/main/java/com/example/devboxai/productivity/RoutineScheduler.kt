package com.example.devboxai.productivity

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.devboxai.data.Routine
import java.util.Calendar

object RoutineScheduler {

    // Reminder se alag action + requestCode range — warna ek hi id wala
    // reminder aur routine ek dusre ka PendingIntent overwrite kar dete the.
    const val ACTION = "com.example.devboxai.ROUTINE"
    private const val REQUEST_CODE_OFFSET = 1_000_000

    private fun pendingIntent(context: Context, id: Long, title: String?): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION)
        if (title != null) intent.putExtra("title", title)
        return PendingIntent.getBroadcast(
            context, id.toInt() + REQUEST_CODE_OFFSET, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun schedule(context: Context, routine: Routine) {
        if (!routine.active) return
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, routine.hour)
            set(Calendar.MINUTE, routine.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis < System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1)
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pendingIntent(context, routine.id, "Routine: ${routine.name}")
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, cal.timeInMillis,
            AlarmManager.INTERVAL_DAY, pi)
    }

    fun cancel(context: Context, id: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pendingIntent(context, id, null))
    }
}
