package com.preblock.app

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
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
    val BG = 0xFFFFF5EF.toInt()        // warm off-white page
    val INK = 0xFF1E1431.toInt()       // main text
    val MUTED = 0xFF6F6584.toInt()     // secondary text
    val SOFT = 0xFFF4EEF0.toInt()      // light grey-pink fills
    val RED = 0xFFE11D48.toInt()
    val ORANGE = 0xFFFF7A3D.toInt()
    val AMBER = 0xFFFFB938.toInt()
    val PURPLE = 0xFF5B21B6.toInt()
    val VIOLET = 0xFF9333EA.toInt()
    val NIGHT = 0xFF1E1B4B.toInt()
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
            background = ripple(gradient(dpf(28f), Palette.RED, Palette.ORANGE))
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
 * The PreBlock mark, animated: a "p" whose round part is a no-entry sign and whose stem is a
 * download arrow, with a slowly turning dashed ring and a soft breathing glow behind it.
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
    private val arrow = Path().apply {
        moveTo(31f, 70f)
        lineTo(53f, 70f)
        lineTo(42f, 84f)
        close()
    }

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
        canvas.translate(-54.25f, -53.25f)
        canvas.drawRect(38.5f, 22.5f, 45.5f, 72f, fill)
        canvas.drawPath(arrow, fill)
        stroke.strokeWidth = 7f
        canvas.drawCircle(58f, 42f, 16f, stroke)
        stroke.strokeWidth = 5.5f
        canvas.drawLine(46.96f, 53.04f, 69.04f, 30.96f, stroke)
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
