# 6290W Kiosk Switcher
Full ADB access on the Honeywell 9290W keypad (designed for Vista 20p alarm panels). Due to the firmware being signed with the public AOSP signing key, we are able to write a new firmware patch that enabled ADB access via a recovery update. We can then install a kiosk app (Kiosk Satellite is what has been tested so far). This lets the kiosk run while also keeping the honeywell services running in the background (so you can still use it as part of the alarm system, retaining door opening beeps and alarms). 

Switch between [Kiosk Satellite](https://kiosksatellite.com) and the stock Honeywell Home / Resideo 6290W alarm screen with one tap. A floating button follows you between the two apps. After startup, the Switcher waits for Honeywell initialization before opening the dashboard.

Independent project. Tested on one 6290W running firmware `6290W_02.01.030.0001`, Android 7.1.2 (API 25), ARMv7, with a VISTA-20P. The project recorded continued ECP communication, voice announcements and alarm popups on that unit. Other firmware may use different internal Android services. This is not a guarantee of alarm operation. May also work on the TUXEDOW and TUXEDOWC, but untested

![6290W Kiosk Switcher control screen](docs/images/shot1_switcher.png)

## Before installing

The Switcher uses an overlay, observes foreground tasks and changes Honeywell display settings. It disables automatic return to the home screen and the slideshow. Backlight adjustment is optional. The included APK uses a publicly known Android platform test key. Its signature alone cannot establish authorship. Install only from a trusted copy.

The whole project uses just the microsd card and then ADB network control, so no need to remove the keypad from the wall.

## 1. Obtaining ADB Access

Download the file **6290W_adb_patch_v2.zip** from the repo, and place it on a FAT32 micro-sd card that contains just one folder named _dload_, with the zip placed in that folder. Insert the microsd card into the keypad, and a popup should appear asking to install a firmware update. Hit ok, and the keypad should reboot with both USB and network ADB access enabled

The older **6290W_adb_patch.zip** (v1) is left in the repo for history only. It used a 5-argument recovery mount that failed to apply the patch in testing, so a keypad can reboot cleanly without enabling ADB. Do not use v1.

The v2 package uses the 4-argument recovery mount that was confirmed to write `/system` in testing, replaces any pre-existing ADB-related properties in `/system/build.prop`, and also sets the USB configuration explicitly. It has not yet been confirmed on firmware `6290W_02.01.030.0004`; if ADB does not appear, check that the keypad and your computer are on the same subnet with client isolation disabled, then test with `adb connect <keypad-ip>:5555`.

From here on, all commands can be executed remotely over the network.

## 2. Install Kiosk Satellite

Download the latest **armeabi-v7a** APK from the [Kiosk Satellite repo](https://github.com/jxlarrea/kiosk-satellite/releases). Kiosk Satellite is distributed separately by its developer.

Use a terminal with Android Platform Tools installed. Run from this repository's root. Replace the serial placeholder with the intended entry marked `device`. Stop if the firmware differs. Skip installation and initial setup if Kiosk Satellite is already configured.

```bash
adb devices -l
DEVICE='YOUR_ADB_SERIAL'
adb -s "$DEVICE" shell getprop ro.software.version
adb -s "$DEVICE" install ~/Downloads/kiosk-satellite-2026.12.40.armeabi-v7a.apk
adb -s "$DEVICE" shell dpm set-device-owner me.jxl.kiosk_satellite/.KioskAdminReceiver
adb -s "$DEVICE" shell monkey -p me.jxl.kiosk_satellite -c android.intent.category.LAUNCHER 1
```

Setting `dpm set-device-owner` is recommended so Kiosk Satellite's built-in updater can install future app updates silently (the 6290W's stock Android 7.1.2 `PackageInstallerActivity` drops interactive package-session prompts).

Complete the wizard on the keypad and connect to your Home Assistant instance. Choose Native Dashboards because the tested WebView is based on Chrome 52. Skip the optional Android Home role. Grant permissions as needed for the features you use. Confirm the dashboard loads before continuing.

## 3. Install Switcher 1.1.0

Before installing the bundled APK, record the current value with `adb -s "$DEVICE" shell settings get secure install_non_market_apps`. Switcher 1.1.0 enables Android’s **Unknown Sources** setting system-wide on startup. Removing Switcher leaves that setting in place. If it was previously off, restore it after removal with `adb -s "$DEVICE" shell settings put secure install_non_market_apps 0`.

```bash
sha256sum -c SHA256SUMS
adb -s "$DEVICE" install -r artifacts/kiosk-switcher-6290w.apk
adb -s "$DEVICE" shell appops set com.codex.kiosk6290w SYSTEM_ALERT_WINDOW allow
adb -s "$DEVICE" shell am start -n com.codex.kiosk6290w/.SwitchActivity --es target kiosk
```

Tap **Alarm** to open Honeywell, then **Kiosk** to return. Drag the button away from important controls. Long-press it for settings:

- **Boot to Kiosk** defaults to on.
- **Beeps: Honeywell Only** (default) silences Honeywell's system keypad touch beep while Kiosk Satellite is in the foreground—so you only hear Kiosk Satellite's own tap sounds in Kiosk, and Honeywell's keypad beeps when inside the Honeywell Alarm or Settings screens. Switcher leaves the audio stream used for Honeywell voice, chimes and alarms unchanged.
- **Check for Updates** pulls and installs new Switcher releases directly from this GitHub repository without needing ADB.
- **Timezone / HTTPS certificate fix:** On startup, if `persist.sys.timezone` is unset, the Switcher sets `America/New_York` while preserving local wall-clock time so VISTA-20P panel clock sync produces accurate UTC timestamps for TLS certificates. To use a different IANA timezone, run:
  ```bash
  adb -s "$DEVICE" shell am broadcast -a com.codex.kiosk6290w.ACTION_CONTROL --es cmd set_tz --es tz America/Chicago
  ```

## 4. Check operation

Let the dashboard idle beyond two minutes, wake the display and try both directions again. Confirm the stock keypad still shows current panel status. During a planned maintenance window, check startup and have the installer verify voice, entry-delay, alarm and fire indications under the site's approved test procedure. If any check fails, return to stock operation.

## Uninstalling

Long-press the button, turn **Boot to Kiosk** off and tap **Restore Stock Timeouts** before uninstalling. If the button is hidden, open settings with the first command below and complete those steps before proceeding.

```bash
adb -s "$DEVICE" shell am start -n com.codex.kiosk6290w/.MainActivity
```

Return to Honeywell and remove the Switcher.

```bash
adb -s "$DEVICE" shell am start -n com.chandelier.security/.SecurityLauncherActivity
adb -s "$DEVICE" uninstall com.codex.kiosk6290w
```

Compare Honeywell Display & Audio settings with your original values. To also delete Kiosk Satellite and its local configuration, clear Device Owner inside Kiosk Satellite's settings (if enabled) and run `adb -s "$DEVICE" uninstall me.jxl.kiosk_satellite`. App removal leaves existing ADB configuration unchanged.

## Build from source

Use Bash, zip, a JDK supporting Java 8 source, Android SDK Platform 25 and Build Tools 35.0.0. Export `JAVA_HOME`, `ANDROID_SDK_ROOT`, `CERT_PEM` and `KEY_PK8` with paths to the JDK, SDK, signing certificate and corresponding PKCS#8 key. Keep signing material outside the repository. Run `bash apps/kiosk-switcher/build.sh` in a working copy. It overwrites the bundled APK. A different signing identity cannot update the installed release and may lack the signature permission needed for foreground detection.

## License

The 6290W Kiosk Switcher and its documentation are available under the [MIT License](LICENSE). Kiosk Satellite and Honeywell firmware retain their respective licenses.
