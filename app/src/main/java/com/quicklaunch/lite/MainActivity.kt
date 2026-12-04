package com.quicklaunch.lite

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import android.widget.EditText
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

    private lateinit var search: EditText
    private lateinit var listView: ListView
    private lateinit var emptyView: TextView
    private lateinit var suggestionBar: View
    private lateinit var suggestionLabel: TextView
    private lateinit var adapter: AppListAdapter

    private val all = ArrayList<AppEntry>(128)
    private val byPkg = HashMap<String, AppEntry>(128)
    private val rows = ArrayList<AppEntry>(160)

    private var query = ""
    private var suggestion: AppEntry? = null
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

        search = findViewById(R.id.search)
        listView = findViewById(R.id.list)
        emptyView = findViewById(R.id.empty)

        // Top hit bar: sits at the bottom of the content area, i.e. right above the IME.
        suggestionBar = findViewById(R.id.suggestion)
        suggestionLabel = findViewById(R.id.suggestion_label)
        suggestionBar.setOnClickListener { suggestion?.let { launchApp(it.pkg) } }
        suggestionBar.setOnLongClickListener {
            suggestion?.let { openAppInfo(it.pkg) }
            true
        }

        adapter = AppListAdapter(this)
        listView.adapter = adapter

        listView.setOnItemClickListener { _, _, position, _ ->
            launchApp(adapter.getItem(position).pkg)
        }
        listView.setOnItemLongClickListener { _, _, position, _ ->
            openAppInfo(adapter.getItem(position).pkg)
            true
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                rebuildRows()
            }
        })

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

    /**
     * Filtering: exact label first, then prefix, then contains, all case-insensitive.
     * The single best match is *not* put in the list: it goes to the pinned bar instead, so
     * the same app is never offered twice on one screen.
     */
    private fun rebuildRows() {
        rows.clear()
        val q = query.lowercase()
        val best = if (q.isEmpty()) null else bestMatch(q)
        if (q.isEmpty()) {
            for (e in all) rows.add(e)
        } else {
            for (e in all) if (e !== best && e.key == q) rows.add(e)
            for (e in all) if (e !== best && e.key != q && e.key.startsWith(q)) rows.add(e)
            for (e in all) {
                if (e !== best && e.key != q && !e.key.startsWith(q) && e.key.contains(q)) rows.add(e)
            }
        }

        adapter.setRows(rows)
        updateSuggestion(best)

        // An empty list is fine when the bar is offering something: not a "no match" state.
        val isEmpty = rows.isEmpty() && best == null
        emptyView.visibility = if (isEmpty) View.VISIBLE else View.GONE
        if (isEmpty) {
            emptyView.text = if (all.isEmpty()) getString(R.string.nothing_cached) else getString(R.string.no_matches)
        }
    }

    /** Best match for [q]: an exact label wins, then the first prefix hit, then the first contains. */
    private fun bestMatch(q: String): AppEntry? {
        var prefix: AppEntry? = null
        var contains: AppEntry? = null
        for (e in all) {
            if (e.key == q) return e
            if (e.key.startsWith(q)) {
                if (prefix == null) prefix = e
            } else if (contains == null && e.key.contains(q)) {
                contains = e
            }
        }
        return prefix ?: contains
    }

    /**
     * Shows [best] in the pinned bar, or hides it when there is nothing to recommend.
     * The list gets bottom padding equal to the bar so its last row can still be reached.
     */
    private fun updateSuggestion(best: AppEntry?) {
        if (best == null) {
            suggestion = null
            if (suggestionBar.visibility != View.GONE) suggestionBar.visibility = View.GONE
            listView.clipToPadding = true
            if (listView.paddingBottom != 0) {
                listView.setPadding(listView.paddingLeft, listView.paddingTop, listView.paddingRight, 0)
            }
            return
        }
        suggestion = best
        suggestionLabel.text = best.label
        if (suggestionBar.visibility != View.VISIBLE) suggestionBar.visibility = View.VISIBLE
        // Bar height is unknown on the very first measure, so fall back to its 1dp + 56dp.
        val barHeight = if (suggestionBar.height > 0) {
            suggestionBar.height
        } else {
            (57 * resources.displayMetrics.density).toInt()
        }
        listView.clipToPadding = false
        if (listView.paddingBottom != barHeight) {
            listView.setPadding(
                listView.paddingLeft, listView.paddingTop, listView.paddingRight, barHeight
            )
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
        try {
            startActivity(intent)
        } catch (t: Throwable) {
            toast(getString(R.string.cannot_launch, byPkg[pkg]?.label ?: pkg))
            return
        }
        // Leave nothing of ours resident once the other app is in front.
        finish()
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


    // ---------------------------------------------------------------- misc

    /** Runtime-only: nothing is registered in the manifest and nothing survives onStop. */
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshInBackground()
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
