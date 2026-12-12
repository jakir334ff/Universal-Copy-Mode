package com.md.juniversalcopy.ui

import android.Manifest
import android.app.StatusBarManager
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.md.juniversalcopy.R
import com.md.juniversalcopy.access.CopyAccessibilityService
import com.md.juniversalcopy.capture.CaptureActivity
import com.md.juniversalcopy.capture.CopyTileService
import com.md.juniversalcopy.capture.OcrResultHolder
import com.md.juniversalcopy.data.Prefs
import com.md.juniversalcopy.data.Repository
import com.md.juniversalcopy.data.SavedCopy
import com.md.juniversalcopy.ocr.OcrEngine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * Simple, friendly, Bengali-first home for JUNIVERSALCOPY v2.
 * Three tabs: হোম / সেভ করা / সেটিংস. The real magic (in-place Copy
 * Mode) happens in other apps via the tile + accessibility overlay;
 * this screen is for setup, Scanner, and the Saved Copies collection.
 */
class MainActivity : ComponentActivity() {

    private lateinit var content: FrameLayout
    private val navButtons = ArrayList<Button>()
    private var allItems: List<SavedCopy> = emptyList()
    private var searchQuery = ""
    private var favoritesOnly = false
    private var currentTab = TAB_HOME
    private var savedAdapter: SavedAdapter? = null
    private var homeRecent: LinearLayout? = null
    private var homeCounter: TextView? = null

