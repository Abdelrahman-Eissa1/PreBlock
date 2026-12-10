package com.preblock.app

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Device admin with no policies at all. Its only effect: while it is active, Android will not
 * uninstall PreBlock until it is turned off, and in strict mode PreBlock guards that page.
 * It gives PreBlock no access to data and no control over the phone.
 */
class AdminReceiver : DeviceAdminReceiver() {

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        context.getString(R.string.admin_disable_warning)

    companion object {
        fun component(ctx: Context) = ComponentName(ctx, AdminReceiver::class.java)
    }
}
