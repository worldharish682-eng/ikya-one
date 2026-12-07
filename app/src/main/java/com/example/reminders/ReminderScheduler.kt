package com.example.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.data.model.MemoryReminder
import com.example.data.model.RepeatRule
import java.util.Calendar
import java.util.TimeZone

object ReminderScheduler {

    fun scheduleReminder(context: Context, reminder: MemoryReminder) {
        if (reminder.triggerAtMillis <= System.currentTimeMillis()) return
        ReminderReceiver.ensureChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(ReminderReceiver.EXTRA_REMINDER_ID, reminder.id)
            putExtra(ReminderReceiver.EXTRA_SAVED_ITEM_ID, reminder.savedItemId)
            putExtra(ReminderReceiver.EXTRA_TITLE, reminder.savedItemTitle)
            putExtra(ReminderReceiver.EXTRA_WHY, reminder.whyText)
            putExtra(ReminderReceiver.EXTRA_REPEAT_RULE, reminder.repeatRule)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            reminder.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            reminder.triggerAtMillis,
            pendingIntent
        )
    }

    fun cancelReminder(context: Context, reminderId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            reminderId.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    fun rescheduleIfRepeating(
        context: Context,
        reminderId: String,
        savedItemId: String,
        title: String,
        why: String,
        repeatRule: String
    ) {
        val rule = RepeatRule.fromRaw(repeatRule)
        if (rule == RepeatRule.NONE) return
        val cal = Calendar.getInstance(TimeZone.getDefault())
        when (rule) {
            RepeatRule.DAILY, RepeatRule.FREE_TIME -> cal.add(Calendar.DAY_OF_YEAR, 1)
            RepeatRule.WEEKLY -> cal.add(Calendar.WEEK_OF_YEAR, 1)
            RepeatRule.MONTHLY -> cal.add(Calendar.MONTH, 1)
            RepeatRule.NONE -> return
        }
        val nextReminder = MemoryReminder(
            id = reminderId,
            savedItemId = savedItemId,
            savedItemTitle = title,
            whyText = why,
            triggerAtMillis = cal.timeInMillis,
            timezoneId = TimeZone.getDefault().id,
            repeatRule = rule.name
        )
        scheduleReminder(context, nextReminder)
    }

    fun computeFreeTimeMillis(freeStartHour: Int, freeEndHour: Int): Long {
        val now = Calendar.getInstance(TimeZone.getDefault())
        val target = Calendar.getInstance(TimeZone.getDefault()).apply {
            set(Calendar.HOUR_OF_DAY, freeStartHour.coerceIn(0, 23))
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (target.timeInMillis <= now.timeInMillis + 60_000L) {
            val currentHour = now.get(Calendar.HOUR_OF_DAY)
            if (currentHour in freeStartHour until freeEndHour) {
                return now.timeInMillis + 15 * 60_000L
            }
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        return target.timeInMillis
    }

    fun sendTestNotification(context: Context, itemId: String, title: String, why: String) {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(ReminderReceiver.EXTRA_REMINDER_ID, "test_${System.currentTimeMillis()}")
            putExtra(ReminderReceiver.EXTRA_SAVED_ITEM_ID, itemId)
            putExtra(ReminderReceiver.EXTRA_TITLE, title)
            putExtra(ReminderReceiver.EXTRA_WHY, why)
            putExtra(ReminderReceiver.EXTRA_REPEAT_RULE, RepeatRule.NONE.name)
        }
        ReminderReceiver().onReceive(context, intent)
    }
}
