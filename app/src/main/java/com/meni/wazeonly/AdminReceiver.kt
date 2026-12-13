package com.meni.wazeonly

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

/**
 * Device admin component. Becomes the Device Owner via:
 *   adb shell dpm set-device-owner com.meni.wazeonly/.AdminReceiver
 */
class AdminReceiver : DeviceAdminReceiver() {

    /** Called when this app becomes the device owner: apply the full policy right away. */
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        KioskPolicy.apply(context)
    }

    /**
     * Called when lock task mode is about to end for any reason.
     * Bring the kiosk screen straight back so the phone never stays outside the lock.
     */
    override fun onLockTaskModeExiting(context: Context, intent: Intent) {
        super.onLockTaskModeExiting(context, intent)
        relaunchKiosk(context)
    }

    private fun relaunchKiosk(context: Context) {
        try {
            val launch = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            context.startActivity(launch)
        } catch (_: Throwable) {
            // Background start may be refused; the HOME role will bring the app back anyway.
        }
    }
}
