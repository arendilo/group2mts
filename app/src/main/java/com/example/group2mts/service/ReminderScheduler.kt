package com.example.group2mts.service

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.group2mts.data.Profile
import java.util.Calendar
import java.util.Locale

object ReminderScheduler {

    const val PREFS = "gluggo_prefs"
    const val CHANNEL_ID = "drink_reminders"

    const val START_HOUR = 8
    const val END_HOUR = 22

    private const val REQUEST_CODE = 1001
    private const val KEY_ACTIVE_USER = "active_user_id"
    private const val KEY_ENABLED_PREFIX = "reminder_enabled_"
    private const val KEY_START_PREFIX = "reminder_start_min_"
    private const val KEY_END_PREFIX = "reminder_end_min_"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun setActiveUser(context: Context, userId: String?) {
        prefs(context).edit().putString(KEY_ACTIVE_USER, userId).apply()
    }

    fun getActiveUser(context: Context): String? =
        prefs(context).getString(KEY_ACTIVE_USER, null)?.takeIf { it.isNotBlank() }

    private fun enabledKey(userId: String) = "$KEY_ENABLED_PREFIX$userId"
    private fun startKey(userId: String) = "$KEY_START_PREFIX$userId"
    private fun endKey(userId: String) = "$KEY_END_PREFIX$userId"

    fun getStartMinutes(context: Context): Int {
        val uid = getActiveUser(context) ?: return START_HOUR * 60
        return prefs(context).getInt(startKey(uid), START_HOUR * 60)
    }

    fun getEndMinutes(context: Context): Int {
        val uid = getActiveUser(context) ?: return END_HOUR * 60
        return prefs(context).getInt(endKey(uid), END_HOUR * 60)
    }

    fun setWindow(context: Context, startMin: Int, endMin: Int) {
        val uid = getActiveUser(context) ?: return
        prefs(context).edit()
            .putInt(startKey(uid), startMin)
            .putInt(endKey(uid), endMin)
            .apply()
        if (isEnabled(context)) {
            schedule(context)
        }
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        val uid = getActiveUser(context) ?: return
        prefs(context).edit().putBoolean(enabledKey(uid), enabled).apply()
        if (enabled) schedule(context) else cancel(context)
    }

    fun isEnabled(context: Context): Boolean {
        val uid = getActiveUser(context) ?: return false
        return prefs(context).getBoolean(enabledKey(uid), false)
    }

    fun syncFromProfile(context: Context, profile: Profile) {
        setActiveUser(context, profile.id)
        val startMin = parseTimeToMinutes(profile.reminderStartTime, START_HOUR * 60)
        val endMin = parseTimeToMinutes(profile.reminderEndTime, END_HOUR * 60)
        prefs(context).edit()
            .putInt(startKey(profile.id), startMin)
            .putInt(endKey(profile.id), endMin)
            .putBoolean(enabledKey(profile.id), profile.reminderEnabled)
            .apply()

        if (profile.reminderEnabled) {
            schedule(context)
        } else {
            cancel(context)
        }
    }

    fun onLogout(context: Context) {
        cancel(context)
        setActiveUser(context, null)
    }

    fun schedule(context: Context) {
        if (!isEnabled(context)) {
            cancel(context)
            return
        }
        createChannel(context)
        val startMin = getStartMinutes(context)
        val endMin = getEndMinutes(context)
        if (endMin <= startMin) return

        val triggerAtMillis = computeNextTriggerMillis(Calendar.getInstance(), startMin, endMin)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pendingIntent(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        } else {
            am.setExact(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pendingIntent(context))
    }

    fun minutesToSqlTime(totalMinutes: Int): String {
        val h = (totalMinutes / 60) % 24
        val m = totalMinutes % 60
        return String.format(Locale.US, "%02d:%02d:00", h, m)
    }

    private fun parseTimeToMinutes(sqlTime: String?, fallback: Int): Int {
        if (sqlTime.isNullOrBlank()) return fallback
        val parts = sqlTime.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return fallback
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return h * 60 + m
    }

    private fun computeNextTriggerMillis(now: Calendar, startMin: Int, endMin: Int): Long {
        val evenHourSlots = (0..22 step 2).map { it * 60 }.filter { it in startMin..endMin }
        val slots = (listOf(startMin) + evenHourSlots).distinct().sorted()

        for (slotMin in slots) {
            val candidate = (now.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, slotMin / 60)
                set(Calendar.MINUTE, slotMin % 60)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (candidate.timeInMillis > now.timeInMillis + 1_000L) {
                return candidate.timeInMillis
            }
        }

        val firstSlot = slots.first()
        return (now.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, firstSlot / 60)
            set(Calendar.MINUTE, firstSlot % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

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