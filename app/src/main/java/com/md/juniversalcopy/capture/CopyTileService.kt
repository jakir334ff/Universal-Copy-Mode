package com.md.juniversalcopy.capture

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.md.juniversalcopy.access.CopyAccessibilityService

/**
 * Quick Settings "Copy Mode" tile — the main way in, like the original
 * Universal Copy. Tap it while looking at any app and tappable boxes
 * appear over that app's text; tap again (or ✕ / Back) to close.
 * If the accessibility service is not on yet, the tap opens the app's
 * setup screen instead.
 */
class CopyTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val service = CopyAccessibilityService.instance
        if (service != null && service.isOverlayShowing) {
            service.hideOverlay()
            updateTile()
            return
        }
        // Launching the invisible ActivateActivity collapses this panel;
        // it then shows the overlay over the app underneath (or opens
        // setup when the service is not enabled yet).
        val intent = Intent(this, ActivateActivity::class.java)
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

    private fun updateTile() {
        val tile = qsTile ?: return
        val showing = CopyAccessibilityService.instance?.isOverlayShowing == true
        val ready = CopyAccessibilityService.isEnabled(this)
        tile.state = if (showing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                showing -> "চলছে — বন্ধ করতে চাপ দাও"
                ready -> "স্ক্রিনের লেখা বেছে কপি করো"
                else -> "প্রথমে সেটআপ করো"
            }
        }
        tile.updateTile()
    }
}
