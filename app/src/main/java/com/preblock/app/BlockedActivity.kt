package com.preblock.app

import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.util.concurrent.TimeUnit

/** Full-screen motivational page shown when a blocked app is opened. */
class BlockedActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val reason = intent.getStringExtra(EXTRA_REASON) ?: REASON_APP
        val name = intent.getStringExtra(EXTRA_NAME) ?: ""
        val protect = reason == REASON_PROTECT
        val installed = reason == REASON_INSTALLED
        val pkg = intent.getStringExtra(EXTRA_PACKAGE)
        val wrap = LinearLayout.LayoutParams.WRAP_CONTENT
        val match = LinearLayout.LayoutParams.MATCH_PARENT

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(32), dp(28), dp(32))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Palette.ROSE, Palette.RED, Palette.WINE)
            )
        }

        val mark = MarkView(this)
        column.addView(mark, LinearLayout.LayoutParams(dp(150), dp(150)).apply { gravity = Gravity.CENTER_HORIZONTAL })

        val headline = when {
            protect -> getString(R.string.protect_headline)
            installed -> getString(R.string.installed_headline)
            else -> resources.getStringArray(R.array.blocked_headlines).random()
        }
        column.addView(TextView(this).apply {
            text = headline
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, 0)
        })

        val subtitle = if (protect) {
            getString(R.string.blocked_sub_protect)
        } else if (installed) {
            getString(R.string.installed_sub, name)
        } else {
            val target = Store.targets(this).firstOrNull { it.name == name }
            val days = if (target == null) 0
            else TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - target.addedAt).toInt()
            if (days == 0) getString(R.string.without_today, name)
            else resources.getQuantityString(R.plurals.days_without, days, days, name)
        }
        column.addView(TextView(this).apply {
            text = subtitle
            textSize = 17f
            setTextColor(0xEBFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        })

        if (!protect && !installed) {
            val tip = Tips.all(this).random()
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(16), dp(18), dp(18))
                background = roundRect(0x26FFFFFF, dpf(22f))
            }
            card.addView(TextView(this).apply {
                text = tip.title
                textSize = 16.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            })
            card.addView(TextView(this).apply {
                text = tip.body
                textSize = 14.5f
                setTextColor(0xE6FFFFFF.toInt())
                setLineSpacing(0f, 1.15f)
                setPadding(0, dp(6), 0, 0)
            })
            column.addView(card, LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(28) })
        }

        val button = TextView(this).apply {
            text = if (installed) getString(R.string.uninstall_now, name) else getString(R.string.back_to_day)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Palette.RED)
            gravity = Gravity.CENTER
            setPadding(dp(32), dp(16), dp(32), dp(16))
            background = ripple(roundRect(Color.WHITE, dpf(30f)), 0x22E11D48)
            elevation = dpf(6f)
            isClickable = true
            setOnClickListener {
                bounce(this)
                if (installed && pkg != null) uninstall(pkg) else goHome()
            }
        }
        column.addView(button, LinearLayout.LayoutParams(wrap, wrap).apply {
            topMargin = dp(32)
            gravity = Gravity.CENTER_HORIZONTAL
        })

        if (installed) {
            column.addView(TextView(this).apply {
                text = getString(R.string.later)
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(0xCCFFFFFF.toInt())
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(16), dp(16), dp(8))
                isClickable = true
                setOnClickListener { goHome() }
            }, LinearLayout.LayoutParams(wrap, wrap).apply { gravity = Gravity.CENTER_HORIZONTAL })
        }

        setContentView(column)
        WindowCompat.getInsetsController(window, column).isAppearanceLightStatusBars = false
        ViewCompat.setOnApplyWindowInsetsListener(column) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(dp(28) + bars.left, dp(32) + bars.top, dp(28) + bars.right, dp(32) + bars.bottom)
            insets
        }

        // Entrance: the logo pops in, the rest slides up one after another
        mark.scaleX = 0.3f
        mark.scaleY = 0.3f
        mark.alpha = 0f
        mark.animate().scaleX(1f).scaleY(1f).alpha(1f)
            .setDuration(650).setInterpolator(OvershootInterpolator(2.2f)).start()
        for (i in 1 until column.childCount) {
            val c = column.getChildAt(i)
            c.alpha = 0f
            c.translationY = dpf(26f)
            c.animate().alpha(1f).translationY(0f)
                .setStartDelay(200L + 120L * i).setDuration(450)
                .setInterpolator(DecelerateInterpolator()).start()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
    }

    /** Opens Android's own "Uninstall this app?" dialog. */
    private fun uninstall(pkg: String) {
        try {
            startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
        } catch (e: Exception) {
        }
        finish()
    }

    private fun goHome() {
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }

    companion object {
        const val EXTRA_REASON = "reason"
        const val EXTRA_NAME = "name"
        const val EXTRA_PACKAGE = "package"
        const val REASON_APP = "app"
        const val REASON_INSTALL = "install"
        const val REASON_SITE = "site"
        const val REASON_PROTECT = "protect"
        const val REASON_INSTALLED = "installed"
    }
}
