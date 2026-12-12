package com.md.juniversalcopy.capture

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Quick Settings "Copy Mode" tile.
 * Tapping it asks for screen-capture consent, captures the screen the user
 * was looking at, runs OCR on the phone and opens the text-selection screen.
 */
class CopyTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile(active = CaptureService.isRunning)
    }

    override fun onClick() {
        super.onClick()
        if (CaptureService.isRunning) {
            // Second tap while a capture is in progress: stop it.
            stopService(Intent(this, CaptureService::class.java))
            updateTile(active = false)
            return
        }
        val intent = Intent(this, CaptureActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launch = Runnable {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this, 0, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
        if (isLocked) unlockAndRun(launch) else launch.run()
    }

    private fun updateTile(active: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (active) "চলছে…" else "স্ক্রিন থেকে লেখা কপি করো"
        }
        tile.updateTile()
    }
}
