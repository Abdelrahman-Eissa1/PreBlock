package com.preblock.app

import android.graphics.Rect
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

    /** A piece of text on screen and where it is. */
    data class Piece(val text: String, val box: Rect)

    /** Every text (and description) on screen with its position. */
    fun pieces(root: AccessibilityNodeInfo): List<Piece> {
        val out = ArrayList<Piece>()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        var seen = 0
        while (stack.isNotEmpty() && seen < 3000) {
            val node = stack.removeLast()
            seen++
            val label = (node.text ?: node.contentDescription)?.toString()?.trim()
            if (!label.isNullOrEmpty()) {
                val box = Rect()
                node.getBoundsInScreen(box)
                if (!box.isEmpty) out.add(Piece(label, box))
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.addLast(it) }
            }
        }
        return out
    }

    /** True if [label] is [word], or starts with it as a whole word ("Cancel download", "Cancel install"). */
    fun labelIs(label: String, word: String, allowLonger: Boolean): Boolean {
        val l = label.trim()
        if (l.equals(word, ignoreCase = true)) return true
        return allowLonger && nameMatches(l, word) && l.length <= word.length + 24
    }

    const val NONE = 0
    /** The blocked app is in a list with its own button (search results, home page rows). */
    const val ROW = 1
    /** The blocked app's own page (or the top search result): a wide button right under its name. */
    const val PAGE = 2

    /** Where the tappable Install / Cancel / Open buttons are (the whole button, not just its text). */
    fun actionButtons(root: AccessibilityNodeInfo, words: Set<String>, allowLonger: Boolean = false): List<Rect> {
        val out = ArrayList<Rect>()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        var seen = 0
        while (stack.isNotEmpty() && seen < 3000) {
            val node = stack.removeLast()
            seen++
            val label = (node.text ?: node.contentDescription)?.toString()?.trim()
            if (label != null && words.any { labelIs(label, it, allowLonger) }) {
                var n: AccessibilityNodeInfo? = node
                var steps = 0
                while (n != null && !n.isClickable && steps < 3) {
                    n = n.parent
                    steps++
                }
                val box = Rect()
                (if (n != null && n.isClickable) n else node).getBoundsInScreen(box)
                if (!box.isEmpty && out.none { it == box }) out.add(box)
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.addLast(it) }
            }
        }
        return out
    }

    /**
     * How a blocked app [name] appears next to an Install / Cancel / Open button:
     * [PAGE] its own page (wide button just under its name), [ROW] a list entry with its own button
     * (same row, or a small button under it), or [NONE] (just shown somewhere, or another app's button).
     */
    fun actionKind(
        pieces: List<Piece>, buttons: List<Rect>, name: String,
        actionWords: Set<String>, density: Float, screenWidth: Int
    ): Int {
        fun isAction(t: String) = actionWords.any { labelIs(t, it, true) }
        val names = pieces.filter { nameMatches(it.text, name) && !isAction(it.text) }
        if (names.isEmpty() || buttons.isEmpty()) return NONE
        val band = 40 * density
        var best = NONE
        for (b in buttons) {
            for (n in names) {
                val inside = b.contains(n.box)
                val sameRow = kotlin.math.abs(n.box.centerY() - b.centerY()) < band &&
                        (n.box.right <= b.left + 4 || n.box.left >= b.right - 4)
                val gap = b.top - n.box.bottom
                val justBelow = gap >= -4 && gap < 320 * density &&
                        n.box.left < b.right && n.box.right > b.left
                // The app's own page has a wide button (or two half-width ones while downloading);
                // lists use small buttons
                val wide = b.width() >= screenWidth * 0.33f
                if (justBelow && wide && !inside) return PAGE
                if (sameRow || justBelow || inside) best = ROW
            }
        }
        return best
    }

    /** The tappable element showing one of [words] (e.g. the Play Store's Cancel button), or null. */
    fun findButton(root: AccessibilityNodeInfo, words: Set<String>, allowLonger: Boolean = false): AccessibilityNodeInfo? {
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        var seen = 0
        while (stack.isNotEmpty() && seen < 3000) {
            val node = stack.removeLast()
            seen++
            val label = (node.text ?: node.contentDescription)?.toString()?.trim()
            if (label != null && words.any { labelIs(label, it, allowLonger) }) {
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
