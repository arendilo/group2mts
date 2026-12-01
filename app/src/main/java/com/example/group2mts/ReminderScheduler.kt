package com.example.group2mts

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

object ReminderScheduler {

    const val PREFS = "gluggo_prefs"
    const val KEY_ENABLED = "reminder_enabled"
    const val CHANNEL_ID = "drink_reminders"

    const val START_HOUR = 8
    const val END_HOUR = 22

    const val INTERVAL_MS = 2 * AlarmManager.INTERVAL_HOUR

    private const val REQUEST_CODE = 1001

    // Custom reminder window (minutes since midnight), set from the Profile page.
    private const val KEY_START_MIN = "reminder_start_min"
    private const val KEY_END_MIN = "reminder_end_min"

    fun getStartMinutes(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_START_MIN, START_HOUR * 60)

    fun getEndMinutes(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_END_MIN, END_HOUR * 60)

    fun setWindow(context: Context, startMin: Int, endMin: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_START_MIN, startMin).putInt(KEY_END_MIN, endMin).apply()
    }

    fun schedule(context: Context) {
        createChannel(context)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + INTERVAL_MS,
            INTERVAL_MS,
            pendingIntent(context)
        )
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pendingIntent(context))
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (enabled) schedule(context) else cancel(context)
    }

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID, "Drink reminders", NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = "A friendly nudge to drink water" }
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(channel)
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}
