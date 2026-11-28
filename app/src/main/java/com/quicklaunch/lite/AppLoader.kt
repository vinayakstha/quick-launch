package com.quicklaunch.lite

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/**
 * The only place that talks to PackageManager. Every call here MUST run on a background
 * thread: resolving ~200 launcher activities is tens of milliseconds of binder work.
 */
object AppLoader {

    /** Launchable apps, deduplicated by package and sorted case-insensitively by label. */
    fun load(ctx: Context): ArrayList<AppEntry> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val self = ctx.packageName
        val out = ArrayList<AppEntry>(resolved.size)
        val seen = HashSet<String>(resolved.size)
        for (info in resolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            // Several apps expose more than one launcher activity; list each package once.
            if (pkg == self || !seen.add(pkg)) continue
            val label = (info.loadLabel(pm)?.toString() ?: pkg).ifBlank { pkg }
            out.add(AppEntry(pkg, label))
        }
        out.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        return out
    }

    /** True when the fresh scan is identical to what is already on screen. */
    fun sameAs(cached: List<AppEntry>, fresh: List<AppEntry>): Boolean {
        if (cached.size != fresh.size) return false
        for (i in cached.indices) {
            val a = cached[i]
            val b = fresh[i]
            if (a.pkg != b.pkg || a.label != b.label) return false
        }
        return true
    }
}
