package com.example.service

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
import com.example.TaraApplication
import com.example.automation.ReminderScheduler
import com.example.data.model.DailyReminder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class TaraReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return

        if (action == Intent.ACTION_BOOT_COMPLETED) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val app = context.applicationContext as? TaraApplication
                    val enabled = app?.database?.taraDao()?.getEnabledReminders() ?: emptyList()
                    val scheduler = ReminderScheduler(context)
                    enabled.forEach { scheduler.scheduleReminder(it.toModel()) }
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }

        if (action == ACTION_TRIGGER_REMINDER) {
            val id = intent.getStringExtra(EXTRA_REMINDER_ID) ?: return
            val title = intent.getStringExtra(EXTRA_REMINDER_TITLE) ?: "Daily Reminder"
            val hour = intent.getIntExtra(EXTRA_REMINDER_HOUR, 8)
            val minute = intent.getIntExtra(EXTRA_REMINDER_MINUTE, 0)
            val isDaily = intent.getBooleanExtra(EXTRA_REMINDER_IS_DAILY, true)

            showReminderNotification(context, id, title)

            // Speak the reminder out loud via foreground voice service
            val speakIntent = Intent(context, TaraVoiceService::class.java).apply {
                this.action = TaraVoiceService.ACTION_SPEAK_REMINDER
                putExtra(EXTRA_REMINDER_TITLE, title)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(speakIntent)
                } else {
                    context.startService(speakIntent)
                }
            } catch (_: Exception) {
                (context.applicationContext as? TaraApplication)
                    ?.voiceOrchestrator
                    ?.speakReminderOutLoud(title)
            }

            // Reschedule for tomorrow if daily
            if (isDaily) {
                ReminderScheduler(context).scheduleReminder(
                    DailyReminder(
                        id = id,
                        title = title,
                        hour = hour,
                        minute = minute,
                        isDaily = true,
                        isEnabled = true
                    )
                )
            }
        }
    }

    private fun showReminderNotification(context: Context, id: String, title: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channelId = "tara_daily_reminders"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "TARA Daily Voice Reminders",
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(channel)
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context, id.hashCode(), openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("TARA Daily Reminder ❤️")
            .setContentText(title)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        manager.notify(id.hashCode(), notification)
    }

    companion object {
        const val ACTION_TRIGGER_REMINDER = "com.example.tara.TRIGGER_REMINDER"
        const val EXTRA_REMINDER_ID = "reminder_id"
        const val EXTRA_REMINDER_TITLE = "reminder_title"
        const val EXTRA_REMINDER_HOUR = "reminder_hour"
        const val EXTRA_REMINDER_MINUTE = "reminder_minute"
        const val EXTRA_REMINDER_IS_DAILY = "reminder_is_daily"
    }
}
