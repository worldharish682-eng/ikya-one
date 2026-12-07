package com.example.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

class ReminderReceiver : BroadcastReceiver() {

    companion object {
        const val CHANNEL_ID = "ikya_reminders"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val EXTRA_SAVED_ITEM_ID = "extra_saved_item_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_WHY = "extra_why"
        const val EXTRA_REPEAT_RULE = "extra_repeat_rule"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.reminder_channel_name),
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = context.getString(R.string.reminder_channel_desc)
                    }
                    manager.createNotificationChannel(channel)
                }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        ensureChannel(context)
        val reminderId = intent.getStringExtra(EXTRA_REMINDER_ID) ?: return
        val savedItemId = intent.getStringExtra(EXTRA_SAVED_ITEM_ID).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Saved Memory"
        val why = intent.getStringExtra(EXTRA_WHY).orEmpty()
        val repeatRule = intent.getStringExtra(EXTRA_REPEAT_RULE) ?: "NONE"

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_SAVED_ITEM_ID, savedItemId)
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            reminderId.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val messageBody = if (why.isNotBlank()) {
            "$why — Ready to revisit?"
        } else {
            "Reminder to revisit \"$title\"."
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("IKYA ONE: $title")
            .setContentText(messageBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(messageBody))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .addAction(0, "Open Saved Item", contentPendingIntent)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(reminderId.hashCode(), notification)

        // Schedule next occurrence if repeating
        ReminderScheduler.rescheduleIfRepeating(
            context = context,
            reminderId = reminderId,
            savedItemId = savedItemId,
            title = title,
            why = why,
            repeatRule = repeatRule
        )
    }
}
