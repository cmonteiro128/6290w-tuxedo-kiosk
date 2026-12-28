package com.codex.kiosk6290w;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * Persistent lightweight service that:
 * 1. Keeps Honeywell's HpTimeOut disabled so Kiosk Satellite isn't hijacked after 2 minutes.
 * 2. Isolates Honeywell's touch beep so it only sounds inside Honeywell apps (not Kiosk Satellite).
 * 3. Launches Kiosk Satellite automatically at boot once Honeywell ECP init (chandelier.init.cp) completes.
 * 4. Renders a compact, draggable 1-tap floating toggle pill ("🛡 Alarm" <-> "⬅ Kiosk").
 */
public class SwitcherService extends Service {
    private static final int NOTIF_ID = 6290;
    private static final int SCREEN_W = 1024;
    private static final int SCREEN_H = 600;
    private static final long POLL_INTERVAL_MS = 750L;
    private static final long IDLE_FADE_MS = 4000L;
    private static final long LONG_PRESS_MS = 1100L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private PowerManager pm;
    private TextView pillView;
    private WindowManager.LayoutParams pillParams;
    private String lastTopPkg = "";
    private boolean bootLaunchDone = false;
    private int bootPollAttempts = 0;

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String act = intent.getAction();
            if (Intent.ACTION_SCREEN_ON.equals(act)) {
                scheduleTopPoll(100L);
            } else if (Intent.ACTION_SCREEN_OFF.equals(act)) {
                handler.removeCallbacks(topPollRunnable);
            } else if ("chandelier.init.cp".equals(act)) {
                onChandelierInitCompleted();
            }
        }
    };

    private final Runnable fadeRunnable = new Runnable() {
        @Override
        public void run() {
            if (pillView != null && ChandelierBridge.PKG_KIOSK.equals(lastTopPkg)) {
                pillView.setAlpha(0.42f);
            }
        }
    };

    private final Runnable topPollRunnable = new Runnable() {
        @Override
        public void run() {
            if (pm != null && !pm.isInteractive()) {
                return;
            }
            updatePillForForeground(false);
            handler.postDelayed(this, POLL_INTERVAL_MS);
        }
    };

    private final Runnable bootWaitRunnable = new Runnable() {
        @Override
        public void run() {
            if (bootLaunchDone) return;
            bootPollAttempts++;
            if (ChandelierBridge.isChandelierInitComplete() || bootPollAttempts >= 20) {
                performBootKioskLaunch("boot_poll_" + bootPollAttempts);
            } else {
                handler.postDelayed(this, 1000L);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        pm = (PowerManager) getSystemService(POWER_SERVICE);

        startInForeground();
        ChandelierBridge.ensurePlatformSanity(this);
        ChandelierBridge.ensureKioskFriendlyTimeouts(this);

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction("chandelier.init.cp");
        registerReceiver(screenReceiver, filter);

        rebuildOverlay();
        scheduleTopPoll(150L);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        ChandelierBridge.ensurePlatformSanity(this);
        ChandelierBridge.ensureKioskFriendlyTimeouts(this);
        String reason = intent != null ? intent.getStringExtra("reason") : null;
        Log.i(ChandelierBridge.TAG, "SwitcherService onStartCommand reason=" + reason);

        if ("boot".equals(reason)) {
            bootLaunchDone = false;
            bootPollAttempts = 0;
            handler.removeCallbacks(bootWaitRunnable);
            new Thread(new Runnable() {
                @Override
                public void run() {
                    GithubUpdater.maybeSyncClockIfPre2025(SwitcherService.this);
                }
            }, "ks6290w-clock").start();

            if (ChandelierBridge.isChandelierInitComplete()) {
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        performBootKioskLaunch("boot_already_init");
                    }
                }, 800L);
            } else {
                handler.postDelayed(bootWaitRunnable, 1000L);
            }
        } else if ("chandelier_init_cp".equals(reason)) {
            onChandelierInitCompleted();
        } else if ("control".equals(reason)) {
            handleControlCommand(
                    intent.getStringExtra("cmd"),
                    intent.getStringExtra("tz"));
        } else if ("ui_refresh".equals(reason)) {
            rebuildOverlay();
            updatePillForForeground(true);
        }

        scheduleTopPoll(200L);
        return START_STICKY;
    }

    private void onChandelierInitCompleted() {
        ChandelierBridge.ensurePlatformSanity(this);
        ChandelierBridge.ensureKioskFriendlyTimeouts(this);
        if (!bootLaunchDone) {
            handler.removeCallbacks(bootWaitRunnable);
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    performBootKioskLaunch("chandelier_init_cp");
                }
            }, 900L);
        }
    }

    private void performBootKioskLaunch(String trigger) {
        if (bootLaunchDone) return;
        bootLaunchDone = true;
        boolean enabled = ChandelierBridge.prefs(this).getBoolean(ChandelierBridge.KEY_BOOT_TO_KIOSK, true);
        if (!enabled) {
            Log.i(ChandelierBridge.TAG, "Boot-to-Kiosk disabled in prefs; staying on stock screen");
            return;
        }
        ComponentName top = ChandelierBridge.getTopActivity(this);
        if (ChandelierBridge.isCriticalAlarmPopupTop(top)) {
            Log.w(ChandelierBridge.TAG, "Critical alarm popup active at boot; not covering with Kiosk");
            return;
        }
        Log.i(ChandelierBridge.TAG, "Launching Kiosk Satellite at boot (trigger=" + trigger + ")");
        ChandelierBridge.launchKiosk(this);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                updatePillForForeground(true);
            }
        }, 1200L);
    }

    private void handleControlCommand(String cmd, String tz) {
        if (cmd == null) return;
        SharedPreferences.Editor ed = ChandelierBridge.prefs(this).edit();
        if ("show_pill".equals(cmd) || "pill".equals(cmd)) {
            ed.putString(ChandelierBridge.KEY_OVERLAY_MODE, "pill").apply();
            rebuildOverlay();
        } else if ("mini_pill".equals(cmd) || "mini".equals(cmd)) {
            ed.putString(ChandelierBridge.KEY_OVERLAY_MODE, "mini").apply();
            rebuildOverlay();
        } else if ("hide_pill".equals(cmd) || "hidden".equals(cmd)) {
            ed.putString(ChandelierBridge.KEY_OVERLAY_MODE, "hidden").apply();
            rebuildOverlay();
        } else if ("reset_pos".equals(cmd)) {
            ed.remove(ChandelierBridge.KEY_POS_X).remove(ChandelierBridge.KEY_POS_Y).apply();
            rebuildOverlay();
        } else if ("restore_timeouts".equals(cmd)) {
            ChandelierBridge.restoreStockTimeouts(this);
        } else if ("apply_timeouts".equals(cmd)) {
            ChandelierBridge.ensureKioskFriendlyTimeouts(this);
        } else if ("touch_honeywell_only".equals(cmd)) {
            ed.putString(ChandelierBridge.KEY_TOUCH_SOUND_MODE, ChandelierBridge.TOUCH_MODE_HONEYWELL_ONLY).apply();
            updatePillForForeground(true);
        } else if ("touch_off".equals(cmd)) {
            ed.putString(ChandelierBridge.KEY_TOUCH_SOUND_MODE, ChandelierBridge.TOUCH_MODE_ALWAYS_OFF).apply();
            updatePillForForeground(true);
        } else if ("touch_on".equals(cmd)) {
            ed.putString(ChandelierBridge.KEY_TOUCH_SOUND_MODE, ChandelierBridge.TOUCH_MODE_ALWAYS_ON).apply();
            updatePillForForeground(true);
        } else if ("set_tz".equals(cmd) && tz != null && !tz.isEmpty()) {
            ChandelierBridge.applyTimezonePreservingLocalWallClock(this, tz);
        }
    }

    @SuppressWarnings("deprecation")
    private void startInForeground() {
        Intent openUi = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, openUi, PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notif = new Notification.Builder(this)
                .setContentTitle("6290W Kiosk Switcher")
                .setContentText("Tap to configure Kiosk / Honeywell switcher")
                .setSmallIcon(android.R.drawable.ic_menu_rotate)
                .setPriority(Notification.PRIORITY_MIN)
                .setOngoing(true)
                .setContentIntent(pi)
                .build();
        startForeground(NOTIF_ID, notif);
    }

    private void scheduleTopPoll(long delayMs) {
        handler.removeCallbacks(topPollRunnable);
        handler.postDelayed(topPollRunnable, delayMs);
    }

    private void removeOverlay() {
        handler.removeCallbacks(fadeRunnable);
        if (pillView != null && wm != null) {
            try {
                wm.removeView(pillView);
            } catch (Throwable ignored) {}
        }
        pillView = null;
    }

    private void rebuildOverlay() {
        removeOverlay();
        SharedPreferences sp = ChandelierBridge.prefs(this);
        String mode = sp.getString(ChandelierBridge.KEY_OVERLAY_MODE, "pill");
        if ("hidden".equals(mode)) {
            Log.i(ChandelierBridge.TAG, "Overlay hidden by preference");
            return;
        }

        final boolean isMini = "mini".equals(mode);
        TextView tv = new TextView(this);
        tv.setSoundEffectsEnabled(false);
        tv.setGravity(Gravity.CENTER);
        tv.setTextColor(Color.WHITE);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, isMini ? 14f : 15f);
        if (isMini) {
            tv.setPadding(12, 10, 12, 10);
        } else {
            tv.setPadding(18, 10, 18, 10);
        }

        int defaultX = SCREEN_W - (isMini ? 48 : 110);
        int defaultY = 52; // Top-right corner just below 42px StatusBar
        int savedX = sp.getInt(ChandelierBridge.KEY_POS_X, defaultX);
        int savedY = sp.getInt(ChandelierBridge.KEY_POS_Y, defaultY);

        @SuppressWarnings("deprecation")
        int windowType = WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = clamp(savedX, 0, SCREEN_W - 44);
        lp.y = clamp(savedY, 44, SCREEN_H - 44);

        attachTouchHandler(tv, lp);

        pillView = tv;
        pillParams = lp;
        lastTopPkg = "";
        updatePillForForeground(true);

        try {
            wm.addView(pillView, pillParams);
        } catch (Throwable t) {
            Log.e(ChandelierBridge.TAG, "Failed to add overlay view: " + t);
            pillView = null;
        }
    }

    private void attachTouchHandler(final TextView view, final WindowManager.LayoutParams lp) {
        view.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchStartX, touchStartY;
            private boolean dragged;
            private boolean longPressFired;

            private final Runnable longPressTask = new Runnable() {
                @Override
                public void run() {
                    if (!dragged) {
                        longPressFired = true;
                        Intent ui = new Intent(SwitcherService.this, MainActivity.class);
                        ui.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(ui);
                    }
                }
            };

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        handler.removeCallbacks(fadeRunnable);
                        view.setAlpha(0.96f);
                        startX = lp.x;
                        startY = lp.y;
                        touchStartX = event.getRawX();
                        touchStartY = event.getRawY();
                        dragged = false;
                        longPressFired = false;
                        handler.postDelayed(longPressTask, LONG_PRESS_MS);
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - touchStartX);
                        int dy = Math.round(event.getRawY() - touchStartY);
                        if (!dragged && (Math.abs(dx) > 10 || Math.abs(dy) > 10)) {
                            dragged = true;
                            handler.removeCallbacks(longPressTask);
                        }
                        if (dragged && wm != null && pillView != null) {
                            int maxW = Math.max(44, SCREEN_W - Math.max(view.getWidth(), 48));
                            int maxH = Math.max(46, SCREEN_H - Math.max(view.getHeight(), 40));
                            lp.x = clamp(startX + dx, 0, maxW);
                            lp.y = clamp(startY + dy, 42, maxH);
                            try {
                                wm.updateViewLayout(pillView, lp);
                            } catch (Throwable ignored) {}
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(longPressTask);
                        if (dragged) {
                            int viewW = Math.max(view.getWidth(), 60);
                            if (lp.x < 60) {
                                lp.x = 0;
                            } else if (lp.x + viewW > SCREEN_W - 60) {
                                lp.x = SCREEN_W - viewW;
                            }
                            try {
                                wm.updateViewLayout(pillView, lp);
                            } catch (Throwable ignored) {}
                            ChandelierBridge.prefs(SwitcherService.this).edit()
                                    .putInt(ChandelierBridge.KEY_POS_X, lp.x)
                                    .putInt(ChandelierBridge.KEY_POS_Y, lp.y)
                                    .apply();
                            scheduleIdleFade();
                        } else if (!longPressFired && event.getActionMasked() == MotionEvent.ACTION_UP) {
                            onPillTapped();
                        } else {
                            scheduleIdleFade();
                        }
                        return true;
                }
                return false;
            }
        });
    }

    private void onPillTapped() {
        ComponentName top = ChandelierBridge.getTopActivity(this);
        String pkg = top != null ? top.getPackageName() : "";
        if (ChandelierBridge.PKG_KIOSK.equals(pkg)) {
            ChandelierBridge.launchHoneywellSecurity(this);
        } else {
            ChandelierBridge.launchKiosk(this);
        }
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                updatePillForForeground(true);
            }
        }, 350L);
    }

    private void updatePillForForeground(boolean force) {
        ComponentName top = ChandelierBridge.getTopActivity(this);
        String pkg = top != null ? top.getPackageName() : "";

        // Always enforce per-app touch beep state even if overlay pill is hidden
        if (force || !pkg.equals(lastTopPkg)) {
            ChandelierBridge.applyTouchSoundForForeground(this, pkg);
        }

        if (pillView == null) {
            lastTopPkg = pkg;
            return;
        }
        if (!force && pkg.equals(lastTopPkg)) return;
        lastTopPkg = pkg;

        String mode = ChandelierBridge.prefs(this).getString(ChandelierBridge.KEY_OVERLAY_MODE, "pill");
        boolean isMini = "mini".equals(mode);
        boolean inKiosk = ChandelierBridge.PKG_KIOSK.equals(pkg);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(22f);
        if (inKiosk) {
            pillView.setText(isMini ? "🛡" : "🛡 Alarm");
            bg.setColor(Color.parseColor("#D91E293B"));
            bg.setStroke(1, Color.parseColor("#6694A3B8"));
            pillView.setBackground(bg);
            pillView.setAlpha(0.75f);
            scheduleIdleFade();
        } else {
            handler.removeCallbacks(fadeRunnable);
            pillView.setText(isMini ? "⬅" : "⬅ Kiosk");
            bg.setColor(Color.parseColor("#EE0F766E"));
            bg.setStroke(1, Color.parseColor("#995EEAD4"));
            pillView.setBackground(bg);
            pillView.setAlpha(0.94f);
        }

        pillView.post(new Runnable() {
            @Override
            public void run() {
                if (pillView == null || wm == null || pillParams == null) return;
                int w = pillView.getWidth();
                if (w > 0 && pillParams.x > SCREEN_W - w) {
                    pillParams.x = Math.max(0, SCREEN_W - w);
                    try {
                        wm.updateViewLayout(pillView, pillParams);
                    } catch (Throwable ignored) {}
                } else if (w > 0 && pillParams.x > SCREEN_W - 160) {
                    int savedX = ChandelierBridge.prefs(SwitcherService.this)
                            .getInt(ChandelierBridge.KEY_POS_X, SCREEN_W - w);
                    if (savedX >= SCREEN_W - 150) {
                        pillParams.x = SCREEN_W - w;
                        try {
                            wm.updateViewLayout(pillView, pillParams);
                        } catch (Throwable ignored) {}
                    }
                }
            }
        });
    }

    private void scheduleIdleFade() {
        handler.removeCallbacks(fadeRunnable);
        if (ChandelierBridge.PKG_KIOSK.equals(lastTopPkg)) {
            handler.postDelayed(fadeRunnable, IDLE_FADE_MS);
        }
    }

    private static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        try {
            unregisterReceiver(screenReceiver);
        } catch (Throwable ignored) {}
        removeOverlay();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
