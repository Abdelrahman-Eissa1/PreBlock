package com.preblock.app

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Tells the user when apps get locked ("Reddit is locked") and when a lock ends ("Reddit is unlocked").
 * An alarm wakes PreBlock at the next lock's end time; after a restart the alarm is set again.
 * No exact-alarm permission is used, so Android may deliver it a few minutes late to save battery.
 */
object LockAlerts {

    private const val CHANNEL = "lock_ended"
    private const val NOTIFICATION_ID = 2001
    private const val LOCKED_ID = 2002

    private fun alarmIntent(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 1, Intent(ctx, LockAlertReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    /** Sets the alarm for the next lock that ends (or cancels it if nothing is locked). */
    fun schedule(ctx: Context) {
        val now = System.currentTimeMillis()
        if (Store.lastLockCheck(ctx) == 0L) Store.setLastLockCheck(ctx, now)
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val next = Store.targets(ctx).map { it.lockUntil }.filter { it > now }.minOrNull()
        if (next == null) {
            am.cancel(alarmIntent(ctx))
            return
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next + 1000, alarmIntent(ctx))
    }

    /** Notifies about every lock that ended since the last check, then sets the next alarm. */
    fun check(ctx: Context) {
        val now = System.currentTimeMillis()
        val last = Store.lastLockCheck(ctx)
        val ended = Store.targets(ctx).filter { it.lockUntil in (last + 1)..now }
        Store.setLastLockCheck(ctx, now)
        if (ended.isNotEmpty() && Store.notifyLocks(ctx)) post(ctx, ended)
        schedule(ctx)
    }

    fun canNotify(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    private fun channel(ctx: Context): NotificationManagerCompat {
        val nm = NotificationManagerCompat.from(ctx)
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(ctx.getString(R.string.notif_channel))
                .build()
        )
        return nm
    }

    private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE
    )

    /** "Reddit is locked · Locked until 21:30" right after the user locks apps. */
    fun postLocked(ctx: Context, names: List<String>, until: Long) {
        if (names.isEmpty() || !Store.notifyLocks(ctx) || !canNotify(ctx)) return
        val nm = channel(ctx)
        val time = java.text.DateFormat.getDateTimeInstance(
            java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT
        ).format(java.util.Date(until))
        val title = if (names.size == 1) ctx.getString(R.string.notif_locked_one_title, names[0])
        else ctx.resources.getQuantityString(R.plurals.notif_locked_many_title, names.size, names.size)
        val text = if (names.size == 1) ctx.getString(R.string.notif_locked_one_body, time)
        else ctx.getString(R.string.notif_locked_many_body, names.joinToString(", "), time)
        val notification = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFE11D48.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(LOCKED_ID, notification)
        } catch (e: SecurityException) {
        }
    }

    private fun post(ctx: Context, ended: List<BlockTarget>) {
        if (!canNotify(ctx)) return
        val nm = channel(ctx)
        val title = if (ended.size == 1) ctx.getString(R.string.notif_one_title, ended[0].name)
        else ctx.resources.getQuantityString(R.plurals.notif_many_title, ended.size, ended.size)
        val text = if (ended.size == 1) ctx.getString(R.string.notif_one_body)
        else ctx.getString(R.string.notif_many_body, ended.joinToString(", ") { it.name })
        val open = openApp(ctx)
        val notification = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFE11D48.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            // Notifications not allowed: nothing to do
        }
    }
}

/** Woken by the lock alarm, and after the phone restarts (alarms are cleared on restart). */
class LockAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        LockAlerts.check(context)
    }
}
