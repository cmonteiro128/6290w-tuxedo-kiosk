package com.codex.kiosk6290w;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Direct Binder bridge to Honeywell/Chandelier system_server services
 * ("keypadmanager" and "displayaudiomanagerservice") verified against
 * 6290W_02.01.030.0001 chandelier-service.odex, plus app-switching helpers.
 */
public final class ChandelierBridge {
    public static final String TAG = "Kiosk6290W";

    public static final String PREFS_NAME = "kiosk_switcher_prefs";
    public static final String KEY_BOOT_TO_KIOSK = "boot_to_kiosk";
    public static final String KEY_OVERLAY_MODE = "overlay_mode"; // "pill", "mini", "hidden"
    public static final String KEY_POS_X = "pos_x";
    public static final String KEY_POS_Y = "pos_y";
    public static final String KEY_ORIG_HP_TIMEOUT = "orig_hp_timeout";
    public static final String KEY_ORIG_AUTO_SLIDE = "orig_auto_slide";
    public static final String KEY_ORIG_BACKLIGHT = "orig_backlight";

    public static final String PKG_KIOSK = "me.jxl.kiosk_satellite";
    public static final String CLS_KIOSK_MAIN = "me.jxl.kiosk_satellite.MainActivity";

    public static final String PKG_SECURITY = "com.chandelier.security";
    public static final String CLS_SECURITY_LAUNCHER = "com.chandelier.security.SecurityLauncherActivity";

    public static final String PKG_CHANDELIER_SETTINGS = "com.chandelier.settings";
    public static final String CLS_CHANDELIER_SETTINGS = "com.chandelier.settings.home.BaseSettings";

    // Verified 6290W_02.01.030.0001 Binder descriptors & transaction codes
    private static final String SVC_KEYPAD = "keypadmanager";
    private static final String DESC_KEYPAD = "com.chandelier.keypadmanager.IKeypadManager";
    private static final int TX_GET_ECP_ADDR = 4;
    private static final int TX_GET_BACKLIGHT_TIMEOUT = 16;
    private static final int TX_SET_BACKLIGHT_TIMEOUT = 17;
    private static final int TX_GET_HP_TIMEOUT = 20;
    private static final int TX_SET_HP_TIMEOUT = 21;
    private static final int TX_GET_AUTO_SLIDE = 26;
    private static final int TX_SET_AUTO_SLIDE = 27;
    private static final int TX_SET_LPM_AUTO_SCR_SVR = 193;
    private static final int TX_SET_LPM_SWITCH_TO_HOME = 195;

    private static final String SVC_DISPLAY_AUDIO = "displayaudiomanagerservice";
    private static final String DESC_DISPLAY_AUDIO = "com.chandelier.displayaudiomanager.IDisplayAudioManager";
    private static final int TX_BACKLIGHT_TIME_CHANGE = 2;
    private static final int TX_TO_HOME_TIME_CHANGE = 3;
    private static final int TX_AUDIO_SLIDE_TIME_CHANGE = 4;

    private ChandelierBridge() {}

    public static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isChandelierInitComplete() {
        return "true".equalsIgnoreCase(getSystemProperty("sys.chandelier.init.cp", "false"));
    }

