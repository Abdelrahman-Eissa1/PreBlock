package com.preblock.app

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** PreBlock's colours. */
object Palette {
    val BG = 0xFFFFF1F3.toInt()        // soft pink page
    val INK = 0xFF2A0F18.toInt()       // main text
    val MUTED = 0xFF7A5C66.toInt()     // secondary text
    val SOFT = 0xFFF6E9EC.toInt()      // light fills
    val RED = 0xFFE11D48.toInt()       // brand red (same as the launch screen)
    val ROSE = 0xFFF43F5E.toInt()      // lighter red
    val CRIMSON = 0xFFBE123C.toInt()   // deeper red
    val WINE = 0xFF881337.toInt()      // darkest red
    val BLUSH = 0xFFFFE4E8.toInt()     // very light red fill
    val ORANGE = 0xFFFF7A3D.toInt()
    val AMBER = 0xFFFFB938.toInt()
    val GREEN = 0xFF22C55E.toInt()
    val AVATARS = listOf(
        0xFFE11D48, 0xFF7C3AED, 0xFF0EA5E9, 0xFFF97316, 0xFF10B981, 0xFFEC4899, 0xFF6366F1
    ).map { it.toInt() }
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun roundRect(color: Int, radius: Float): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
    }

fun gradient(radius: Float, vararg colors: Int): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply { cornerRadius = radius }

fun circle(color: Int): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

/** Adds a touch ripple on top of a background. */
fun ripple(bg: Drawable, rippleColor: Int = 0x33FFFFFF): Drawable =
    RippleDrawable(ColorStateList.valueOf(rippleColor), bg, null)

/** A quick press-and-spring animation. */
fun bounce(v: View) {
    v.animate().scaleX(0.93f).scaleY(0.93f).setDuration(80).withEndAction {
        v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
    }.start()
}

/** Rounded pill button: filled with the brand gradient, or outlined. */
fun Context.pillButton(text: String, filled: Boolean, onClick: () -> Unit): TextView =
    TextView(this).apply {
        this.text = text
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(20), dp(14), dp(20), dp(14))
        if (filled) {
            setTextColor(Color.WHITE)
            background = ripple(gradient(dpf(28f), Palette.ROSE, Palette.CRIMSON))
            elevation = dpf(3f)
        } else {
            setTextColor(Palette.RED)
            background = ripple(
                GradientDrawable().apply {
                    setColor(Color.WHITE)
                    cornerRadius = dpf(28f)
                    setStroke(dp(2), Palette.RED)
                },
                0x22E11D48
            )
        }
        isClickable = true
        isFocusable = true
        setOnClickListener {
            bounce(this)
            onClick()
        }
    }

/**
 * The PreBlock mark, animated: a capital "P" whose bowl holds a no-entry slash, with a slowly turning dashed ring and a soft breathing glow behind it.
 */
class MarkView(context: Context, private val markColor: Int = Color.WHITE) : View(context) {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = markColor
        style = Paint.Style.FILL
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = markColor
        style = Paint.Style.STROKE
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = markColor
        style = Paint.Style.FILL
    }
    private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = markColor
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    /** The bowl of the capital P, drawn as one stroke: top bar, round side, bottom bar. */
    private val bowl = android.graphics.Path().apply {
        moveTo(39.5f, 25.5f)
        lineTo(56f, 25.5f)
        arcTo(android.graphics.RectF(42.5f, 25.5f, 69.5f, 52.5f), -90f, 180f, false)
        lineTo(39.5f, 52.5f)
    }
    private val bowlLength = android.graphics.PathMeasure(bowl, false).length
    private val bowlPart = android.graphics.Path()

    /** -1 when idle; 0..1 while the "block" story plays after a tap. */
    private var story = -1f
    private val storyAnim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1150
        interpolator = LinearInterpolator()
        addUpdateListener {
            story = it.animatedValue as Float
            invalidate()
        }
        addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                story = -1f
                invalidate()
            }
        })
    }

    /**
     * Plays the logo's story: the stem dips, the bowl draws itself,
     * and the slash strikes through from top to bottom.
     * [onBlocked] runs at the moment the slash lands.
     */
    fun playStory(onBlocked: () -> Unit) {
        if (storyAnim.isRunning) return
        storyAnim.start()
        postDelayed({ onBlocked() }, (storyAnim.duration * 0.86f).toLong())
    }

    private fun seg(p: Float, from: Float, to: Float) = ((p - from) / (to - from)).coerceIn(0f, 1f)
    private fun easeOut(x: Float) = 1f - (1f - x) * (1f - x) * (1f - x)

    private var t = 0f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 6000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            t = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        anim.start()
    }

    override fun onDetachedFromWindow() {
        anim.cancel()
        storyAnim.cancel()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val s = min(w, h) / 108f
        dash.strokeWidth = 2.5f * s
        dash.pathEffect = DashPathEffect(floatArrayOf(2f * s, 9f * s), 0f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = min(width, height) / 108f
        val cx = width / 2f
        val cy = height / 2f

        // breathing glow (3 breaths per loop)
        val breath = ((sin(t * 2 * PI * 3) + 1) / 2).toFloat()
        glow.alpha = (35 + 35 * breath).toInt()
        canvas.drawCircle(cx, cy, 44f * s * (0.92f + 0.08f * breath), glow)

        // turning dashed ring
        dash.alpha = 200
        canvas.save()
        canvas.rotate(t * 360f, cx, cy)
        canvas.drawCircle(cx, cy, 51f * s, dash)
        canvas.restore()

        // the mark, drawn in its own 108-unit space
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(s * 0.72f, s * 0.72f)
        canvas.translate(-54.5f, -51f)

        val p = story
        // 1. The stem of the "p" dips down and springs back
        val drop = if (p >= 0f) (sin(seg(p, 0f, 0.42f) * PI) * 5.0).toFloat() else 0f
        canvas.save()
        canvas.translate(0f, drop)
        canvas.drawRect(36f, 22f, 43f, 80f, fill)
        canvas.restore()

        // 2. The bowl of the P draws itself
        stroke.strokeWidth = 7f
        val drawn = if (p >= 0f) easeOut(seg(p, 0.12f, 0.62f)) else 1f
        if (drawn > 0f) {
            bowlPart.reset()
            android.graphics.PathMeasure(bowl, false).getSegment(0f, bowlLength * drawn, bowlPart, true)
            canvas.drawPath(bowlPart, stroke)
        }

        // 3. The slash strikes through, from the top of the bowl down
        stroke.strokeWidth = 5.5f
        val k = if (p >= 0f) easeOut(seg(p, 0.6f, 0.86f)) else 1f
        if (k > 0f) {
            canvas.drawLine(63.07f, 31.93f, 63.07f - 17.07f * k, 31.93f + 17.07f * k, stroke)
        }
        canvas.restore()
    }
}

