package com.preblock.app

import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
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

    override fun onResume() {
        super.onResume()
        animateEntrance = true
        render()
    }

    override fun onPause() {
        stopLoops()
        super.onPause()
    }

    // ---------------- Screen ----------------

    private fun render() {
        stopLoops()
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
        body.addView(sectionTitle(getString(R.string.blocked_apps)), top(26))
        if (targets.isEmpty()) body.addView(emptyCard(), top(10))
        for (t in targets) body.addView(appRow(t, locked), top(10))
        body.addView(chipsRow(), top(14))
        body.addView(lockCard(locked), top(26))
        body.addView(pinCard(locked), top(14))
        body.addView(footer(), top(30))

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
                intArrayOf(Palette.RED, Palette.ORANGE, Palette.AMBER)
            ).apply { cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r) }
            setPadding(dp(24), dp(24) + topInset, dp(24), dp(60))
            clipChildren = false
            clipToPadding = false
        }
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

    /** Three stat cards that count up: attempts stopped, apps blocked, best streak. */
    private fun statsRow(targets: List<BlockTarget>): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val best = targets.maxOfOrNull { daysSince(it.addedAt) } ?: 0
        val items = listOf(
            Triple(Store.blockCount(this), R.string.stat_stopped, Palette.RED),
            Triple(targets.size, R.string.stat_apps, Palette.VIOLET),
            Triple(best, R.string.stat_streak, Palette.ORANGE)
        )
        items.forEachIndexed { i, (value, label, color) ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(16), dp(6), dp(14))
                background = ripple(roundRect(Color.WHITE, dpf(22f)), 0x1A5B21B6)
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
            row.addView(card, LinearLayout.LayoutParams(0, wrap, 1f).apply { if (i > 0) marginStart = dp(10) })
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
            background = gradient(dpf(24f), Palette.PURPLE, Palette.VIOLET)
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
    private fun appRow(t: BlockTarget, locked: Boolean): View {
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
            setTextColor(Palette.ORANGE)
        })
        row.addView(col, LinearLayout.LayoutParams(0, wrap, 1f))

        row.addView(ImageView(this).apply {
            setImageResource(if (locked) R.drawable.ic_lock else R.drawable.ic_close)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = getString(if (locked) R.string.locked_short else R.string.remove)
            background = ripple(circle(Palette.SOFT), 0x22000000)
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

    /** Commitment lock: a countdown with a progress bar when on, a call to action when off. */
    private fun lockCard(locked: Boolean): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(20))
            elevation = dpf(3f)
        }
        if (locked) {
            card.background = gradient(dpf(24f), Palette.NIGHT, Palette.PURPLE)
            card.addView(TextView(this).apply {
                text = getString(R.string.lock_card_title)
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            })
            val now = System.currentTimeMillis()
            val until = Store.lockUntil(this)
            val start = Store.lockStart(this).takeIf { it in 1 until until } ?: (until - TimeUnit.DAYS.toMillis(1))
            val left = (until - now).coerceAtLeast(0)
            val d = TimeUnit.MILLISECONDS.toDays(left)
            val h = TimeUnit.MILLISECONDS.toHours(left) % 24
            card.addView(TextView(this).apply {
                text = getString(R.string.lock_left, d, h)
                textSize = 28f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                setPadding(0, dp(6), 0, 0)
            })
            card.addView(TextView(this).apply {
                text = getString(R.string.lock_until, formatTime(until))
                textSize = 13.5f
                setTextColor(0xCCFFFFFF.toInt())
            })
            val track = FrameLayout(this).apply { background = roundRect(0x33FFFFFF, dpf(6f)) }
            val fill = View(this).apply { background = gradient(dpf(6f), Palette.AMBER, Palette.ORANGE) }
            track.addView(fill, FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT))
            card.addView(track, LinearLayout.LayoutParams(match, dp(12)).apply { topMargin = dp(16) })
            val frac = ((now - start).toFloat() / (until - start).toFloat()).coerceIn(0.03f, 1f)
            track.post {
                ValueAnimator.ofInt(0, (track.width * frac).toInt()).apply {
                    duration = 1100
                    startDelay = 300
                    interpolator = DecelerateInterpolator()
                    addUpdateListener {
                        val lp = fill.layoutParams
                        lp.width = it.animatedValue as Int
                        fill.layoutParams = lp
                    }
                    start()
                }
            }
        } else {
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
        if (hasPin && !locked) {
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

    /** Tapping the logo: it spins, confetti bursts out, and a motivational line replaces the tagline. */
    private fun celebrate(mark: View, line: TextView) {
        mark.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        mark.animate().rotationBy(360f).setDuration(750).setInterpolator(OvershootInterpolator(1.4f)).start()

        val content = findViewById<FrameLayout>(android.R.id.content)
        val markPos = IntArray(2)
        val contentPos = IntArray(2)
        mark.getLocationInWindow(markPos)
        content.getLocationInWindow(contentPos)
        val cx = markPos[0] - contentPos[0] + mark.width / 2f
        val cy = markPos[1] - contentPos[1] + mark.height / 2f
        val colors = listOf(Palette.RED, Palette.ORANGE, Palette.AMBER, Palette.VIOLET, Color.WHITE, Palette.GREEN)
        repeat(28) {
            val size = dp(Random.nextInt(7, 14))
            val round = Random.nextBoolean()
            val bit = View(this).apply {
                background = if (round) circle(colors.random()) else roundRect(colors.random(), dpf(2f))
            }
            content.addView(bit, FrameLayout.LayoutParams(size, if (round) size else size * 2))
            bit.x = cx - size / 2f
            bit.y = cy - size / 2f
            val angle = Random.nextDouble(0.0, 2 * PI)
            val dist = dpf(Random.nextInt(120, 240).toFloat())
            bit.animate()
                .translationXBy((cos(angle) * dist).toFloat())
                .translationYBy((sin(angle) * dist).toFloat())
                .rotationBy(Random.nextInt(-200, 200).toFloat())
                .alpha(0f)
                .setDuration(Random.nextLong(800, 1300))
                .setInterpolator(DecelerateInterpolator())
                .withEndAction { content.removeView(bit) }
                .start()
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
    private fun sheet(title: String, subtitle: String, fill: (LinearLayout) -> Unit) {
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

        panel.addView(pillButton(getString(R.string.got_it), filled = true) { dialog.dismiss() },
            LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(12) })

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

    /** "Apps blocked" card → the list of blocked apps. */
    private fun appsSheet() {
        val targets = Store.targets(this)
        val locked = Store.isLocked(this)
        sheet(getString(R.string.sheet_apps_title), getString(R.string.sheet_apps_sub)) { list ->
            if (targets.isEmpty()) emptyNote(list, getString(R.string.empty_body))
            for (t in targets.sortedByDescending { daysSince(it.addedAt) }) {
                addRow(list, sheetRow(
                    t.name.take(1).uppercase(), avatarColor(t.name), t.name,
                    streakText(daysSince(t.addedAt)), if (locked) getString(R.string.locked_short) else null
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
                    extra = bar(count.toFloat() / most, Palette.RED, Palette.ORANGE)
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
                    extra = bar((days - prev).toFloat() / (next.first - prev), Palette.AMBER, Palette.ORANGE)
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

    private fun addInstalled() {
        val pm = packageManager
        val home = pm.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
        )?.activityInfo?.packageName
        val skip = setOf(packageName, "com.android.settings", BlockerService.PLAY_STORE, home)
        val apps = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        )
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first !in skip }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }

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

    private fun addByName() {
        val input = EditText(this).apply {
            hint = getString(R.string.add_by_name_hint)
            inputType = InputType.TYPE_CLASS_TEXT
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.add_by_name)
            .setMessage(R.string.add_by_name_help)
            .setView(padded(input))
            .setPositiveButton(R.string.add) { _, _ ->
                val name = input.text.toString().trim()
                if (name.length >= 2) add(name, emptySet(), emptySet())
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun add(name: String, packages: Set<String>, domains: Set<String>) {
        if (Store.targets(this).any { it.name.equals(name, ignoreCase = true) }) {
            toast(getString(R.string.already_added))
            return
        }
        Store.add(this, BlockTarget(UUID.randomUUID().toString(), name, packages, domains, System.currentTimeMillis()))
        render()
    }

    private fun tryRemove(t: BlockTarget) {
        if (Store.isLocked(this)) {
            toast(getString(R.string.locked_cant_remove, formatTime(Store.lockUntil(this))))
            return
        }
        withPin {
            Store.remove(this, t.id)
            render()
        }
    }

    // ---------------- Commitment lock ----------------

    private fun pickLock() {
        if (!isServiceEnabled()) {
            toast(getString(R.string.turn_on_first))
            return
        }
        val options = intArrayOf(1, 3, 7, 14, 30)
        val labels = options.map { resources.getQuantityString(R.plurals.days, it, it) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.lock_pick)
            .setItems(labels) { _, i ->
                val until = System.currentTimeMillis() + TimeUnit.DAYS.toMillis(options[i].toLong())
                AlertDialog.Builder(this)
                    .setTitle(R.string.lock_confirm_title)
                    .setMessage(getString(R.string.lock_confirm_body, labels[i]))
                    .setPositiveButton(R.string.lock_button) { _, _ ->
                        Store.setLockUntil(this, until)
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
        askPin(getString(R.string.pin_enter)) { pin ->
            if (Store.checkPin(this, pin)) action() else toast(getString(R.string.pin_wrong))
        }
    }

    private fun askPin(title: String, onPin: (String) -> Unit) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = "••••"
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(padded(input))
            .setPositiveButton(R.string.ok) { _, _ -> onPin(input.text.toString()) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun changePin() {
        withPin {
            askPin(getString(R.string.pin_new)) { pin ->
                if (pin.length < 4) {
                    toast(getString(R.string.pin_short))
                } else {
                    Store.setPin(this, pin)
                    toast(getString(R.string.pin_saved))
                    render()
                }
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
