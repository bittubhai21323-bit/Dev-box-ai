package com.example.devboxai

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.devboxai.productivity.ReminderScheduler
import com.example.devboxai.productivity.RoutineScheduler
import com.example.devboxai.worker.DailyWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        // App update (MY_PACKAGE_REPLACED) ke baad bhi alarms dobara pakke
        // karo — Boss CI se baar-baar update karta hai.
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED &&
            intent?.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return
        val appContext = context.applicationContext
        NotificationHelper.createChannel(appContext)
        WorkManager.getInstance(appContext)
            .enqueue(OneTimeWorkRequestBuilder<DailyWorker>().build())

        // Restart background wake-word listening after reboot (best effort —
        // mic FGS start can be restricted on some Android versions)
        try {
            val svc = Intent(appContext, com.example.devboxai.voice.WakeWordService::class.java)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                appContext.startForegroundService(svc)
            } else {
                appContext.startService(svc)
            }
        } catch (_: Exception) {}

        // goAsync ke bina onReceive khatm hote hi process mar sakta tha —
        // DB padhne se pehle hi reminders reschedule hue bina reh jate the.
        val pending = goAsync()
        val app = appContext as DevBoxApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                runCatching {
                    app.db.reminderDao().all().first().forEach { r ->
                        if (r.active && r.triggerAt > System.currentTimeMillis())
                            ReminderScheduler.schedule(appContext, r)
                    }
                    app.db.routineDao().all().first().forEach { r ->
                        if (r.active) RoutineScheduler.schedule(appContext, r)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