/**
 * The panel of a bottom sheet. It follows your finger when you drag it down and closes when you
 * let go far enough (or flick it). Dragging only starts when the list inside is scrolled to the top,
 * so scrolling the list still works.
 */
class SwipeDownLayout(context: Context, private val onDismiss: () -> Unit) : android.widget.LinearLayout(context) {

    /** The scrolling list inside, so a drag that scrolls it isn't taken as a swipe-down. */
    var scrollChild: View? = null

    /** Called while dragging with 0 (open) to 1 (closed), to fade the dark background. */
    var onDrag: ((Float) -> Unit)? = null

    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var tracker: android.view.VelocityTracker? = null

    private fun track(ev: android.view.MotionEvent) {
        // Track screen coordinates: the panel itself moves while dragging
        val e = android.view.MotionEvent.obtain(ev)
        e.setLocation(ev.rawX, ev.rawY)
        tracker?.addMovement(e)
        e.recycle()
    }

    override fun onInterceptTouchEvent(ev: android.view.MotionEvent): Boolean {
        when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                dragging = false
                tracker?.recycle()
                tracker = android.view.VelocityTracker.obtain()
                track(ev)
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                track(ev)
                val dy = ev.rawY - downY
                val dx = ev.rawX - downX
                val listAtTop = scrollChild?.canScrollVertically(-1) != true
                if (dy > slop && dy > kotlin.math.abs(dx) && listAtTop) {
                    dragging = true
                    downY = ev.rawY
                    return true
                }
            }
        }
        return false
    }

    override fun onTouchEvent(ev: android.view.MotionEvent): Boolean {
        when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                if (tracker == null) tracker = android.view.VelocityTracker.obtain()
                downY = ev.rawY
                track(ev)
                return true
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                track(ev)
                val dy = (ev.rawY - downY).coerceAtLeast(0f)
                if (!dragging && dy > slop) dragging = true
                if (dragging) {
                    translationY = dy
                    onDrag?.invoke((dy / height.coerceAtLeast(1)).coerceIn(0f, 1f))
                }
                return true
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                track(ev)
                tracker?.computeCurrentVelocity(1000)
                val vy = tracker?.yVelocity ?: 0f
                tracker?.recycle()
                tracker = null
                val flick = vy > 1200 * resources.displayMetrics.density
                if (dragging && (translationY > height * 0.25f || flick)) {
                    animate().translationY(height.toFloat()).setDuration(180)
                        .setUpdateListener { onDrag?.invoke(translationY / height.coerceAtLeast(1)) }
                        .withEndAction { onDismiss() }
                        .start()
                } else {
                    animate().translationY(0f).setDuration(220)
                        .setInterpolator(android.view.animation.DecelerateInterpolator())
                        .setUpdateListener { onDrag?.invoke(translationY / height.coerceAtLeast(1)) }
                        .start()
                }
                dragging = false
                return true
            }
        }
        return super.onTouchEvent(ev)
    }
}
