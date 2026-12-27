# 6290W Kiosk Switcher

Switch between [Kiosk Satellite](https://kiosksatellite.com) and the stock Honeywell Home / Resideo 6290W alarm screen with one tap. A floating button follows you between the two apps. After startup, the Switcher waits for Honeywell initialization before opening the dashboard.

Independent project. Tested on one 6290W running firmware `6290W_02.01.030.0001`, Android 7.1.2 (API 25), ARMv7, with a VISTA-20P. The project recorded continued ECP communication, voice announcements and alarm popups on that unit. Other firmware may use different internal Android services. This is not a guarantee of alarm operation.

## Before installing

Use an owner-managed test keypad with authorized Android Debug Bridge (ADB) access already configured. This app release contains no firmware or ADB enablement package. Keep another working alarm control available. Leave all Honeywell and Chandelier packages enabled. Record the current return-to-home, slideshow and backlight settings first.

The Switcher uses an overlay, observes foreground tasks and changes Honeywell display settings. It disables automatic return to the home screen and the slideshow. Backlight adjustment is optional. The included APK uses a publicly known Android platform test key. Its signature alone cannot establish authorship. Install only from a trusted copy.

## 1. Install Kiosk Satellite

Download the **armeabi-v7a** APK from the [tested 2026.12.39 release](https://github.com/jxlarrea/kiosk-satellite/releases/tag/2026.12.39). Kiosk Satellite is distributed separately by its developer. The recorded SHA-256 for that APK is `ca4cce1b83147adbe6453178394169cf797be2fe01903901a730f756a3271706`.

Use a Bash terminal with Android Platform Tools installed. Run from this repository's root. Replace the serial placeholder with the intended entry marked `device`. Stop if the firmware differs. Skip installation and initial setup if Kiosk Satellite is already configured.

```bash
adb devices -l
DEVICE='YOUR_ADB_SERIAL'
adb -s "$DEVICE" shell getprop ro.software.version
adb -s "$DEVICE" install ~/Downloads/kiosk-satellite-2026.12.39.armeabi-v7a.apk
adb -s "$DEVICE" shell monkey -p me.jxl.kiosk_satellite -c android.intent.category.LAUNCHER 1
```

Complete the wizard on the keypad and connect to your Home Assistant instance. Choose Native Dashboards because the tested WebView is based on Chrome 52. Skip the optional Android Home role. Grant permissions as needed for the features you use. Confirm the dashboard loads before continuing.

## 2. Install Switcher 1.0.1

Check the bundled APK against [SHA256SUMS](SHA256SUMS). Stop on a mismatch.

```bash
sha256sum -c SHA256SUMS
adb -s "$DEVICE" install artifacts/kiosk-switcher-6290w.apk
adb -s "$DEVICE" shell appops set com.codex.kiosk6290w SYSTEM_ALERT_WINDOW allow
adb -s "$DEVICE" shell am start -n com.codex.kiosk6290w/.SwitchActivity --es target kiosk
```

Tap **Alarm** to open Honeywell, then **Kiosk** to return. Drag the button away from important controls. Long-press it for settings. **Boot to Kiosk** defaults to on.

## 3. Check operation

Let the dashboard idle beyond two minutes, wake the display and try both directions again. Confirm the stock keypad still shows current panel status. During a planned maintenance window, check startup and have the installer verify voice, entry-delay, alarm and fire indications under the site's approved test procedure. If any check fails, return to stock operation.

## Remove the apps

Long-press the button, turn **Boot to Kiosk** off and tap **Restore Stock Timeouts** before uninstalling. If the button is hidden, open settings with the first command below and complete those steps before proceeding.

```bash
adb -s "$DEVICE" shell am start -n com.codex.kiosk6290w/.MainActivity
```

Return to Honeywell and remove the Switcher.

```bash
adb -s "$DEVICE" shell am start -n com.chandelier.security/.SecurityLauncherActivity
adb -s "$DEVICE" uninstall com.codex.kiosk6290w
```

Compare Honeywell Display & Audio settings with your original values. To also delete Kiosk Satellite and its local configuration, run `adb -s "$DEVICE" uninstall me.jxl.kiosk_satellite`. App removal leaves existing ADB configuration unchanged.

## Build from source

Use Bash, zip, a JDK supporting Java 8 source, Android SDK Platform 25 and Build Tools 35.0.0. Export `JAVA_HOME`, `ANDROID_SDK_ROOT`, `CERT_PEM` and `KEY_PK8` with paths to the JDK, SDK, signing certificate and corresponding PKCS#8 key. Keep signing material outside the repository. Run `bash apps/kiosk-switcher/build.sh` in a working copy. It overwrites the bundled APK. A different signing identity cannot update the installed release and may lack the signature permission needed for foreground detection.

## License

The 6290W Kiosk Switcher and its documentation are available under the [MIT License](LICENSE). Kiosk Satellite and Honeywell firmware retain their respective licenses.
