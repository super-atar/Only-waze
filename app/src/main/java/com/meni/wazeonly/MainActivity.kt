package com.meni.wazeonly

import android.app.Activity
import android.app.ActivityManager
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView

/**
 * Kiosk home screen. It re-applies the policy, enters lock task mode and (re)launches Waze
 * every time it comes to the front, so leaving Waze (Back, crash, exit) always returns to Waze.
 */
class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setShowWhenLocked(true)
        setTurnScreenOn(true)

        status = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.BLACK)
            textSize = 18f
            setPadding(48, 48, 48, 48)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        setContentView(status)
    }

    override fun onResume() {
        super.onResume()

        if (!KioskPolicy.isOwner(this)) {
            // Not provisioned yet: show the one command that is needed.
            status.text = "האפליקציה עדיין אינה Device Owner.\n\n" +
                "חבר למחשב והרץ:\n" +
                "adb shell dpm set-device-owner com.meni.wazeonly/.AdminReceiver"
            return
        }

        KioskPolicy.apply(this)
        enterLockTaskIfNeeded()

        status.text = "פותח את Waze..."
        // Small delay avoids a tight relaunch loop if Waze exits immediately.
        handler.postDelayed({ launchWaze() }, 600)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacksAndMessages(null)
    }

    /** Back must never leave the kiosk. */
    @Deprecated("Back is intentionally swallowed in kiosk mode")
    override fun onBackPressed() {
        // Intentionally empty.
    }

    private fun enterLockTaskIfNeeded() {
        val am = getSystemService(ActivityManager::class.java)
        if (am.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_NONE) {
            try {
                startLockTask()
            } catch (_: Throwable) {
                // Will be retried on the next resume.
            }
        }
    }

    private fun launchWaze() {
        val intent = packageManager.getLaunchIntentForPackage(KioskPolicy.WAZE)
        if (intent == null) {
            status.text = "Waze אינו מותקן.\nהתקן את Waze (com.waze) והפעל מחדש."
            return
        }
        try {
            startActivity(intent)
        } catch (t: Throwable) {
            status.text = "לא ניתן לפתוח את Waze:\n${t.message}"
        }
    }
}
