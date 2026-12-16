package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Android Quick Settings tile that toggles Zoya's background listening mode
 * directly from the notification shade without opening the main app.
 */
class ZoyaQuickSettingsTileService : TileService() {

    private val tag = "ZoyaQSTile"

    override fun onTileAdded() {
        super.onTileAdded()
        syncTileUi()
    }

    override fun onStartListening() {
        super.onStartListening()
        ZoyaStateManager.refreshApiKeyStatus(this)
        syncTileUi()
    }

    override fun onClick() {
        super.onClick()
        val toggleAction = {
            performToggle()
        }

        if (isLocked) {
            unlockAndRun(toggleAction)
        } else {
            toggleAction()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun performToggle() {
        val hasAudioPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasAudioPermission) {
            Log.w(tag, "RECORD_AUDIO permission missing; opening MainActivity for permission grant")
            val activityIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    2001,
                    activityIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                startActivityAndCollapse(pendingIntent)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(activityIntent)
            }
            return
        }

        val isCurrentlyRunning = ZoyaStateManager.isServiceRunning.value
        if (isCurrentlyRunning) {
            Log.d(tag, "Quick Settings tile tapped: turning Max listening OFF")
            stopService(Intent(this, BackgroundAudioService::class.java))
            updateTileState(active = false, subtitle = getString(R.string.qs_tile_subtitle_off))
        } else {
            Log.d(tag, "Quick Settings tile tapped: turning Max listening ON")
            updateTileState(active = true, subtitle = getString(R.string.qs_tile_subtitle_idle))
            val serviceIntent = Intent(this, BackgroundAudioService::class.java).apply {
                action = BackgroundAudioService.ACTION_START_FROM_TILE
            }
            try {
                ContextCompat.startForegroundService(this, serviceIntent)
            } catch (e: Exception) {
                Log.e(tag, "Failed to start BackgroundAudioService from Quick Settings tile", e)
                updateTileState(active = false, subtitle = getString(R.string.qs_tile_subtitle_off))
                BackgroundAudioService.postTileActivationFallbackNotification(applicationContext)
            }
        }
    }

    private fun syncTileUi() {
        val hasAudioPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val isRunning = ZoyaStateManager.isServiceRunning.value
        val zoyaState = ZoyaStateManager.state.value

        val subtitle = when {
            !hasAudioPermission -> getString(R.string.qs_tile_subtitle_permission_needed)
            !isRunning || zoyaState == ZoyaState.OFFLINE -> getString(R.string.qs_tile_subtitle_off)
            zoyaState == ZoyaState.LISTENING -> getString(R.string.qs_tile_subtitle_listening)
            zoyaState == ZoyaState.THINKING -> getString(R.string.qs_tile_subtitle_thinking)
            zoyaState == ZoyaState.SPEAKING -> getString(R.string.qs_tile_subtitle_speaking)
            else -> getString(R.string.qs_tile_subtitle_idle)
        }

        updateTileState(
            active = hasAudioPermission && isRunning && zoyaState != ZoyaState.OFFLINE,
            subtitle = subtitle
        )
    }

    private fun updateTileState(active: Boolean, subtitle: String) {
        val tile = qsTile ?: return
        val label = getString(R.string.qs_tile_label)
        tile.label = label
        tile.icon = Icon.createWithResource(this, R.drawable.ic_zoya_tile)
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle
        }
        tile.contentDescription = "$label: $subtitle"
        tile.updateTile()
    }

    companion object {
        private const val TAG = "ZoyaQSTile"

        fun requestTileSync(context: Context) {
            try {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, ZoyaQuickSettingsTileService::class.java)
                )
            } catch (e: Exception) {
                Log.w(TAG, "Unable to request Quick Settings tile sync: ${e.message}")
            }
        }

        fun requestAddTileToQuickSettings(
            context: Context,
            onResult: (String) -> Unit
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                onResult("Notification shade edit mode se 'Max Listening' tile drag karke add karein.")
                return
            }
            try {
                val statusBarManager = context.getSystemService(StatusBarManager::class.java)
                if (statusBarManager == null) {
                    onResult("StatusBarManager unavailable. Quick Settings edit mode se tile add karein.")
                    return
                }
                statusBarManager.requestAddTileService(
                    ComponentName(context, ZoyaQuickSettingsTileService::class.java),
                    context.getString(R.string.qs_tile_label),
                    Icon.createWithResource(context, R.drawable.ic_zoya_tile),
                    ContextCompat.getMainExecutor(context)
                ) { resultCode ->
                    val message = when (resultCode) {
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                            "Max Listening tile Quick Settings me add ho gayi!"
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                            "Max Listening tile pehle se Quick Settings me added hai."
                        else ->
                            "Quick Settings edit mode se 'Max Listening' tile add kar sakte hain."
                    }
                    onResult(message)
                }
            } catch (e: Exception) {
                Log.e(TAG, "requestAddTileService failed", e)
                onResult("Quick Settings edit mode se 'Max Listening' tile add karein.")
            }
        }
    }
}
