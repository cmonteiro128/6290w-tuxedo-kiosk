package com.codex.kiosk6290w;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Control, diagnostics, and GitHub self-updater panel for 6290W Kiosk Switcher
 * (opened from launcher or by long-pressing the floating switcher pill).
 */
public class MainActivity extends Activity {
    private TextView statusText;
    private Button bootToggleBtn;
    private Button touchSoundBtn;
    private Button modePillBtn;
    private Button modeMiniBtn;
    private Button modeHiddenBtn;

    private TextView updateInfoText;
    private Button checkUpdateBtn;
    private Button installUpdateBtn;
    private GithubUpdater.UpdateCandidate pendingCandidate;
    private boolean updateBusy = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Intent svc = new Intent(this, SwitcherService.class);
        svc.putExtra("reason", "main_activity");
        startService(svc);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#0F172A"));
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 48, 32, 24);

        String verName = GithubUpdater.getInstalledVersionName(this);
        int verCode = GithubUpdater.getInstalledVersionCode(this);

        TextView title = new TextView(this);
        title.setText("Honeywell 6290W — Kiosk Switcher v" + verName);
        title.setTextColor(Color.parseColor("#F8FAFC"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 22f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Tap the floating pill to switch Kiosk Satellite <-> Honeywell Alarm. Drag to move; long-press to open this screen.");
        subtitle.setTextColor(Color.parseColor("#94A3B8"));
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f);
        subtitle.setPadding(0, 4, 0, 14);
        root.addView(subtitle);

        // Row 1: Primary launch targets
        LinearLayout launchRow = new LinearLayout(this);
        launchRow.setOrientation(LinearLayout.HORIZONTAL);

        Button openKiosk = makeButton("Open Kiosk Satellite", "#0F766E", true);
        openKiosk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ChandelierBridge.launchKiosk(MainActivity.this);
            }
        });
        launchRow.addView(openKiosk, rowParams(1f, 0, 10));

        Button openAlarm = makeButton("Open Honeywell Alarm", "#1D4ED8", true);
        openAlarm.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ChandelierBridge.launchHoneywellSecurity(MainActivity.this);
            }
        });
        launchRow.addView(openAlarm, rowParams(1f, 0, 10));

        Button openHwSettings = makeButton("Honeywell Settings", "#334155", false);
        openHwSettings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ChandelierBridge.launchHoneywellSettings(MainActivity.this);
            }
        });
        launchRow.addView(openHwSettings, rowParams(0.85f, 0, 0));

        root.addView(launchRow);

        // Row 2: Floating button style + Boot + Touch Beep isolation
        TextView secLabel = new TextView(this);
        secLabel.setText("Switcher, Boot & Honeywell Touch Beep Behavior");
        secLabel.setTextColor(Color.parseColor("#CBD5E1"));
        secLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14f);
        secLabel.setTypeface(Typeface.DEFAULT_BOLD);
        secLabel.setPadding(0, 14, 0, 8);
        root.addView(secLabel);

        LinearLayout optRow = new LinearLayout(this);
        optRow.setOrientation(LinearLayout.HORIZONTAL);

        modePillBtn = makeButton("Pill Button", "#1E293B", false);
        modePillBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setOverlayMode("pill");
            }
        });
        optRow.addView(modePillBtn, rowParams(0.85f, 0, 8));

        modeMiniBtn = makeButton("Mini Tab", "#1E293B", false);
        modeMiniBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setOverlayMode("mini");
            }
        });
        optRow.addView(modeMiniBtn, rowParams(0.8f, 0, 8));

        modeHiddenBtn = makeButton("Hide Pill", "#1E293B", false);
        modeHiddenBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setOverlayMode("hidden");
            }
        });
        optRow.addView(modeHiddenBtn, rowParams(0.8f, 0, 8));

        bootToggleBtn = makeButton("Boot to Kiosk: ON", "#1E293B", false);
        bootToggleBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SharedPreferences sp = ChandelierBridge.prefs(MainActivity.this);
                boolean next = !sp.getBoolean(ChandelierBridge.KEY_BOOT_TO_KIOSK, true);
                sp.edit().putBoolean(ChandelierBridge.KEY_BOOT_TO_KIOSK, next).apply();
                refreshUi();
            }
        });
        optRow.addView(bootToggleBtn, rowParams(1.1f, 0, 8));

        touchSoundBtn = makeButton("Beeps: Honeywell Only", "#1E293B", false);
        touchSoundBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ChandelierBridge.cycleTouchSoundMode(MainActivity.this, getPackageName());
                refreshUi();
            }
        });
        optRow.addView(touchSoundBtn, rowParams(1.35f, 0, 0));

        root.addView(optRow);

        // Status card
        statusText = new TextView(this);
        statusText.setTextColor(Color.parseColor("#E2E8F0"));
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f);
        statusText.setTypeface(Typeface.MONOSPACE);
        statusText.setPadding(18, 12, 18, 12);
        statusText.setBackground(makeCardDrawable("#1E293B", "#334155"));

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardLp.topMargin = 12;
        root.addView(statusText, cardLp);

        // Row 3: GitHub Self-Updater card
        LinearLayout updateCard = new LinearLayout(this);
        updateCard.setOrientation(LinearLayout.HORIZONTAL);
        updateCard.setGravity(Gravity.CENTER_VERTICAL);
        updateCard.setPadding(18, 12, 18, 12);
        updateCard.setBackground(makeCardDrawable("#172033", "#334155"));
        LinearLayout.LayoutParams updLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        updLp.topMargin = 10;

        updateInfoText = new TextView(this);
        updateInfoText.setTextColor(Color.parseColor("#E2E8F0"));
        updateInfoText.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f);
        updateInfoText.setText(defaultUpdateLine(verName, verCode));
        updateCard.addView(updateInfoText, rowParams(1.8f, 0, 12));

        checkUpdateBtn = makeButton("Check for Updates", "#2563EB", false);
        checkUpdateBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startUpdateCheck();
            }
        });
        updateCard.addView(checkUpdateBtn, rowParams(0.75f, 0, 0));

        installUpdateBtn = makeButton("Install Update", "#059669", false);
        installUpdateBtn.setVisibility(View.GONE);
        installUpdateBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startUpdateInstall();
            }
        });
        updateCard.addView(installUpdateBtn, rowParams(0.75f, 8, 0));

        root.addView(updateCard, updLp);

        // Row 4: Maintenance actions
        LinearLayout maintRow = new LinearLayout(this);
        maintRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams maintLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        maintLp.topMargin = 12;

        Button resetPos = makeButton("Reset Pill Position", "#334155", false);
        resetPos.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ChandelierBridge.prefs(MainActivity.this).edit()
                        .remove(ChandelierBridge.KEY_POS_X)
                        .remove(ChandelierBridge.KEY_POS_Y)
                        .apply();
                notifyService();
                refreshUi();
            }
        });
        maintRow.addView(resetPos, rowParams(1f, 0, 10));

        Button applyTimeouts = makeButton("Toggle Backlight Sleep (2m / Always On)", "#334155", false);
        applyTimeouts.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    boolean currentlyAlwaysOn = (ChandelierBridge.getBacklightTimeout() == 0);
                    ChandelierBridge.setBacklightAlwaysOn(MainActivity.this, !currentlyAlwaysOn);
                } catch (Throwable ignored) {}
                ChandelierBridge.ensureKioskFriendlyTimeouts(MainActivity.this);
                refreshUi();
            }
        });
        maintRow.addView(applyTimeouts, rowParams(1.45f, 0, 10));

        Button restoreStock = makeButton("Restore Stock Timeouts", "#475569", false);
        restoreStock.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ChandelierBridge.restoreStockTimeouts(MainActivity.this);
                refreshUi();
            }
        });
        maintRow.addView(restoreStock, rowParams(1.1f, 0, 0));

        root.addView(maintRow, maintLp);

        scroll.addView(root);
        setContentView(scroll);

        if (getIntent() != null && getIntent().getBooleanExtra("just_updated", false)) {
            updateInfoText.setText("Updated successfully to v" + verName + " (build " + verCode + ").");
            updateInfoText.setTextColor(Color.parseColor("#6EE7B7"));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        ChandelierBridge.applyTouchSoundForForeground(this, getPackageName());
        refreshUi();
    }

    private String defaultUpdateLine(String verName, int verCode) {
        String lastErr = ChandelierBridge.prefs(this).getString(ChandelierBridge.KEY_LAST_UPDATE_ERROR, null);
        if (lastErr != null && !lastErr.isEmpty()) {
            return "Installed: v" + verName + " (build " + verCode + ")  •  Last install error: " + lastErr;
        }
        return "Switcher Updates  •  Installed: v" + verName + " (build " + verCode + ")  •  GitHub: " + GithubUpdater.REPO_SLUG;
    }

    private void startUpdateCheck() {
        if (updateBusy) return;
        updateBusy = true;
        pendingCandidate = null;
        installUpdateBtn.setVisibility(View.GONE);
        checkUpdateBtn.setEnabled(false);
        checkUpdateBtn.setAlpha(0.6f);
        updateInfoText.setTextColor(Color.parseColor("#E2E8F0"));
        updateInfoText.setText("Checking GitHub (" + GithubUpdater.REPO_SLUG + ") for updates...");

        GithubUpdater.checkForUpdatesAsync(getApplicationContext(), new GithubUpdater.CheckCallback() {
            @Override
            public void onResult(GithubUpdater.UpdateCandidate candidate, String error) {
                updateBusy = false;
                checkUpdateBtn.setEnabled(true);
                checkUpdateBtn.setAlpha(1.0f);

                if (error != null) {
                    updateInfoText.setTextColor(Color.parseColor("#FCA5A5"));
                    updateInfoText.setText("Update check failed: " + error);
                    return;
                }
                String curVer = GithubUpdater.getInstalledVersionName(MainActivity.this);
                if (candidate == null || !candidate.isNewer) {
                    String latest = candidate != null ? candidate.versionName : curVer;
                    updateInfoText.setTextColor(Color.parseColor("#6EE7B7"));
                    updateInfoText.setText("Up to date — running v" + curVer + " (latest on GitHub: v" + latest + ").");
                    installUpdateBtn.setVisibility(View.GONE);
                } else {
                    pendingCandidate = candidate;
                    updateInfoText.setTextColor(Color.parseColor("#FDE68A"));
                    updateInfoText.setText("Update available: v" + candidate.versionName
                            + " from " + candidate.sourceLabel + " (installed: v" + curVer + ").");
                    installUpdateBtn.setText("Install v" + candidate.versionName);
                    installUpdateBtn.setVisibility(View.VISIBLE);
                }
            }
        });
    }

    private void startUpdateInstall() {
        if (updateBusy || pendingCandidate == null) return;
        updateBusy = true;
        checkUpdateBtn.setEnabled(false);
        checkUpdateBtn.setAlpha(0.6f);
        installUpdateBtn.setEnabled(false);
        installUpdateBtn.setAlpha(0.6f);
        updateInfoText.setTextColor(Color.parseColor("#93C5FD"));

        GithubUpdater.downloadAndInstallAsync(getApplicationContext(), pendingCandidate,
                new GithubUpdater.InstallCallback() {
                    @Override
                    public void onProgress(String statusText) {
                        updateInfoText.setText(statusText);
                    }

                    @Override
                    public void onError(String error) {
                        updateBusy = false;
                        checkUpdateBtn.setEnabled(true);
                        checkUpdateBtn.setAlpha(1.0f);
                        installUpdateBtn.setEnabled(true);
                        installUpdateBtn.setAlpha(1.0f);
                        updateInfoText.setTextColor(Color.parseColor("#FCA5A5"));
                        updateInfoText.setText("Update failed: " + error);
                    }
                });
    }

    private void setOverlayMode(String mode) {
        ChandelierBridge.prefs(this).edit().putString(ChandelierBridge.KEY_OVERLAY_MODE, mode).apply();
        notifyService();
        refreshUi();
    }

    private void notifyService() {
        Intent svc = new Intent(this, SwitcherService.class);
        svc.putExtra("reason", "ui_refresh");
        startService(svc);
    }

    private void refreshUi() {
        SharedPreferences sp = ChandelierBridge.prefs(this);
        String mode = sp.getString(ChandelierBridge.KEY_OVERLAY_MODE, "pill");
        boolean boot = sp.getBoolean(ChandelierBridge.KEY_BOOT_TO_KIOSK, true);
        String touchMode = sp.getString(
                ChandelierBridge.KEY_TOUCH_SOUND_MODE,
                ChandelierBridge.TOUCH_MODE_HONEYWELL_ONLY);

        styleOptionButton(modePillBtn, "pill".equals(mode));
        styleOptionButton(modeMiniBtn, "mini".equals(mode));
        styleOptionButton(modeHiddenBtn, "hidden".equals(mode));

        bootToggleBtn.setText(boot ? "Boot to Kiosk: ON" : "Boot to Kiosk: OFF");
        styleOptionButton(bootToggleBtn, boot);

        touchSoundBtn.setText("Beeps: " + ChandelierBridge.formatTouchSoundMode(touchMode));
        styleOptionButton(touchSoundBtn, !ChandelierBridge.TOUCH_MODE_ALWAYS_ON.equals(touchMode));

        statusText.setText(ChandelierBridge.readStatusSummary(this));
    }

    private GradientDrawable makeCardDrawable(String bgHex, String strokeHex) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(bgHex));
        gd.setCornerRadius(12f);
        gd.setStroke(1, Color.parseColor(strokeHex));
        return gd;
    }

    private Button makeButton(String label, String hexColor, boolean large) {
        Button b = new Button(this);
        b.setSoundEffectsEnabled(false);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, large ? 17f : 13f);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setGravity(Gravity.CENTER);
        b.setPadding(14, large ? 16 : 11, 14, large ? 16 : 11);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(hexColor));
        bg.setCornerRadius(11f);
        b.setBackground(bg);
        return b;
    }

    private void styleOptionButton(Button b, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(11f);
        if (active) {
            bg.setColor(Color.parseColor("#0F766E"));
            bg.setStroke(2, Color.parseColor("#5EEAD4"));
        } else {
            bg.setColor(Color.parseColor("#1E293B"));
            bg.setStroke(1, Color.parseColor("#475569"));
        }
        b.setBackground(bg);
    }

    private LinearLayout.LayoutParams rowParams(float weight, int leftMargin, int rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight);
        lp.leftMargin = leftMargin;
        lp.rightMargin = rightMargin;
        return lp;
    }
}
