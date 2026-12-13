package com.meni.wazeonly

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Kiosk home screen.
 *
 * - Normal flow: re-applies the policy, enters lock task mode and launches Waze automatically
 *   (after a short pause), so leaving Waze always returns to Waze.
 * - Touching the screen cancels the automatic launch and lets the owner open the admin-code screen.
 * - A correct admin code releases the lock and starts the removal of this app.
 */
class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setShowWhenLocked(true)
        setTurnScreenOn(true)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            setPadding(dp(32), dp(32), dp(32), dp(32))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacksAndMessages(null)
    }

    /** Any touch or key press means a person is here: stop the automatic Waze launch. */
    override fun onUserInteraction() {
        super.onUserInteraction()
        handler.removeCallbacksAndMessages(null)
    }

    /** Back must never leave the kiosk. */
    @Deprecated("Back is intentionally swallowed in kiosk mode")
    override fun onBackPressed() {
        // Intentionally empty.
    }

    // ---------------------------------------------------------------- screens

    /** Chooses which screen to show based on the provisioning state. */
    private fun render() {
        if (!KioskPolicy.isOwner(this)) {
            showMessage(
                "האפליקציה עדיין אינה Device Owner.\n\n" +
                    "חבר למחשב והרץ:\n" +
                    "adb shell dpm set-device-owner com.meni.wazeonly/.AdminReceiver"
            )
            return
        }

        KioskPolicy.apply(this)
        enterLockTaskIfNeeded()

        if (!AdminCode.isSet(this)) {
            showSetCode()
            return
        }
        showMain()
        // Small pause lets the owner reach the code screen; also avoids a tight relaunch loop.
        handler.postDelayed({ launchWaze() }, 2500)
    }

    private fun showMessage(text: String) {
        root.removeAllViews()
        root.addView(label(text))
    }

    /** Main kiosk screen: open Waze or go to the admin-code screen. */
    private fun showMain() {
        root.removeAllViews()
        root.addView(label("Waze נפתח אוטומטית..."))
        root.addView(button("פתח Waze") { launchWaze() })
        root.addView(button("קוד מנהל") { showEnterCode() })
    }

    /** First run: the owner chooses the admin code. */
    private fun showSetCode() {
        root.removeAllViews()
        root.addView(label("הגדרת קוד מנהל\n(לפחות ${AdminCode.MIN_LENGTH} תווים, אותיות וספרות)"))
        val first = codeField("קוד חדש")
        val second = codeField("אימות הקוד")
        val error = label("")
        root.addView(first)
        root.addView(second)
        root.addView(error)
        root.addView(button("שמור קוד") {
            val a = first.text.toString()
            val b = second.text.toString()
            when {
                a.length < AdminCode.MIN_LENGTH ->
                    error.text = "הקוד קצר מדי (מינימום ${AdminCode.MIN_LENGTH} תווים)"
                a != b -> error.text = "הקודים אינם זהים"
                else -> {
                    AdminCode.set(this, a)
                    render()
                }
            }
        })
    }

    /** Admin-code entry screen. */
    private fun showEnterCode() {
        root.removeAllViews()
        root.addView(label("הקש קוד מנהל"))
        val field = codeField("קוד")
        val error = label("")
        root.addView(field)
        root.addView(error)
        root.addView(button("אישור") {
            val locked = AdminCode.lockoutRemainingSeconds(this)
            if (locked > 0) {
                error.text = "נעול. נסה שוב בעוד $locked שניות"
            } else if (AdminCode.verify(this, field.text.toString())) {
                removeApp()
            } else {
                val wait = AdminCode.lockoutRemainingSeconds(this)
                error.text = if (wait > 0) "קוד שגוי. נעול ל-$wait שניות"
                else "קוד שגוי (ניסיונות כושלים: ${AdminCode.failedAttempts(this)})"
                field.setText("")
            }
        })
        root.addView(button("חזרה ל-Waze") { render() })
    }

    // ---------------------------------------------------------------- actions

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
            showMessage("Waze אינו מותקן.\nהתקן את Waze (com.waze) והפעל מחדש.")
            return
        }
        try {
            startActivity(intent)
        } catch (t: Throwable) {
            showMessage("לא ניתן לפתוח את Waze:\n${t.message}")
        }
    }

    /**
     * Correct admin code: leave lock task mode, undo every policy, give up Device Owner,
     * then ask the system to uninstall this app (the system shows its own confirmation).
     */
    private fun removeApp() {
        try {
            stopLockTask()
        } catch (_: Throwable) {
            // Not in lock task mode: nothing to stop.
        }
        KioskPolicy.release(this)
        val uninstall = Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(uninstall)
    }

    // ---------------------------------------------------------------- view helpers

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun label(text: String) = TextView(this).apply {
        this.text = text
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        textSize = 18f
        setPadding(0, dp(12), 0, dp(12))
    }

    private fun button(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        setOnClickListener { onClick() }
    }

    /** Masked text field that accepts letters and digits. */
    private fun codeField(hintText: String) = EditText(this).apply {
        hint = hintText
        setHintTextColor(Color.GRAY)
        setTextColor(Color.WHITE)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    }
}
