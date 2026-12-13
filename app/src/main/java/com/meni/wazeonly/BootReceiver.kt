package com.meni.wazeonly

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Re-applies the whole kiosk policy after boot or after this app is updated. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Policy is idempotent, so running it on every trigger is safe.
        KioskPolicy.apply(context)
        try {
            context.startActivity(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Throwable) {
            // If the system refuses a background start, the HOME launcher role starts us anyway.
        }
    }
}
