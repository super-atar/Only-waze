package com.meni.wazeonly

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.UserManager
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log

/**
 * Every Device Owner policy that turns the phone into a "Waze only" device.
 * All steps are idempotent and individually guarded, so one OEM quirk never stops the rest.
 */
object KioskPolicy {

    private const val TAG = "KioskPolicy"

    /** The only app the user is allowed to use. */
    const val WAZE = "com.waze"

    /**
     * Extra packages allowed to show screens inside lock task mode.
     * Needed for Waze's own dialogs: Play Services (location-accuracy prompt) and the
     * permission controller (runtime permission dialogs).
     */
    private val LOCK_TASK_EXTRA = listOf(
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller"
    )

    /** Packages that must never be suspended, otherwise the phone itself (or Waze) breaks. */
    private val NEVER_SUSPEND = setOf(
        "android",
        "com.android.systemui",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.bluetooth",          // Bluetooth stack: Waze audio in the car
        "com.android.providers.settings",
        "com.google.android.gms",         // Location, maps tiles, push
        "com.google.android.gsf",
        "com.google.android.webview",     // Waze renders web content
        "com.android.webview",
        "com.google.android.trichromelibrary",
        "com.google.android.tts",         // Spoken navigation
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        WAZE
    )

    /** Runtime permissions Waze needs; granted by policy so no dialog is ever required. */
    private val WAZE_PERMISSIONS = listOf(
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.ACCESS_BACKGROUND_LOCATION",
        "android.permission.RECORD_AUDIO",
        "android.permission.POST_NOTIFICATIONS",
        "android.permission.BLUETOOTH_CONNECT",
        "android.permission.READ_CONTACTS",
        "android.permission.READ_CALENDAR"
    )

    /**
     * User restrictions: every system-level door out of the kiosk.
     * Wi-Fi and Bluetooth configuration are deliberately NOT blocked (Waze needs data and car audio),
     * and the Settings app is unreachable anyway.
     */
    private val RESTRICTIONS = listOf(
        UserManager.DISALLOW_FACTORY_RESET,            // no wipe from Settings
        UserManager.DISALLOW_SAFE_BOOT,                // safe mode would drop the policy UI
        UserManager.DISALLOW_ADD_USER,                 // no second (unrestricted) user
        UserManager.DISALLOW_REMOVE_USER,
        UserManager.DISALLOW_USER_SWITCH,
        UserManager.DISALLOW_ADD_MANAGED_PROFILE,
        UserManager.DISALLOW_INSTALL_APPS,             // nothing new can be installed
        UserManager.DISALLOW_UNINSTALL_APPS,
        UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
        UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY,
        UserManager.DISALLOW_APPS_CONTROL,             // no force-stop / clear data
        UserManager.DISALLOW_MODIFY_ACCOUNTS,          // no new Google accounts / Play access
        UserManager.DISALLOW_CONFIG_VPN,               // no VPN tricks
        UserManager.DISALLOW_CONFIG_PRIVATE_DNS,
        UserManager.DISALLOW_CONFIG_TETHERING,
        UserManager.DISALLOW_NETWORK_RESET,
        UserManager.DISALLOW_CONFIG_MOBILE_NETWORKS,
        UserManager.DISALLOW_AIRPLANE_MODE,
        UserManager.DISALLOW_CONFIG_DATE_TIME,         // no clock tricks
        UserManager.DISALLOW_CONFIG_CREDENTIALS,
        UserManager.DISALLOW_CONFIG_LOCATION,          // location cannot be switched off
        UserManager.DISALLOW_USB_FILE_TRANSFER,
        UserManager.DISALLOW_MOUNT_PHYSICAL_MEDIA,
        UserManager.DISALLOW_BLUETOOTH_SHARING,
        UserManager.DISALLOW_OUTGOING_BEAM,
        UserManager.DISALLOW_OUTGOING_CALLS,
        UserManager.DISALLOW_SMS,
        UserManager.DISALLOW_SET_WALLPAPER,
        UserManager.DISALLOW_FUN,
        UserManager.DISALLOW_SYSTEM_ERROR_DIALOGS      // crash/ANR dialogs are an escape hatch
    )

    fun admin(ctx: Context) = ComponentName(ctx, AdminReceiver::class.java)

    private fun dpm(ctx: Context) = ctx.getSystemService(DevicePolicyManager::class.java)

    fun isOwner(ctx: Context) = dpm(ctx).isDeviceOwnerApp(ctx.packageName)

