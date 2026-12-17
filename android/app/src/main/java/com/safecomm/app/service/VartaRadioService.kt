package com.safecomm.app.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.safecomm.app.MainActivity
import com.safecomm.app.SafeCommApplication

/**
 * 24/7 Always-On Foreground Service for Varta GO PTT.
 * Keeps CPU, network sockets, and incoming voice/hazard reception alive
 * across Activity closure, swipe-away from Recents, and device reboots.
 */
class VartaRadioService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    @Volatile private var stoppedExplicitly = false

    companion object {
        private const val TAG = "VartaService"
        const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "varta_ptt_channel"
        private const val CHANNEL_NAME = "Varta GO - Активный эфир"

        const val ACTION_START = "com.safecomm.app.service.START"
        const val ACTION_UPDATE = "com.safecomm.app.service.UPDATE"
        const val ACTION_STOP = "com.safecomm.app.service.STOP"
        const val EXTRA_SECTOR = "extra_sector"
        const val EXTRA_CALLSIGN = "extra_callsign"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context, sector: String = "", callSign: String = "") {
            val intent = Intent(context, VartaRadioService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SECTOR, sector)
                putExtra(EXTRA_CALLSIGN, callSign)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun updateNotificationIfRunning(context: Context, sector: String, callSign: String) {
            if (!isRunning) return
            try {
                val manager = context.getSystemService(NotificationManager::class.java) ?: return
                manager.notify(NOTIFICATION_ID, buildNotification(context, sector, callSign))
            } catch (_: Exception) {}
        }

        fun stop(context: Context) {
            val intent = Intent(context, VartaRadioService::class.java).apply {
                action = ACTION_STOP
            }
            context.stopService(intent)
        }

        private fun buildNotification(context: Context, sector: String, callSign: String): Notification {
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val cleanSector = sector.trim()
            val cleanCallSign = callSign.trim().ifBlank { "Оператор" }
            val title = if (cleanSector.isNotBlank()) "🛡️ $cleanSector" else "🛡️ Varta GO"
            val subtitle = if (cleanSector.isNotBlank()) {
                "👤 $cleanCallSign • В эфире 🟢"
            } else {
                "👤 $cleanCallSign • Активна в памяти 🟢"
            }

            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(subtitle)
                .setSmallIcon(android.R.drawable.stat_sys_speakerphone)
                .setOngoing(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(pendingIntent)
                .build()
        }

        fun scheduleWatchdogRestart(context: Context, delayMs: Long = 1500L) {
            try {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
                val restartIntent = Intent(context, BootReceiver::class.java).apply {
                    action = BootReceiver.ACTION_RESTART_RADIO
                }
                val pi = PendingIntent.getBroadcast(
                    context,
                    9012,
                    restartIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                val triggerAt = SystemClock.elapsedRealtime() + delayMs
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                } else {
                    alarmManager.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to schedule watchdog restart: ${e.message}")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        acquireLocks()
        createNotificationChannel()
        SafeCommApplication.from(this).ensureRuntimeActive()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stoppedExplicitly = true
            isRunning = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!SafeCommApplication.isKeepInMemoryEnabled(this)) {
            stoppedExplicitly = true
            isRunning = false
            stopSelf()
            return START_NOT_STICKY
        }

        stoppedExplicitly = false
        isRunning = true
        val app = SafeCommApplication.from(this)
        app.ensureRuntimeActive()

        val sector = intent?.getStringExtra(EXTRA_SECTOR)?.takeIf { it.isNotBlank() }
            ?: app.telegramClient.communityLinkOrTag
        val callSign = intent?.getStringExtra(EXTRA_CALLSIGN)?.takeIf { it.isNotBlank() }
            ?: app.telegramClient.callSign

        val notification = buildNotification(this, sector, callSign)
        try {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed: ${e.message}", e)
        }

        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (!stoppedExplicitly &&
            SafeCommApplication.hasAppLaunchedBefore(this) &&
            SafeCommApplication.isKeepInMemoryEnabled(this)
        ) {
            Log.d(TAG, "App task swiped away — scheduling service persistence watchdog")
            scheduleWatchdogRestart(this, 1000L)
        } else {
            stopSelf()
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        super.onTimeout(startId, fgsType)
        Log.w(TAG, "Foreground service timeout reached for type=$fgsType; rescheduling...")
        if (!stoppedExplicitly &&
            SafeCommApplication.hasAppLaunchedBefore(this) &&
            SafeCommApplication.isKeepInMemoryEnabled(this)
        ) {
            scheduleWatchdogRestart(this, 1500L)
        }
        stopSelf()
    }

    private fun acquireLocks() {
        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "VartaRadio::AlwaysOnWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire(24 * 60 * 60 * 1000L) // 24 hours safety timeout
            }

            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val wifiMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wifiManager.createWifiLock(wifiMode, "VartaRadio::WifiLock").apply {
                setReferenceCounted(false)
                acquire()
            }
            Log.d(TAG, "WakeLock & WifiLock acquired successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error acquiring locks", e)
        }
    }

    private fun releaseLocks() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
            wifiLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {}
        wakeLock = null
        wifiLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Поддержание рации и тревожных сигналов в активном состоянии 24/7"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
        releaseLocks()
        if (!stoppedExplicitly &&
            SafeCommApplication.hasAppLaunchedBefore(this) &&
            SafeCommApplication.isKeepInMemoryEnabled(this)
        ) {
            scheduleWatchdogRestart(this, 2000L)
        }
        Log.d(TAG, "VartaRadioService destroyed")
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