    private val imagePicker = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) ocrImage(uri)
    }

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Scanner still works; the notification just may not show. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        buildShell()
        handleIncomingText(intent)
        lifecycleScope.launch {
            Repository.observeAll(this@MainActivity).collectLatest { items ->
                allItems = items
                refreshHome()
                savedAdapter?.submit(filteredItems())
            }
        }
        showTab(TAB_HOME)
        if (intent?.getBooleanExtra(EXTRA_OPEN_SETUP, false) == true) {
            Toast.makeText(
                this,
                "Copy Mode-এর জন্য প্রথমে নিচের সেটআপটা শেষ করো",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingText(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_SETUP, false)) {
            showTab(TAB_HOME)
            Toast.makeText(
                this,
                "Copy Mode-এর জন্য প্রথমে সেটআপটা শেষ করো",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onResume() {
        super.onResume()
        maybeSaveClipboard()
        // Accessibility may have just been switched on in Settings.
        if (currentTab == TAB_HOME) showTab(TAB_HOME)
    }

    /** Text shared from another app, or sent from its text-selection menu. */
    private fun handleIncomingText(intent: Intent?) {
        val text = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_PROCESS_TEXT ->
                intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            else -> null
        }?.trim()
        if (!text.isNullOrEmpty()) {
            Ui.copyAndSave(this, text, "share")
        }
    }

    /**
     * Android only lets the foreground app read the clipboard, so copies
     * made in other apps are collected when this app comes to the front —
     * and only when the user turned this on in Settings (off by default).
     */
    private fun maybeSaveClipboard() {
        if (!Prefs.autoSaveClipboard(this)) return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = clipboard.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
        if (text.isNullOrEmpty() || text == Prefs.lastClipboardText(this)) return
        Prefs.setLastClipboardText(this, text)
        lifecycleScope.launch {
            if (Repository.save(this@MainActivity, text, "clipboard") != null) {
                Toast.makeText(
                    this@MainActivity,
                    "📥 Clipboard-এর লেখা সেভ হয়েছে",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // ---------------- shell ----------------

    private fun buildShell() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
        }
        content = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        root.addView(content)

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.rounded(Ui.SURFACE, 0, context)
            setPadding(Ui.dp(context, 10), Ui.dp(context, 8), Ui.dp(context, 10), Ui.dp(context, 10))
        }
        listOf(
            TAB_HOME to "🏠\nহোম",
            TAB_SAVED to "🗂️\nসেভ করা",
            TAB_SETTINGS to "⚙️\nসেটিংস"
        ).forEach { (tab, label) ->
            val button = Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 14f
                setTextColor(Ui.TEXT)
                setBackgroundColor(Color.TRANSPARENT)
                minHeight = Ui.dp(context, 58)
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
                setOnClickListener { showTab(tab) }
            }
            navButtons += button
            nav.addView(button)
        }
        root.addView(nav)
        setContentView(root)
    }

    private fun showTab(tab: Int) {
        currentTab = tab
        navButtons.forEachIndexed { index, button ->
            button.background = if (index == tab) {
                Ui.rounded(Ui.PRIMARY, 16, this)
            } else {
                Ui.rounded(Color.TRANSPARENT, 16, this)
            }
            button.setTextColor(if (index == tab) Color.WHITE else Ui.MUTED)
        }
        content.removeAllViews()
        content.addView(
            when (tab) {
                TAB_SAVED -> buildSavedView()
                TAB_SETTINGS -> buildSettingsView()
                else -> buildHomeView()
            }
        )
        refreshHome()
    }

    private fun page(): Pair<ScrollView, LinearLayout> {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 18), Ui.dp(context, 20), Ui.dp(context, 18), Ui.dp(context, 28))
        }
        return ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            addView(column)
        } to column
    }

    // ---------------- Home ----------------

    private fun buildHomeView(): View {
        val (scroll, column) = page()
        val ready = CopyAccessibilityService.isEnabled(this)

        column.addView(Ui.title(this, "JUNIVERSALCOPY", 28f))
        column.addView(Ui.muted(
            this,
            "যেকোনো অ্যাপের স্ক্রিন থেকে লেখা বেছে কপি করো — অ্যাপ ছেড়ে " +
                "বের হতে হবে না। বাংলা + English।"
        ))

        // The one huge button.
        column.addView(Ui.button(this, "📋  Copy Mode চালু করো", Ui.ACCENT, size = 21f).apply {
            minHeight = Ui.dp(context, 72)
            layoutParams = (layoutParams as LinearLayout.LayoutParams).apply {
                topMargin = Ui.dp(context, 20)
            }
            setOnClickListener { startCopyMode() }
        })
        column.addView(Ui.muted(
            this,
            if (ready) {
                "চাপ দিলে এই অ্যাপ সরে যাবে আর আগের স্ক্রিনের লেখার ওপর " +
                    "বাক্স আসবে। বাক্সে চাপ দিয়ে বেছে নাও, তারপর কপি করো। " +
                    "সবচেয়ে সহজ: ওপর থেকে প্যানেল টেনে Copy Mode টাইলে চাপ দাও।"
            } else {
                "প্রথমবার একটা ছোট সেটআপ লাগবে — নিচের কার্ডে দেখো।"
            }
        ))

        // Setup checklist.
        val setup = Ui.card(this)
        setup.addView(Ui.title(this, "সেটআপ", 18f))
        setup.addView(Ui.body(
            this,
            if (ready) "✅  Copy Mode তৈরি — Accessibility চালু আছে"
            else "❌  Accessibility বন্ধ আছে — Copy Mode চলবে না"
        ))
        if (!ready) {
            setup.addView(Ui.muted(
                this,
                "বোতামে চাপ দিলে Android-এর Accessibility সেটিংস খুলবে। " +
                    "সেখানে JUNIVERSALCOPY খুঁজে চালু করে দাও। এতে অ্যাপটা " +
                    "শুধু তুমি Copy Mode চালু করলেই স্ক্রিনের লেখা পড়তে পারবে; " +
                    "কিছুই বাইরে পাঠানো হয় না।"
            ))
            setup.addView(Ui.button(this, "Accessibility চালু করো", Ui.PRIMARY).apply {
                setOnClickListener { openAccessibilitySettings() }
            })
        }
        if (Build.VERSION.SDK_INT >= 33) {
            setup.addView(Ui.button(
                this,
                "➕  ওপরের প্যানেলে Copy Mode টাইল যোগ করো",
                Ui.SURFACE_LIGHT
            ).apply {
                setOnClickListener { requestTile() }
            })
        } else {
            setup.addView(Ui.muted(
                this,
                "ওপর থেকে প্যানেল টেনে Edit (✏️) থেকে Copy Mode টাইলটা যোগ করে নাও।"
            ))
        }
        column.addView(setup)

        // Scanner card.
        val scanner = Ui.card(this)
        scanner.addView(Ui.title(this, "📷  ছবি থেকে লেখা (Scanner)", 18f))
        scanner.addView(Ui.muted(
            this,
            "ছবি, ভিডিও বা যেখানে বাক্স আসে না — সেখানকার লেখার জন্য Scanner।"
        ))
        scanner.addView(Ui.button(this, "স্ক্রিন Scanner চালু করো", Ui.PRIMARY).apply {
            setOnClickListener {
                startActivity(Intent(this@MainActivity, CaptureActivity::class.java))
            }
        })
        scanner.addView(Ui.button(this, "🖼️  গ্যালারির ছবি থেকে লেখা", Ui.SURFACE_LIGHT).apply {
            setOnClickListener { imagePicker.launch("image/*") }
        })
        column.addView(scanner)

        homeCounter = Ui.muted(this, "", 15f).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(context, 18) }
        }
        column.addView(homeCounter)
        column.addView(Ui.title(this, "সাম্প্রতিক কপি", 18f).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(context, 8) }
        })
        column.addView(Ui.muted(this, "চাপ দিলেই আবার কপি হবে।"))
        homeRecent = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(homeRecent)
        return scroll
    }

    private fun startCopyMode() {
        val service = CopyAccessibilityService.instance
        if (service == null) {
            if (CopyAccessibilityService.isEnabled(this)) {
                Toast.makeText(
                    this,
                    "একটু অপেক্ষা করো, Copy Mode তৈরি হচ্ছে…",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(
                    this,
                    "আগে Accessibility চালু করো — নিচের সেটআপ কার্ডে বোতাম আছে",
                    Toast.LENGTH_LONG
                ).show()
                openAccessibilitySettings()
            }
            return
        }
        Toast.makeText(
            this,
            "লেখার বাক্সে চাপ দিয়ে বেছে নাও, তারপর কপি করো",
            Toast.LENGTH_SHORT
        ).show()
        moveTaskToBack(true)
        Handler(Looper.getMainLooper()).postDelayed({
            CopyAccessibilityService.instance?.showOverlay()
        }, 700)
    }

    private fun openAccessibilitySettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }.onFailure {
            Toast.makeText(
                this,
                "সেটিংস খোলা যায়নি — ফোনের Settings → Accessibility থেকে JUNIVERSALCOPY চালু করো",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun refreshHome() {
        if (currentTab != TAB_HOME) return
        homeCounter?.text =
            "মোট সেভ করা লেখা: ${allItems.size}টা  •  ⭐ প্রিয়: ${allItems.count { it.favorite }}টা"
        val recent = homeRecent ?: return
        recent.removeAllViews()
        if (allItems.isEmpty()) {
            recent.addView(Ui.muted(this, "এখনো কিছু সেভ হয়নি। Copy Mode চালু করে প্রথম লেখাটা কপি করো।"))
        }
        allItems.take(3).forEach { item ->
            val card = Ui.card(this).apply {
                addView(Ui.body(context, item.text, 16f).apply { maxLines = 3 })
                addView(Ui.muted(context, Ui.formatDate(item.createdAt), 13f))
                setOnClickListener {
                    Ui.copyAndSave(this@MainActivity, item.text, item.source)
                }
            }
            recent.addView(card)
        }
    }

    private fun requestTile() {
        if (Build.VERSION.SDK_INT < 33) return
        val statusBar = getSystemService(StatusBarManager::class.java)
        statusBar.requestAddTileService(
            ComponentName(this, CopyTileService::class.java),
            getString(R.string.tile_label),
            Icon.createWithResource(this, R.drawable.ic_copy_tile),
            Executors.newSingleThreadExecutor()
        ) { result ->
            runOnUiThread {
                Toast.makeText(
                    this,
                    if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                        result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                    ) "Copy Mode টাইল যোগ হয়েছে ✅ ওপর থেকে টেনে দেখো"
                    else "টাইল যোগ করা যায়নি। প্যানেলের Edit থেকে Copy Mode যোগ করো।",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun ocrImage(uri: Uri) {
        Toast.makeText(this, "ছবি থেকে লেখা পড়ছি…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val bitmap = runCatching {
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
            if (bitmap == null) {
                Toast.makeText(this@MainActivity, "ছবিটা পড়া যায়নি", Toast.LENGTH_LONG).show()
                return@launch
            }
            OcrResultHolder.bitmap = bitmap
            OcrResultHolder.result = OcrEngine.recognize(this@MainActivity, bitmap)
            OcrResultHolder.source = "image"
            startActivity(Intent(this@MainActivity, ResultActivity::class.java))
        }
    }

    // ---------------- Saved Copies ----------------

    private fun filteredItems(): List<SavedCopy> = allItems.filter { item ->
        (!favoritesOnly || item.favorite) &&
            (searchQuery.isEmpty() || item.text.contains(searchQuery, ignoreCase = true))
    }

    private fun buildSavedView(): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 18), Ui.dp(context, 20), Ui.dp(context, 18), Ui.dp(context, 8))
            setBackgroundColor(Ui.BG)
        }
        column.addView(Ui.title(this, "সেভ করা লেখা", 26f))
        column.addView(Ui.muted(
            this,
            "কপি করা সব লেখা এখানে স্থায়ীভাবে থাকে — শুধু এই ফোনে, অফলাইনে।"
        ))

        column.addView(EditText(this).apply {
            hint = "🔍  লেখা খোঁজো…"
            setText(searchQuery)
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.MUTED)
            textSize = 16f
            background = Ui.rounded(Ui.SURFACE, 16, context, Ui.BORDER)
            setPadding(
                Ui.dp(context, 16), Ui.dp(context, 14),
                Ui.dp(context, 16), Ui.dp(context, 14)
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(context, 14) }
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    searchQuery = s?.toString()?.trim().orEmpty()
                    savedAdapter?.submit(filteredItems())
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        })

        column.addView(Ui.row(
            this,
            Ui.button(this, "সব", if (!favoritesOnly) Ui.PRIMARY else Ui.SURFACE_LIGHT, size = 15f).apply {
                setOnClickListener { favoritesOnly = false; showTab(TAB_SAVED) }
            },
            Ui.button(this, "⭐ প্রিয়", if (favoritesOnly) Ui.PRIMARY else Ui.SURFACE_LIGHT, size = 15f).apply {
                setOnClickListener { favoritesOnly = true; showTab(TAB_SAVED) }
            },
            Ui.button(this, "🗑️ সব মুছো", Ui.SURFACE_LIGHT, size = 15f).apply {
                setTextColor(Ui.RED)
                setOnClickListener { confirmClearAll() }
            }
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(context, 10) }
        })

        val adapter = SavedAdapter { item -> savedCard(item) }
        savedAdapter = adapter
        column.addView(RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            this.adapter = adapter
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { topMargin = Ui.dp(this@MainActivity, 6) }
        })
        adapter.submit(filteredItems())
        return column
    }

    private fun savedCard(item: SavedCopy): View {
        val card = Ui.card(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(context, 12) }
            setOnClickListener { showDetail(item) }
        }
        card.addView(Ui.body(this, item.text, 17f))
        card.addView(Ui.muted(
            this,
            "${Ui.formatDate(item.createdAt)} • ${Ui.sourceLabel(item.source)}" +
                if (item.favorite) " • ⭐ প্রিয়" else "",
            13f
        ))
        card.addView(Ui.row(
            this,
            Ui.button(this, "📋 কপি", Ui.ACCENT, size = 15f).apply {
                setOnClickListener { Ui.copyAndSave(this@MainActivity, item.text, item.source) }
            },
            Ui.button(this, if (item.favorite) "★ প্রিয়" else "☆ প্রিয়", Ui.SURFACE_LIGHT, size = 15f).apply {
                setOnClickListener { toggleFavorite(item) }
            },
            Ui.button(this, "↗️ শেয়ার", Ui.SURFACE_LIGHT, size = 15f).apply {
                setOnClickListener { shareText(item.text) }
            },
            Ui.button(this, "⋮ আরও", Ui.SURFACE_LIGHT, size = 15f).apply {
                setOnClickListener { showDetail(item) }
            }
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(context, 10) }
        })
        return card
    }

    private fun showDetail(item: SavedCopy) {
        val input = EditText(this).apply {
            setText(item.text)
            setTextColor(Ui.TEXT)
            textSize = 16f
            background = Ui.rounded(Ui.SURFACE, 14, context, Ui.BORDER)
            setPadding(Ui.dp(context, 14), Ui.dp(context, 12), Ui.dp(context, 14), Ui.dp(context, 12))
            minLines = 6
            gravity = Gravity.TOP
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 20), Ui.dp(context, 8), Ui.dp(context, 20), Ui.dp(context, 4))
            addView(Ui.muted(
                this@MainActivity,
                "${Ui.formatDate(item.createdAt)} • ${Ui.sourceLabel(item.source)}"
            ))
            addView(input)
            addView(Ui.row(
                this@MainActivity,
                Ui.button(this@MainActivity, if (item.favorite) "★ প্রিয়" else "☆ প্রিয়", Ui.SURFACE_LIGHT, size = 15f).apply {
                    setOnClickListener { toggleFavorite(item) }
                },
                Ui.button(this@MainActivity, "↗ শেয়ার", Ui.SURFACE_LIGHT, size = 15f).apply {
                    setOnClickListener { shareText(input.text.toString()) }
                },
                Ui.button(this@MainActivity, "🗑 মুছো", Ui.SURFACE_LIGHT, size = 15f).apply {
                    setTextColor(Ui.RED)
                    setOnClickListener { confirmDelete(item) }
                }
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = Ui.dp(context, 10) }
            })
        }
        AlertDialog.Builder(this)
            .setTitle("সেভ করা লেখা")
            .setView(column)
            .setPositiveButton("📋 কপি") { _, _ ->
                Ui.copyAndSave(this, input.text.toString(), item.source)
            }
            .setNeutralButton("✏ বদল সেভ") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) {
                    lifecycleScope.launch {
                        Repository.dao(this@MainActivity)
                            .update(item.copy(text = text, updatedAt = System.currentTimeMillis()))
                        Toast.makeText(this@MainActivity, "বদল সেভ হয়েছে ✅", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("বন্ধ", null)
            .show()
    }

    private fun toggleFavorite(item: SavedCopy) {
        lifecycleScope.launch {
            Repository.dao(this@MainActivity)
                .update(item.copy(favorite = !item.favorite, updatedAt = System.currentTimeMillis()))
        }
    }

    private fun shareText(text: String) {
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                },
                "লেখা শেয়ার করো"
            )
        )
    }

    private fun confirmDelete(item: SavedCopy) {
        AlertDialog.Builder(this)
            .setTitle("এই লেখাটা মুছে ফেলবে?")
            .setMessage("মুছে ফেললে আর ফেরত পাওয়া যাবে না।")
            .setPositiveButton("হ্যাঁ, মুছে ফেলো") { _, _ ->
                lifecycleScope.launch {
                    Repository.dao(this@MainActivity).deleteById(item.id)
                    Toast.makeText(this@MainActivity, "মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("না, থাক", null)
            .show()
    }

    private fun confirmClearAll() {
        if (allItems.isEmpty()) {
            Toast.makeText(this, "সেভ করা কিছু নেই", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("সব সেভ করা লেখা মুছে ফেলবে?")
            .setMessage("মোট ${allItems.size}টা লেখা স্থায়ীভাবে মুছে যাবে।")
            .setPositiveButton("হ্যাঁ, সব মুছে ফেলো") { _, _ ->
                lifecycleScope.launch {
                    Repository.dao(this@MainActivity).clearAll()
                    Toast.makeText(this@MainActivity, "সব মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("না, থাক", null)
            .show()
    }

    // ---------------- Settings ----------------

    private fun buildSettingsView(): View {
        val (scroll, column) = page()
        column.addView(Ui.title(this, "সেটিংস", 26f))

        val langCard = Ui.card(this)
        langCard.addView(Ui.title(this, "Scanner-এর ভাষা", 18f))
        langCard.addView(Ui.muted(
            this,
            "বাংলা + English — দুটোই একসঙ্গে চলে। English ফোনেই তৈরি থাকে। " +
                "বাংলার ভাষার ফাইল প্রথমবার ইন্টারনেট থেকে নামবে, তারপর অফলাইনে চলবে।"
        ))
        val selected = Prefs.languages(this).toMutableSet()
        listOf(
            "ben" to "বাংলা (Bangla)",
            "eng" to "English"
        ).forEach { (code, label) ->
            langCard.addView(CheckBox(this).apply {
                text = label
                isChecked = code in selected
                setTextColor(Ui.TEXT)
                textSize = 17f
                minHeight = Ui.dp(context, 48)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selected.add(code) else selected.remove(code)
                    if (selected.isEmpty()) {
                        selected.add(code)
                        isChecked = true
                        Toast.makeText(
                            this@MainActivity,
                            "অন্তত একটা ভাষা চালু রাখতে হবে",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    Prefs.setLanguages(this@MainActivity, selected)
                }
            })
        }
        column.addView(langCard)

        val clipCard = Ui.card(this)
        clipCard.addView(Ui.title(this, "Clipboard", 18f))
        clipCard.addView(Switch(this).apply {
            text = "অন্য অ্যাপ থেকে কপি করা লেখাও সেভ করো"
            setTextColor(Ui.TEXT)
            textSize = 16f
            minHeight = Ui.dp(context, 52)
            isChecked = Prefs.autoSaveClipboard(this@MainActivity)
            setOnCheckedChangeListener { _, checked ->
                Prefs.setAutoSaveClipboard(this@MainActivity, checked)
            }
        })
        clipCard.addView(Ui.muted(
            this,
            "চালু থাকলে অন্য অ্যাপ থেকে লেখা কপি করে এই অ্যাপটা খুললেই " +
                "লেখাটা সেভ হয়ে যাবে। পাসওয়ার্ড জাতীয় কিছু কপি করলে সেটাও " +
                "সেভ হয়ে যেতে পারে — তাই এটি বন্ধ রাখা হয়েছে।"
        ))
        column.addView(clipCard)

        val privacyCard = Ui.card(this)
        privacyCard.addView(Ui.title(this, "গোপনীয়তা", 18f))
        privacyCard.addView(Ui.muted(
            this,
            "• Copy Mode শুধু তুমি চালু করলেই স্ক্রিনের লেখা পড়ে — " +
                "পেছনে কখনো কিছু দেখে না।\n" +
                "• Scanner-এর ছবি ফোনেই পড়া হয়, সেভ রাখা হয় না, কোথাও পাঠানো হয় না।\n" +
                "• কপি করা লেখা শুধু এই ফোনেই থাকে।\n" +
                "• ইন্টারনেট শুধু বাংলা ভাষার ফাইল প্রথমবার নামাতে লাগে।"
        ))
        column.addView(privacyCard)

        column.addView(Ui.button(this, "🗑️  সব সেভ করা লেখা মুছে ফেলো", Ui.SURFACE).apply {
            setTextColor(Ui.RED)
            setOnClickListener { confirmClearAll() }
        })
        column.addView(Ui.muted(this, "JUNIVERSALCOPY 2.0.0 • বাংলা + English").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(context, 16) }
        })
        return scroll
    }

    companion object {
        const val EXTRA_OPEN_SETUP = "open_setup"
        private const val TAB_HOME = 0
        private const val TAB_SAVED = 1
        private const val TAB_SETTINGS = 2
    }
}

private class SavedAdapter(
    private val cardFactory: (SavedCopy) -> View
) : RecyclerView.Adapter<SavedAdapter.Holder>() {

    private var items: List<SavedCopy> = emptyList()

    fun submit(newItems: List<SavedCopy>) {
        items = newItems
        notifyDataSetChanged()
    }

    class Holder(val container: FrameLayout) : RecyclerView.ViewHolder(container)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(FrameLayout(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        })

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.container.removeAllViews()
        holder.container.addView(cardFactory(items[position]))
    }
}
