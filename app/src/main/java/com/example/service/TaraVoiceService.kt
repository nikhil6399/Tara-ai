package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.TaraApplication

class TaraVoiceService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP_SERVICE) {
            releaseWakeLock()
            (application as? TaraApplication)?.voiceOrchestrator?.speechRecognizer?.stopAlwaysOn()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildServiceNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        acquireWakeLock()

        val app = application as? TaraApplication
        if (action == ACTION_SPEAK_REMINDER) {
            val title = intent?.getStringExtra(TaraReminderReceiver.EXTRA_REMINDER_TITLE) ?: "Daily Task"
            app?.voiceOrchestrator?.speakReminderOutLoud(title)
        } else {
            // Ensure always-on speech recognizer is running even if app was swiped/backgrounded
            app?.let {
                val lang = it.preferencesManager.voiceSettings.value.languageCode
                it.voiceOrchestrator.speechRecognizer.startAlwaysOn(lang)
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        releaseWakeLock()
        (application as? TaraApplication)?.voiceOrchestrator?.speechRecognizer?.stopAlwaysOn()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TaraAI::AlwaysOnVoiceLock")?.apply {
                    setReferenceCounted(false)
                    acquire(10 * 60 * 60 * 1000L) // Up to 10 hours while foreground service runs
                }
            }
        } catch (_: Exception) {}
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {}
        wakeLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "TARA AI Always-On Voice",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Keeps TARA listening in background so saying 'Tara' wakes and assists you anytime"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun buildServiceNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this, 0, openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, TaraVoiceService::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("TARA AI is Always Listening ❤️")
            .setContentText("Say \"Tara\" anytime — even in background")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(openPendingIntent)
            .addAction(0, "Pause Mic", stopPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "tara_voice_service_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START_SERVICE = "com.example.tara.START_VOICE_SERVICE"
        const val ACTION_STOP_SERVICE = "com.example.tara.STOP_VOICE_SERVICE"
        const val ACTION_SPEAK_REMINDER = "com.example.tara.SPEAK_REMINDER"

        fun start(context: Context) {
            try {
                val intent = Intent(context, TaraVoiceService::class.java).apply {
                    action = ACTION_START_SERVICE
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {}
        }

        fun stop(context: Context) {
            try {
                // stopService is allowed during Activity.onStop and guarantees
                // the microphone foreground service is torn down with the UI.
                context.stopService(Intent(context, TaraVoiceService::class.java))
            } catch (_: Exception) {}
        }
    }
}
