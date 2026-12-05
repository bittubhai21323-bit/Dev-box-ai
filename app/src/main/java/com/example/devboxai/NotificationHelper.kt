package com.example.devboxai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.app.NotificationManagerCompat
import java.util.concurrent.atomic.AtomicInteger

object NotificationHelper {

    const val CHANNEL = "devbox_channel"

    // Har show() par avatar bitmap dobara decode hota tha (main thread par
    // jank + GC) — ek baar decode karke cache rakho.
    @Volatile private var cachedIcon: Bitmap? = null

    // Pehle id time-based tha — ek hi millisecond me do notifications ek
    // dusre ko overwrite kar dete the. Ab badhta hua counter.
    private val idCounter = AtomicInteger(1000)

    fun createChannel(context: Context) {
        val mgr = context.getSystemService(NotificationManager::class.java) ?: return
        if (mgr.getNotificationChannel(CHANNEL) == null) {
            mgr.createNotificationChannel(
                NotificationChannel(CHANNEL, "DevBox", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    private fun largeIcon(context: Context): Bitmap? {
        cachedIcon?.let { return it }
        val decoded = try {
            BitmapFactory.decodeResource(context.resources, R.drawable.avatar)
        } catch (_: Exception) {
            null
        }
        cachedIcon = decoded
        return decoded
    }

    fun show(context: Context, title: String, text: String) {
        createChannel(context)
        val notif = Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setLargeIcon(largeIcon(context))
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context)
                .notify(idCounter.incrementAndGet(), notif)
        } catch (_: SecurityException) {}
    }
}
