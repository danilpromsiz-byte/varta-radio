package com.safecomm.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.safecomm.app.MainActivity
import com.safecomm.app.SafeCommApplication

/**
 * Auto-starts Varta GO persistent radio service after:
 * - Phone reboot (BOOT_COMPLETED / QUICKBOOT_POWERON)
 * - App update (MY_PACKAGE_REPLACED)
 * - OEM process kill / task swipe watchdog (ACTION_RESTART_RADIO)
 *
 * Only activates once the app has been launched at least once by the user.
 */
class BootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "VartaBootReceiver"
        const val ACTION_RESTART_RADIO = "com.safecomm.app.ACTION_RESTART_RADIO"
        private const val FALLBACK_CHANNEL_ID = "varta_autostart_fallback"
        private const val FALLBACK_NOTIF_ID = 1099
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        Log.d(TAG, "Received broadcast: $action")

        if (!SafeCommApplication.hasAppLaunchedBefore(context) ||
            !SafeCommApplication.isKeepInMemoryEnabled(context)
        ) {
            Log.d(TAG, "Keep-in-memory disabled or app never launched; skipping auto-start")
            return
        }

        // Wait until credential-encrypted storage is unlocked (Android Direct Boot safety)
        if (!SafeCommApplication.isUserUnlocked(context)) {
            Log.d(TAG, "Device still locked (Direct Boot); deferring until BOOT_COMPLETED")
            return
        }

        try {
            val app = SafeCommApplication.from(context)
            app.ensureRuntimeActive()
            VartaRadioService.start(
                context = context,
                sector = app.telegramClient.communityLinkOrTag,
                callSign = app.telegramClient.callSign
            )
            // Clear any previous fallback notification if service started cleanly
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.cancel(FALLBACK_NOTIF_ID)
            Log.d(TAG, "VartaRadioService started successfully from $action")
        } catch (e: Exception) {
            Log.w(TAG, "OS blocked background FGS start from $action (${e.javaClass.simpleName}): ${e.message}")
            postFallbackResumeNotification(context)
        }
    }

    private fun postFallbackResumeNotification(context: Context) {
        try {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    FALLBACK_CHANNEL_ID,
                    "Varta GO: Автозапуск",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Уведомление для активации рации после перезагрузки при ограничениях системы"
                }
                nm.createNotificationChannel(channel)
            }

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                FALLBACK_NOTIF_ID,
                launchIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val notif = NotificationCompat.Builder(context, FALLBACK_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_speakerphone)
                .setContentTitle("🛡️ Varta GO: устройство перезагружено")
                .setContentText("Нажмите, чтобы возобновить фоновую рацию (или отключите экономию батареи)")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()

            nm.notify(FALLBACK_NOTIF_ID, notif)
        } catch (_: Exception) {}
    }
}
