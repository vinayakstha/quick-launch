package com.quicklaunch.lite

/**
 * One launchable app.
 *
 * [key] is the lowercased label, computed once at construction so filtering on every
 * keystroke never allocates or re-lowercases a string.
 */
class AppEntry(val pkg: String, val label: String) {
    val key: String = label.lowercase()
}
