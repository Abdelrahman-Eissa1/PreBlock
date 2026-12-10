package com.preblock.app

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat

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
            val texts = Match.texts(root)
            val boxes = Match.editables(root)

            // 3a. Being typed in the search box: clear it before the search is even sent
            for (box in boxes) {
                val typed = box.text?.toString() ?: continue
                val hit = targets.firstOrNull { Match.typedMatches(typed, it.name, texts) }
                if (hit != null) {
                    showShield(hit.name, BlockedActivity.REASON_INSTALL)
                    clearText(box)
                    return
                }
            }

            // 3b. A blocked app next to its own Install / Cancel / Open button (its page, a search
            //     result, a list entry): cover the screen and restart the store on its start page.
            //     If a download of it already started, tap the store's Cancel button first.
            val pieces = Match.pieces(root)
            val actionWords = INSTALL_WORDS + CANCEL_WORDS + OPEN_WORDS
            val buttons = Match.actionButtons(root, INSTALL_WORDS + OPEN_WORDS) +
                    Match.actionButtons(root, CANCEL_WORDS, allowLonger = true)
            val density = resources.displayMetrics.density
            val width = resources.displayMetrics.widthPixels
            var hit: BlockTarget? = null
            var kind = Match.NONE
            for (t in targets) {
                val k = Match.actionKind(pieces, buttons, t.name, actionWords, density, width)
                if (k > kind) {
                    kind = k
                    hit = t
                }
            }
            if (hit == null) {
                liftShieldSoon()
                return
            }
            val now = System.currentTimeMillis()

            // A download of the blocked app itself already started: tap its Cancel button
            val cancelBoxes = Match.actionButtons(root, CANCEL_WORDS, allowLonger = true)
            val ownDownload = Match.actionKind(pieces, cancelBoxes, hit.name, CANCEL_WORDS, density, width) != Match.NONE
            val cancel = if (ownDownload) Match.findButton(root, CANCEL_WORDS, allowLonger = true) else null
            if (cancel != null) {
                showShield(hit.name, BlockedActivity.REASON_INSTALL)
                cancel.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }

            val justReset = now - lastResetAt < 5000
            if (kind == Match.PAGE) {
                // Its own page: always leave. Right after a restart, press Back instead of
                // restarting again (Back goes to the previous page, so it can't loop).
                showShield(hit.name, BlockedActivity.REASON_INSTALL)
                if (justReset) goBack() else resetPlayStore()
            } else {
                // A list entry seen again right after restarting the store: the store's start page
                // itself lists it, so restarting again would loop forever. Leave lists alone for a
                // while (its page is still blocked, downloads of it are still cancelled, and typing
                // its name is still cleared).
                if (justReset) ignoreListsUntil = now + 10 * 60 * 1000L
                if (now < ignoreListsUntil) {
                    if (cancel == null) liftShieldSoon()
                } else {
                    showShield(hit.name, BlockedActivity.REASON_INSTALL)
                    resetPlayStore()
                }
            }
            return
        }

        // 4. A browser is on a blocked website
        if (pkg in BROWSERS && targets.any { it.domains.isNotEmpty() }) {
            val root = rootInActiveWindow ?: return
            val urls = Match.texts(root, urlOnly = true)
            val hit = targets.firstOrNull { t ->
                t.domains.any { d -> urls.any { Match.urlHasDomain(it, d) } }
            }
            if (hit != null) {
                showShield(hit.name, BlockedActivity.REASON_SITE)
                goBack()
            } else {
                liftShieldSoon()
            }
        }
    }

    // ---------- Shield: a full-screen cover drawn over other apps the moment something is detected ----------

    private val handler = Handler(Looper.getMainLooper())
    private var shield: View? = null
    private var shieldShownAt = 0L

    /**
     * Called when the screen under the cover no longer shows anything blocked: lift the cover
     * right away (after a tiny minimum, so it never blinks on and off), instead of waiting.
     */
    private fun liftShieldSoon() {
        if (shield == null) return
        val shownFor = System.currentTimeMillis() - shieldShownAt
        handler.removeCallbacks(hideShield)
        handler.postDelayed(hideShield, (120 - shownFor).coerceAtLeast(0))
    }
    private val hideShield = Runnable {
        val view = shield ?: return@Runnable
        view.animate().alpha(0f).setDuration(110).withEndAction {
            try {
                (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(view)
            } catch (e: Exception) {
            }
            if (shield === view) shield = null
        }.start()
    }

    /**
     * A silent, plain cover in the Play Store's own background colour (light or dark),
     * drawn over the screen the moment a blocked app is detected. No text, no message:
     * the blocked app simply never shows, and the cover lifts once we've gone back.
     */
    private fun showShield(name: String, kind: String) {
        val current = shield
        if (current != null) {
            // Still showing (or fading out): keep it fully visible a little longer
            current.animate().cancel()
            current.alpha = 1f
        } else {
            val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
            val view = View(this).apply {
                setBackgroundColor(if (night) 0xFF131314.toInt() else Color.WHITE)
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )
            try {
                (getSystemService(WINDOW_SERVICE) as WindowManager).addView(view, params)
                shield = view
                shieldShownAt = System.currentTimeMillis()
                Store.addBlock(this, name, kind)
            } catch (e: Exception) {
                return
            }
        }
        handler.removeCallbacks(hideShield)
        handler.postDelayed(hideShield, 900)
    }

    private fun clearText(box: AccessibilityNodeInfo) {
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
        box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    // ---------- Safety net: a blocked app was installed anyway ----------

    private val installWatcher = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            val pkg = intent.data?.schemeSpecificPart ?: return
            labels.remove(pkg)
            val label = labelOf(pkg)
            val hit = Store.targets(this@BlockerService).firstOrNull { t ->
                pkg in t.packages || (label != null && t.name.equals(label, ignoreCase = true))
            } ?: return
            Store.addBlock(this@BlockerService, hit.name, BlockedActivity.REASON_INSTALL)
            val open = Intent(this@BlockerService, BlockedActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(BlockedActivity.EXTRA_REASON, BlockedActivity.REASON_INSTALLED)
                .putExtra(BlockedActivity.EXTRA_NAME, hit.name)
                .putExtra(BlockedActivity.EXTRA_PACKAGE, pkg)
            try {
                startActivity(open)
            } catch (e: Exception) {
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") }
        ContextCompat.registerReceiver(this, installWatcher, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(installWatcher)
        } catch (e: Exception) {
        }
        handler.removeCallbacks(hideShield)
        shield?.let {
            try {
                (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it)
            } catch (e: Exception) {
            }
        }
        shield = null
        super.onDestroy()
    }

    /**
     * Used in the Play Store and browsers, under the shield: press Back (again if needed) instead of
     * going home, because those apps reopen on the last page and would stay stuck on the block.
     */
    private var lastResetAt = 0L

    /** Set when the store's start page itself lists a blocked app: leave lists alone until then. */
    private var ignoreListsUntil = 0L

    /**
     * Restarts the Play Store on its home page in one step (under the cover), instead of pressing
     * Back again and again through pages that still show the blocked app. This avoids flicker.
     */
    private fun resetPlayStore() {
        val now = System.currentTimeMillis()
        if (now - lastResetAt < 1500) return
        lastResetAt = now
        val home = packageManager.getLaunchIntentForPackage(PLAY_STORE)
        if (home == null) {
            goBack()
            return
        }
        home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        try {
            startActivity(home)
        } catch (e: Exception) {
            goBack()
        }
    }

    private fun goBack() {
        val now = System.currentTimeMillis()
        if (now - lastBackAt < 400) return
        lastBackAt = now
        performGlobalAction(GLOBAL_ACTION_BACK)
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
        Store.addBlock(this, name, reason)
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

        /** The Play Store's "Cancel" button (shown while downloading) in common languages. */
        val CANCEL_WORDS = setOf(
            "Cancel", "إلغاء", "Abbrechen", "Annuler", "Cancelar", "Annulla", "Annuleren", "Anuluj",
            "İptal", "Отмена", "Batal", "لغو", "منسوخ کریں", "रद्द करें", "Hủy", "ยกเลิก", "キャンセル", "취소", "取消",
        )

        /** The Play Store's "Open" button (app already installed) in common languages. */
        val OPEN_WORDS = setOf(
            "Open", "فتح", "Öffnen", "Ouvrir", "Abrir", "Apri", "Openen", "Otwórz", "Aç", "Открыть",
            "Buka", "باز کردن", "کھولیں", "खोलें", "Mở", "เปิด", "開く", "열기", "打开", "開啟",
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
