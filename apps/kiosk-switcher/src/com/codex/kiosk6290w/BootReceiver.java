package com.codex.kiosk6290w;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        Log.i(ChandelierBridge.TAG, "BootReceiver received: " + action);

        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || "android.intent.action.QUICKBOOT_POWERON".equals(action)) {
            Intent svc = new Intent(context, SwitcherService.class);
            svc.putExtra("reason", "boot");
            context.startService(svc);
        } else if ("chandelier.init.cp".equals(action)) {
            Intent svc = new Intent(context, SwitcherService.class);
            svc.putExtra("reason", "chandelier_init_cp");
            context.startService(svc);
        } else if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            Intent svc = new Intent(context, SwitcherService.class);
            svc.putExtra("reason", "package_replaced");
            context.startService(svc);
        } else if ("com.codex.kiosk6290w.ACTION_CONTROL".equals(action)) {
            String cmd = intent.getStringExtra("cmd");
            Intent svc = new Intent(context, SwitcherService.class);
            svc.putExtra("reason", "control");
            svc.putExtra("cmd", cmd);
            context.startService(svc);
        }
    }
}
