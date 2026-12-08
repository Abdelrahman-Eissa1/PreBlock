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

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /**
     * True if what the user [typed] in a search box is heading to [name]:
     * it contains the whole name ("tik tok", "TIKTOK app"), or it is the start of the name
     * while the screen already suggests the app (typing "tik" while "TikTok" is suggested).
     */
    fun typedMatches(typed: String, name: String, screen: List<String>): Boolean {
        val t = norm(typed)
        val n = norm(name)
        if (t.length < 2 || n.isEmpty()) return false
        if (t.contains(n)) return true
        return n.startsWith(t) && screen.any { nameMatches(it, name) }
    }

    /** The tappable element showing one of [words] (e.g. the Play Store's Cancel button), or null. */
    fun findButton(root: AccessibilityNodeInfo, words: Set<String>): AccessibilityNodeInfo? {
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        var seen = 0
        while (stack.isNotEmpty() && seen < 3000) {
            val node = stack.removeLast()
            seen++
            val label = (node.text ?: node.contentDescription)?.toString()?.trim()
            if (label != null && words.any { it.equals(label, ignoreCase = true) }) {
                // The text is often inside the button: climb to the part that can be tapped
                var n: AccessibilityNodeInfo? = node
                var steps = 0
                while (n != null && !n.isClickable && steps < 4) {
                    n = n.parent
                    steps++
                }
                if (n != null && n.isClickable) return n
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.addLast(it) }
            }
        }
        return null
    }

    /** Text boxes on screen (search boxes, address bars). */
    fun editables(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        var seen = 0
        while (stack.isNotEmpty() && seen < 3000) {
            val node = stack.removeLast()
            seen++
            if (node.isEditable) out.add(node)
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.addLast(it) }
            }
        }
        return out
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
