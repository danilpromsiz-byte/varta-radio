package com.safecomm.app.service

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.UpdateAvailability
import com.safecomm.app.BuildConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

sealed class UpdateStatus {
    object Idle : UpdateStatus()
    object Checking : UpdateStatus()
    data class UpdateAvailable(
        val newVersion: String,
        val releaseNotes: String = ""
    ) : UpdateStatus()
    object UpToDate : UpdateStatus()
    data class Error(val message: String) : UpdateStatus()
}

/**
 * Manages official Google Play Store updates for Varta GO using Google Play In-App Updates API.
 * Strictly decoupled from external repositories so users are only prompted when
 * Google Play actually has a newer version published for their device/track.
 */
class AppUpdateManager(private val context: Context) {

    private val playUpdateManager by lazy { AppUpdateManagerFactory.create(context) }

    private val _updateStatus = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val updateStatus: StateFlow<UpdateStatus> = _updateStatus.asStateFlow()

    init {
        try {
            context.getSharedPreferences("varta_update_prefs", Context.MODE_PRIVATE)
                .edit()
                .remove("github_repo")
                .apply()
        } catch (_: Exception) {}
    }

    fun resetStatus() {
        _updateStatus.value = UpdateStatus.Idle
    }

    /**
     * Redirects user directly to the official Google Play Store page for Varta GO.
     */
    fun openGooglePlay(customContext: Context? = null) {
        val ctx = customContext ?: context
        val packageName = ctx.packageName
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            ctx.startActivity(intent)
        } catch (_: Exception) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName")).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            ctx.startActivity(webIntent)
        }
    }

    /**
     * Checks Google Play Store directly whether a newer build is available for this app.
     */
    suspend fun checkForUpdates(force: Boolean = false): Result<Boolean> = withContext(Dispatchers.Main) {
        _updateStatus.value = UpdateStatus.Checking
        try {
            val deferred = CompletableDeferred<Result<Boolean>>()
            playUpdateManager.appUpdateInfo
                .addOnSuccessListener { info ->
                    val availableCode = info.availableVersionCode()
                    val isNewer = info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                        availableCode > BuildConfig.VERSION_CODE
                    Log.d(
                        "AppUpdater",
                        "Play Store check: availability=${info.updateAvailability()}, availableCode=$availableCode, currentCode=${BuildConfig.VERSION_CODE}, isNewer=$isNewer"
                    )
                    if (isNewer) {
                        _updateStatus.value = UpdateStatus.UpdateAvailable(
                            newVersion = "#$availableCode",
                            releaseNotes = ""
                        )
                        deferred.complete(Result.success(true))
                    } else {
                        _updateStatus.value = if (force) UpdateStatus.UpToDate else UpdateStatus.Idle
                        deferred.complete(Result.success(false))
                    }
                }
                .addOnFailureListener { e ->
                    Log.w("AppUpdater", "Play Store check unavailable (sideload/emulator): ${e.message}")
                    if (force) {
                        _updateStatus.value = UpdateStatus.UpToDate
                        openGooglePlay()
                        deferred.complete(Result.success(false))
                    } else {
                        _updateStatus.value = UpdateStatus.Idle
                        deferred.complete(Result.success(false))
                    }
                }
            deferred.await()
        } catch (e: Exception) {
            Log.e("AppUpdater", "Update check failed", e)
            _updateStatus.value = if (force) UpdateStatus.Error(e.message ?: "Error checking updates") else UpdateStatus.Idle
            Result.failure(e)
        }
    }
}
