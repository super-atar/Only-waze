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

## Admin code (release + uninstall)
On the first run the app asks you to choose an admin code (min 8 characters, letters and digits).
Later, touch the screen when the "Waze opens automatically" screen appears (e.g. press Back in Waze),
tap "קוד מנהל" and enter the code. A correct code removes all restrictions, drops Device Owner and
starts the uninstall of the app. The code is stored only as a salted PBKDF2 hash, and 5 wrong
attempts start a growing lockout (30s, 60s, ... up to 1 hour). If the code is forgotten, the only
ways out are the adb release below (when adb is enabled) or a wipe from recovery.

## Release (developer only, adb)
`adb shell am broadcast -a com.meni.wazeonly.RELEASE -n com.meni.wazeonly/.ReleaseReceiver`

## Final locked build
Run the workflow manually with `lock_adb = true` (or build with `-PlockAdb=true`).
USB debugging is then disabled by policy and the only way out is a wipe from recovery.
