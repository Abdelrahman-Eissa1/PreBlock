package com.preblock.app

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.TimeUnit

/** Full-screen "This is blocked" page. */
class BlockedActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val reason = intent.getStringExtra(EXTRA_REASON) ?: REASON_APP
        val name = intent.getStringExtra(EXTRA_NAME) ?: ""
        val d = resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(px(32), px(32), px(32), px(32))
        }

        column.addView(TextView(this).apply {
            text = "🛑"
            textSize = 64f
            gravity = Gravity.CENTER
        })

        val titleRes = when (reason) {
            REASON_INSTALL -> R.string.blocked_title_install
            REASON_SITE -> R.string.blocked_title_site
            REASON_PROTECT -> R.string.blocked_title_protect
            else -> R.string.blocked_title_app
        }
        column.addView(TextView(this).apply {
            text = getString(titleRes, name)
            textSize = 24f
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, px(16), 0, px(8))
        })

        val subtitle = if (reason == REASON_PROTECT) {
            getString(R.string.blocked_sub_protect)
        } else {
            val target = Store.targets(this).firstOrNull { it.name == name }
            val days = if (target == null) 0
            else TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - target.addedAt).toInt()
            getString(R.string.blocked_sub) + "\n\n" +
                    resources.getQuantityString(R.plurals.clean_days, days, days)
        }
        column.addView(TextView(this).apply {
            text = subtitle
            textSize = 16f
            gravity = Gravity.CENTER
        })

        column.addView(
            Button(this).apply {
                text = getString(R.string.ok)
                isAllCaps = false
                setOnClickListener { goHome() }
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = px(32) }
        )

        setContentView(column)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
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
        const val REASON_APP = "app"
        const val REASON_INSTALL = "install"
        const val REASON_SITE = "site"
        const val REASON_PROTECT = "protect"
    }
}