    public static String getSystemProperty(String key, String def) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getMethod("get", String.class, String.class);
            Object val = get.invoke(null, key, def);
            return val != null ? val.toString() : def;
        } catch (Throwable t) {
            return def;
        }
    }

    private static IBinder getServiceBinder(String name) throws Exception {
        Class<?> sm = Class.forName("android.os.ServiceManager");
        Method getService = sm.getMethod("getService", String.class);
        IBinder b = (IBinder) getService.invoke(null, name);
        if (b == null) {
            throw new IllegalStateException("Service not found: " + name);
        }
        return b;
    }

    private static int transactGetInt(String service, String descriptor, int code) throws Exception {
        IBinder binder = getServiceBinder(service);
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(descriptor);
            binder.transact(code, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static void transactSetInt(String service, String descriptor, int code, int value) throws Exception {
        IBinder binder = getServiceBinder(service);
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(descriptor);
            data.writeInt(value);
            binder.transact(code, data, reply, 0);
            reply.readException();
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static void transactVoid(String service, String descriptor, int code) throws Exception {
        IBinder binder = getServiceBinder(service);
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(descriptor);
            binder.transact(code, data, reply, 0);
            reply.readException();
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    public static int getHpTimeout() throws Exception {
        return transactGetInt(SVC_KEYPAD, DESC_KEYPAD, TX_GET_HP_TIMEOUT);
    }

    public static int getBacklightTimeout() throws Exception {
        return transactGetInt(SVC_KEYPAD, DESC_KEYPAD, TX_GET_BACKLIGHT_TIMEOUT);
    }

    public static int getAutoSlideTimeout() throws Exception {
        return transactGetInt(SVC_KEYPAD, DESC_KEYPAD, TX_GET_AUTO_SLIDE);
    }

    public static void setBacklightAlwaysOn(Context ctx, boolean alwaysOn) {
        SharedPreferences sp = prefs(ctx);
        try {
            int cur = getBacklightTimeout();
            if (alwaysOn) {
                if (cur > 0 && !sp.contains(KEY_ORIG_BACKLIGHT)) {
                    sp.edit().putInt(KEY_ORIG_BACKLIGHT, cur).apply();
                }
                transactSetInt(SVC_KEYPAD, DESC_KEYPAD, TX_SET_BACKLIGHT_TIMEOUT, 0);
                transactVoid(SVC_DISPLAY_AUDIO, DESC_DISPLAY_AUDIO, TX_BACKLIGHT_TIME_CHANGE);
                Log.i(TAG, "Set Honeywell backlight timeout to 0 (Always On / Kiosk managed)");
            } else {
                int restore = sp.getInt(KEY_ORIG_BACKLIGHT, 120000);
                if (restore <= 0) restore = 120000;
                transactSetInt(SVC_KEYPAD, DESC_KEYPAD, TX_SET_BACKLIGHT_TIMEOUT, restore);
                transactVoid(SVC_DISPLAY_AUDIO, DESC_DISPLAY_AUDIO, TX_BACKLIGHT_TIME_CHANGE);
                Log.i(TAG, "Restored Honeywell backlight timeout to " + restore + " ms");
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to set backlight timeout: " + t);
        }
    }

    /**
     * Disables Honeywell's idle "return to SecurityLauncherActivity" timer (HpTimeOut)
     * and auto-slideshow hijack while preserving original values so they can be restored.
     */
    public static void ensureKioskFriendlyTimeouts(Context ctx) {
        SharedPreferences sp = prefs(ctx);
        try {
            int curHp = getHpTimeout();
            if (curHp > 0) {
                if (!sp.contains(KEY_ORIG_HP_TIMEOUT)) {
                    sp.edit().putInt(KEY_ORIG_HP_TIMEOUT, curHp).apply();
                }
                transactSetInt(SVC_KEYPAD, DESC_KEYPAD, TX_SET_HP_TIMEOUT, 0);
                try {
                    transactSetInt(SVC_KEYPAD, DESC_KEYPAD, TX_SET_LPM_SWITCH_TO_HOME, 0);
                } catch (Throwable ignored) {}
                transactVoid(SVC_DISPLAY_AUDIO, DESC_DISPLAY_AUDIO, TX_TO_HOME_TIME_CHANGE);
                Log.i(TAG, "Disabled Chandelier HpTimeOut (was " + curHp + " ms)");
            }

            int curSlide = getAutoSlideTimeout();
            if (curSlide > 0) {
                if (!sp.contains(KEY_ORIG_AUTO_SLIDE)) {
                    sp.edit().putInt(KEY_ORIG_AUTO_SLIDE, curSlide).apply();
                }
                transactSetInt(SVC_KEYPAD, DESC_KEYPAD, TX_SET_AUTO_SLIDE, 0);
                try {
                    transactSetInt(SVC_KEYPAD, DESC_KEYPAD, TX_SET_LPM_AUTO_SCR_SVR, 0);
                } catch (Throwable ignored) {}
                transactVoid(SVC_DISPLAY_AUDIO, DESC_DISPLAY_AUDIO, TX_AUDIO_SLIDE_TIME_CHANGE);
                Log.i(TAG, "Disabled Chandelier AutoSlideShow (was " + curSlide + " ms)");
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to update Chandelier timeouts: " + t);
        }
    }

    public static void restoreStockTimeouts(Context ctx) {
        SharedPreferences sp = prefs(ctx);
        int origHp = sp.getInt(KEY_ORIG_HP_TIMEOUT, 120000);
        int origSlide = sp.getInt(KEY_ORIG_AUTO_SLIDE, 0);
        try {
            transactSetInt(SVC_KEYPAD, DESC_KEYPAD, TX_SET_HP_TIMEOUT, origHp);
            transactVoid(SVC_DISPLAY_AUDIO, DESC_DISPLAY_AUDIO, TX_TO_HOME_TIME_CHANGE);

            transactSetInt(SVC_KEYPAD, DESC_KEYPAD, TX_SET_AUTO_SLIDE, origSlide);
            transactVoid(SVC_DISPLAY_AUDIO, DESC_DISPLAY_AUDIO, TX_AUDIO_SLIDE_TIME_CHANGE);
            Log.i(TAG, "Restored stock Chandelier timeouts: HpTimeOut=" + origHp + ", AutoSlide=" + origSlide);
        } catch (Throwable t) {
            Log.w(TAG, "Failed to restore Chandelier timeouts: " + t);
        }
    }

    public static String readStatusSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("ECP init complete: ").append(isChandelierInitComplete())
          .append("   |   ECP FW: ").append(getSystemProperty("hw.ecp.fw_version", "unknown")).append("\n");
        try {
            int ecpAddr = transactGetInt(SVC_KEYPAD, DESC_KEYPAD, TX_GET_ECP_ADDR);
            int hp = getHpTimeout();
            int bl = getBacklightTimeout();
            int sl = getAutoSlideTimeout();
            sb.append("ECP Bus Address: ").append(ecpAddr)
              .append("   |   Return-to-Honeywell Timer (HpTimeOut): ")
              .append(hp == 0 ? "0 (Disabled — Kiosk stays active)" : (hp + " ms"))
              .append("\nHoneywell Backlight Sleep: ")
              .append(bl == 0 ? "0 (Always On / Kiosk Managed)" : (bl / 1000 + "s (" + bl + " ms)"))
              .append("   |   Auto-Slideshow: ").append(sl == 0 ? "Off" : (sl + " ms"));
        } catch (Throwable t) {
            sb.append("KeypadManager Binder error: ").append(t.getMessage());
        }
        return sb.toString();
    }

    public static ComponentName getTopActivity(Context ctx) {
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return null;
            @SuppressWarnings("deprecation")
            List<ActivityManager.RunningTaskInfo> tasks = am.getRunningTasks(1);
            if (tasks != null && !tasks.isEmpty()) {
                return tasks.get(0).topActivity;
            }
        } catch (Throwable t) {
            Log.w(TAG, "getTopActivity failed: " + t);
        }
        return null;
    }

    public static boolean isCriticalAlarmPopupTop(ComponentName top) {
        if (top == null) return false;
        String cls = top.getClassName();
        if (cls == null) return false;
        return cls.contains("AlarmPopupActivity")
                || cls.contains("ChandelierEmergencyActivity");
    }

    public static boolean launchKiosk(Context ctx) {
        try {
            // Construct explicit component intent WITHOUT FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            // and WITH FLAG_ACTIVITY_CLEAR_TOP | FLAG_ACTIVITY_SINGLE_TOP so any system
            // Settings / chooser sub-activity pushed onto Kiosk Satellite's task is popped
            // cleanly without restarting MainActivity's Flutter engine.
            Intent launch = new Intent(Intent.ACTION_MAIN);
            launch.addCategory(Intent.CATEGORY_LAUNCHER);
            launch.setClassName(PKG_KIOSK, CLS_KIOSK_MAIN);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            ctx.startActivity(launch);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "Failed to launch Kiosk Satellite: " + t);
            return false;
        }
    }

    public static boolean launchHoneywellSecurity(Context ctx) {
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_HOME);
            intent.addCategory("android.intent.category.security.home");
            intent.setClassName(PKG_SECURITY, CLS_SECURITY_LAUNCHER);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            ctx.startActivity(intent);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "Failed to launch Honeywell Security: " + t);
            return false;
        }
    }

    public static boolean launchHoneywellSettings(Context ctx) {
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.setClassName(PKG_CHANDELIER_SETTINGS, CLS_CHANDELIER_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "Failed to launch Honeywell Settings: " + t);
            return false;
        }
    }

    public static void toggleForegroundApp(Context ctx) {
        ComponentName top = getTopActivity(ctx);
        String pkg = top != null ? top.getPackageName() : "";
        if (PKG_KIOSK.equals(pkg)) {
            launchHoneywellSecurity(ctx);
        } else {
            launchKiosk(ctx);
        }
    }
}
