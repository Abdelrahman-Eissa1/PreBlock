package com.preblock.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

/** One app (and optionally its websites) that the user blocked. */
data class BlockTarget(
    val id: String,
    val name: String,            // shown to the user, and matched against Play Store titles
    val packages: Set<String>,   // package names of the real app, if known
    val domains: Set<String>,    // websites to block in the browser, if known
    val addedAt: Long,
    val lockStart: Long = 0L,    // when its commitment lock started (0 = never locked)
    val lockUntil: Long = 0L     // when its commitment lock ends (0 = never locked)
) {
    /** True while this app's commitment lock is running. */
    fun isLocked(now: Long = System.currentTimeMillis()) = lockUntil > now
}

/** One time PreBlock stopped something: when, which app, and how (install, app, site, protect). */
data class BlockEvent(val time: Long, val name: String, val kind: String)

/** Everything is saved only on the phone, in SharedPreferences. */
object Store {
    private const val PREFS = "preblock"
    private const val K_TARGETS = "targets"
    private const val K_PIN = "pin_hash"
    private const val K_SALT = "pin_salt"
    private const val K_LOCK = "lock_until"
    private const val K_PAUSE = "pause_until"
    private const val K_LOCK_START = "lock_start"
    private const val K_BLOCKS = "blocks"
    private const val K_LOG = "log"
    private const val K_NOTIFY = "notify_locks"
    private const val K_STRICT = "strict_mode"
    private const val K_LAST_CHECK = "last_lock_check"

    @Volatile
    private var cache: List<BlockTarget>? = null

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---------- Blocked apps ----------

    fun targets(ctx: Context): List<BlockTarget> {
        cache?.let { return it }
        var list = try {
            parse(prefs(ctx).getString(K_TARGETS, "[]") ?: "[]")
        } catch (e: Exception) {
            emptyList()
        }
        // Older versions had one lock for the whole list: give each app that lock
        val oldUntil = prefs(ctx).getLong(K_LOCK, 0L)
        if (oldUntil > 0L) {
            val oldStart = prefs(ctx).getLong(K_LOCK_START, 0L)
            list = list.map { if (it.lockUntil == 0L && it.addedAt < oldUntil) it.copy(lockStart = oldStart, lockUntil = oldUntil) else it }
            prefs(ctx).edit().remove(K_LOCK).remove(K_LOCK_START)
                .putString(K_TARGETS, toJson(list)).apply()
        }
        cache = list
        return list
    }

    fun add(ctx: Context, target: BlockTarget) = save(ctx, targets(ctx) + target)

    /**
     * Removes an app from the list. Other unlocked entries for the same app (added twice under
     * different names, e.g. from the popular list and from the phone) go too, so it is really unblocked.
     */
    fun remove(ctx: Context, id: String) {
        val list = targets(ctx)
        val gone = list.firstOrNull { it.id == id } ?: return
        val now = System.currentTimeMillis()
        save(ctx, list.filterNot {
            it.id == id || (!it.isLocked(now) && it.packages.any { p -> p in gone.packages })
        })
    }

    private fun save(ctx: Context, list: List<BlockTarget>) {
        cache = list
        prefs(ctx).edit().putString(K_TARGETS, toJson(list)).apply()
    }

