package com.preblock.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

/**
 * Watches which app is on screen and blocks:
 *  1. PreBlock's own settings pages, while protection is on (so it can't be uninstalled or turned off)
 *  2. a blocked app when it is opened
 *  3. a blocked app's page or search in the Play Store (so it can't be installed)
 *  4. a blocked app's website in a browser
 * Nothing is saved or sent anywhere.
 */
class BlockerService : AccessibilityService() {

    private var lastBlockAt = 0L
    private var lastBackAt = 0L
    private var lastToastAt = 0L
    private val labels = HashMap<String, String?>()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (System.currentTimeMillis() - lastBlockAt < 1500) return

        // 1. Protect PreBlock itself
        if (pkg in SETTINGS_APPS) {
            if (!Store.selfProtectionOn(this)) return
            val root = rootInActiveWindow ?: return
            val me = getString(R.string.app_name)
            if (Match.texts(root).any { Match.nameMatches(it, me) }) {
                block(BlockedActivity.REASON_PROTECT, me)
            }
            return
        }

        val targets = Store.targets(this)
        if (targets.isEmpty()) return

        // 2. A blocked app was opened
        val label = labelOf(pkg)
        val opened = targets.firstOrNull { t ->
            pkg in t.packages || (label != null && t.name.equals(label, ignoreCase = true))
        }
        if (opened != null) {
            block(BlockedActivity.REASON_APP, opened.name)
            return
        }

        // 3. The Play Store shows a blocked app: typed in the search box,
        //    or on a page that has an Install button (its page or search results).
        //    The Play Store home page is left alone, so the store stays usable.
        if (pkg == PLAY_STORE) {
            val root = rootInActiveWindow ?: return
            val typed = Match.texts(root, urlOnly = true)
            val texts = Match.texts(root)
            val hasInstall = texts.any { t -> INSTALL_WORDS.any { it.equals(t.trim(), ignoreCase = true) } }
            val hit = targets.firstOrNull { t ->
                typed.any { Match.nameMatches(it, t.name) } ||
                        (hasInstall && texts.any { Match.nameMatches(it, t.name) })
            }
            if (hit != null) goBack(BlockedActivity.REASON_INSTALL, hit.name)
            return
        }

        // 4. A browser is on a blocked website
        if (pkg in BROWSERS && targets.any { it.domains.isNotEmpty() }) {
            val root = rootInActiveWindow ?: return
            val urls = Match.texts(root, urlOnly = true)
            val hit = targets.firstOrNull { t ->
                t.domains.any { d -> urls.any { Match.urlHasDomain(it, d) } }
            }
            if (hit != null) goBack(BlockedActivity.REASON_SITE, hit.name)
        }
    }

    /**
     * Used in the Play Store and browsers: press Back (again and again if needed) instead of
     * going home, because those apps reopen on the last page and would stay stuck on the block.
     */
    private fun goBack(reason: String, name: String) {
        val now = System.currentTimeMillis()
        if (now - lastBackAt < 700) return
        lastBackAt = now
        performGlobalAction(GLOBAL_ACTION_BACK)
        if (now - lastToastAt > 4000) {
            lastToastAt = now
            val res = if (reason == BlockedActivity.REASON_SITE) R.string.blocked_title_site
            else R.string.blocked_title_install
            Toast.makeText(this, getString(res, name), Toast.LENGTH_SHORT).show()
        }
    }

    private fun labelOf(pkg: String): String? {
        if (labels.containsKey(pkg)) return labels[pkg]
        val label = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            null
        }
        labels[pkg] = label
        return label
    }

    private fun block(reason: String, name: String) {
        lastBlockAt = System.currentTimeMillis()
        performGlobalAction(GLOBAL_ACTION_HOME)
        val intent = Intent(this, BlockedActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra(BlockedActivity.EXTRA_REASON, reason)
            .putExtra(BlockedActivity.EXTRA_NAME, name)
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // Going home is already enough to block
        }
    }

    override fun onInterrupt() {}

    companion object {
        const val PLAY_STORE = "com.android.vending"

        val SETTINGS_APPS = setOf(
            "com.android.settings",
            "com.google.android.packageinstaller",
            "com.android.packageinstaller",
            "com.miui.securitycenter",
            "com.samsung.android.packageinstaller",
        )

        /** The Play Store's "Install" button in common languages. */
        val INSTALL_WORDS = setOf(
            "Install", "تثبيت", "Installieren", "Installer", "Instalar", "Installa",
            "Installeren", "Zainstaluj", "Yükle", "Установить", "Instal", "نصب",
            "انسٹال کریں", "इंस्टॉल करें", "Cài đặt", "ติดตั้ง", "インストール", "설치", "安装", "安裝",
        )

        val BROWSERS = setOf(
            "com.android.chrome",
            "com.chrome.beta",
            "org.mozilla.firefox",
            "com.sec.android.app.sbrowser",
            "com.microsoft.emmx",
            "com.opera.browser",
            "com.opera.mini.native",
            "com.brave.browser",
            "com.mi.globalbrowser",
        )
    }
}
