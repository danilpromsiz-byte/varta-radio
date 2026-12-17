package com.safecomm.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.UserManager
import android.preference.PreferenceManager
import android.util.Log
import android.widget.Toast
import com.safecomm.app.data.model.Alert
import com.safecomm.app.data.model.AudioMode
import com.safecomm.app.data.model.VoiceMessage
import com.safecomm.app.data.telegram.TelegramClientManager
import com.safecomm.app.data.telegram.TelegramLiveEvent
import com.safecomm.app.service.AlertNotificationManager
import com.safecomm.app.service.AppUpdateManager
import com.safecomm.app.service.LocationHelper
import com.safecomm.app.service.VartaRadioService
import com.safecomm.app.service.WalkieTalkieManager
import com.safecomm.app.ui.i18n.AppLanguage
import com.safecomm.app.ui.i18n.I18n
import com.safecomm.app.ui.i18n.LanguageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SafeCommApplication : Application() {

    val appScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    val telegramClient: TelegramClientManager by lazy { TelegramClientManager(this) }
    val walkieTalkieManager: WalkieTalkieManager by lazy { WalkieTalkieManager(this) }
    val alertNotificationManager: AlertNotificationManager by lazy { AlertNotificationManager(this) }
    val locationHelper: LocationHelper by lazy { LocationHelper(this) }
    val appUpdateManager: AppUpdateManager by lazy { AppUpdateManager(this) }

    private val _alerts = MutableStateFlow<List<Alert>>(emptyList())
    val alerts: StateFlow<List<Alert>> = _alerts.asStateFlow()

    private val _voiceMessages = MutableStateFlow<List<VoiceMessage>>(emptyList())
    val voiceMessages: StateFlow<List<VoiceMessage>> = _voiceMessages.asStateFlow()

    private val _missedVoiceMessages = MutableStateFlow<List<VoiceMessage>>(emptyList())
    val missedVoiceMessages: StateFlow<List<VoiceMessage>> = _missedVoiceMessages.asStateFlow()

    private val _audioMode = MutableStateFlow(AudioMode.SOUND)
    val audioMode: StateFlow<AudioMode> = _audioMode.asStateFlow()

    private val _keepInMemory = MutableStateFlow(false)
    val keepInMemory: StateFlow<Boolean> = _keepInMemory.asStateFlow()

    private val _radioOnlyMode = MutableStateFlow(false)
    val radioOnlyMode: StateFlow<Boolean> = _radioOnlyMode.asStateFlow()

    @Volatile private var runtimeStarted = false
    @Volatile private var screenReceiverRegistered = false
    private val runtimeLock = Any()

    companion object {
        private const val TAG = "SafeCommApp"
        private const val MAIN_PREFS = "varta_main_prefs"
        private const val BOOT_PREFS = "varta_boot_prefs"
        private const val KEY_HAS_LAUNCHED = "app_has_launched"
        private const val KEY_AUDIO_MODE = "audio_mode"
        private const val KEY_KEEP_IN_MEMORY = "keep_in_memory"
        private const val KEY_RADIO_ONLY_MODE = "radio_only_mode"

        fun from(context: Context): SafeCommApplication {
            return context.applicationContext as SafeCommApplication
        }

        fun isUserUnlocked(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val um = context.getSystemService(Context.USER_SERVICE) as? UserManager
                um?.isUserUnlocked ?: true
            } else {
                true
            }
        }

        fun isKeepInMemoryEnabled(context: Context): Boolean {
            try {
                if (isUserUnlocked(context)) {
                    return context.getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE)
                        .getBoolean(KEY_KEEP_IN_MEMORY, false)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    return context.createDeviceProtectedStorageContext()
                        .getSharedPreferences(BOOT_PREFS, Context.MODE_PRIVATE)
                        .getBoolean(KEY_KEEP_IN_MEMORY, false)
                }
            } catch (e: Exception) {
                Log.w(TAG, "isKeepInMemoryEnabled check failed: ${e.message}")
            }
            return false
        }

        fun hasAppLaunchedBefore(context: Context): Boolean {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    val dpCtx = context.createDeviceProtectedStorageContext()
                    if (dpCtx.getSharedPreferences(BOOT_PREFS, Context.MODE_PRIVATE).getBoolean(KEY_HAS_LAUNCHED, false)) {
                        return true
                    }
                }
                if (isUserUnlocked(context)) {
                    val mainPrefs = context.getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE)
                    if (mainPrefs.getBoolean(KEY_HAS_LAUNCHED, false)) {
                        return true
                    }
                    // Also treat previously configured client users as launched
                    val clientPrefs = context.getSharedPreferences("varta_client_prefs", Context.MODE_PRIVATE)
                    if (!clientPrefs.getString("call_sign", null).isNullOrBlank() ||
                        !clientPrefs.getString("community_link", null).isNullOrBlank()
                    ) {
                        return true
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "hasAppLaunchedBefore check failed: ${e.message}")
            }
            return false
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (isUserUnlocked(this)) {
            initUserUnlockedComponents()
            if (hasAppLaunchedBefore(this) && isKeepInMemoryEnabled(this)) {
                markAppLaunched()
                ensureRuntimeActive()
                try {
                    VartaRadioService.start(
                        this,
                        telegramClient.communityLinkOrTag,
                        telegramClient.callSign
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Deferred FGS start on Application.onCreate: ${e.message}")
                }
            }
        }
    }

    private fun initUserUnlockedComponents() {
        try {
            @Suppress("DEPRECATION")
            Configuration.getInstance().load(this, PreferenceManager.getDefaultSharedPreferences(this))
            Configuration.getInstance().userAgentValue = packageName
        } catch (e: Exception) {
            Log.w(TAG, "OSMDroid init deferred: ${e.message}")
        }

        try {
            val mainPrefs = getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE)
            val savedMode = mainPrefs.getString(KEY_AUDIO_MODE, AudioMode.SOUND.name) ?: AudioMode.SOUND.name
            _audioMode.value = try {
                AudioMode.valueOf(savedMode)
            } catch (_: Exception) {
                AudioMode.SOUND
            }
            _keepInMemory.value = mainPrefs.getBoolean(KEY_KEEP_IN_MEMORY, false)
            _radioOnlyMode.value = mainPrefs.getBoolean(KEY_RADIO_ONLY_MODE, false)
        } catch (_: Exception) {}
    }

    fun setKeepInMemoryEnabled(enabled: Boolean) {
        _keepInMemory.value = enabled
        try {
            if (isUserUnlocked(this)) {
                getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_KEEP_IN_MEMORY, enabled)
                    .apply()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                createDeviceProtectedStorageContext()
                    .getSharedPreferences(BOOT_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_KEEP_IN_MEMORY, enabled)
                    .apply()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to persist keep_in_memory: ${e.message}")
        }

        if (enabled) {
            ensureRuntimeActive()
            try {
                VartaRadioService.start(
                    this,
                    telegramClient.communityLinkOrTag,
                    telegramClient.callSign
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to start persistent service: ${e.message}")
            }
        } else {
            try {
                VartaRadioService.stop(this)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to stop persistent service: ${e.message}")
            }
        }
    }

    fun setRadioOnlyMode(enabled: Boolean) {
        _radioOnlyMode.value = enabled
        try {
            if (isUserUnlocked(this)) {
                getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_RADIO_ONLY_MODE, enabled)
                    .apply()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to persist radio_only_mode: ${e.message}")
        }
        if (enabled) {
            locationHelper.stopLocationUpdates()
        }
    }

    fun markAppLaunched() {
        try {
            if (isUserUnlocked(this)) {
                getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_HAS_LAUNCHED, true)
                    .apply()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                createDeviceProtectedStorageContext()
                    .getSharedPreferences(BOOT_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_HAS_LAUNCHED, true)
                    .apply()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to mark app launched: ${e.message}")
        }
    }

    fun toggleAudioMode(lang: AppLanguage): AudioMode {
        val next = when (_audioMode.value) {
            AudioMode.SOUND -> AudioMode.VIBRATE
            AudioMode.VIBRATE -> AudioMode.SILENT
            AudioMode.SILENT -> AudioMode.SOUND
        }
        _audioMode.value = next
        if (isUserUnlocked(this)) {
            getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_AUDIO_MODE, next.name)
                .apply()
        }
        val msg = when (next) {
            AudioMode.SOUND -> "🔊 " + I18n.audioModeSound(lang)
            AudioMode.VIBRATE -> "📳 " + I18n.audioModeVibrate(lang)
            AudioMode.SILENT -> "🔇 " + I18n.audioModeSilent(lang)
        }
        showToast(msg)
        return next
    }

    fun addOrUpdateAlert(alert: Alert) {
        _alerts.value = listOf(alert) + _alerts.value.filter { it.id != alert.id }
    }

    fun resolveAlert(alertId: Long) {
        _alerts.value = _alerts.value.filter { it.id != alertId }
        alertNotificationManager.dismissHazardNotification(alertId)
    }

    fun addVoiceMessage(voice: VoiceMessage) {
        _voiceMessages.value = listOf(voice) + _voiceMessages.value.filter { it.id != voice.id }
    }

    fun playMissedVoices() {
        val toPlay = _missedVoiceMessages.value
        if (toPlay.isEmpty()) return
        _missedVoiceMessages.value = emptyList()
        toPlay.forEach { vm ->
            walkieTalkieManager.playLiveVoiceMessage(
                audioUrl = vm.filePath,
                senderNick = vm.senderNick,
                durationSec = vm.durationSec,
                messageId = vm.id
            ) {
                alertNotificationManager.dismissVoiceNotification(vm.id)
            }
        }
    }

    fun dismissMissedVoices() {
        _missedVoiceMessages.value = emptyList()
    }

    fun ensureRuntimeActive() {
        if (!isUserUnlocked(this)) return

        synchronized(runtimeLock) {
            if (runtimeStarted) {
                telegramClient.restoreSavedSessionIfAny()
                return
            }
            runtimeStarted = true
        }

        initUserUnlockedComponents()

        // Restore any active radio channel session automatically
        telegramClient.restoreSavedSessionIfAny()

        registerScreenOnReceiver()
        startAlertPruneLoop()
        startEventCollector()
    }

    private fun registerScreenOnReceiver() {
        if (screenReceiverRegistered) return
        screenReceiverRegistered = true
        try {
            val filter = IntentFilter(Intent.ACTION_SCREEN_ON)
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action == Intent.ACTION_SCREEN_ON) {
                        val audioPrefs = getSharedPreferences("varta_audio_prefs", Context.MODE_PRIVATE)
                        val manualPlay = audioPrefs.getBoolean("manual_play_screen_on", true)
                        if (!manualPlay && _missedVoiceMessages.value.isNotEmpty()) {
                            playMissedVoices()
                        }
                    }
                }
            }
            registerReceiver(receiver, filter)
        } catch (e: Exception) {
            Log.w(TAG, "Screen receiver registration error: ${e.message}")
        }
    }

    private fun startAlertPruneLoop() {
        appScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                val current = _alerts.value
                val filtered = current.filter { it.expiresAt <= 0L || it.expiresAt > now }
                if (filtered.size != current.size) {
                    _alerts.value = filtered
                }
                delay(30 * 1000L)
            }
        }
    }

    private fun startEventCollector() {
        appScope.launch {
            telegramClient.events.collect { event ->
                val currentAudioMode = _audioMode.value
                val lang = LanguageManager.getLanguage(this@SafeCommApplication)

                when (event) {
                    is TelegramLiveEvent.ConnectionState -> {
                        VartaRadioService.updateNotificationIfRunning(
                            this@SafeCommApplication,
                            telegramClient.communityLinkOrTag,
                            telegramClient.callSign
                        )
                    }
                    is TelegramLiveEvent.LiveVoice -> {
                        val targetRoom = event.roomName.ifBlank { telegramClient.communityLinkOrTag }
                        alertNotificationManager.triggerFlashAlertIfEnabled(blinks = 2)

                        if (event.isFromOtherRoom) {
                            alertNotificationManager.showUnplayedVoiceNotification(
                                senderNick = event.senderNick,
                                roomName = targetRoom,
                                durationSec = event.durationSec,
                                filePath = event.fileUrl,
                                messageId = event.messageId,
                                isFromOtherRoom = true
                            )
                            when (currentAudioMode) {
                                AudioMode.SOUND -> walkieTalkieManager.playIncomingRadioChirp()
                                AudioMode.VIBRATE -> alertNotificationManager.triggerHapticAlert()
                                AudioMode.SILENT -> {}
                            }
                        } else {
                            alertNotificationManager.showUnplayedVoiceNotification(
                                senderNick = event.senderNick,
                                roomName = targetRoom,
                                durationSec = event.durationSec,
                                filePath = event.fileUrl,
                                messageId = event.messageId,
                                isFromOtherRoom = false
                            )

                            val newVoice = VoiceMessage(
                                id = event.messageId,
                                senderNick = event.senderNick,
                                filePath = event.fileUrl,
                                durationSec = event.durationSec,
                                createdAt = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                            )
                            addVoiceMessage(newVoice)

                            when (currentAudioMode) {
                                AudioMode.SOUND -> {
                                    val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
                                    val isScreenInteractive = powerManager?.isInteractive ?: true
                                    val audioPrefs = getSharedPreferences("varta_audio_prefs", Context.MODE_PRIVATE)
                                    val muteScreenOff = audioPrefs.getBoolean("mute_screen_off", false)

                                    if (!isScreenInteractive && muteScreenOff) {
                                        _missedVoiceMessages.value = _missedVoiceMessages.value.filter { it.id != event.messageId } + newVoice
                                    } else {
                                        walkieTalkieManager.playLiveVoiceMessage(
                                            audioUrl = event.fileUrl,
                                            senderNick = event.senderNick,
                                            durationSec = event.durationSec,
                                            messageId = event.messageId
                                        ) {
                                            alertNotificationManager.dismissVoiceNotification(event.messageId)
                                        }
                                    }
                                }
                                AudioMode.VIBRATE -> {
                                    alertNotificationManager.triggerHapticAlert()
                                    showToast("🎙 ${event.senderNick} (${I18n.audioModeVibrate(lang)})")
                                }
                                AudioMode.SILENT -> {
                                    showToast("🎙 ${event.senderNick} (${I18n.audioModeSilent(lang)})")
                                }
                            }
                        }
                    }
                    is TelegramLiveEvent.LiveAlert -> {
                        val targetRoom = event.roomName.ifBlank { telegramClient.communityLinkOrTag }
                        alertNotificationManager.triggerFlashAlertIfEnabled(blinks = 4, onMs = 180L, offMs = 120L)

                        if (event.isFromOtherRoom) {
                            alertNotificationManager.showHazardNotification(
                                alert = event.alert,
                                roomName = targetRoom,
                                isFromOtherRoom = true
                            )
                            when (currentAudioMode) {
                                AudioMode.SOUND -> {
                                    alertNotificationManager.triggerRoomSiren(event.alert.typedCategory)
                                    alertNotificationManager.triggerHapticAlert(event.alert.typedCategory)
                                }
                                AudioMode.VIBRATE -> {
                                    alertNotificationManager.triggerHapticAlert(event.alert.typedCategory)
                                }
                                AudioMode.SILENT -> {}
                            }
                        } else {
                            alertNotificationManager.showHazardNotification(
                                alert = event.alert,
                                roomName = targetRoom,
                                isFromOtherRoom = false
                            )
                            when (currentAudioMode) {
                                AudioMode.SOUND -> {
                                    alertNotificationManager.triggerRoomSiren(event.alert.typedCategory)
                                    alertNotificationManager.triggerHapticAlert(event.alert.typedCategory)
                                }
                                AudioMode.VIBRATE -> {
                                    alertNotificationManager.triggerHapticAlert(event.alert.typedCategory)
                                }
                                AudioMode.SILENT -> {}
                            }
                            addOrUpdateAlert(event.alert)
                        }
                    }
                    is TelegramLiveEvent.LiveAlertResolved -> {
                        resolveAlert(event.alertId)
                    }
                }
            }
        }
    }

    private fun showToast(text: String) {
        mainHandler.post {
            try {
                Toast.makeText(this@SafeCommApplication, text, Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {}
        }
    }
}
