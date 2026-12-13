# Using DarkNama as the TV's home screen

In the app: **Settings → Home app**. Try these in order.

## 1. Default home app
Works on many Android TV boxes. Google TV usually ignores this choice.

## 2. Home button override
Turn on **DarkNama Home button** under the TV's Accessibility settings. A short press of Home opens
DarkNama, holding Home opens TV settings, and DarkNama also opens shortly after a reboot.
The service only sees key presses; it cannot read the screen.

If the switch is greyed out as a "restricted setting" (Android 13+, sideloaded APK), allow it with adb:

    adb shell appops set com.dark.darknama ACCESS_RESTRICTED_SETTINGS allow

If your TV has no Accessibility screen for it, enable it with adb. This **replaces** the list of
enabled accessibility services, so first check what is there:

    adb shell settings get secure enabled_accessibility_services
    adb shell settings put secure enabled_accessibility_services com.dark.darknama/com.dark.darknama.HomeButtonService
    adb shell settings put secure accessibility_enabled 1

If other services were listed, put them all in the `put` command, separated by `:`.

## 3. Disable the Google TV launcher (most complete, adb only)
Turn on Developer options and network debugging on the TV, then run `adb connect <TV-IP>`.
**Install DarkNama and confirm it opens before doing this**, and keep adb connected until Home works.

    adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
    adb shell pm disable-user --user 0 com.google.android.tungsten.setupwraith
    adb shell input keyevent KEYCODE_HOME

The second package would otherwise bring the Google launcher back. On plain Android TV the stock
launcher is `com.google.android.tvlauncher`.

To undo:

    adb shell pm enable com.google.android.tungsten.setupwraith
    adb shell pm enable com.google.android.apps.tv.launcherx

A system update can switch the Google launcher back on. Disabling it may also remove some Google TV
features (its suggestions and parts of the quick panel).
