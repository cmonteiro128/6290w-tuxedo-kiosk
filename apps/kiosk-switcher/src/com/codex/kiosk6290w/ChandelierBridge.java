package com.codex.kiosk6290w;

import android.app.ActivityManager;
import android.app.AlarmManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.IBinder;
import android.os.Parcel;
import android.provider.Settings;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.List;
import java.util.TimeZone;

/**
 * Direct Binder bridge to Honeywell/Chandelier system_server services
 * ("keypadmanager" and "displayaudiomanagerservice") verified against
 * 6290W_02.01.030.0001 chandelier-service.odex, plus per-app touch-sound
 * isolation, timezone/TLS clock sanity, and app-switching helpers.
 */
public final class ChandelierBridge {
    public static final String TAG = "Kiosk6290W";

    public static final String PREFS_NAME = "kiosk_switcher_prefs";
    public static final String KEY_BOOT_TO_KIOSK = "boot_to_kiosk";
    public static final String KEY_OVERLAY_MODE = "overlay_mode"; // "pill", "mini", "hidden"
    public static final String KEY_TOUCH_SOUND_MODE = "touch_sound_mode"; // "honeywell_only", "always_off", "always_on"
    public static final String KEY_DEFAULT_TIMEZONE = "default_timezone";
    public static final String KEY_POS_X = "pos_x";
    public static final String KEY_POS_Y = "pos_y";
    public static final String KEY_ORIG_HP_TIMEOUT = "orig_hp_timeout";
    public static final String KEY_ORIG_AUTO_SLIDE = "orig_auto_slide";
    public static final String KEY_ORIG_BACKLIGHT = "orig_backlight";
    public static final String KEY_REOPEN_UI_AFTER_UPDATE = "reopen_ui_after_update";
    public static final String KEY_LAST_UPDATED_VERSION = "last_updated_version";
    public static final String KEY_LAST_UPDATE_ERROR = "last_update_error";

    public static final String TOUCH_MODE_HONEYWELL_ONLY = "honeywell_only";
    public static final String TOUCH_MODE_ALWAYS_OFF = "always_off";
    public static final String TOUCH_MODE_ALWAYS_ON = "always_on";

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

    /**
     * Ensures persist.sys.timezone is set so DalClockUtil's VISTA-20P local wall-clock
     * sync produces accurate UTC Unix timestamps (preventing TLS certificate "not yet valid"
     * errors when GitHub/Let's Encrypt rotates leaf certificates), and enables
     * install_non_market_apps for smoother package updates.
     */
    public static void ensurePlatformSanity(Context ctx) {
        try {
            ContentResolver cr = ctx.getContentResolver();
            if (Settings.Secure.getInt(cr, Settings.Secure.INSTALL_NON_MARKET_APPS, 0) == 0) {
                Settings.Secure.putInt(cr, Settings.Secure.INSTALL_NON_MARKET_APPS, 1);
            }
        } catch (Throwable t) {
            Log.w(TAG, "Could not set install_non_market_apps: " + t);
        }

        try {
            String curTz = getSystemProperty("persist.sys.timezone", "").trim();
            String desiredTz = prefs(ctx).getString(KEY_DEFAULT_TIMEZONE, "America/New_York");
            if (curTz.isEmpty() && desiredTz != null && !desiredTz.isEmpty()) {
                applyTimezonePreservingLocalWallClock(ctx, desiredTz);
            }
        } catch (Throwable t) {
            Log.w(TAG, "Timezone sanity check failed: " + t);
        }
    }

