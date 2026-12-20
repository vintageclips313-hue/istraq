package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppContainer

class IstraqTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        AppContainer.ensureInitialized(this)
        updateTileUi()
    }

    override fun onClick() {
        super.onClick()
        AppContainer.ensureInitialized(this)
        if (AppContainer.overlayStateHolder.isFloatingRunning) {
            stopService(Intent(this, FloatingAssistantService::class.java))
            updateTileUi(forceActive = false)
            return
        }

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val hasOverlay = Settings.canDrawOverlays(this)

        if (!hasMic || !hasOverlay) {
            Toast.makeText(
                this,
                getString(R.string.permissions_missing_toast),
                Toast.LENGTH_LONG
            ).show()
            openMainActivity()
            return
        }

        val serviceIntent = Intent(this, FloatingAssistantService::class.java)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            updateTileUi(forceActive = true)
        }.onFailure { err ->
            AppContainer.crashLogManager.recordNonFatal("IstraqTileService", err)
            openMainActivity()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openMainActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                1001,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun updateTileUi(forceActive: Boolean? = null) {
        val tile = qsTile ?: return
        val active = forceActive ?: AppContainer.overlayStateHolder.isFloatingRunning
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_mic)
        tile.label = getString(R.string.tile_label)
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (active) {
                getString(R.string.tile_subtitle_active)
            } else {
                getString(R.string.tile_subtitle_inactive)
            }
        }
        tile.updateTile()
    }
}
