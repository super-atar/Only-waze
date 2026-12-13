package com.meni.wazeonly

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Developer-only way to remove the lock. Protected by android.permission.DUMP in the manifest,
 * so only the adb shell can send it (it is not reachable from the phone UI or from other apps).
 *
 * adb shell am broadcast -a com.meni.wazeonly.RELEASE -n com.meni.wazeonly/.ReleaseReceiver
 *
 * Note: if the app was built with lockAdb=true, USB debugging is disabled by policy and this
 * path is closed on purpose (the only way out is then a wipe from recovery).
 */
class ReleaseReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_RELEASE) {
            KioskPolicy.release(context)
        }
    }

    companion object {
        const val ACTION_RELEASE = "com.meni.wazeonly.RELEASE"
    }
}
