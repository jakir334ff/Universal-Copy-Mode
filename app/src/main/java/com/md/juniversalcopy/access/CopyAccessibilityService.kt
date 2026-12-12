package com.md.juniversalcopy.access

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Rect
import android.provider.Settings
import android.service.quicksettings.TileService
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.Toast
import com.md.juniversalcopy.capture.CaptureActivity
import com.md.juniversalcopy.capture.CopyTileService
import com.md.juniversalcopy.ui.BlockCleanup
import com.md.juniversalcopy.ui.SelectionBar
import com.md.juniversalcopy.ui.SelectionView
import com.md.juniversalcopy.ui.TextBlock
import com.md.juniversalcopy.ui.Ui

/**
 * The heart of v2 Copy Mode, modelled on the original Universal Copy:
 * when the user activates Copy Mode (Quick Settings tile or the big
 * in-app button), this service reads the text already on the screen
 * through the accessibility node tree and draws tappable highlight
 * boxes over it in a TYPE_ACCESSIBILITY_OVERLAY window. The user taps
 * the pieces they want, taps Copy, and stays in the app they were in.
 * No screenshot, no jump into JUNIVERSALCOPY.
 *
 * Privacy: the node tree is read only at the moment the user activates
 * Copy Mode, only to draw the boxes, and nothing leaves the phone.
 * Events are not collected or stored.
 */
class CopyAccessibilityService : AccessibilityService() {

    private var overlayRoot: FrameLayout? = null
    private var selectionView: SelectionView? = null
    private var selectionBar: SelectionBar? = null

    val isOverlayShowing: Boolean get() = overlayRoot != null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Nothing to do: text is read on demand when Copy Mode starts,
        // never in the background.
    }

    override fun onInterrupt() {
        hideOverlay()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        hideOverlay()
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        hideOverlay()
        if (instance === this) instance = null
        super.onDestroy()
    }

    /** Shows the in-place selection overlay over the current app. */
    fun showOverlay() {
        if (isOverlayShowing) return
        val metrics = realDisplayMetrics()
        val blocks = collectTextBlocks(metrics.widthPixels, metrics.heightPixels)
        buildOverlay(blocks, metrics.widthPixels, metrics.heightPixels)
        requestTileUpdate()
    }

    fun hideOverlay() {
        val root = overlayRoot ?: return
        overlayRoot = null
        selectionView = null
        selectionBar = null
        runCatching {
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(root)
        }
        requestTileUpdate()
    }

    fun toggleOverlay() {
        if (isOverlayShowing) hideOverlay() else showOverlay()
    }

    // ---------------- node tree -> text blocks ----------------

    private fun collectTextBlocks(screenWidth: Int, screenHeight: Int): List<TextBlock> {
        val root = rootInActiveWindow ?: return emptyList()
        val found = ArrayList<TextBlock>()
        val minHeight = Ui.dp(this, 10)
        var visited = 0

        fun visit(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 40 || visited > 3000) return
            visited++
            if (node.packageName?.toString() != packageName && node.isVisibleToUser) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                val onScreen = rect.width() > 0 && rect.height() >= minHeight &&
                    rect.right > 0 && rect.bottom > 0 &&
                    rect.left < screenWidth && rect.top < screenHeight
                if (onScreen) {
                    val clamped = Rect(
                        rect.left.coerceAtLeast(0),
                        rect.top.coerceAtLeast(0),
                        rect.right.coerceAtMost(screenWidth),
                        rect.bottom.coerceAtMost(screenHeight)
                    )
                    val text = node.text?.toString()?.trim().orEmpty()
                    val description = node.contentDescription?.toString()?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        found += TextBlock(text, clamped.left, clamped.top, clamped.right, clamped.bottom)
                    }
                    // contentDescription carries the visible label for
                    // icons/buttons and many custom views. Only take it
                    // when it adds something the text does not already say.
                    if (description.isNotEmpty() && description != text &&
                        !text.contains(description)
                    ) {
                        found += TextBlock(
                            description, clamped.left, clamped.top, clamped.right, clamped.bottom
                        )
                    }
                }
            }
            for (i in 0 until node.childCount) {
                visit(node.getChild(i), depth + 1)
            }
        }

        visit(root, 0)
        return BlockCleanup.clean(found)
    }

    // ---------------- overlay UI ----------------

    private fun buildOverlay(blocks: List<TextBlock>, screenWidth: Int, screenHeight: Int) {
        val selection = SelectionView(this).apply {
            contentWidth = screenWidth
            contentHeight = screenHeight
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val bar = SelectionBar(
            context = this,
            showScanner = true,
            onSelectAll = { selection.selectAll() },
            onClear = { selection.clearSelection() },
            onScanner = { openScanner() },
            onClose = { hideOverlay() },
            onCopy = {
                val text = selection.selectedText()
                hideOverlay()
                if (text.isNotEmpty()) Ui.copyAndSave(this, text, "copy_mode")
            }
        )
        selection.onSelectionChanged = { count -> bar.setSelectedCount(count) }
        selection.blocks = blocks

        val root = object : FrameLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK &&
                    event.action == KeyEvent.ACTION_UP
                ) {
                    hideOverlay()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            isFocusable = true
            isFocusableInTouchMode = true
            addView(selection)
            if (blocks.isEmpty()) addView(emptyStateCard())
            addView(
                bar,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM
                ).apply {
                    val margin = Ui.dp(context, 12)
                    setMargins(margin, 0, margin, margin)
                }
            )
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }

        try {
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(root, params)
            overlayRoot = root
            selectionView = selection
            selectionBar = bar
            root.requestFocus()
        } catch (e: Exception) {
            Toast.makeText(this, "Copy Mode চালু করা যায়নি: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    /** Friendly card when the screen exposes no readable text. */
    private fun emptyStateCard(): View {
        val card = Ui.card(this).apply {
            addView(Ui.title(context, "এই স্ক্রিনে লেখা পাওয়া যায়নি", 19f))
            addView(Ui.muted(
                context,
                "ছবি বা ভিডিওর ভেতরের লেখা হলে নিচের Scanner বোতামে চাপ দাও — " +
                    "স্ক্রিনের ছবি তুলে লেখা বের করে দেবে।"
            ))
            addView(Ui.button(context, "📷 Scanner চালু করো", Ui.ACCENT).apply {
                setOnClickListener { openScanner() }
            })
            addView(Ui.button(context, "বন্ধ করো", Ui.SURFACE_LIGHT).apply {
                setOnClickListener { hideOverlay() }
            })
        }
        card.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ).apply {
            val margin = Ui.dp(this@CopyAccessibilityService, 24)
            setMargins(margin, 0, margin, 0)
        }
        return card
    }

    private fun openScanner() {
        hideOverlay()
        startActivity(
            Intent(this, CaptureActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun realDisplayMetrics(): DisplayMetrics {
        // Node bounds and the full-screen overlay both use real display
        // pixels (status/navigation bars included), so measure the same way.
        val metrics = DisplayMetrics()
        val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        return metrics
    }

    private fun requestTileUpdate() {
        runCatching {
            TileService.requestListeningState(
                this,
                ComponentName(this, CopyTileService::class.java)
            )
        }
    }

    companion object {
        @Volatile
        var instance: CopyAccessibilityService? = null
            private set

        /** True when the user has switched the service on in Settings. */
        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val component = ComponentName(context, CopyAccessibilityService::class.java)
            val flat = component.flattenToString()
            val shortFlat = component.flattenToShortString()
            return enabled.split(':').any { it.equals(flat, true) || it.equals(shortFlat, true) }
        }
    }
}
