package com.preblock.app

import android.content.ComponentName
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private lateinit var root: LinearLayout

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(20), px(20), px(40))
        }
        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    // ---------------- Screen ----------------

    private fun render() {
        root.removeAllViews()
        val hasPin = Store.hasPin(this)
        val locked = Store.isLocked(this)

        heading(getString(R.string.app_name), 28f)
        body(getString(R.string.tagline))
        gap()

        // Protection on/off
        val on = isServiceEnabled()
        heading(getString(if (on) R.string.status_on else R.string.status_off), 18f)
        if (!on) {
            body(getString(R.string.status_off_hint))
            button(getString(R.string.turn_on)) { showDisclosure() }
        }
        gap()

        // Blocked apps
        heading(getString(R.string.blocked_apps), 20f)
        val targets = Store.targets(this)
        if (targets.isEmpty()) body(getString(R.string.empty_list))
        for (t in targets) row(t, locked)
        button(getString(R.string.add_popular)) { addPopular() }
        button(getString(R.string.add_installed)) { addInstalled() }
        button(getString(R.string.add_by_name)) { addByName() }
        gap()

        // Commitment lock
        heading(getString(R.string.lock_title), 20f)
        if (locked) {
            body(getString(R.string.lock_active, formatTime(Store.lockUntil(this))))
        } else {
            body(getString(R.string.lock_none))
            button(getString(R.string.lock_button)) { pickLock() }
        }
        gap()

        // PIN
        heading(getString(R.string.pin_title), 20f)
        body(getString(if (hasPin) R.string.pin_on else R.string.pin_off))
        button(getString(if (hasPin) R.string.pin_change else R.string.pin_set)) { changePin() }
        if (hasPin && !locked) {
            button(getString(R.string.pause_protection)) { pauseProtection() }
        }
    }

    private fun row(t: BlockTarget, locked: Boolean) {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(6), 0, px(6))
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply {
            text = t.name
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
        })
        val days = daysSince(t.addedAt)
        texts.addView(TextView(this).apply {
            text = resources.getQuantityString(R.plurals.clean_days, days, days)
            textSize = 14f
        })
        line.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        line.addView(Button(this).apply {
            text = getString(if (locked) R.string.locked_short else R.string.remove)
            isAllCaps = false
            isEnabled = !locked
            setOnClickListener { tryRemove(t) }
        })
        root.addView(line)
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

    private fun heading(s: String, size: Float) {
        root.addView(TextView(this).apply {
            text = s
            textSize = size
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, px(4), 0, px(4))
        })
    }

    private fun body(s: String) {
        root.addView(TextView(this).apply {
            text = s
            textSize = 15f
            setPadding(0, px(2), 0, px(4))
        })
    }

    private fun button(s: String, onClick: () -> Unit) {
        root.addView(
            Button(this).apply {
                text = s
                isAllCaps = false
                setOnClickListener { onClick() }
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = px(6) }
        )
    }

    private fun gap() {
        root.addView(View(this), LinearLayout.LayoutParams(1, px(20)))
    }

    private fun padded(v: View): View = FrameLayout(this).apply {
        setPadding(px(24), px(8), px(24), 0)
        addView(v)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun formatTime(t: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t))

    private fun daysSince(t: Long) =
        TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - t).toInt()
}
