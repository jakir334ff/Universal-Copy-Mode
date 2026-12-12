package com.md.juniversalcopy.ui

import android.Manifest
import android.app.StatusBarManager
import android.content.ClipData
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

class MainActivity : ComponentActivity() {

    private lateinit var content: FrameLayout
    private var allItems: List<SavedCopy> = emptyList()
    private var searchQuery = ""
    private var favoritesOnly = false
    private var currentTab = TAB_HOME
    private lateinit var savedAdapter: SavedAdapter
    private var homeCounter: TextView? = null
    private var homeRecent: LinearLayout? = null

    private val imagePicker = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) ocrImage(uri)
    }

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Copy Mode still works; the notification just may not show. */ }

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
                if (::savedAdapter.isInitialized) savedAdapter.submit(filteredItems())
            }
        }
        showTab(TAB_HOME)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingText(intent)
    }

    override fun onResume() {
        super.onResume()
        maybeSaveClipboard()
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
            showTab(TAB_SAVED)
        }
    }

    /**
     * Android only lets the foreground app read the clipboard, so copies made
     * in other apps are collected when this app comes to the front — and only
     * when the user turned this on in Settings (it is off by default).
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
                Toast.makeText(this@MainActivity, "📥 Clipboard-এর লেখা Saved Copies-এ সেভ হয়েছে", Toast.LENGTH_LONG).show()
            }
        }
    }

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
            setBackgroundColor(Ui.SURFACE)
            setPadding(Ui.dp(context, 8), Ui.dp(context, 8), Ui.dp(context, 8), Ui.dp(context, 8))
        }
        listOf(
            TAB_HOME to "🏠 Home",
            TAB_SAVED to "🗂️ Saved Copies",
            TAB_SETTINGS to "⚙️ Settings"
        ).forEach { (tab, label) ->
            nav.addView(Button(this).apply {
                text = label
                isAllCaps = false
                setTextColor(Ui.TEXT)
                setBackgroundColor(Color.TRANSPARENT)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { showTab(tab) }
            })
        }
        root.addView(nav)
        setContentView(root)
    }

    private fun showTab(tab: Int) {
        currentTab = tab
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
            setPadding(Ui.dp(context, 16), Ui.dp(context, 16), Ui.dp(context, 16), Ui.dp(context, 24))
        }
        return ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(column) } to column
    }

    // ---------------- Home ----------------

    private fun buildHomeView(): View {
        val (scroll, column) = page()
        column.addView(Ui.title(this, "JUNIVERSALCOPY"))
        column.addView(Ui.muted(this, "যেকোনো স্ক্রিন থেকে লেখা কপি করো — ছবি, ভিডিও, Facebook, WhatsApp, যেখানে লেখা সিলেক্ট করা যায় না সেখান থেকেও। কপি করা লেখা স্থায়ীভাবে Saved Copies-এ জমা থাকবে।"))

        column.addView(Ui.button(this, "📋 Copy Mode চালু করো", Ui.GREEN).apply {
            textSize = 19f
            setPadding(0, Ui.dp(context, 14), 0, Ui.dp(context, 14))
            setOnClickListener {
                startActivity(Intent(this@MainActivity, CaptureActivity::class.java))
            }
        })
        column.addView(Ui.muted(this, "চাপ দিলে অনুমতি চাইবে, তারপর যে অ্যাপে ছিলে সেখানে ফিরে গিয়ে স্ক্রিনের লেখা পড়বে। সবচেয়ে সহজ উপায়: নিচের বোতামে Quick Settings-এ Copy Mode টাইল যোগ করে নাও — তারপর যেকোনো অ্যাপ থেকে ওপর থেকে টেনে টাইলে চাপ দিলেই হবে।"))

        if (Build.VERSION.SDK_INT >= 33) {
            column.addView(Ui.button(this, "➕ Quick Settings-এ Copy Mode টাইল যোগ করো", Ui.BLUE).apply {
                setOnClickListener { requestTile() }
            })
        }

        column.addView(Ui.button(this, "🖼️ ছবি থেকে লেখা বের করো", Ui.SURFACE).apply {
            setOnClickListener { imagePicker.launch("image/*") }
        })

        homeCounter = Ui.muted(this, "").apply { textSize = 16f }
        column.addView(homeCounter)
        column.addView(Ui.row(
            this,
            Ui.button(this, "🗂️ Saved Copies", Ui.SURFACE).apply {
                setOnClickListener { favoritesOnly = false; showTab(TAB_SAVED) }
            },
            Ui.button(this, "⭐ Favorites", Ui.SURFACE).apply {
                setOnClickListener { favoritesOnly = true; showTab(TAB_SAVED) }
            }
        ))

        column.addView(Ui.title(this, "সাম্প্রতিক কপি").apply { textSize = 17f })
        homeRecent = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(homeRecent)
        return scroll
    }

    private fun refreshHome() {
        homeCounter?.text = "মোট সেভ করা লেখা: ${allItems.size}টা  •  ⭐ Favorite: ${allItems.count { it.favorite }}টা"
        val recent = homeRecent ?: return
        if (currentTab != TAB_HOME) return
        recent.removeAllViews()
        if (allItems.isEmpty()) {
            recent.addView(Ui.muted(this, "এখনো কিছু সেভ হয়নি। Copy Mode চালু করে প্রথম লেখাটা কপি করো।"))
        }
        allItems.take(3).forEach { item -> recent.addView(savedCard(item, compact = true)) }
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
                    else "টাইল যোগ করা যায়নি। Quick Settings-এর Edit থেকে Copy Mode যোগ করো।",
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
            setPadding(Ui.dp(context, 16), Ui.dp(context, 16), Ui.dp(context, 16), Ui.dp(context, 8))
        }
        column.addView(Ui.title(this, "Saved Copies"))
        column.addView(Ui.muted(this, "তোমার স্থায়ী লেখার সংগ্রহ — ফোনেই থাকে, অফলাইনে চলে, কোথাও পাঠানো হয় না।"))

        column.addView(EditText(this).apply {
            hint = "🔍 সেভ করা লেখা খোঁজো…"
            setText(searchQuery)
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.MUTED)
            setBackgroundColor(Ui.SURFACE)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(context, 10) }
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    searchQuery = s?.toString()?.trim().orEmpty()
                    savedAdapter.submit(filteredItems())
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        })

        column.addView(Ui.row(
            this,
            Ui.button(this, "সব", if (!favoritesOnly) Ui.BLUE else Ui.SURFACE).apply {
                setOnClickListener { favoritesOnly = false; showTab(TAB_SAVED) }
            },
            Ui.button(this, "⭐ Favorites", if (favoritesOnly) Ui.BLUE else Ui.SURFACE).apply {
                setOnClickListener { favoritesOnly = true; showTab(TAB_SAVED) }
            },
            Ui.button(this, "🗑️ Clear All", Ui.SURFACE).apply {
                setTextColor(Ui.RED)
                setOnClickListener { confirmClearAll() }
            }
        ))

        savedAdapter = SavedAdapter { item -> savedCard(item, compact = false) }
        column.addView(RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = savedAdapter
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { topMargin = Ui.dp(context, 10) }
        })
        savedAdapter.submit(filteredItems())
        return column
    }

    private fun savedCard(item: SavedCopy, compact: Boolean): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.SURFACE)
            setPadding(Ui.dp(context, 14), Ui.dp(context, 12), Ui.dp(context, 14), Ui.dp(context, 12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(context, 10) }
            setOnClickListener { showDetail(item) }
        }
        card.addView(TextView(this).apply {
            text = item.text
            setTextColor(Ui.TEXT)
            textSize = 16f
            if (compact) maxLines = 3
            setLineSpacing(0f, 1.25f)
        })
        card.addView(Ui.muted(this, "${Ui.formatDate(item.createdAt)} • ${Ui.sourceLabel(item.source)}" +
            if (item.favorite) " • ⭐ Favorite" else ""))
        if (!compact) {
            card.addView(Ui.row(
                this,
                Ui.button(this, "📋 কপি", Ui.BLUE).apply {
                    setOnClickListener { Ui.copyAndSave(this@MainActivity, item.text, item.source) }
                },
                Ui.button(this, if (item.favorite) "★" else "☆", Ui.SURFACE).apply {
                    setOnClickListener { toggleFavorite(item) }
                },
                Ui.button(this, "↗️ Share", Ui.SURFACE).apply {
                    setOnClickListener { shareText(item.text) }
                },
                Ui.button(this, "⋮", Ui.SURFACE).apply {
                    setOnClickListener { showDetail(item) }
                }
            ))
        }
        return card
    }

    private fun showDetail(item: SavedCopy) {
        val input = EditText(this).apply {
            setText(item.text)
            setTextColor(Ui.TEXT)
            setBackgroundColor(Ui.SURFACE)
            minLines = 6
            gravity = Gravity.TOP
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 20), Ui.dp(context, 8), Ui.dp(context, 20), Ui.dp(context, 4))
            addView(Ui.muted(this@MainActivity, "${Ui.formatDate(item.createdAt)} • ${Ui.sourceLabel(item.source)}"))
            addView(input)
            addView(Ui.row(
                this@MainActivity,
                Ui.button(this@MainActivity, if (item.favorite) "★ Favorite" else "☆ Favorite", Ui.SURFACE).apply {
                    setOnClickListener { toggleFavorite(item) }
                },
                Ui.button(this@MainActivity, "↗ Share", Ui.SURFACE).apply {
                    setOnClickListener { shareText(input.text.toString()) }
                },
                Ui.button(this@MainActivity, "🗑 Delete", Ui.SURFACE).apply {
                    setTextColor(Ui.RED)
                    setOnClickListener { confirmDelete(item) }
                }
            ))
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
        column.addView(Ui.title(this, "Settings"))

        column.addView(Ui.title(this, "OCR ভাষা").apply { textSize = 17f })
        column.addView(Ui.muted(this, "একসঙ্গে একাধিক ভাষা বেছে নেওয়া যায়। English ও Hindi ফোনেই তৈরি থাকে। বাংলা ও আরবির ভাষার ফাইল প্রথমবার ইন্টারনেট থেকে নামবে, তারপর অফলাইনে চলবে।"))
        val selected = Prefs.languages(this).toMutableSet()
        listOf(
            "eng" to "English (ML Kit)",
            "ben" to "বাংলা / Bengali (Tesseract)",
            "ara" to "العربية / Arabic (Tesseract)",
            "hin" to "हिन्दी / Hindi (ML Kit Devanagari)"
        ).forEach { (code, label) ->
            column.addView(CheckBox(this).apply {
                text = label
                isChecked = code in selected
                setTextColor(Ui.TEXT)
                textSize = 16f
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selected.add(code) else selected.remove(code)
                    if (selected.isEmpty()) selected.add("eng")
                    Prefs.setLanguages(this@MainActivity, selected)
                }
            })
        }

        column.addView(Ui.title(this, "Clipboard").apply { textSize = 17f })
        val autoSave = Switch(this).apply {
            text = "অন্য অ্যাপ থেকে কপি করা লেখাও সেভ করো"
            setTextColor(Ui.TEXT)
            textSize = 16f
            isChecked = Prefs.autoSaveClipboard(this@MainActivity)
            setOnCheckedChangeListener { _, checked ->
                Prefs.setAutoSaveClipboard(this@MainActivity, checked)
            }
        }
        column.addView(autoSave)
        column.addView(Ui.muted(this, "চালু থাকলে অন্য অ্যাপ থেকে লেখা কপি করে এই অ্যাপটা খুললেই লেখাটা Saved Copies-এ জমা হবে। Android পেছনে চলা অ্যাপকে clipboard পড়তে দেয় না, তাই অ্যাপটা সামনে আনা লাগে। পাসওয়ার্ড জাতীয় কিছু কপি করলে সেটাও সেভ হয়ে যেতে পারে — তাই এটি বন্ধ রাখা হয়েছে, চাইলে চালু করো।"))

        column.addView(Ui.title(this, "গোপনীয়তা").apply { textSize = 17f })
        column.addView(Ui.muted(this, "• স্ক্রিনের ছবি ফোনেই পড়া হয়, কোথাও পাঠানো হয় না, সেভও রাখা হয় না।\n• কপি করা লেখা শুধু এই ফোনের Room database-এ থাকে।\n• ইন্টারনেট শুধু বাংলা/আরবি ভাষার ফাইল প্রথমবার নামাতে লাগে।\n• স্ক্রিন ক্যাপচার প্রতিবার তোমার অনুমতি ছাড়া হয় না।"))

        column.addView(Ui.button(this, "🗑️ সব সেভ করা লেখা মুছে ফেলো", Ui.SURFACE).apply {
            setTextColor(Ui.RED)
            setOnClickListener { confirmClearAll() }
        })
        column.addView(Ui.muted(this, "JUNIVERSALCOPY 1.0.0 • Room native • অফলাইন OCR"))
        return scroll
    }

    companion object {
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
