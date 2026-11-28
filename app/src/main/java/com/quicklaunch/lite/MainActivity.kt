package com.quicklaunch.lite

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The whole app: one list, one search field, one background thread.
 *
 * Startup order matters: the cached list is painted first, PackageManager is only ever
 * touched from [io], and the activity finishes as soon as an app is launched.
 */
class MainActivity : Activity() {

    private val io: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "ql-io").apply { priority = Thread.MIN_PRIORITY }
    }
    private val main = Handler(Looper.getMainLooper())
    private val refreshing = AtomicBoolean(false)

    private lateinit var prefs: SharedPreferences
    private lateinit var search: EditText
    private lateinit var listView: ListView
    private lateinit var emptyView: TextView
    private lateinit var reopenView: TextView
    private lateinit var adapter: AppListAdapter

    private val all = ArrayList<AppEntry>(128)
    private val byPkg = HashMap<String, AppEntry>(128)
    private val rows = ArrayList<Row>(160)
    private val recents = ArrayList<String>(5)

    private var query = ""
    private var showIcons = false
    private var showRecents = true
    private var lastPkg: String? = null
    private var scrolling = false
    private var receiverOn = false
    private var imeRequested = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Belt and braces for the keyboard: the manifest also asks for stateVisible.
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        showIcons = prefs.getBoolean(KEY_ICONS, false)
        showRecents = prefs.getBoolean(KEY_RECENT, true)
        lastPkg = prefs.getString(KEY_LAST, null)
        prefs.getString(KEY_RECENTS, null)?.split('\n')?.forEach { if (it.isNotBlank()) recents.add(it) }

        search = findViewById(R.id.search)
        listView = findViewById(R.id.list)
        emptyView = findViewById(R.id.empty)
        reopenView = findViewById(R.id.reopen)

        adapter = AppListAdapter(this, packageManager, io) {
            // Repaint only when the list is not moving; a skipped row is bound again later.
            if (!scrolling) adapter.notifyDataSetChanged()
        }
        adapter.showIcons = showIcons
        listView.adapter = adapter

        listView.setOnItemClickListener { _, _, position, _ ->
            adapter.getItem(position).entry?.let { launchApp(it.pkg) }
        }
        listView.setOnItemLongClickListener { _, _, position, _ ->
            val entry = adapter.getItem(position).entry ?: return@setOnItemLongClickListener false
            openAppInfo(entry.pkg)
            true
        }
        listView.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(v: AbsListView?, state: Int) {
                scrolling = state != AbsListView.OnScrollListener.SCROLL_STATE_IDLE
            }

            override fun onScroll(v: AbsListView?, first: Int, visible: Int, total: Int) = Unit
        })

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                rebuildRows()
            }
        })

        reopenView.setOnClickListener {
            val pkg = lastPkg
            if (pkg == null) toast(getString(R.string.no_last_app)) else launchApp(pkg)
        }
        applyLastAppState()

        findViewById<TextView>(R.id.settings).setOnClickListener { showSettings() }

        // 1) Cached list first: a few-KB file read, no PackageManager call, list on screen
        //    in the first frame.
        AppCache.read(this)?.let { adopt(it) }
        rebuildRows()

        // 2) Focus the field. The keyboard itself is raised in onWindowFocusChanged:
        //    showSoftInput() before the window has focus is silently ignored.
        search.requestFocus()
    }

    /** Raising the IME inside post{} is racy on a cold start; window focus is the signal
     *  that the IME will accept the request. Tried once per activity instance. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || imeRequested) return
        imeRequested = true
        search.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT)
    }

    override fun onStart() {
        super.onStart()
        if (!receiverOn) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
            registerReceiver(packageReceiver, filter)
            receiverOn = true
        }
        // 3) Then — and only then — a background scan to confirm the cache is current.
        refreshInBackground()
    }

    override fun onStop() {
        if (receiverOn) {
            unregisterReceiver(packageReceiver)
            receiverOn = false
        }
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) adapter.trimIcons()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- data

    private fun adopt(list: List<AppEntry>) {
        all.clear()
        all.addAll(list)
        byPkg.clear()
        for (e in all) byPkg[e.pkg] = e
    }

    /**
     * Background scan. Runs on every open, because knowing whether anything changed needs
     * one query anyway; the result is compared off the UI's back and only applied (and
     * written to the cache) when it actually differs.
     */
    private fun refreshInBackground() {
        if (!refreshing.compareAndSet(false, true)) return
        io.execute {
            val fresh = try {
                AppLoader.load(this)
            } catch (t: Throwable) {
                null
            }
            main.post {
                refreshing.set(false)
                if (fresh == null || isFinishing || isDestroyed) return@post
                if (AppLoader.sameAs(all, fresh)) return@post
                adopt(fresh)
                rebuildRows()
                io.execute { AppCache.write(this, fresh) }
            }
        }
    }

    /** Filtering: prefix matches first, then contains, both case-insensitive. */
    private fun rebuildRows() {
        rows.clear()
        val q = query.lowercase()
        if (q.isEmpty()) {
            if (showRecents && recents.isNotEmpty()) {
                val recentEntries = ArrayList<AppEntry>(RECENT_LIMIT)
                for (pkg in recents) byPkg[pkg]?.let { recentEntries.add(it) }
                if (recentEntries.isNotEmpty()) {
                    rows.add(Row.header(getString(R.string.section_recent)))
                    for (e in recentEntries) rows.add(Row.app(e))
                    rows.add(Row.header(getString(R.string.section_all)))
                }
            }
            for (e in all) rows.add(Row.app(e))
        } else {
            for (e in all) if (e.key.startsWith(q)) rows.add(Row.app(e))
            for (e in all) if (!e.key.startsWith(q) && e.key.contains(q)) rows.add(Row.app(e))
        }

        adapter.setRows(rows)

        val isEmpty = rows.isEmpty()
        emptyView.visibility = if (isEmpty) View.VISIBLE else View.GONE
        if (isEmpty) {
            emptyView.text = if (all.isEmpty()) getString(R.string.nothing_cached) else getString(R.string.no_matches)
        }
    }

    // ---------------------------------------------------------------- actions

    private fun launchApp(pkg: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null) {
            toast(getString(R.string.cannot_launch, byPkg[pkg]?.label ?: pkg))
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        remember(pkg)
        try {
            startActivity(intent)
        } catch (t: Throwable) {
            toast(getString(R.string.cannot_launch, byPkg[pkg]?.label ?: pkg))
            return
        }
        // Leave nothing of ours resident once the other app is in front.
        finish()
    }

    private fun remember(pkg: String) {
        lastPkg = pkg
        recents.remove(pkg)
        recents.add(0, pkg)
        while (recents.size > RECENT_LIMIT) recents.removeAt(recents.size - 1)
        prefs.edit()
            .putString(KEY_LAST, pkg)
            .putString(KEY_RECENTS, recents.joinToString("\n"))
            .apply()
        applyLastAppState()
    }

    private fun applyLastAppState() {
        val has = lastPkg != null
        reopenView.isEnabled = has
        reopenView.alpha = if (has) 1f else 0.35f
    }

    private fun openAppInfo(pkg: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
        } catch (t: Throwable) {
            toast(getString(R.string.app_info_failed, byPkg[pkg]?.label ?: pkg))
        }
    }

    // ---------------------------------------------------------------- settings

    private fun showSettings() {
        val pad = (16 * resources.displayMetrics.density).toInt()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        val iconsBox = CheckBox(this).apply {
            text = getString(R.string.setting_show_icons)
            isChecked = showIcons
        }
        val recentBox = CheckBox(this).apply {
            text = getString(R.string.setting_show_recent)
            isChecked = showRecents
        }
        box.addView(iconsBox)
        box.addView(recentBox)

        iconsBox.setOnCheckedChangeListener { _, checked ->
            showIcons = checked
            prefs.edit().putBoolean(KEY_ICONS, checked).apply()
            adapter.showIcons = checked
            rebuildRows()
        }
        recentBox.setOnCheckedChangeListener { _, checked ->
            showRecents = checked
            prefs.edit().putBoolean(KEY_RECENT, checked).apply()
            rebuildRows()
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.settings_title)
            .setView(box)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    // ---------------------------------------------------------------- misc

    /** Runtime-only: nothing is registered in the manifest and nothing survives onStop. */
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshInBackground()
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private companion object {
        const val PREFS = "ql"
        const val KEY_ICONS = "show_icons"
        const val KEY_RECENT = "show_recents"
        const val KEY_LAST = "last_pkg"
        const val KEY_RECENTS = "recents"
        const val RECENT_LIMIT = 5
    }
}
