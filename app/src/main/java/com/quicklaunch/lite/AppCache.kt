package com.quicklaunch.lite

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader

/**
 * Tiny plain-text cache in filesDir, one line per app: "package<TAB>label".
 * Line 0 is a version + entry-count header, so a half-written file is rejected.
 *
 * This replaces any database: for ~200 short strings it is a few KB and loads in about a
 * millisecond, which is why the list can be on screen before PackageManager is touched.
 */
object AppCache {

    private const val FILE_NAME = "apps.tsv"
    private const val HEADER = "v1"

    /** Returns null when there is no usable cache (first run, unreadable or empty file). */
    fun read(ctx: Context): ArrayList<AppEntry>? {
        val file = File(ctx.filesDir, FILE_NAME)
        if (!file.exists()) return null
        return try {
            BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8), 8192).use { reader ->
                val parts = (reader.readLine() ?: return null).split('\t')
                if (parts.size != 2 || parts[0] != HEADER) return null
                val expected = parts[1].toIntOrNull() ?: return null
                val out = ArrayList<AppEntry>(expected)
                while (true) {
                    val line = reader.readLine() ?: break
                    val tab = line.indexOf('\t')
                    if (tab <= 0) continue
                    out.add(AppEntry(line.substring(0, tab), line.substring(tab + 1)))
                }
                if (out.isEmpty()) null else out
            }
        } catch (t: Throwable) {
            null
        }
    }

    /** Call from a background thread only. A failed write just costs one scan next launch. */
    fun write(ctx: Context, apps: List<AppEntry>) {
        try {
            val sb = StringBuilder(24 + apps.size * 40)
            sb.append(HEADER).append('\t').append(apps.size).append('\n')
            for (a in apps) {
                sb.append(a.pkg).append('\t')
                    .append(a.label.replace('\t', ' ').replace('\n', ' ')).append('\n')
            }
            File(ctx.filesDir, FILE_NAME).writeText(sb.toString(), Charsets.UTF_8)
        } catch (_: Throwable) {
            // Ignored on purpose: the next launch simply rescans.
        }
    }
}
