package com.quicklaunch.lite

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.TextView

/**
 * BaseAdapter over a shared entry list (no copy per keystroke). Text-only rows, recycled by
 * ListView: one view type, one TextView, no bitmaps, so a scroll never allocates or decodes.
 */
class AppListAdapter(context: Context) : BaseAdapter() {

    private val inflater = LayoutInflater.from(context)

    // Owned by MainActivity and mutated in place; we only ever read it after a notify.
    private var rows: List<AppEntry> = emptyList()

    fun setRows(newRows: List<AppEntry>) {
        rows = newRows
        notifyDataSetChanged()
    }

    override fun getCount() = rows.size

    override fun getItem(position: Int): AppEntry = rows[position]

    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: inflater.inflate(R.layout.row_app, parent, false)
        (view as TextView).text = rows[position].label
        return view
    }
}