    private inline fun step(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            Log.w(TAG, "Step failed: $name", t)
        }
    }

    /** Applies the complete kiosk policy. Safe to call repeatedly. */
    fun apply(ctx: Context) {
        val dpm = dpm(ctx)
        val admin = admin(ctx)
        if (!dpm.isDeviceOwnerApp(ctx.packageName)) return
        val self = ctx.packageName

        // 1) Make this app the permanent HOME screen (Home button and reboot land here).
        step("home") {
            val filter = IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addCategory(Intent.CATEGORY_DEFAULT)
            }
            dpm.addPersistentPreferredActivity(admin, filter, ComponentName(ctx, MainActivity::class.java))
        }

        // 2) Lock task: only this app + Waze (+ helper dialogs) may ever be on screen.
        step("lockTaskPackages") {
            dpm.setLockTaskPackages(admin, (listOf(self, WAZE) + LOCK_TASK_EXTRA).toTypedArray())
        }
        // No Home, no Recents, no notification shade, no system info, no power menu, no keyguard.
        step("lockTaskFeatures") {
            dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE)
        }

        // 3) Screen: no lock screen, no status bar, stay awake while charging (car mount).
        step("keyguard") { dpm.setKeyguardDisabled(admin, true) }
        step("statusBar") { dpm.setStatusBarDisabled(admin, true) }
        step("stayOn") {
            dpm.setGlobalSetting(admin, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, "7")
        }

        // 4) Hardware / capture features.
        step("camera") { dpm.setCameraDisabled(admin, true) }
        step("screenCapture") { dpm.setScreenCaptureDisabled(admin, true) }

        // 5) Block accessibility services (a classic bypass): empty list = system services only.
        step("accessibility") { dpm.setPermittedAccessibilityServices(admin, emptyList()) }

        // 6) User restrictions.
        for (r in RESTRICTIONS) {
            step("restriction $r") { dpm.addUserRestriction(admin, r) }
        }
        // ADB: only locked in the final build (see gradle.properties).
        step("debugging") {
            if (BuildConfig.LOCK_ADB) {
                dpm.addUserRestriction(admin, UserManager.DISALLOW_DEBUGGING_FEATURES)
            } else {
                dpm.clearUserRestriction(admin, UserManager.DISALLOW_DEBUGGING_FEATURES)
            }
        }
        step("location") {
            if (Build.VERSION.SDK_INT >= 30) dpm.setLocationEnabled(admin, true)
        }

        // 7) Protect Waze and this app from removal / force-stop.
        step("uninstallBlockedSelf") { dpm.setUninstallBlocked(admin, self, true) }
        step("uninstallBlockedWaze") { dpm.setUninstallBlocked(admin, WAZE, true) }
        step("userControlDisabled") {
            if (Build.VERSION.SDK_INT >= 30) {
                dpm.setUserControlDisabledPackages(admin, listOf(self, WAZE))
            }
        }

        // 8) Pre-grant every permission Waze needs so no dialog can pull the user elsewhere.
        for (p in WAZE_PERMISSIONS) {
            step("grant $p") {
                dpm.setPermissionGrantState(
                    admin, WAZE, p, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED
                )
            }
        }

        // 9) Suspend every other launchable / handler app (Chrome, Play Store, Settings, ...).
        step("suspend") {
            // Make sure Waze and the keyboards are usable even if an earlier build suspended them.
            val keep = (inputMethodPackages(ctx) + WAZE).toTypedArray()
            dpm.setPackagesSuspended(admin, keep, false)
            val targets = packagesToSuspend(ctx)
            if (targets.isNotEmpty()) {
                val failed = dpm.setPackagesSuspended(admin, targets.toTypedArray(), true)
                if (failed.isNotEmpty()) {
                    // Protected system packages (default dialer, etc.) cannot be suspended.
                    Log.i(TAG, "Could not suspend: ${failed.joinToString()}")
                }
            }
        }
    }

    /**
     * Finds every app a user could reach: anything with a launcher icon, any other home screen,
     * Settings, browsers, dialer, mail and camera handlers. Core system packages are excluded.
     */
    private fun packagesToSuspend(ctx: Context): Set<String> {
        val pm = ctx.packageManager
        val probes = listOf(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            Intent(Settings.ACTION_SETTINGS),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:123")),
            Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:a@example.com")),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        )
        val result = mutableSetOf<String>()
        for (probe in probes) {
            step("query ${probe.action}") {
                for (info in pm.queryIntentActivities(probe, PackageManager.MATCH_ALL)) {
                    result.add(info.activityInfo.packageName)
                }
            }
        }
        result.removeAll(NEVER_SUSPEND)
        result.remove(ctx.packageName)
        // Keyboards often have a launcher icon; suspending one would break the admin-code screen.
        result.removeAll(inputMethodPackages(ctx))
        return result
    }

    /** Every installed keyboard (input method) package. */
    private fun inputMethodPackages(ctx: Context): Set<String> {
        val found = mutableSetOf<String>()
        step("inputMethods") {
            val services = ctx.packageManager.queryIntentServices(
                Intent("android.view.InputMethod"), PackageManager.MATCH_ALL
            )
            for (svc in services) found.add(svc.serviceInfo.packageName)
        }
        return found
    }

    /**
     * Fully undoes the kiosk and drops Device Owner. Only reachable through ReleaseReceiver (adb).
     */
    fun release(ctx: Context) {
        val dpm = dpm(ctx)
        val admin = admin(ctx)
        if (!dpm.isDeviceOwnerApp(ctx.packageName)) return
        val self = ctx.packageName

        step("unsuspend") {
            val all = ctx.packageManager.getInstalledApplications(0).map { it.packageName }
            dpm.setPackagesSuspended(admin, all.toTypedArray(), false)
        }
        for (r in RESTRICTIONS + UserManager.DISALLOW_DEBUGGING_FEATURES) {
            step("clear $r") { dpm.clearUserRestriction(admin, r) }
        }
        step("lockTaskPackages") { dpm.setLockTaskPackages(admin, emptyArray()) }
        step("keyguard") { dpm.setKeyguardDisabled(admin, false) }
        step("statusBar") { dpm.setStatusBarDisabled(admin, false) }
        step("camera") { dpm.setCameraDisabled(admin, false) }
        step("screenCapture") { dpm.setScreenCaptureDisabled(admin, false) }
        step("accessibility") { dpm.setPermittedAccessibilityServices(admin, null) }
        step("uninstallBlockedSelf") { dpm.setUninstallBlocked(admin, self, false) }
        step("uninstallBlockedWaze") { dpm.setUninstallBlocked(admin, WAZE, false) }
        step("userControlDisabled") {
            if (Build.VERSION.SDK_INT >= 30) dpm.setUserControlDisabledPackages(admin, emptyList())
        }
        step("home") { dpm.clearPackagePersistentPreferredActivities(admin, self) }
        step("clearOwner") { dpm.clearDeviceOwnerApp(self) }
    }
}
