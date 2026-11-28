package com.quicklaunch.lite

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView
import java.util.concurrent.Executor

/** A list row: either a section header or an app. */
class Row private constructor(val header: String?, val entry: AppEntry?) {
    companion object {
        fun header(text: String) = Row(text, null)
        fun app(entry: AppEntry) = Row(null, entry)
    }
}

/**
 * BaseAdapter over a shared row list (no copy per keystroke). Two view types, recycled
 * by ListView. Icons are looked up only for rows that are actually drawn, on the shared
 * background executor, and kept in a 32-entry LruCache.
 */
class AppListAdapter(
    context: Context,
    private val pm: PackageManager,
    private val io: Executor,
    private val onIconLoaded: () -> Unit,
) : BaseAdapter() {

    private val inflater = LayoutInflater.from(context)
    private val main = Handler(Looper.getMainLooper())

    // Owned by MainActivity and mutated in place; we only ever read it after a notify.
    private var rows: List<Row> = emptyList()

    var showIcons: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyDataSetChanged()
            }
        }

    private val iconCache = LruCache<String, Drawable>(32)
    private val iconLoading = HashSet<String>(8)

    fun setRows(newRows: List<Row>) {
        rows = newRows
        notifyDataSetChanged()
    }

    fun trimIcons() = iconCache.evictAll()

    override fun getCount() = rows.size

    override fun getItem(position: Int): Row = rows[position]

    override fun getItemId(position: Int) = position.toLong()

    override fun isEnabled(position: Int) = rows[position].entry != null

    override fun getViewTypeCount() = 2

    override fun getItemViewType(position: Int) = if (rows[position].entry == null) VIEW_HEADER else VIEW_APP

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val row = rows[position]
        val entry = row.entry
        if (entry == null) {
            val view = convertView ?: inflater.inflate(R.layout.row_header, parent, false)
            (view as TextView).text = row.header
            return view
        }

        val view = convertView ?: inflater.inflate(R.layout.row_app, parent, false)
        view.findViewById<TextView>(R.id.label).text = entry.label

        val icon = view.findViewById<ImageView>(R.id.icon)
        if (!showIcons) {
            if (icon.visibility != View.GONE) icon.visibility = View.GONE
        } else {
            if (icon.visibility != View.VISIBLE) icon.visibility = View.VISIBLE
            val cached = iconCache.get(entry.pkg)
            if (cached != null) {
                icon.setImageDrawable(cached)
            } else {
                // Fixed-size ImageView, so showing no drawable does not shift the row.
                icon.setImageDrawable(null)
                requestIcon(entry)
            }
        }
        return view
    }

    private fun requestIcon(entry: AppEntry) {
        if (!iconLoading.add(entry.pkg)) return
        io.execute {
            val drawable = try {
                pm.getApplicationIcon(entry.pkg)
            } catch (t: Throwable) {
                null
            }
            main.post {
                iconLoading.remove(entry.pkg)
                if (drawable == null) return@post
                iconCache.put(entry.pkg, drawable)
                onIconLoaded()
            }
        }
    }

    private companion object {
        const val VIEW_APP = 0
        const val VIEW_HEADER = 1
    }
}
