package com.md.juniversalcopy.capture

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.md.juniversalcopy.access.CopyAccessibilityService
import com.md.juniversalcopy.ui.MainActivity

/**
 * Invisible trampoline used by the Quick Settings tile (and the in-app
 * button). Launching it collapses the Quick Settings panel; a moment
 * later the accessibility overlay appears over the app the user was
 * looking at. The user never sees a JUNIVERSALCOPY screen.
 *
 * If the accessibility service is not switched on yet, this instead
 * opens the app's friendly setup screen.
 */
class ActivateActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val service = CopyAccessibilityService.instance
        if (service != null) {
            // Wait for the panel-collapse animation so the node tree we
            // read belongs to the app underneath, not the panel.
            Handler(Looper.getMainLooper()).postDelayed({
                CopyAccessibilityService.instance?.showOverlay()
            }, 450)
        } else {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_OPEN_SETUP, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        finish()
    }
}
