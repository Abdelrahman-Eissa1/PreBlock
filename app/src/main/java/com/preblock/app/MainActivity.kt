package com.preblock.app

import android.Manifest
import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.app.Dialog
import android.graphics.drawable.ColorDrawable
import android.text.format.DateUtils
import android.view.HapticFeedbackConstants
import android.view.Window
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.SwitchCompat
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private lateinit var root: LinearLayout
    private var hero: View? = null
    private var topInset = 0
    private var animateEntrance = true
    private var tipIndex = -1
    private val loops = mutableListOf<Animator>()

    private val wrap = LinearLayout.LayoutParams.WRAP_CONTENT
    private val match = LinearLayout.LayoutParams.MATCH_PARENT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(40))
            clipChildren = false
            clipToPadding = false
        }
        val scroll = ScrollView(this).apply {
            addView(root)
            setBackgroundColor(Palette.BG)
            isVerticalScrollBarEnabled = false
        }
        setContentView(scroll)
        if (Build.VERSION.SDK_INT >= 31 && savedInstanceState == null) holdLaunchScreen()
        // White status bar icons over the colourful header
        WindowCompat.getInsetsController(window, scroll).isAppearanceLightStatusBars = false
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topInset = bars.top
            v.setPadding(bars.left, 0, bars.right, bars.bottom)
            hero?.let { it.setPadding(it.paddingLeft, dp(24) + topInset, it.paddingRight, it.paddingBottom) }
            insets
        }
    }

    /**
     * Android 12+: keeps the red launch screen up until its logo animation has played (~0.9 s),
     * then fades it out into the app.
     */
    @android.annotation.TargetApi(31)
    private fun holdLaunchScreen() {
        val start = android.os.SystemClock.uptimeMillis()
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (android.os.SystemClock.uptimeMillis() - start < 900) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
        splashScreen.setOnExitAnimationListener { view ->
            view.animate().alpha(0f).setDuration(220).withEndAction { view.remove() }.start()
        }
    }

    override fun onResume() {
        super.onResume()
        LockAlerts.schedule(this)
        removeLeftoverAdmin()
        animateEntrance = true
        render()
    }

    override fun onPause() {
        stopLoops()
        ticker.removeCallbacks(tick)
        super.onPause()
    }

    // ---------------- Screen ----------------

    private fun render() {
        stopLoops()
        ticker.removeCallbacks(tick)
        countdowns.clear()
        root.removeAllViews()
        val on = isServiceEnabled()
        val targets = Store.targets(this)
        val locked = Store.isLocked(this)

        val h = buildHero(on)
        hero = h
        root.addView(h)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(8))
            // Let the stat cards overlap the header and keep their shadows
            clipChildren = false
            clipToPadding = false
        }
        root.addView(body)

        body.addView(statsRow(targets), top(-34))
        body.translationZ = dpf(1f)
        body.addView(tipCard(), top(18))
        // Apps whose lock just finished get their own list
        val justUnlocked = Store.recentlyUnlocked(this)
        val unlockedIds = justUnlocked.map { it.id }.toSet()
        val others = targets.filter { it.id !in unlockedIds }
        if (justUnlocked.isNotEmpty()) {
            val lockEnd = justUnlocked.maxOf { it.lockUntil }
            body.addView(sectionTitle(getString(R.string.lock_done_title)), top(26))
            body.addView(TextView(this).apply {
                text = getString(R.string.lock_done_body, formatTime(lockEnd))
                textSize = 14.5f
                setTextColor(Palette.MUTED)
            }, top(4))
            for (t in justUnlocked) body.addView(appRow(t, t.isLocked(), finished = true), top(10))
        }
        if (others.isNotEmpty() || justUnlocked.isEmpty()) {
            body.addView(sectionTitle(getString(R.string.blocked_apps)), top(26))
        }
        if (targets.isEmpty()) body.addView(emptyCard(), top(10))
        for (t in others) body.addView(appRow(t, t.isLocked()), top(10))
        body.addView(chipsRow(), top(14))
        body.addView(lockCard(targets), top(26))
        body.addView(pinCard(locked), top(14))
        body.addView(footer(), top(30))

        if (countdowns.isNotEmpty()) ticker.post(tick)

        if (animateEntrance) {
            animateEntrance = false
            for (i in 0 until body.childCount) {
                val c = body.getChildAt(i)
                c.alpha = 0f
                c.translationY = dpf(30f)
                c.animate().alpha(1f).translationY(0f)
                    .setStartDelay(70L * i).setDuration(450)
                    .setInterpolator(DecelerateInterpolator()).start()
            }
        }
    }

    private fun top(margin: Int) = LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(margin) }

    private fun loop(a: Animator) {
        loops.add(a)
        a.start()
    }

    private fun stopLoops() {
        loops.forEach { it.cancel() }
        loops.clear()
    }

    /** Colourful header: animated logo, name, tagline and protection status. */
    private fun buildHero(on: Boolean): View {
        val r = dpf(36f)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Palette.ROSE, Palette.RED, Palette.CRIMSON)
            ).apply { cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r) }
            setPadding(dp(24), dp(24) + topInset, dp(24), dp(60))
            clipChildren = false
            clipToPadding = false
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_settings)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = getString(R.string.settings_title)
            background = ripple(circle(0x33FFFFFF))
            isClickable = true
            setOnClickListener {
                bounce(this)
                animate().rotationBy(90f).setDuration(300).start()
                settingsSheet()
            }
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        topRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        topRow.addView(TextView(this).apply {
            text = languageName(currentLanguage()) + "  ▾"
            textSize = 13.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(14), dp(7), dp(14), dp(7))
            background = ripple(roundRect(0x33FFFFFF, dpf(18f)))
            isClickable = true
            setOnClickListener {
                bounce(this)
                pickLanguage(currentLanguage()) { applyLanguage(it) }
            }
        })
        box.addView(topRow, LinearLayout.LayoutParams(match, wrap))

        val mark = MarkView(this).apply {
            isClickable = true
            contentDescription = getString(R.string.app_name)
        }
        box.addView(mark, LinearLayout.LayoutParams(dp(124), dp(124)))
        box.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 34f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        })
        val tagline = TextView(this).apply {
            text = getString(R.string.tagline)
            textSize = 15f
            setTextColor(0xEBFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(18))
        }
        box.addView(tagline)
        box.addView(statusPill(on))
        mark.setOnClickListener { celebrate(mark, tagline) }
        return box
    }

    private fun statusPill(on: Boolean): View {
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(18), dp(10))
            background = ripple(roundRect(if (on) 0x33FFFFFF else Color.WHITE, dpf(24f)), 0x33E11D48)
        }
        val dot = View(this).apply { background = circle(if (on) Palette.GREEN else Palette.RED) }
        pill.addView(dot, LinearLayout.LayoutParams(dp(10), dp(10)))
        pill.addView(TextView(this).apply {
            text = getString(if (on) R.string.pill_on else R.string.pill_off)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (on) Color.WHITE else Palette.RED)
            setPadding(dp(10), 0, 0, 0)
        })
        loop(ObjectAnimator.ofFloat(dot, View.ALPHA, 1f, 0.2f).apply {
            duration = 800
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
        })
        if (!on) {
            pill.isClickable = true
            pill.setOnClickListener { showDisclosure() }
            loop(ObjectAnimator.ofPropertyValuesHolder(
                pill,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.03f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.03f)
            ).apply {
                duration = 650
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
            })
        }
        return pill
    }

    /** Languages PreBlock offers, each shown in its own language. */
    private val languages = listOf("en" to "English", "de" to "Deutsch", "ar" to "العربية")

    private fun currentLanguage(): String {
        val lang = resources.configuration.locales[0].language
        return if (languages.any { it.first == lang }) lang else "en"
    }

    private fun languageName(tag: String) = languages.firstOrNull { it.first == tag }?.second ?: "English"

    /** Switches the app's language (the screen reloads in the new language). */
    private fun applyLanguage(tag: String) {
        if (tag != currentLanguage()) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
        }
    }

    /** A list of languages with the current one ticked. */
    private fun pickLanguage(selected: String, onPick: (String) -> Unit) {
        val index = languages.indexOfFirst { it.first == selected }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.set_language)
            .setSingleChoiceItems(languages.map { it.second }.toTypedArray(), index) { d, i ->
                d.dismiss()
                onPick(languages[i].first)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** Three stat cards that count up: attempts stopped, apps blocked, best streak. */
    private fun statsRow(targets: List<BlockTarget>): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val best = targets.maxOfOrNull { daysSince(it.addedAt) } ?: 0
        val items = listOf(
            Triple(Store.blockCount(this), R.string.stat_stopped, Palette.RED),
            Triple(targets.count { it.isLocked() }, R.string.stat_apps, Palette.CRIMSON),
            Triple(best, R.string.stat_streak, Palette.WINE)
        )
        items.forEachIndexed { i, (value, label, color) ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(16), dp(6), dp(14))
                background = ripple(roundRect(Color.WHITE, dpf(22f)), 0x1AE11D48)
                elevation = dpf(6f)
                isClickable = true
                setOnClickListener {
                    bounce(this)
                    when (i) {
                        0 -> attemptsSheet()
                        1 -> appsSheet()
                        else -> streakSheet()
                    }
                }
            }
            val num = TextView(this).apply {
                text = "0"
                textSize = 28f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(color)
                gravity = Gravity.CENTER
            }
            card.addView(num)
            card.addView(TextView(this).apply {
                text = getString(label)
                textSize = 12.5f
                setTextColor(Palette.MUTED)
                gravity = Gravity.CENTER
            })
            row.addView(card, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { if (i > 0) marginStart = dp(10) })
            countUp(num, value)
        }
        return row
    }

    private fun countUp(tv: TextView, to: Int) {
        if (to <= 0) return
        ValueAnimator.ofInt(0, to).apply {
            duration = 1000
            interpolator = DecelerateInterpolator()
            addUpdateListener { tv.text = (it.animatedValue as Int).toString() }
            start()
        }
    }

    /** "Tip of the day" card with a Next button that slides in the next tip. */
    private fun tipCard(): View {
        val tips = Tips.all(this)
        if (tipIndex < 0) tipIndex = Tips.indexOfTheDay(this)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(16))
            background = gradient(dpf(24f), Palette.CRIMSON, Palette.WINE)
            elevation = dpf(4f)
        }
        card.addView(TextView(this).apply {
            text = getString(R.string.tip_label)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xCCFFFFFF.toInt())
        })
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(12))
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val title = TextView(this).apply {
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        val tipBody = TextView(this).apply {
            textSize = 14.5f
            setTextColor(0xEBFFFFFF.toInt())
            setLineSpacing(0f, 1.15f)
            setPadding(0, dp(4), 0, 0)
        }
        texts.addView(title)
        texts.addView(tipBody)
        content.addView(texts, LinearLayout.LayoutParams(0, wrap, 1f))
        card.addView(content)

        fun show(i: Int) {
            val t = tips[i]
            title.text = t.title
            tipBody.text = t.body
        }
        show(tipIndex)

        val next = TextView(this).apply {
            text = getString(R.string.tip_next)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = ripple(roundRect(0x33FFFFFF, dpf(18f)))
            isClickable = true
        }
        next.setOnClickListener {
            bounce(next)
            content.animate().alpha(0f).translationX(-dpf(28f)).setDuration(160).withEndAction {
                tipIndex = (tipIndex + 1) % tips.size
                show(tipIndex)
                content.translationX = dpf(28f)
                content.animate().alpha(1f).translationX(0f).setDuration(240).start()
            }.start()
        }
        card.addView(next, LinearLayout.LayoutParams(wrap, wrap).apply { gravity = Gravity.END })
        return card
    }

    private fun sectionTitle(s: String) = TextView(this).apply {
        text = s
        textSize = 21f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Palette.INK)
    }

    private fun emptyCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
            background = roundRect(Color.WHITE, dpf(22f))
            elevation = dpf(2f)
        }
        val logo = MarkView(this, Palette.RED)
        card.addView(logo, LinearLayout.LayoutParams(dp(76), dp(76)))
        card.addView(TextView(this).apply {
            text = getString(R.string.empty_title)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Palette.INK)
            setPadding(0, dp(8), 0, dp(4))
        })
        card.addView(TextView(this).apply {
            text = getString(R.string.empty_body)
            textSize = 14.5f
            setTextColor(Palette.MUTED)
            gravity = Gravity.CENTER
        })
        loop(ObjectAnimator.ofFloat(logo, View.TRANSLATION_Y, 0f, -dpf(8f)).apply {
            duration = 1400
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
        })
        return card
    }

    /** One blocked app: coloured letter avatar, name, streak, remove button. */
    private fun appRow(t: BlockTarget, locked: Boolean, finished: Boolean = false): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(12), dp(12))
            background = roundRect(Color.WHITE, dpf(20f))
            elevation = dpf(2f)
        }
        val color = Palette.AVATARS[Math.floorMod(t.name.lowercase().hashCode(), Palette.AVATARS.size)]
        row.addView(TextView(this).apply {
            text = t.name.take(1).uppercase()
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = circle(color)
        }, LinearLayout.LayoutParams(dp(46), dp(46)))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, dp(8), 0)
        }
        col.addView(TextView(this).apply {
            text = t.name
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Palette.INK)
        })
        val days = daysSince(t.addedAt)
        col.addView(TextView(this).apply {
            text = if (days == 0) getString(R.string.blocked_today)
            else resources.getQuantityString(R.plurals.days_strong, days, days)
            textSize = 13.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Palette.RED)
        })
        row.addView(col, LinearLayout.LayoutParams(0, wrap, 1f))

        // Lock just finished: a clear Unblock button, so it's obvious the app is still blocked until then
        if (finished && !locked) {
            row.addView(pillButton(getString(R.string.unblock), filled = true) { confirmRemove(t) }.apply {
                textSize = 14f
                setPadding(dp(14), dp(8), dp(14), dp(8))
            }, LinearLayout.LayoutParams(wrap, wrap))
            return row
        }

        // Locked: red closed lock. Not locked: grey open lock (tap to remove).
        row.addView(ImageView(this).apply {
            setImageResource(if (locked) R.drawable.ic_lock else R.drawable.ic_lock_open)
            setColorFilter(if (locked) Palette.RED else Palette.MUTED)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = getString(if (locked) R.string.locked_short else R.string.remove)
            background = ripple(circle(if (locked) Palette.BLUSH else Palette.SOFT), 0x22000000)
            isClickable = true
            setOnClickListener {
                bounce(this)
                tryRemove(t)
            }
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        return row
    }

    /** Small pill buttons to add apps, in a row that scrolls sideways on narrow phones. */
    private fun chipsRow(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val chips = listOf(
            R.string.chip_popular to { addPopular() },
            R.string.chip_installed to { addInstalled() },
            R.string.chip_name to { addByName() }
        )
        chips.forEachIndexed { i, (label, action) ->
            val chip = pillButton(getString(label), filled = i == 0) { action() }.apply {
                textSize = 14f
                setPadding(dp(16), dp(10), dp(16), dp(10))
            }
            row.addView(chip, LinearLayout.LayoutParams(wrap, wrap).apply {
                if (i > 0) marginStart = dp(8)
                topMargin = dp(4)
                bottomMargin = dp(6)
            })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            addView(row)
        }
    }

    // ---------------- Commitment locks ----------------

    private val ticker = Handler(Looper.getMainLooper())

    /** Countdown labels on screen and the time each one counts down to. */
    private val countdowns = mutableListOf<Pair<TextView, Long>>()

    /** Updates every countdown once a second; when a lock ends, the screen reloads. */
    private val tick = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            var ended = false
            for ((label, until) in countdowns) {
                val left = until - now
                if (left <= 0) ended = true
                label.text = countdown(left)
            }
            if (ended) render() else ticker.postDelayed(this, 1000)
        }
    }

    /** "2d 04h 12m 33s left", "4h 12m 33s left", "12m 33s left" or "33s left" */
    private fun countdown(leftMillis: Long): String {
        val left = leftMillis.coerceAtLeast(0)
        val d = TimeUnit.MILLISECONDS.toDays(left)
        val h = TimeUnit.MILLISECONDS.toHours(left) % 24
        val m = TimeUnit.MILLISECONDS.toMinutes(left) % 60
        val sec = TimeUnit.MILLISECONDS.toSeconds(left) % 60
        // Only show the units that matter: no "0d" under a day, no hours under an hour, and so on
        return when {
            d > 0 -> getString(R.string.lock_left_full, d, h, m, sec)
            h > 0 -> getString(R.string.lock_left_h, h, m, sec)
            m > 0 -> getString(R.string.lock_left_m, m, sec)
            else -> getString(R.string.lock_left_s, sec)
        }
    }

    private fun liveCountdown(until: Long, size: Float, color: Int) = TextView(this).apply {
        text = countdown(until - System.currentTimeMillis())
        textSize = size
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(color)
        countdowns.add(this to until)
    }

    /** A progress bar on the dark lock card that fills to how much of the lock has passed. */
    private fun lockBar(start: Long, until: Long, height: Int): View {
        val now = System.currentTimeMillis()
        val from = if (start in 1 until until) start else until - TimeUnit.DAYS.toMillis(1)
        val frac = ((now - from).toFloat() / (until - from).toFloat()).coerceIn(0.03f, 1f)
        val track = FrameLayout(this).apply { background = roundRect(0x33FFFFFF, dpf(6f)) }
        val fill = View(this).apply { background = gradient(dpf(6f), Palette.ROSE, Color.WHITE) }
        track.addView(fill, FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT))
        track.layoutParams = LinearLayout.LayoutParams(match, dp(height))
        track.post {
            ValueAnimator.ofInt(0, (track.width * frac).toInt()).apply {
                duration = 1000
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    val lp = fill.layoutParams
                    lp.width = it.animatedValue as Int
                    fill.layoutParams = lp
                }
                start()
            }
        }
        return track
    }

    /**
     * Commitment lock card.
     * - Nothing locked: a call to action.
     * - All locked apps end at the same time: one big live countdown.
     * - Different end times: a list of locks, soonest first, each with its own countdown.
     */
    private fun lockCard(targets: List<BlockTarget>): View {
        val now = System.currentTimeMillis()
        val lockedApps = targets.filter { it.isLocked(now) }.sortedBy { it.lockUntil }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(20))
            elevation = dpf(3f)
        }

        if (lockedApps.isEmpty()) {
            card.background = roundRect(Color.WHITE, dpf(24f))
            card.addView(TextView(this).apply {
                text = getString(R.string.lock_card_title)
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Palette.INK)
            })
            card.addView(TextView(this).apply {
                text = getString(R.string.lock_none)
                textSize = 14.5f
                setTextColor(Palette.MUTED)
                setPadding(0, dp(6), 0, dp(14))
            })
            card.addView(pillButton(getString(R.string.lock_button), filled = true) { pickLock() },
                LinearLayout.LayoutParams(match, wrap))
            return card
        }

        card.background = gradient(dpf(24f), Palette.WINE, 0xFF4C0519.toInt())
        val sameTime = lockedApps.map { it.lockUntil / 60000 }.distinct().size == 1

        if (sameTime) {
            val first = lockedApps.first()
            card.addView(TextView(this).apply {
                text = getString(R.string.lock_card_title)
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            })
            card.addView(TextView(this).apply {
                text = lockedApps.joinToString(", ") { it.name }
                textSize = 14f
                setTextColor(0xCCFFFFFF.toInt())
                setPadding(0, dp(2), 0, 0)
            })
            card.addView(liveCountdown(first.lockUntil, 28f, Color.WHITE).apply {
                setPadding(0, dp(8), 0, 0)
            })
            card.addView(TextView(this).apply {
                text = getString(R.string.lock_until, formatTime(first.lockUntil))
                textSize = 13.5f
                setTextColor(0xCCFFFFFF.toInt())
            })
            val bar = lockBar(first.lockStart, first.lockUntil, 12)
            card.addView(bar, LinearLayout.LayoutParams(match, dp(12)).apply { topMargin = dp(16) })
        } else {
            card.addView(TextView(this).apply {
                text = getString(R.string.locks_title)
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                setPadding(0, 0, 0, dp(6))
            })
            for (t in lockedApps) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(TextView(this).apply {
                    text = t.name.take(1).uppercase()
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    background = circle(avatarColor(t.name))
                }, LinearLayout.LayoutParams(dp(34), dp(34)))
                val col = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), 0, 0, 0)
                }
                col.addView(TextView(this).apply {
                    text = t.name
                    textSize = 15.5f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                })
                col.addView(liveCountdown(t.lockUntil, 14f, 0xE6FFFFFF.toInt()))
                row.addView(col, LinearLayout.LayoutParams(0, wrap, 1f))
                card.addView(row, LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(12) })
                card.addView(lockBar(t.lockStart, t.lockUntil, 6),
                    LinearLayout.LayoutParams(match, dp(6)).apply { topMargin = dp(8) })
            }
        }

        if (targets.any { !it.isLocked(now) }) {
            card.addView(TextView(this).apply {
                text = getString(R.string.lock_more)
                textSize = 14.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(12), dp(16), dp(12))
                background = ripple(roundRect(0x26FFFFFF, dpf(22f)))
                isClickable = true
                setOnClickListener {
                    bounce(this)
                    pickLock()
                }
            }, LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(18) })
        }
        return card
    }

    private fun pinCard(locked: Boolean): View {
        val hasPin = Store.hasPin(this)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(20))
            background = roundRect(Color.WHITE, dpf(24f))
            elevation = dpf(3f)
        }
        card.addView(TextView(this).apply {
            text = getString(R.string.pin_card_title)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Palette.INK)
        })
        card.addView(TextView(this).apply {
            text = getString(if (hasPin) R.string.pin_on else R.string.pin_off)
            textSize = 14.5f
            setTextColor(Palette.MUTED)
            setPadding(0, dp(6), 0, dp(14))
        })
        card.addView(pillButton(getString(if (hasPin) R.string.pin_change else R.string.pin_set), filled = false) {
            changePin()
        }, LinearLayout.LayoutParams(match, wrap))
        if (hasPin && !locked && Store.strictMode(this)) {
            card.addView(TextView(this).apply {
                text = getString(R.string.pause_protection)
                textSize = 14f
                setTextColor(Palette.MUTED)
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(14), dp(8), dp(2))
                isClickable = true
                setOnClickListener { pauseProtection() }
            })
        }
        return card
    }

    private fun footer() = TextView(this).apply {
        text = getString(R.string.footer)
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Palette.MUTED)
        gravity = Gravity.CENTER
    }

    // ---------------- Logo surprise ----------------

    /**
     * Tapping the logo: it presses in like a button, plays its "block" story (arrow drops, circle
     * draws, slash strikes), sends a shockwave out when the slash lands, and shows a motivational line.
     */
    private fun celebrate(mark: MarkView, line: TextView) {
        mark.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        mark.animate().scaleX(0.86f).scaleY(0.86f).setDuration(110)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                mark.animate().scaleX(1f).scaleY(1f).setDuration(520)
                    .setInterpolator(OvershootInterpolator(3f)).start()
            }.start()
        mark.playStory {
            mark.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            shockwave(mark)
        }

        val quotes = resources.getStringArray(R.array.logo_quotes)
        line.animate().alpha(0f).setDuration(150).withEndAction {
            line.text = quotes.random()
            line.animate().alpha(1f).setDuration(250).start()
        }.start()
        line.removeCallbacks(restoreTagline)
        restoreTaglineView = line
        line.postDelayed(restoreTagline, 4000)
    }

    /** Three white rings that grow out of the logo and fade, like a force field switching on. */
    private fun shockwave(mark: View) {
        val content = findViewById<FrameLayout>(android.R.id.content)
        val markPos = IntArray(2)
        val contentPos = IntArray(2)
        mark.getLocationInWindow(markPos)
        content.getLocationInWindow(contentPos)
        val size = mark.width
        val left = (markPos[0] - contentPos[0]).toFloat()
        val topY = (markPos[1] - contentPos[1]).toFloat()
        repeat(3) { i ->
            val ring = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setStroke(dp(2), Color.WHITE)
                }
                alpha = 0f
                x = left
                y = topY
            }
            content.addView(ring, FrameLayout.LayoutParams(size, size))
            ring.animate()
                .setStartDelay(110L * i)
                .withStartAction { ring.alpha = 0.85f }
                .scaleX(3.4f).scaleY(3.4f).alpha(0f)
                .setDuration(850)
                .setInterpolator(DecelerateInterpolator(1.6f))
                .withEndAction { content.removeView(ring) }
                .start()
        }
    }

    private var restoreTaglineView: TextView? = null
    private val restoreTagline = Runnable {
        restoreTaglineView?.let { tv ->
            tv.animate().alpha(0f).setDuration(150).withEndAction {
                tv.text = getString(R.string.tagline)
                tv.animate().alpha(1f).setDuration(250).start()
            }.start()
        }
    }

    // ---------------- Pop-up sheets for the stat cards ----------------

    /** A bottom sheet that slides up: handle, emoji + title, subtitle, then rows filled by [fill]. */
    private fun sheet(
        title: String,
        subtitle: String,
        footer: ((LinearLayout, Dialog) -> Unit)? = null,
        fill: (LinearLayout) -> Unit
    ): Dialog {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val r = dpf(28f)
        val panel = SwipeDownLayout(this) { dialog.dismiss() }.apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(24))
            background = GradientDrawable().apply {
                setColor(Palette.BG)
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
        }
        panel.addView(View(this).apply { background = roundRect(0x33000000, dpf(3f)) },
            LinearLayout.LayoutParams(dp(44), dp(5)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(14)
            })
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(this).apply {
            text = title
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Palette.INK)
        })
        panel.addView(head)
        panel.addView(TextView(this).apply {
            text = subtitle
            textSize = 14.5f
            setTextColor(Palette.MUTED)
            setPadding(0, dp(6), 0, dp(12))
        })

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(0, dp(2), 0, dp(8))
        }
        fill(list)
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            addView(list)
        }
        panel.scrollChild = scroll
        val maxHeight = (resources.displayMetrics.heightPixels * 0.55f).toInt()
        list.measure(
            View.MeasureSpec.makeMeasureSpec(resources.displayMetrics.widthPixels - dp(40), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val h = if (list.measuredHeight > maxHeight) maxHeight else wrap
        panel.addView(scroll, LinearLayout.LayoutParams(match, h))

        if (footer != null) {
            footer(panel, dialog)
        } else {
            panel.addView(pillButton(getString(R.string.got_it), filled = true) { dialog.dismiss() },
                LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(12) })
        }

        ViewCompat.setOnApplyWindowInsetsListener(panel) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(20), dp(10), dp(20), dp(24) + bars.bottom)
            insets
        }
        dialog.setContentView(panel)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(match, wrap)
            setGravity(Gravity.BOTTOM)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.55f)
        }
        panel.onDrag = { p -> dialog.window?.setDimAmount(0.55f * (1f - p)) }
        dialog.show()
        panel.translationY = dpf(600f)
        panel.animate().translationY(0f).setDuration(340).setInterpolator(DecelerateInterpolator(1.6f)).start()
        return dialog
    }

    /** A white row card: coloured letter (or emoji) circle, title, subtitle, optional extra view below. */
    private fun sheetRow(
        badge: String, badgeColor: Int, title: String, subtitle: String,
        trailing: String? = null, extra: View? = null
    ): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = roundRect(Color.WHITE, dpf(18f))
            elevation = dpf(1.5f)
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(TextView(this).apply {
            text = badge
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = circle(badgeColor)
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
        }
        col.addView(TextView(this).apply {
            text = title
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Palette.INK)
        })
        col.addView(TextView(this).apply {
            text = subtitle
            textSize = 13.5f
            setTextColor(Palette.MUTED)
        })
        row.addView(col, LinearLayout.LayoutParams(0, wrap, 1f))
        if (trailing != null) {
            row.addView(TextView(this).apply {
                text = trailing
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Palette.RED)
            })
        }
        card.addView(row)
        if (extra != null) {
            val h = extra.layoutParams?.height ?: wrap
            card.addView(extra, LinearLayout.LayoutParams(match, h).apply { topMargin = dp(10) })
        }
        return card
    }

    private fun addRow(list: LinearLayout, v: View) {
        list.addView(v, LinearLayout.LayoutParams(match, wrap).apply { bottomMargin = dp(10) })
    }

    private fun smallTitle(list: LinearLayout, s: String) {
        list.addView(TextView(this).apply {
            text = s
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Palette.INK)
            setPadding(0, dp(8), 0, dp(8))
        })
    }

    private fun emptyNote(list: LinearLayout, s: String) {
        list.addView(TextView(this).apply {
            text = s
            textSize = 15f
            setTextColor(Palette.MUTED)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(24), dp(8), dp(24))
        })
    }

    /** A thin rounded progress bar that fills to [fraction] with a gradient. */
    private fun bar(fraction: Float, from: Int, to: Int): View {
        val track = FrameLayout(this).apply { background = roundRect(Palette.SOFT, dpf(5f)) }
        val fillView = View(this).apply { background = gradient(dpf(5f), from, to) }
        track.addView(fillView, FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT))
        track.layoutParams = LinearLayout.LayoutParams(match, dp(8))
        track.post {
            ValueAnimator.ofInt(0, (track.width * fraction.coerceIn(0.03f, 1f)).toInt()).apply {
                duration = 700
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    val lp = fillView.layoutParams
                    lp.width = it.animatedValue as Int
                    fillView.layoutParams = lp
                }
                start()
            }
        }
        return track
    }

    private fun avatarColor(name: String) =
        Palette.AVATARS[Math.floorMod(name.lowercase().hashCode(), Palette.AVATARS.size)]

    private fun streakText(days: Int) =
        if (days == 0) getString(R.string.blocked_today)
        else resources.getQuantityString(R.plurals.days_strong, days, days)

    /** "Apps blocked" card → the apps locked right now, with the time left on each. */
    private fun appsSheet() {
        val now = System.currentTimeMillis()
        val lockedNow = Store.targets(this).filter { it.isLocked(now) }.sortedBy { it.lockUntil }
        sheet(getString(R.string.sheet_apps_title), getString(R.string.sheet_apps_sub)) { list ->
            if (lockedNow.isEmpty()) emptyNote(list, getString(R.string.sheet_apps_empty))
            for (t in lockedNow) {
                addRow(list, sheetRow(
                    t.name.take(1).uppercase(), avatarColor(t.name), t.name,
                    countdown(t.lockUntil - now), getString(R.string.locked_short)
                ))
            }
        }
    }

    /** "Attempts stopped" card → count per app, then the recent history. */
    private fun attemptsSheet() {
        val log = Store.log(this)
        val total = Store.blockCount(this)
        val subtitle = resources.getQuantityString(R.plurals.attempts_total, total, total)
        sheet(getString(R.string.sheet_attempts_title), subtitle) { list ->
            if (log.isEmpty()) {
                emptyNote(list, getString(R.string.attempts_empty))
                return@sheet
            }
            smallTitle(list, getString(R.string.sheet_by_app))
            val byApp = log.groupingBy { it.name }.eachCount().entries.sortedByDescending { it.value }
            val most = byApp.first().value
            for ((name, count) in byApp) {
                addRow(list, sheetRow(
                    name.take(1).uppercase(), avatarColor(name), name,
                    resources.getQuantityString(R.plurals.times, count, count),
                    extra = bar(count.toFloat() / most, Palette.ROSE, Palette.CRIMSON)
                ))
            }
            smallTitle(list, getString(R.string.sheet_recent))
            for (e in log.take(20)) {
                val label = when (e.kind) {
                    BlockedActivity.REASON_INSTALL -> getString(R.string.kind_install)
                    BlockedActivity.REASON_SITE -> getString(R.string.kind_site)
                    BlockedActivity.REASON_PROTECT -> getString(R.string.kind_protect)
                    else -> getString(R.string.kind_app)
                }
                val time = DateUtils.getRelativeTimeSpanString(
                    e.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
                ).toString()
                addRow(list, sheetRow(e.name.take(1).uppercase(), avatarColor(e.name), e.name, "$label · $time"))
            }
        }
    }

    /** "Best streak" card → badges, then each app's streak with progress to its next badge. */
    private fun streakSheet() {
        val targets = Store.targets(this).sortedByDescending { daysSince(it.addedAt) }
        val best = targets.maxOfOrNull { daysSince(it.addedAt) } ?: 0
        sheet(getString(R.string.sheet_streak_title), getString(R.string.sheet_streak_sub)) { list ->
            smallTitle(list, getString(R.string.badges_title))
            val badges = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(12), dp(8), dp(12))
                background = roundRect(Color.WHITE, dpf(18f))
                elevation = dpf(1.5f)
            }
            for ((days, colors) in MILESTONES) {
                val earned = best >= days
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                }
                cell.addView(TextView(this).apply {
                    text = days.toString()
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    if (earned) {
                        setTextColor(Color.WHITE)
                        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
                            shape = GradientDrawable.OVAL
                        }
                        elevation = dpf(3f)
                    } else {
                        setTextColor(Palette.MUTED)
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(Palette.SOFT)
                            setStroke(dp(2), 0x1F000000)
                        }
                    }
                }, LinearLayout.LayoutParams(dp(38), dp(38)))
                badges.addView(cell, LinearLayout.LayoutParams(0, wrap, 1f))
            }
            addRow(list, badges)

            if (targets.isEmpty()) {
                emptyNote(list, getString(R.string.empty_body))
                return@sheet
            }
            smallTitle(list, getString(R.string.sheet_streaks))
            for (t in targets) {
                val days = daysSince(t.addedAt)
                val next = MILESTONES.firstOrNull { it.first > days }
                val prev = MILESTONES.lastOrNull { it.first <= days }?.first ?: 0
                val sub: String
                val extra: View?
                if (next == null) {
                    sub = getString(R.string.all_badges)
                    extra = null
                } else {
                    val toGo = next.first - days
                    sub = resources.getQuantityString(R.plurals.next_badge, toGo, next.first, toGo)
                    extra = bar((days - prev).toFloat() / (next.first - prev), Palette.ROSE, Palette.CRIMSON)
                }
                val earned = MILESTONES.count { days >= it.first }
                addRow(list, sheetRow(
                    t.name.take(1).uppercase(), avatarColor(t.name),
                    "${t.name}  ·  ${streakText(days)}", sub,
                    trailing = getString(R.string.badges_earned, earned, MILESTONES.size), extra = extra
                ))
            }
        }
    }

    companion object {
        /** Streak badges: days → medal gradient colours. */
        val MILESTONES = listOf(
            1 to intArrayOf(0xFF34D399.toInt(), 0xFF059669.toInt()),
            3 to intArrayOf(0xFFFFB938.toInt(), 0xFFFF7A3D.toInt()),
            7 to intArrayOf(0xFFF59E0B.toInt(), 0xFFB45309.toInt()),
            14 to intArrayOf(0xFFA78BFA.toInt(), 0xFF6D28D9.toInt()),
            30 to intArrayOf(0xFFFDE68A.toInt(), 0xFFD97706.toInt()),
            60 to intArrayOf(0xFF67E8F9.toInt(), 0xFF0891B2.toInt()),
            100 to intArrayOf(0xFFFF7A3D.toInt(), 0xFFE11D48.toInt(), 0xFF5B21B6.toInt())
        )
    }

    // ---------------- Settings ----------------

    /** A "locked" notice waiting for the notification permission to be granted. */
    private var pendingLockNotice: Pair<List<String>, Long>? = null

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val notice = pendingLockNotice ?: return
        pendingLockNotice = null
        if (LockAlerts.canNotify(this)) LockAlerts.postLocked(this, notice.first, notice.second)
    }

    /** Asks Android 13+ for permission to show the "locked" and "unlocked" notifications. */
    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !LockAlerts.canNotify(this)) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
        }
    }

    /** "›" pointing the reading direction (flipped for Arabic). */
    private fun chevron() = TextView(this).apply {
        val rtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        text = if (rtl) "‹" else "›"
        textSize = 24f
        setTextColor(Palette.MUTED)
        setPadding(dp(8), 0, dp(4), dp(2))
    }

    /** A settings row: title, optional subtitle, optional control on the side; tappable if [onClick]. */
    private fun settingRow(title: String, subtitle: String?, trailing: View? = null, onClick: (() -> Unit)? = null): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(12), dp(14))
            background = if (onClick != null) ripple(roundRect(Color.WHITE, dpf(18f)), 0x14E11D48)
            else roundRect(Color.WHITE, dpf(18f))
            elevation = dpf(1.5f)
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = title
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Palette.INK)
        })
        if (subtitle != null) {
            col.addView(TextView(this).apply {
                tag = "sub"
                text = subtitle
                textSize = 13.5f
                setTextColor(Palette.MUTED)
                setPadding(0, dp(2), 0, 0)
            })
        }
        row.addView(col, LinearLayout.LayoutParams(0, wrap, 1f))
        if (trailing != null) row.addView(trailing)
        if (onClick != null) {
            row.isClickable = true
            row.setOnClickListener { onClick() }
        }
        return row
    }

    /**
     * Settings. Language and reminders are only changed when you tap Save (Cancel or swiping
     * down discards them). The other rows are actions that open their own step (PIN, reset...).
     */
    private fun settingsSheet() {
        val on = isServiceEnabled()
        val hasPin = Store.hasPin(this)
        val locked = Store.isLocked(this)
        var pendingLang = currentLanguage()
        var pendingNotify = Store.notifyLocks(this)
        var refreshSave: () -> Unit = {}
        var dialog: Dialog? = null

        dialog = sheet(
            getString(R.string.settings_title), getString(R.string.settings_sub),
            footer = { panel, d ->
                val save = pillButton(getString(R.string.save), filled = true) {
                    Store.setNotifyLocks(this, pendingNotify)
                    if (pendingNotify) askNotificationPermission()
                    d.dismiss()
                    toast(getString(R.string.settings_saved))
                    applyLanguage(pendingLang)
                }
                panel.addView(save, LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(12) })
                panel.addView(TextView(this).apply {
                    text = getString(R.string.cancel)
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Palette.MUTED)
                    gravity = Gravity.CENTER
                    setPadding(dp(16), dp(14), dp(16), dp(2))
                    isClickable = true
                    setOnClickListener { d.dismiss() }
                }, LinearLayout.LayoutParams(match, wrap))
                refreshSave = {
                    val changed = pendingLang != currentLanguage() || pendingNotify != Store.notifyLocks(this)
                    save.isEnabled = changed
                    save.alpha = if (changed) 1f else 0.4f
                }
                refreshSave()
            }
        ) { list ->
            // General
            smallTitle(list, getString(R.string.set_general))
            lateinit var langRow: View
            langRow = settingRow(getString(R.string.set_language), languageName(pendingLang), chevron()) {
                pickLanguage(pendingLang) { tag ->
                    pendingLang = tag
                    langRow.findViewWithTag<TextView>("sub")?.text = languageName(tag)
                    refreshSave()
                }
            }
            addRow(list, langRow)
            val notifySwitch = SwitchCompat(this).apply {
                isChecked = pendingNotify
                setOnCheckedChangeListener { _, checked ->
                    pendingNotify = checked
                    refreshSave()
                }
            }
            addRow(list, settingRow(
                getString(R.string.set_notify), getString(R.string.set_notify_sub), notifySwitch
            ) { notifySwitch.isChecked = !notifySwitch.isChecked })

            // Protection
            smallTitle(list, getString(R.string.set_protection))
            addRow(list, settingRow(
                getString(R.string.set_accessibility),
                getString(if (on) R.string.pill_on else R.string.set_accessibility_off),
                chevron()
            ) {
                dialog?.dismiss()
                if (on) startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) else showDisclosure()
            })
            addRow(list, settingRow(
                getString(if (hasPin) R.string.pin_change else R.string.pin_set),
                getString(if (hasPin) R.string.pin_on else R.string.set_pin_none),
                chevron()
            ) {
                dialog?.dismiss()
                changePin()
            })
            val strict = Store.strictMode(this)
            addRow(list, settingRow(
                getString(R.string.set_strict),
                getString(when {
                    strict && locked -> R.string.set_strict_sub_locked
                    strict -> R.string.set_strict_sub_on
                    else -> R.string.set_strict_sub_off
                }),
                chevron()
            ) {
                dialog?.dismiss()
                toggleStrict()
            })
            if (hasPin && !locked && Store.strictMode(this)) {
                addRow(list, settingRow(getString(R.string.pause_protection), null, chevron()) {
                    dialog?.dismiss()
                    pauseProtection()
                })
            }

            // Your data
            smallTitle(list, getString(R.string.set_data))
            addRow(list, settingRow(
                getString(R.string.set_reset), getString(R.string.set_reset_sub), chevron()
            ) {
                dialog?.dismiss()
                confirmReset()
            })

            // About
            smallTitle(list, getString(R.string.set_about))
            val version = try {
                packageManager.getPackageInfo(packageName, 0).versionName ?: ""
            } catch (e: Exception) {
                ""
            }
            addRow(list, settingRow(getString(R.string.app_name) + " " + version, getString(R.string.set_about_body)))
        }
    }

    // ---------------- Strict mode ----------------

    private fun adminActive(): Boolean =
        (getSystemService(DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager)
            .isAdminActive(AdminReceiver.component(this))

    /** The device admin belongs to strict mode only: if strict mode is off, make sure it is gone. */
    private fun removeLeftoverAdmin() {
        if (Store.strictMode(this) || !adminActive()) return
        try {
            (getSystemService(DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager)
                .removeActiveAdmin(AdminReceiver.component(this))
        } catch (e: Exception) {
            // Already gone
        }
    }

    private fun toggleStrict() {
        if (Store.strictMode(this)) {
            if (Store.isLocked(this)) {
                toast(getString(R.string.strict_locked_note))
                return
            }
            withPin {
                Store.setStrictMode(this, false)
                if (adminActive()) {
                    try {
                        (getSystemService(DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager)
                            .removeActiveAdmin(AdminReceiver.component(this))
                    } catch (e: Exception) {
                        // Already gone
                    }
                }
                toast(getString(R.string.strict_off_done))
                render()
            }
            return
        }
        if (!Store.hasPin(this)) {
            AlertDialog.Builder(this)
                .setTitle(R.string.set_strict)
                .setMessage(R.string.strict_need_pin)
                .setPositiveButton(R.string.pin_set) { _, _ -> changePin() }
                .setNegativeButton(R.string.cancel, null)
                .show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.strict_title)
            .setMessage(R.string.strict_body)
            .setPositiveButton(R.string.strict_turn_on) { _, _ ->
                Store.setStrictMode(this, true)
                toast(getString(R.string.strict_on_done))
                render()
                if (!adminActive()) {
                    try {
                        startActivity(
                            Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                                .putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, AdminReceiver.component(this))
                                .putExtra(android.app.admin.DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.admin_explain))
                        )
                    } catch (e: Exception) {
                        // Strict mode still works without it
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmReset() {
        AlertDialog.Builder(this)
            .setTitle(R.string.set_reset)
            .setMessage(R.string.set_reset_confirm)
            .setPositiveButton(R.string.reset) { _, _ ->
                withPin {
                    Store.resetStats(this)
                    toast(getString(R.string.set_reset_done))
                    render()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ---------------- Adding apps ----------------

    private fun addPopular() {
        val names = Presets.all.map { it.name }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.add_popular)
            .setItems(names) { _, i ->
                val p = Presets.all[i]
                add(p.name, p.packages, p.domains)
            }
            .show()
    }

    /** Apps on this phone that have an icon in the launcher (except PreBlock, Settings, Play Store, home). */
    private fun launcherApps(): List<Pair<String, String>> {
        val pm = packageManager
        val home = pm.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
        )?.activityInfo?.packageName
        val skip = setOf(packageName, "com.android.settings", BlockerService.PLAY_STORE, home)
        return pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        )
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first !in skip }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
    }

    private fun addInstalled() {
        val apps = launcherApps()
        AlertDialog.Builder(this)
            .setTitle(R.string.add_installed)
            .setItems(apps.map { it.second }.toTypedArray()) { _, i ->
                val (pkg, label) = apps[i]
                val preset = Presets.all.firstOrNull { pkg in it.packages }
                if (preset != null) add(preset.name, preset.packages, preset.domains)
                else add(label, setOf(pkg), emptySet())
            }
            .show()
    }

    /**
     * Type a name; suggestions appear as you type (from well-known apps and the apps on this
     * phone), e.g. "tik" suggests TikTok. Names only: no logos, no link to those companies.
     */
    private fun addByName() {
        val installed = launcherApps()
        val suggestions = (Presets.all.map { it.name } + Presets.moreNames + installed.map { it.second })
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
        val input = AutoCompleteTextView(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            threshold = 1
            setAdapter(ArrayAdapter(this@MainActivity, android.R.layout.simple_dropdown_item_1line, suggestions))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.add_by_name)
            .setMessage(R.string.add_by_name_help)
            .setView(padded(input))
            .setPositiveButton(R.string.add) { _, _ ->
                val name = input.text.toString().trim()
                if (name.length < 2) return@setPositiveButton
                val preset = Presets.all.firstOrNull { it.name.equals(name, ignoreCase = true) }
                val app = installed.firstOrNull { it.second.equals(name, ignoreCase = true) }
                when {
                    preset != null -> add(preset.name, preset.packages, preset.domains)
                    app != null -> add(app.second, setOf(app.first), emptySet())
                    else -> add(name, emptySet(), emptySet())
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.show()
        input.requestFocus()
    }

    private fun add(name: String, packages: Set<String>, domains: Set<String>) {
        if (Store.targets(this).any { it.name.equals(name, ignoreCase = true) }) {
            toast(getString(R.string.already_added))
            return
        }
        Store.add(this, BlockTarget(UUID.randomUUID().toString(), name, packages, domains, System.currentTimeMillis()))
        render()
    }

    /** Tapping an app's lock icon: locked → when it ends; not locked → lock it or remove it. */
    private fun tryRemove(t: BlockTarget) {
        if (t.isLocked()) {
            toast(getString(R.string.locked_cant_remove, formatTime(t.lockUntil)))
            return
        }
        AlertDialog.Builder(this)
            .setTitle(t.name)
            .setItems(arrayOf(getString(R.string.lock_this_app), getString(R.string.remove))) { _, i ->
                if (i == 0) pickLock(setOf(t.id)) else confirmRemove(t)
            }
            .show()
    }

    private fun confirmRemove(t: BlockTarget) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.remove_title, t.name))
            .setMessage(R.string.remove_body)
            .setPositiveButton(R.string.remove) { _, _ ->
                withPin {
                    Store.remove(this, t.id)
                    render()
                }
            }
            .setNegativeButton(R.string.keep_blocked, null)
            .show()
    }

    // ---------------- Commitment lock ----------------

    /** Lock apps: pick which ones (unless [only] is given), then for how long. */
    private fun pickLock(only: Set<String>? = null) {
        if (!isServiceEnabled()) {
            toast(getString(R.string.turn_on_first))
            return
        }
        if (only != null) {
            chooseLockLength(only)
            return
        }
        val now = System.currentTimeMillis()
        val apps = Store.targets(this).filter { !it.isLocked(now) }
        if (apps.isEmpty()) {
            toast(getString(R.string.empty_title))
            return
        }
        val checked = BooleanArray(apps.size) { true }
        AlertDialog.Builder(this)
            .setTitle(R.string.lock_choose_apps)
            .setMultiChoiceItems(apps.map { it.name }.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton(R.string.next) { _, _ ->
                val ids = apps.filterIndexed { i, _ -> checked[i] }.map { it.id }.toSet()
                if (ids.isNotEmpty()) chooseLockLength(ids)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun chooseLockLength(ids: Set<String>) {
        val hours = listOf(1, 6, 12)
        val days = listOf(1, 3, 7, 14, 30)
        val lengths = hours.map { TimeUnit.HOURS.toMillis(it.toLong()) } + days.map { TimeUnit.DAYS.toMillis(it.toLong()) }
        val labels = (hours.map { resources.getQuantityString(R.plurals.hours, it, it) } +
                days.map { resources.getQuantityString(R.plurals.days, it, it) }).toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.lock_pick)
            .setItems(labels) { _, i ->
                AlertDialog.Builder(this)
                    .setTitle(R.string.lock_confirm_title)
                    .setMessage(getString(R.string.lock_confirm_body, labels[i]))
                    .setPositiveButton(R.string.lock_button) { _, _ ->
                        val until = System.currentTimeMillis() + lengths[i]
                        Store.lockApps(this, ids, until)
                        LockAlerts.schedule(this)
                        val names = Store.targets(this).filter { it.id in ids }.map { it.name }
                        if (Store.notifyLocks(this)) {
                            if (LockAlerts.canNotify(this)) {
                                LockAlerts.postLocked(this, names, until)
                            } else {
                                pendingLockNotice = names to until
                                askNotificationPermission()
                            }
                        }
                        render()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
            .show()
    }

    // ---------------- PIN ----------------

    private fun withPin(action: () -> Unit) {
        if (!Store.hasPin(this)) {
            action()
            return
        }
        askPin(
            getString(R.string.pin_enter), getString(R.string.pin_enter_sub),
            check = { if (Store.checkPin(this, it)) null else getString(R.string.pin_try_again) }
        ) { action() }
    }

    /**
     * PreBlock's own PIN pop-up: red lock badge, dots that fill as you type, a shake on a wrong PIN.
     * [check] returns an error message to show (and keep the pop-up open), or null when the PIN is fine.
     */
    private fun askPin(title: String, subtitle: String, check: (String) -> String?, onPin: (String) -> Unit) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(28), dp(24), dp(20))
            background = roundRect(Color.WHITE, dpf(28f))
            elevation = dpf(12f)
        }
        card.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_lock)
            setColorFilter(Color.WHITE)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR, intArrayOf(Palette.ROSE, Palette.CRIMSON)
            ).apply { shape = GradientDrawable.OVAL }
            elevation = dpf(4f)
        }, LinearLayout.LayoutParams(dp(64), dp(64)))
        card.addView(TextView(this).apply {
            text = title
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Palette.INK)
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(4))
        })
        val sub = TextView(this).apply {
            text = subtitle
            textSize = 14.5f
            setTextColor(Palette.MUTED)
            gravity = Gravity.CENTER
        }
        card.addView(sub)

        // Dots: 4 to start, more appear as you type (up to 8)
        val dots = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, dp(22))
            isClickable = true
        }
        card.addView(dots, LinearLayout.LayoutParams(match, wrap))

        // The real input is invisible; the dots show what you typed
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf<android.text.InputFilter>(android.text.InputFilter.LengthFilter(8))
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            isCursorVisible = false
            alpha = 0f
            background = null
        }
        card.addView(input, LinearLayout.LayoutParams(dp(1), dp(1)))

        fun drawDots(count: Int, popLast: Boolean) {
            dots.removeAllViews()
            val slots = maxOf(4, count)
            for (i in 0 until slots) {
                val filled = i < count
                val dot = View(this).apply {
                    background = if (filled) circle(Palette.RED)
                    else GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Palette.BLUSH)
                        setStroke(dp(2), 0x33E11D48)
                    }
                }
                dots.addView(dot, LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                    marginStart = dp(7)
                    marginEnd = dp(7)
                })
                if (popLast && filled && i == count - 1) {
                    dot.scaleX = 0.4f
                    dot.scaleY = 0.4f
                    dot.animate().scaleX(1f).scaleY(1f).setDuration(220)
                        .setInterpolator(OvershootInterpolator(3f)).start()
                }
            }
        }
        drawDots(0, false)

        var lastLength = 0
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(e: android.text.Editable?) {
                val n = e?.length ?: 0
                drawDots(n, n > lastLength)
                lastLength = n
                sub.text = subtitle
                sub.setTextColor(Palette.MUTED)
            }
        })

        fun submit() {
            val pin = input.text.toString()
            val error = if (pin.isEmpty()) subtitle else check(pin)
            if (error == null) {
                dialog.dismiss()
                onPin(pin)
            } else {
                sub.text = error
                sub.setTextColor(Palette.RED)
                dots.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                ObjectAnimator.ofFloat(
                    dots, View.TRANSLATION_X,
                    0f, dpf(22f), -dpf(22f), dpf(15f), -dpf(15f), dpf(7f), -dpf(7f), 0f
                ).setDuration(420).start()
                input.setText("")
            }
        }

        input.setOnEditorActionListener { _, _, _ -> submit(); true }
        dots.setOnClickListener {
            input.requestFocus()
            (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                .showSoftInput(input, 0)
        }

        card.addView(pillButton(getString(R.string.ok), filled = true) { submit() },
            LinearLayout.LayoutParams(match, wrap))
        card.addView(TextView(this).apply {
            text = getString(R.string.cancel)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Palette.MUTED)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(14), dp(16), dp(4))
            isClickable = true
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(match, wrap))

        val frame = FrameLayout(this).apply {
            setPadding(dp(24), dp(24), dp(24), dp(24))
            addView(card)
        }
        dialog.setContentView(frame)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(match, wrap)
            setGravity(Gravity.CENTER)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        }
        dialog.show()
        input.requestFocus()

        card.scaleX = 0.9f
        card.scaleY = 0.9f
        card.alpha = 0f
        card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(260)
            .setInterpolator(OvershootInterpolator(1.5f)).start()
    }

    private fun changePin() {
        withPin {
            askPin(
                getString(R.string.pin_new), getString(R.string.pin_new_sub),
                check = { if (it.length < 4) getString(R.string.pin_short) else null }
            ) { pin ->
                Store.setPin(this, pin)
                toast(getString(R.string.pin_saved))
                render()
            }
        }
    }

    private fun pauseProtection() {
        withPin {
            Store.pauseProtection(this, TimeUnit.MINUTES.toMillis(5))
            toast(getString(R.string.pause_done))
        }
    }

    // ---------------- Accessibility ----------------

    /** Google requires this clear explanation before sending the user to Accessibility settings. */
    private fun showDisclosure() {
        AlertDialog.Builder(this)
            .setTitle(R.string.disclosure_title)
            .setMessage(R.string.disclosure_body)
            .setPositiveButton(R.string.agree) { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                toast(getString(R.string.find_in_settings))
            }
            .setNegativeButton(R.string.decline, null)
            .show()
    }

    private fun isServiceEnabled(): Boolean {
        val me = ComponentName(this, BlockerService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.equals(me, ignoreCase = true) }
    }

    // ---------------- Small helpers ----------------

    private fun padded(v: View): View = FrameLayout(this).apply {
        setPadding(dp(24), dp(8), dp(24), 0)
        addView(v)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun formatTime(t: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t))

    private fun daysSince(t: Long) =
        TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - t).toInt()
}
