package com.safecomm.app.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.safecomm.app.util.BackgroundSettingsHelper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.safecomm.app.ui.i18n.AppLanguage
import com.safecomm.app.ui.i18n.I18n
import com.safecomm.app.ui.theme.*

data class RadiusPreset(val label: String, val radiusKm: Double, val subtitle: String)

@Composable
fun SettingsDialog(
    currentRadius: Double,
    soundEnabled: Boolean,
    botToken: String,
    chatId: String,
    groupPassword: String,
    appVersion: String = "1.2.3",
    updateStatusText: String = "",
    isUpdateAvailable: Boolean = false,
    isDownloadingUpdate: Boolean = false,
    downloadProgress: Int = 0,
    onCheckUpdate: () -> Unit = {},
    onForceUpdate: () -> Unit = {},
    onInstallUpdate: () -> Unit = {},
    isRoomOwner: Boolean = false,
    isSuperAdmin: Boolean = false,
    onUnlockSuperAdmin: ((String) -> Boolean)? = null,
    onWipeAllRooms: (() -> Unit)? = null,
    currentLanguage: AppLanguage = AppLanguage.EN,
    onLanguageChange: (AppLanguage) -> Unit = {},
    currentCallSign: String = "",
    onUpdateCallSign: ((String) -> Unit)? = null,
    bannedUsers: Map<String, Long> = emptyMap(),
    initialAutoDeleteEnabled: Boolean = true,
    initialTelegramBridgeEnabled: Boolean = false,
    initialRedirectionMessage: String = "",
    onUnbanUser: ((String) -> Unit)? = null,
    onSaveRedirectionMessage: ((String) -> Unit)? = null,
    onChangeRoomPassword: ((String) -> Unit)? = null,
    onToggleAutoDelete: ((Boolean) -> Unit)? = null,
    onToggleTelegramBridge: ((Boolean) -> Unit)? = null,
    onSaveTelegramConfig: (radiusKm: Double, soundEnabled: Boolean, token: String, chat: String, pass: String) -> Unit,
    onLeaveRoom: () -> Unit = {},
    onDeleteRoom: (() -> Unit)? = null,
    onLogOutTelegram: () -> Unit = {},
    isKeepInMemory: Boolean = false,
    onToggleKeepInMemory: (Boolean) -> Unit = {},
    isRadioOnlyMode: Boolean = false,
    onToggleRadioOnlyMode: (Boolean) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var userCallSignInput by remember { mutableStateOf(currentCallSign) }
    val audioPrefs = remember { context.getSharedPreferences("varta_audio_prefs", Context.MODE_PRIVATE) }
    var isVolumeBoostOn by remember { mutableStateOf(audioPrefs.getBoolean("volume_boost", true)) }
    var isMuteScreenOff by remember { mutableStateOf(audioPrefs.getBoolean("mute_screen_off", false)) }
    var isManualPlayScreenOn by remember { mutableStateOf(audioPrefs.getBoolean("manual_play_screen_on", true)) }
    var isFlashOnMessage by remember { mutableStateOf(audioPrefs.getBoolean("flash_on_message", false)) }
    var keepInMemoryChecked by remember(isKeepInMemory) { mutableStateOf(isKeepInMemory) }
    var radioOnlyChecked by remember(isRadioOnlyMode) { mutableStateOf(isRadioOnlyMode) }

    val updatePrefs = remember { context.getSharedPreferences("varta_update_prefs", Context.MODE_PRIVATE) }
    var isAutoCheckUpdates by remember { mutableStateOf(updatePrefs.getBoolean("auto_check_updates", true)) }

    var isBatteryUnrestricted by remember {
        mutableStateOf(BackgroundSettingsHelper.isIgnoringBatteryOptimizations(context))
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isBatteryUnrestricted = BackgroundSettingsHelper.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    var selectedLang by remember(currentLanguage) { mutableStateOf(currentLanguage) }
    var selectedRadius by remember { mutableDoubleStateOf(currentRadius) }
    var isSoundOn by remember { mutableStateOf(soundEnabled) }
    var tokenInput by remember { mutableStateOf(botToken) }
    var chatIdInput by remember { mutableStateOf(chatId) }
    var passwordInput by remember { mutableStateOf(groupPassword) }
    var newRoomPasswordInput by remember { mutableStateOf("") }
    var isAutoDeleteEnabled by remember { mutableStateOf(initialAutoDeleteEnabled) }
    var isTelegramBridgeEnabled by remember { mutableStateOf(initialTelegramBridgeEnabled) }
    var redirectionMessageInput by remember { mutableStateOf(initialRedirectionMessage) }

    var isSuperAdminActive by remember { mutableStateOf(false) }
    var showSuperAdminSecretDialog by remember { mutableStateOf(false) }
    var superAdminKeyInput by remember { mutableStateOf("") }

    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showWipeConfirmDialog by remember { mutableStateOf(false) }
    var showPrivacyPolicyDialog by remember { mutableStateOf(false) }

    var easterEggTaps by remember { mutableIntStateOf(0) }
    var lastEasterEggTime by remember { mutableLongStateOf(0L) }

    val scrollState = rememberScrollState()

    val handleDismiss = {
        isSuperAdminActive = false
        superAdminKeyInput = ""
        onDismiss()
    }

    Dialog(onDismissRequest = handleDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.90f)
                .padding(vertical = 12.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = TelegramDarkSurface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
                    .verticalScroll(scrollState)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "⚙️ ${I18n.settingsTitle(selectedLang)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = TelegramTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = handleDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = I18n.close(selectedLang), tint = TelegramTextSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Prominent Quick Exit Channel Action Button at the Top of Settings
                OutlinedButton(
                    onClick = {
                        handleDismiss()
                        onLeaveRoom()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFFFF5252).copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color(0xFFD32F2F).copy(alpha = 0.12f),
                        contentColor = Color(0xFFFF5252)
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = I18n.leaveRoomBtn(selectedLang),
                            tint = Color(0xFFFF5252),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "🚪 ${I18n.leaveRoomBtn(selectedLang)}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = Color(0xFFFF5252)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // =====================================================================
                // 0. CALLSIGN SECTION
                // =====================================================================
                Text(
                    text = "🎙️ ${I18n.callSignFieldLabel(selectedLang)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TelegramTextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = userCallSignInput,
                        onValueChange = { userCallSignInput = it },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TelegramTextPrimary,
                            unfocusedTextColor = TelegramTextPrimary,
                            focusedBorderColor = TelegramBlue,
                            unfocusedBorderColor = TelegramDivider,
                            focusedContainerColor = TelegramDarkCard,
                            unfocusedContainerColor = TelegramDarkCard
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val trimmed = userCallSignInput.trim()
                            if (trimmed.isNotBlank()) {
                                onUpdateCallSign?.invoke(trimmed)
                                Toast.makeText(context, I18n.callsignSavedToast(selectedLang), Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(50.dp)
                    ) {
                        Text(I18n.save(selectedLang), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // =====================================================================
                // 1. LANGUAGE SELECTOR (Order: EN, UK, RU)
                // =====================================================================
                Text(
                    text = "🌍 ${I18n.languageSection(selectedLang)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TelegramTextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppLanguage.entries.forEach { lang ->
                        val isSelected = selectedLang == lang
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) TelegramBlue else TelegramDivider,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    selectedLang = lang
                                    onLanguageChange(lang)
                                },
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) TelegramBlue.copy(alpha = 0.2f) else TelegramDarkCard
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(lang.flag, fontSize = 16.sp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = lang.name,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) Color.White else TelegramTextSecondary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // =====================================================================
                // 2. APP UPDATES SECTION (Restored & Enhanced)
                // =====================================================================
                Text(
                    text = "📦 " + I18n.updatesSection(selectedLang),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TelegramTextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = TelegramDarkCard),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = I18n.currentVersionLabel(selectedLang, appVersion),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = TelegramTextPrimary
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF00C853).copy(alpha = 0.15f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Google Play",
                                    fontSize = 10.sp,
                                    color = Color(0xFF00E676),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            color = TelegramDivider.copy(alpha = 0.5f)
                        )

                        // Auto-check updates in background toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = I18n.autoCheckUpdatesTitle(selectedLang),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TelegramTextPrimary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = I18n.autoCheckUpdatesDesc(selectedLang),
                                    fontSize = 11.sp,
                                    color = TelegramTextSecondary
                                )
                            }
                            Switch(
                                checked = isAutoCheckUpdates,
                                onCheckedChange = {
                                    isAutoCheckUpdates = it
                                    updatePrefs.edit().putBoolean("auto_check_updates", it).apply()
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = TelegramBlue,
                                    checkedTrackColor = TelegramBlue.copy(alpha = 0.4f),
                                    uncheckedThumbColor = TelegramTextSecondary,
                                    uncheckedTrackColor = TelegramDarkSurface
                                )
                            )
                        }

                        if (updateStatusText.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = TelegramDarkSurface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = updateStatusText,
                                    fontSize = 12.sp,
                                    color = if (isUpdateAvailable) AlertFireOrange else TelegramTextPrimary,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        if (isUpdateAvailable) {
                            Button(
                                onClick = onInstallUpdate,
                                modifier = Modifier.fillMaxWidth().height(42.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AlertFireOrange),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("⚡ " + I18n.installUpdateBtn(selectedLang) + " (Google Play)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        Button(
                            onClick = { onCheckUpdate() },
                            modifier = Modifier.fillMaxWidth().height(42.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(I18n.checkForUpdatesBtn(selectedLang), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Privacy Policy & Community Rules
                OutlinedButton(
                    onClick = { showPrivacyPolicyDialog = true },
                    modifier = Modifier.fillMaxWidth().height(40.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TelegramTextPrimary)
                ) {
                    Text(I18n.privacyPolicyBtn(selectedLang), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(16.dp))

                // =====================================================================
                // 3. AUDIO & LOUDSPEAKER
                // =====================================================================
                Text(
                    text = "🔊 ${I18n.audioSection(selectedLang)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TelegramTextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = TelegramDarkCard),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = I18n.muteSpeakerTitle(selectedLang),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TelegramTextPrimary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = I18n.muteSpeakerDesc(selectedLang),
                                    fontSize = 11.sp,
                                    color = TelegramTextSecondary
                                )
                            }
                            Switch(
                                checked = !isSoundOn,
                                onCheckedChange = { isSoundOn = !it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color(0xFFFF5252),
                                    checkedTrackColor = Color(0xFFFF5252).copy(alpha = 0.4f),
                                    uncheckedThumbColor = TelegramBlue,
                                    uncheckedTrackColor = TelegramDarkSurface
                                )
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            color = TelegramDivider.copy(alpha = 0.5f)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = I18n.volumeBoostTitle(selectedLang),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TelegramTextPrimary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = I18n.volumeBoostDesc(selectedLang),
                                    fontSize = 11.sp,
                                    color = TelegramTextSecondary
                                )
                            }
                            Switch(
                                checked = isVolumeBoostOn,
                                onCheckedChange = {
                                    isVolumeBoostOn = it
                                    audioPrefs.edit().putBoolean("volume_boost", it).apply()
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = AlertFireOrange,
                                    checkedTrackColor = AlertFireOrange.copy(alpha = 0.4f),
                                    uncheckedThumbColor = TelegramTextSecondary,
                                    uncheckedTrackColor = TelegramDarkSurface
                                )
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            color = TelegramDivider.copy(alpha = 0.5f)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = I18n.muteScreenOffTitle(selectedLang),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TelegramTextPrimary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = I18n.muteScreenOffDesc(selectedLang),
                                    fontSize = 11.sp,
                                    color = TelegramTextSecondary
                                )
                            }
                            Switch(
                                checked = isMuteScreenOff,
                                onCheckedChange = {
                                    isMuteScreenOff = it
                                    audioPrefs.edit().putBoolean("mute_screen_off", it).apply()
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = AlertFireOrange,
                                    checkedTrackColor = AlertFireOrange.copy(alpha = 0.4f),
                                    uncheckedThumbColor = TelegramTextSecondary,
                                    uncheckedTrackColor = TelegramDarkSurface
                                )
                            )
                        }

                        if (isMuteScreenOff) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = I18n.manualPlayScreenOnTitle(selectedLang),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TelegramTextPrimary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = I18n.manualPlayScreenOnDesc(selectedLang),
                                        fontSize = 10.sp,
                                        color = TelegramTextSecondary
                                    )
                                }
                                Switch(
                                    checked = isManualPlayScreenOn,
                                    onCheckedChange = {
                                        isManualPlayScreenOn = it
                                        audioPrefs.edit().putBoolean("manual_play_screen_on", it).apply()
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = TelegramBlue,
                                        checkedTrackColor = TelegramBlue.copy(alpha = 0.4f),
                                        uncheckedThumbColor = TelegramTextSecondary,
                                        uncheckedTrackColor = TelegramDarkSurface
                                    )
                                )
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            color = TelegramDivider.copy(alpha = 0.5f)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = I18n.flashOnMessageTitle(selectedLang),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TelegramTextPrimary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = I18n.flashOnMessageDesc(selectedLang),
                                    fontSize = 11.sp,
                                    color = TelegramTextSecondary
                                )
                            }
                            Switch(
                                checked = isFlashOnMessage,
                                onCheckedChange = {
                                    isFlashOnMessage = it
                                    audioPrefs.edit().putBoolean("flash_on_message", it).apply()
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = AlertFireOrange,
                                    checkedTrackColor = AlertFireOrange.copy(alpha = 0.4f),
                                    uncheckedThumbColor = TelegramTextSecondary,
                                    uncheckedTrackColor = TelegramDarkSurface
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // =====================================================================
                // 3.4 INTERFACE SIMPLIFICATION (Radio-Only Mode without Map)
                // =====================================================================
                Text(
                    text = "🎛️ ${I18n.interfaceSection(selectedLang)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TelegramTextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = TelegramDarkCard),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val next = !radioOnlyChecked
                                radioOnlyChecked = next
                                onToggleRadioOnlyMode(next)
                            }
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = I18n.radioOnlyModeTitle(selectedLang),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = TelegramTextPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = I18n.radioOnlyModeDesc(selectedLang),
                                fontSize = 11.sp,
                                color = TelegramTextSecondary
                            )
                        }
                        Switch(
                            checked = radioOnlyChecked,
                            onCheckedChange = {
                                radioOnlyChecked = it
                                onToggleRadioOnlyMode(it)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = TelegramBlue,
                                checkedTrackColor = TelegramBlue.copy(alpha = 0.4f),
                                uncheckedThumbColor = TelegramTextSecondary,
                                uncheckedTrackColor = TelegramDarkSurface
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // =====================================================================
                // 3.5 BACKGROUND PERSISTENCE & AUTO-START (Optional, off by default)
                // =====================================================================
                Text(
                    text = "🔋 ${I18n.backgroundSection(selectedLang)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TelegramTextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = TelegramDarkCard),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    val next = !keepInMemoryChecked
                                    keepInMemoryChecked = next
                                    onToggleKeepInMemory(next)
                                },
                            verticalAlignment = Alignment.Top
                        ) {
                            Checkbox(
                                checked = keepInMemoryChecked,
                                onCheckedChange = {
                                    keepInMemoryChecked = it
                                    onToggleKeepInMemory(it)
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = AlertFireOrange,
                                    uncheckedColor = TelegramTextSecondary,
                                    checkmarkColor = Color.White
                                )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f).padding(top = 10.dp)) {
                                Text(
                                    text = I18n.keepInMemoryCheckboxTitle(selectedLang),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TelegramTextPrimary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = I18n.keepInMemoryBatteryWarning(selectedLang),
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = AlertMilitaryYellow
                                )
                            }
                        }

                        if (keepInMemoryChecked) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 10.dp),
                                color = TelegramDivider.copy(alpha = 0.5f)
                            )
                            Text(
                                text = if (isBatteryUnrestricted) {
                                    I18n.backgroundUnrestrictedStatus(selectedLang)
                                } else {
                                    I18n.backgroundRestrictedStatus(selectedLang)
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isBatteryUnrestricted) Color(0xFF4CAF50) else AlertMilitaryYellow
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            if (!isBatteryUnrestricted) {
                                Button(
                                    onClick = { BackgroundSettingsHelper.openBatteryUnrestrictedSettings(context) },
                                    modifier = Modifier.fillMaxWidth().height(40.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = AlertFireOrange)
                                ) {
                                    Text(
                                        text = I18n.disableBatteryOptBtn(selectedLang),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                            OutlinedButton(
                                onClick = { BackgroundSettingsHelper.openAutostartOrAppSettings(context) },
                                modifier = Modifier.fillMaxWidth().height(38.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, TelegramBlue.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = TelegramBlue)
                            ) {
                                Text(
                                    text = I18n.autostartSettingsBtn(selectedLang),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // =====================================================================
                // 4. SECURITY & STORAGE (Auto-Delete 24h & Redirection)
                // =====================================================================
                Text(
                    text = "🛡️ ${I18n.storageSection(selectedLang)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TelegramTextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = TelegramDarkCard),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        // Ephemeral 24h toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = I18n.autoDeleteToggle(selectedLang),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TelegramTextPrimary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = I18n.ephemeralDesc(selectedLang),
                                    fontSize = 11.sp,
                                    color = TelegramTextSecondary
                                )
                            }
                            Switch(
                                checked = isAutoDeleteEnabled,
                                onCheckedChange = {
                                    isAutoDeleteEnabled = it
                                    onToggleAutoDelete?.invoke(it)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = TelegramBlue,
                                    checkedTrackColor = TelegramBlue.copy(alpha = 0.4f),
                                    uncheckedThumbColor = TelegramTextSecondary,
                                    uncheckedTrackColor = TelegramDarkSurface
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Redirection Announcement note for empty room visitors
                        Text(
                            text = I18n.redirectionSection(selectedLang),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TelegramTextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = redirectionMessageInput,
                            onValueChange = { redirectionMessageInput = it },
                            placeholder = { Text(I18n.redirectionHint(selectedLang), fontSize = 11.sp, color = TelegramTextSecondary) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = TelegramTextPrimary,
                                unfocusedTextColor = TelegramTextPrimary,
                                focusedBorderColor = TelegramBlue,
                                unfocusedBorderColor = TelegramDivider,
                                focusedContainerColor = TelegramDarkSurface,
                                unfocusedContainerColor = TelegramDarkSurface
                            ),
                            shape = RoundedCornerShape(10.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Button(
                            onClick = {
                                onSaveRedirectionMessage?.invoke(redirectionMessageInput)
                            },
                            modifier = Modifier.fillMaxWidth().height(38.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(I18n.saveRedirectionBtn(selectedLang), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // =====================================================================
                // 5. BANNED USERS MODERATION (If any exist)
                // =====================================================================
                if (bannedUsers.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = I18n.bannedMembersSection(selectedLang),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AlertShellingRed
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = TelegramDarkCard),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            bannedUsers.forEach { (userKey, until) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(text = userKey, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TelegramTextPrimary)
                                        val untilText = if (until <= 0L) "навсегда" else "до ${java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(until))}"
                                        Text(text = "Бан $untilText", fontSize = 11.sp, color = TelegramTextSecondary)
                                    }
                                    Button(
                                        onClick = { onUnbanUser?.invoke(userKey) },
                                        colors = ButtonDefaults.buttonColors(containerColor = AlertMedicalGreen),
                                        modifier = Modifier.height(34.dp),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(I18n.unbanBtn(selectedLang), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Save General Config button
                Button(
                    onClick = {
                        onSaveTelegramConfig(selectedRadius, isSoundOn, tokenInput, chatIdInput, passwordInput)
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(I18n.save(selectedLang), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }

                Spacer(modifier = Modifier.height(14.dp))

                // =====================================================================
                // 6. ROOM ACTIONS (LEAVE / DELETE)
                // =====================================================================
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            handleDismiss()
                            onLeaveRoom()
                        },
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFFD600))
                    ) {
                        Text(I18n.leaveRoomBtn(selectedLang), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }

                    // Only Chief Admin / Creator (or unlocked Superadmin) can delete room
                    if ((isRoomOwner || isSuperAdminActive) && onDeleteRoom != null) {
                        Button(
                            onClick = { showDeleteConfirmDialog = true },
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AlertShellingRed)
                        ) {
                            Text(I18n.deleteRoomBtn(selectedLang), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // =====================================================================
                // 7. VERSION FOOTER WITH SECRET 7-TAP EASTER EGG FOR SUPER ADMIN
                // =====================================================================
                Text(
                    text = "Varta GO • v$appVersion",
                    fontSize = 11.sp,
                    color = TelegramTextSecondary.copy(alpha = 0.5f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            val now = System.currentTimeMillis()
                            if (now - lastEasterEggTime > 1500L) {
                                easterEggTaps = 1
                            } else {
                                easterEggTaps++
                                if (easterEggTaps >= 7) {
                                    easterEggTaps = 0
                                    showSuperAdminSecretDialog = true
                                }
                            }
                            lastEasterEggTime = now
                        }
                )
            }
        }
    }

    // Modal Confirmation: Delete Room
    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = {
                Text(I18n.deleteRoomConfirmTitle(selectedLang), fontWeight = FontWeight.Bold, color = AlertShellingRed)
            },
            text = {
                Text(I18n.deleteRoomConfirmText(selectedLang), color = TelegramTextPrimary, fontSize = 14.sp)
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmDialog = false
                        handleDismiss()
                        onDeleteRoom?.invoke()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AlertShellingRed)
                ) {
                    Text(I18n.deleteRoomConfirmAction(selectedLang), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text(I18n.cancel(selectedLang), color = TelegramTextSecondary)
                }
            },
            containerColor = TelegramDarkSurface
        )
    }

    // Modal Secret Easter Egg: Super Admin Master Terminal
    if (showSuperAdminSecretDialog) {
        val closeSuperAdminModal = {
            showSuperAdminSecretDialog = false
            isSuperAdminActive = false
            superAdminKeyInput = ""
        }

        AlertDialog(
            onDismissRequest = closeSuperAdminModal,
            title = {
                Text(I18n.superAdminSection(selectedLang), fontWeight = FontWeight.Bold, color = Color(0xFFFFD600))
            },
            text = {
                Column {
                    if (isSuperAdminActive) {
                        Text(
                            text = I18n.superAdminStatusActive(selectedLang),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFFD600)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = I18n.superAdminDesc(selectedLang),
                            fontSize = 12.sp,
                            color = TelegramTextSecondary
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = {
                                showSuperAdminSecretDialog = false
                                showWipeConfirmDialog = true
                            },
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AlertShellingRed),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(I18n.wipeAllRoomsBtn(selectedLang), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    } else {
                        Text(
                            text = I18n.superAdminPrompt(selectedLang),
                            fontSize = 12.sp,
                            color = TelegramTextSecondary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = superAdminKeyInput,
                            onValueChange = { superAdminKeyInput = it },
                            placeholder = { Text(I18n.superAdminKeyPlaceholder(selectedLang), fontSize = 12.sp, color = TelegramTextSecondary) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = TelegramTextPrimary,
                                unfocusedTextColor = TelegramTextPrimary,
                                focusedBorderColor = TelegramBlue,
                                unfocusedBorderColor = TelegramDivider,
                                focusedContainerColor = TelegramDarkCard,
                                unfocusedContainerColor = TelegramDarkCard
                            ),
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                if (!isSuperAdminActive) {
                    Button(
                        onClick = {
                            val ok = onUnlockSuperAdmin?.invoke(superAdminKeyInput) ?: false
                            if (ok) {
                                isSuperAdminActive = true
                                Toast.makeText(context, "⚡ Super Admin Activated", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Invalid key", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue)
                    ) {
                        Text(I18n.superAdminActivateBtn(selectedLang), fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = closeSuperAdminModal) {
                    Text(I18n.close(selectedLang), color = TelegramTextSecondary)
                }
            },
            containerColor = TelegramDarkSurface
        )
    }

    // Modal Confirmation: Wipe ALL rooms
    if (showWipeConfirmDialog) {
        val closeWipeModal = {
            showWipeConfirmDialog = false
            isSuperAdminActive = false
            superAdminKeyInput = ""
        }

        AlertDialog(
            onDismissRequest = closeWipeModal,
            title = {
                Text(I18n.wipeAllRoomsConfirmTitle(selectedLang), fontWeight = FontWeight.Bold, color = AlertShellingRed)
            },
            text = {
                Text(I18n.wipeAllRoomsConfirmText(selectedLang), color = TelegramTextPrimary, fontSize = 14.sp)
            },
            confirmButton = {
                Button(
                    onClick = {
                        closeWipeModal()
                        onWipeAllRooms?.invoke()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AlertShellingRed)
                ) {
                    Text(I18n.wipeAllRoomsConfirmAction(selectedLang), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = closeWipeModal) {
                    Text(I18n.cancel(selectedLang), color = TelegramTextSecondary)
                }
            },
            containerColor = TelegramDarkSurface
        )
    }

    // Modal: Privacy Policy & Community Rules
    if (showPrivacyPolicyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyPolicyDialog = false },
            title = {
                Text(
                    text = I18n.privacyPolicyTitle(selectedLang),
                    fontWeight = FontWeight.Bold,
                    color = TelegramTextPrimary,
                    fontSize = 15.sp
                )
            },
            text = {
                val scroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(scroll)
                ) {
                    Text(
                        text = I18n.privacyPolicyContent(selectedLang),
                        color = TelegramTextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showPrivacyPolicyDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue)
                ) {
                    Text(I18n.close(selectedLang), fontWeight = FontWeight.Bold)
                }
            },
            containerColor = TelegramDarkSurface
        )
    }
}
