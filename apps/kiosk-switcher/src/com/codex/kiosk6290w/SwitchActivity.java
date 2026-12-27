package com.codex.kiosk6290w;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Invisible trampoline activity for quick switching via ADB, intents, or shortcuts:
 *   adb shell am start -n com.codex.kiosk6290w/.SwitchActivity --es target kiosk
 *   adb shell am start -n com.codex.kiosk6290w/.SwitchActivity --es target alarm
 *   adb shell am start -n com.codex.kiosk6290w/.SwitchActivity --es target settings
 *   adb shell am start -n com.codex.kiosk6290w/.SwitchActivity --es target toggle
 */
public class SwitchActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        contextEnsureService();
        String target = getIntent() != null ? getIntent().getStringExtra("target") : null;
        if ("alarm".equalsIgnoreCase(target) || "honeywell".equalsIgnoreCase(target) || "security".equalsIgnoreCase(target)) {
            ChandelierBridge.launchHoneywellSecurity(this);
        } else if ("kiosk".equalsIgnoreCase(target)) {
            ChandelierBridge.launchKiosk(this);
        } else if ("settings".equalsIgnoreCase(target)) {
            ChandelierBridge.launchHoneywellSettings(this);
        } else {
            ChandelierBridge.toggleForegroundApp(this);
        }
        finish();
    }

    private void contextEnsureService() {
        Intent svc = new Intent(this, SwitcherService.class);
        svc.putExtra("reason", "switch_activity");
        startService(svc);
    }
}