    public static void applyTimezonePreservingLocalWallClock(Context ctx, String tzId) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            long oldNow = System.currentTimeMillis();
            int oldOffset = TimeZone.getDefault().getOffset(oldNow);
            TimeZone targetTz = TimeZone.getTimeZone(tzId);
            am.setTimeZone(tzId);
            int newOffset = targetTz.getOffset(oldNow);
            // DalClockUtil wrote local panel time under the old timezone offset; shift UTC epoch
            // by (oldOffset - newOffset) so local displayed wall-clock time stays unchanged
            // while UTC advances to true UTC immediately (even before the next ECP time sync).
            long adjustedUtc = oldNow + (oldOffset - newOffset);
            if (oldOffset != newOffset && adjustedUtc > 1700000000000L) {
                am.setTime(adjustedUtc);
            }
            prefs(ctx).edit().putString(KEY_DEFAULT_TIMEZONE, tzId).apply();
            Log.i(TAG, "Applied timezone " + tzId + " (shifted UTC by " + ((oldOffset - newOffset) / 60000) + " min)");
        } catch (Throwable t) {
            Log.w(TAG, "Failed to apply timezone " + tzId + ": " + t);
        }
    }

    /**
     * Controls Android's system touch-click sound (/system/media/audio/ui/Effect_Tick.ogg,
     * which Honeywell replaced with the keypad beep).
     *
     * In "honeywell_only" mode (default):
     * - Enabled (1) + loaded whenever a Honeywell/Chandelier package is in front (preserving
     *   Honeywell keypad beeps and AudioService's onkeyChange alarm-silence hook).
     * - Disabled (0) + unloaded whenever Kiosk Satellite (or Switcher) is in front, so
     *   Kiosk Satellite only plays its own Native Dashboard/At-a-Glance tap sounds on
     *   STREAM_MUSIC without Honeywell's keypad beep layered on top.
     */
    public static boolean isHoneywellPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        return pkg.startsWith("com.chandelier.") || pkg.startsWith("com.android.chandelier.");
    }

    public static void applyTouchSoundForForeground(Context ctx, String foregroundPkg) {
        String mode = prefs(ctx).getString(KEY_TOUCH_SOUND_MODE, TOUCH_MODE_HONEYWELL_ONLY);
        final boolean wantSystemTouchBeep;
        if (TOUCH_MODE_ALWAYS_ON.equals(mode)) {
            wantSystemTouchBeep = true;
        } else if (TOUCH_MODE_ALWAYS_OFF.equals(mode)) {
            wantSystemTouchBeep = false;
        } else {
            wantSystemTouchBeep = isHoneywellPackage(foregroundPkg);
        }
        setSystemTouchEffectsEnabled(ctx, wantSystemTouchBeep);
    }

    public static void setSystemTouchEffectsEnabled(Context ctx, boolean enabled) {
        try {
            ContentResolver cr = ctx.getContentResolver();
            int target = enabled ? 1 : 0;
            int cur = Settings.System.getInt(cr, Settings.System.SOUND_EFFECTS_ENABLED, 1);
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (cur != target) {
                Settings.System.putInt(cr, Settings.System.SOUND_EFFECTS_ENABLED, target);
                if (am != null) {
                    if (enabled) {
                        am.loadSoundEffects();
                    } else {
                        am.unloadSoundEffects();
                    }
                }
                Log.i(TAG, "System Honeywell touch beep -> " + (enabled ? "ENABLED" : "MUTED"));
            } else if (!enabled && am != null) {
                // Ensure SoundPool stays unloaded if something reloaded it while in Kiosk
                am.unloadSoundEffects();
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to toggle SOUND_EFFECTS_ENABLED: " + t);
        }
    }

    public static String cycleTouchSoundMode(Context ctx, String currentTopPkg) {
        SharedPreferences sp = prefs(ctx);
        String cur = sp.getString(KEY_TOUCH_SOUND_MODE, TOUCH_MODE_HONEYWELL_ONLY);
        String next;
        if (TOUCH_MODE_HONEYWELL_ONLY.equals(cur)) {
            next = TOUCH_MODE_ALWAYS_OFF;
        } else if (TOUCH_MODE_ALWAYS_OFF.equals(cur)) {
            next = TOUCH_MODE_ALWAYS_ON;
        } else {
            next = TOUCH_MODE_HONEYWELL_ONLY;
        }
        sp.edit().putString(KEY_TOUCH_SOUND_MODE, next).apply();
        applyTouchSoundForForeground(ctx, currentTopPkg);
        return next;
    }

    public static String formatTouchSoundMode(String mode) {
        if (TOUCH_MODE_ALWAYS_OFF.equals(mode)) return "Always Off";
        if (TOUCH_MODE_ALWAYS_ON.equals(mode)) return "Always On";
        return "Honeywell Only";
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
        setSystemTouchEffectsEnabled(ctx, true);
    }

    public static String readStatusSummary(Context ctx) {
        StringBuilder sb = new StringBuilder();
        String tz = getSystemProperty("persist.sys.timezone", "");
        sb.append("ECP init: ").append(isChandelierInitComplete())
          .append("  |  ECP FW: ").append(getSystemProperty("hw.ecp.fw_version", "unknown"))
          .append("  |  TZ: ").append(tz.isEmpty() ? "unset (GMT)" : tz).append("\n");
        try {
            int ecpAddr = transactGetInt(SVC_KEYPAD, DESC_KEYPAD, TX_GET_ECP_ADDR);
            int hp = getHpTimeout();
            int bl = getBacklightTimeout();
            int sl = getAutoSlideTimeout();
            int sfx = Settings.System.getInt(ctx.getContentResolver(), Settings.System.SOUND_EFFECTS_ENABLED, 1);
            String touchMode = formatTouchSoundMode(
                    prefs(ctx).getString(KEY_TOUCH_SOUND_MODE, TOUCH_MODE_HONEYWELL_ONLY));
            sb.append("ECP Addr: ").append(ecpAddr)
              .append("  |  HpTimeOut: ").append(hp == 0 ? "0 (Kiosk stays active)" : (hp + " ms"))
              .append("  |  Auto-Slideshow: ").append(sl == 0 ? "Off" : (sl + " ms"))
              .append("\nBacklight Sleep: ")
              .append(bl == 0 ? "0 (Always On)" : (bl / 1000 + "s"))
              .append("  |  Honeywell Touch Beep: ").append(touchMode)
              .append(" (active=").append(sfx == 1 ? "on" : "muted").append(")");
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
            applyTouchSoundForForeground(ctx, PKG_KIOSK);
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
            applyTouchSoundForForeground(ctx, PKG_SECURITY);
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
            applyTouchSoundForForeground(ctx, PKG_CHANDELIER_SETTINGS);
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
