package com.codex.kiosk6290w;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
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

            if (ChandelierBridge.prefs(context).getBoolean(
                    ChandelierBridge.KEY_REOPEN_UI_AFTER_UPDATE, false)) {
                ChandelierBridge.prefs(context).edit()
                        .putBoolean(ChandelierBridge.KEY_REOPEN_UI_AFTER_UPDATE, false)
                        .remove(ChandelierBridge.KEY_LAST_UPDATE_ERROR)
                        .apply();
                Intent ui = new Intent(context, MainActivity.class);
                ui.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                ui.putExtra("just_updated", true);
                context.startActivity(ui);
            }
        } else if (GithubUpdater.ACTION_INSTALL_STATUS.equals(action)) {
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            if (status != PackageInstaller.STATUS_SUCCESS) {
                Log.e(ChandelierBridge.TAG, "PackageInstaller status=" + status + " msg=" + msg);
                ChandelierBridge.prefs(context).edit()
                        .putBoolean(ChandelierBridge.KEY_REOPEN_UI_AFTER_UPDATE, false)
                        .putString(ChandelierBridge.KEY_LAST_UPDATE_ERROR,
                                msg != null ? msg : ("Installer status " + status))
                        .apply();
            }
        } else if ("com.codex.kiosk6290w.ACTION_CONTROL".equals(action)) {
            String cmd = intent.getStringExtra("cmd");
            String tz = intent.getStringExtra("tz");
            Intent svc = new Intent(context, SwitcherService.class);
            svc.putExtra("reason", "control");
            svc.putExtra("cmd", cmd);
            if (tz != null) svc.putExtra("tz", tz);
            context.startService(svc);
        }
    }
}
