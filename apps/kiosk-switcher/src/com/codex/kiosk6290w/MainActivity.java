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
 * Control & status panel for 6290W Kiosk Switcher (opened from launcher or by
 * long-pressing the floating switcher pill).
 */
public class MainActivity extends Activity {
    private TextView statusText;
    private Button bootToggleBtn;
    private Button modePillBtn;
    private Button modeMiniBtn;
    private Button modeHiddenBtn;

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
        root.setPadding(36, 54, 36, 28);

        TextView title = new TextView(this);
        title.setText("Honeywell 6290W — Kiosk Satellite Switcher");
        title.setTextColor(Color.parseColor("#F8FAFC"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 24f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Tap the floating edge pill anytime to switch between Kiosk Satellite and Honeywell Alarm. Long-press the pill to return here; drag it to reposition.");
        subtitle.setTextColor(Color.parseColor("#94A3B8"));
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14f);
        subtitle.setPadding(0, 6, 0, 18);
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

        // Row 2: Floating button style + Boot toggle
        TextView secLabel = new TextView(this);
        secLabel.setText("Floating Switcher & Boot Behavior");
        secLabel.setTextColor(Color.parseColor("#CBD5E1"));
        secLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15f);
        secLabel.setTypeface(Typeface.DEFAULT_BOLD);
        secLabel.setPadding(0, 20, 0, 10);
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
        optRow.addView(modePillBtn, rowParams(1f, 0, 8));

        modeMiniBtn = makeButton("Mini Tab", "#1E293B", false);
        modeMiniBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setOverlayMode("mini");
            }
        });
        optRow.addView(modeMiniBtn, rowParams(1f, 0, 8));

        modeHiddenBtn = makeButton("Hide Overlay", "#1E293B", false);
        modeHiddenBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setOverlayMode("hidden");
            }
        });
        optRow.addView(modeHiddenBtn, rowParams(1f, 0, 8));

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
        optRow.addView(bootToggleBtn, rowParams(1.25f, 0, 0));

        root.addView(optRow);

        // Status card
        statusText = new TextView(this);
        statusText.setTextColor(Color.parseColor("#E2E8F0"));
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14f);
        statusText.setTypeface(Typeface.MONOSPACE);
        statusText.setPadding(20, 16, 20, 16);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.parseColor("#1E293B"));
        cardBg.setCornerRadius(14f);
        cardBg.setStroke(1, Color.parseColor("#334155"));
        statusText.setBackground(cardBg);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardLp.topMargin = 18;
        root.addView(statusText, cardLp);

        // Row 3: Maintenance actions
        LinearLayout maintRow = new LinearLayout(this);
        maintRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams maintLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        maintLp.topMargin = 14;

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
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshUi();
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

        styleOptionButton(modePillBtn, "pill".equals(mode));
        styleOptionButton(modeMiniBtn, "mini".equals(mode));
        styleOptionButton(modeHiddenBtn, "hidden".equals(mode));

        bootToggleBtn.setText(boot ? "Boot to Kiosk: ON" : "Boot to Kiosk: OFF");
        styleOptionButton(bootToggleBtn, boot);

        statusText.setText(ChandelierBridge.readStatusSummary());
    }

    private Button makeButton(String label, String hexColor, boolean large) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_PX, large ? 17f : 14f);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setGravity(Gravity.CENTER);
        b.setPadding(16, large ? 18 : 12, 16, large ? 18 : 12);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(hexColor));
        bg.setCornerRadius(12f);
        b.setBackground(bg);
        return b;
    }

    private void styleOptionButton(Button b, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(12f);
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
