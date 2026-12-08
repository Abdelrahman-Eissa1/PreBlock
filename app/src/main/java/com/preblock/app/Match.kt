package com.preblock.app

import android.view.accessibility.AccessibilityNodeInfo

/** Helpers for reading what is on screen. */
object Match {

    /**
     * True if [text] is the app [name], or starts with it followed by a non-letter.
     * "TikTok" matches "TikTok", "tiktok" and "TikTok - Videos, Shop & LIVE",
     * but not "TikTokers Fan App".
     */
    fun nameMatches(text: String, name: String): Boolean {
        val t = text.trim()
        val n = name.trim()
        if (n.isEmpty() || t.length < n.length) return false
        if (!t.startsWith(n, ignoreCase = true)) return false
        return t.length == n.length || !t[n.length].isLetterOrDigit()
    }

    /** True if a URL-like [text] is on [domain] or one of its subdomains. */
    fun urlHasDomain(text: String, domain: String): Boolean {
        val t = text.lowercase()
        val d = domain.lowercase()
        var i = t.indexOf(d)
        while (i >= 0) {
            val before = if (i == 0) ' ' else t[i - 1]
            val end = i + d.length
            val after = if (end >= t.length) '/' else t[end]
            val okBefore = !before.isLetterOrDigit() && before != '-'
            val okAfter = !after.isLetterOrDigit() && after != '-'
            if (okBefore && okAfter) return true
            i = t.indexOf(d, i + 1)
        }
        return false
    }

    /**
     * All texts on screen. With [urlOnly], only text boxes and address bars
     * (so a news article that mentions "tiktok.com" is not blocked).
     */
    fun texts(root: AccessibilityNodeInfo, urlOnly: Boolean = false): List<String> {
        val out = ArrayList<String>()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        var seen = 0
        while (stack.isNotEmpty() && seen < 3000) {
            val node = stack.removeLast()
            seen++
            val keep = !urlOnly || node.isEditable ||
                    (node.viewIdResourceName?.contains("url", ignoreCase = true) == true)
            if (keep) {
                node.text?.let { out.add(it.toString()) }
                if (!urlOnly) node.contentDescription?.let { out.add(it.toString()) }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.addLast(it) }
            }
        }
        return out
    }
}