    private fun parse(json: String): List<BlockTarget> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            BlockTarget(
                id = o.getString("id"),
                name = o.getString("name"),
                packages = o.getJSONArray("packages").strings(),
                domains = o.getJSONArray("domains").strings(),
                addedAt = o.getLong("addedAt"),
                lockStart = o.optLong("lockStart", 0L),
                lockUntil = o.optLong("lockUntil", 0L)
            )
        }
    }

    private fun JSONArray.strings(): Set<String> = (0 until length()).map { getString(it) }.toSet()

    private fun toJson(list: List<BlockTarget>): String {
        val arr = JSONArray()
        for (t in list) {
            val o = JSONObject()
            o.put("id", t.id)
            o.put("name", t.name)
            o.put("packages", JSONArray(t.packages.toList()))
            o.put("domains", JSONArray(t.domains.toList()))
            o.put("addedAt", t.addedAt)
            o.put("lockStart", t.lockStart)
            o.put("lockUntil", t.lockUntil)
            arr.put(o)
        }
        return arr.toString()
    }

    // ---------- PIN ----------

    fun hasPin(ctx: Context) = prefs(ctx).contains(K_PIN)

    fun setPin(ctx: Context, pin: String) {
        val salt = UUID.randomUUID().toString()
        prefs(ctx).edit().putString(K_SALT, salt).putString(K_PIN, hash(salt, pin)).apply()
    }

    fun checkPin(ctx: Context, pin: String): Boolean {
        val p = prefs(ctx)
        val salt = p.getString(K_SALT, null) ?: return false
        return p.getString(K_PIN, null) == hash(salt, pin)
    }

    private fun hash(salt: String, pin: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest((salt + pin).toByteArray())
            .joinToString("") { "%02x".format(it) }

    // ---------- Commitment lock ----------

    /** Locks the given apps until [until]. Apps already locked longer keep their later end. */
    fun lockApps(ctx: Context, ids: Set<String>, until: Long) {
        val now = System.currentTimeMillis()
        save(ctx, targets(ctx).map {
            if (it.id in ids && it.lockUntil < until) {
                it.copy(lockStart = if (it.isLocked(now)) it.lockStart else now, lockUntil = until)
            } else it
        })
    }

    /** True while at least one app is locked. */
    fun isLocked(ctx: Context): Boolean {
        val now = System.currentTimeMillis()
        return targets(ctx).any { it.isLocked(now) }
    }

    /** Apps whose lock ended in the last 7 days (and that aren't locked again). */
    fun recentlyUnlocked(ctx: Context): List<BlockTarget> {
        val now = System.currentTimeMillis()
        return targets(ctx).filter { it.lockUntil in (now - 7L * 24 * 60 * 60 * 1000)..now }
    }

    // ---------- Stats ----------

    /** How many times PreBlock stopped a blocked app, page or website. */
    fun blockCount(ctx: Context) = prefs(ctx).getInt(K_BLOCKS, 0)

    /** Counts a block and keeps the last 100 in a history list. */
    fun addBlock(ctx: Context, name: String, kind: String) {
        val list = listOf(BlockEvent(System.currentTimeMillis(), name, kind)) + log(ctx).take(99)
        val arr = JSONArray()
        for (e in list) {
            arr.put(JSONObject().put("t", e.time).put("n", e.name).put("k", e.kind))
        }
        prefs(ctx).edit()
            .putInt(K_BLOCKS, blockCount(ctx) + 1)
            .putString(K_LOG, arr.toString())
            .apply()
    }

    /** Recent blocks, newest first. */
    fun log(ctx: Context): List<BlockEvent> = try {
        val arr = JSONArray(prefs(ctx).getString(K_LOG, "[]") ?: "[]")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            BlockEvent(o.getLong("t"), o.getString("n"), o.getString("k"))
        }
    } catch (e: Exception) {
        emptyList()
    }

    /** Clears the attempts counter and history (the block list stays). */
    fun resetStats(ctx: Context) = prefs(ctx).edit().remove(K_BLOCKS).remove(K_LOG).apply()

    // ---------- Settings ----------

    fun notifyLocks(ctx: Context) = prefs(ctx).getBoolean(K_NOTIFY, true)

    fun setNotifyLocks(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(K_NOTIFY, on).apply()

    fun lastLockCheck(ctx: Context) = prefs(ctx).getLong(K_LAST_CHECK, 0L)

    fun setLastLockCheck(ctx: Context, time: Long) = prefs(ctx).edit().putLong(K_LAST_CHECK, time).apply()

    // ---------- Protecting PreBlock itself ----------

    fun pauseProtection(ctx: Context, millis: Long) =
        prefs(ctx).edit().putLong(K_PAUSE, System.currentTimeMillis() + millis).apply()

    /**
     * True when PreBlock's own settings pages (uninstall, turn off) should be blocked:
     * only while a lock is running, or while strict mode is on and not paused.
     * Without strict mode, PreBlock's app info page and uninstall always stay reachable.
     */
    fun selfProtectionOn(ctx: Context): Boolean {
        if (isLocked(ctx)) return true
        if (!strictMode(ctx) || !hasPin(ctx)) return false
        return System.currentTimeMillis() > prefs(ctx).getLong(K_PAUSE, 0L)
    }

    /** Strict mode: the user chose to make PreBlock hard to switch off. */
    fun strictMode(ctx: Context) = prefs(ctx).getBoolean(K_STRICT, false)

    fun setStrictMode(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(K_STRICT, on).apply()

    /** Strict guards apply while strict mode is on and protection itself is on. */
    fun strictOn(ctx: Context) = strictMode(ctx) && selfProtectionOn(ctx)
}
