# Only-waze

Device Owner kiosk app: the phone runs **only Waze**.

## Setup (one time)
1. Factory-reset the phone, skip adding any Google account, install Waze (`com.waze`) and open it once.
2. Enable USB debugging, install the APK (from the GitHub Actions artifact).
3. Run: `adb shell dpm set-device-owner com.meni.wazeonly/.AdminReceiver`
4. Open the app once. From then on it is the permanent home screen and launches Waze.

## What is blocked
Lock task (no Home / Recents / notifications / power menu), no keyguard, no status bar,
all other apps suspended (browser, Play Store, Settings, camera...), install/uninstall blocked,
no factory reset, safe mode, new users, accounts, VPN, tethering, date/time changes, airplane mode,
accessibility services, screen capture, camera, USB file transfer, outgoing calls/SMS.

## Release (developer only, adb)
`adb shell am broadcast -a com.meni.wazeonly.RELEASE -n com.meni.wazeonly/.ReleaseReceiver`

## Final locked build
Run the workflow manually with `lock_adb = true` (or build with `-PlockAdb=true`).
USB debugging is then disabled by policy and the only way out is a wipe from recovery.
