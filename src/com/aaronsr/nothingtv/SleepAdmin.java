package com.aaronsr.nothingtv;

import android.app.admin.DeviceAdminReceiver;
import android.app.admin.DevicePolicyManager;
import android.content.Context;
import android.content.Intent;

/** Apaga la pantalla cuando vence el temporizador. No se ejecuta nada mientras espera. */
public class SleepAdmin extends DeviceAdminReceiver {
    static final String SLEEP = "com.aaronsr.nothingtv.SLEEP";

    @Override public void onReceive(Context c, Intent i) {
        if (!SLEEP.equals(i.getAction())) {
            super.onReceive(c, i);
            return;
        }
        try {
            ((DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE)).lockNow();
        } catch (SecurityException ignored) {}
    }
}
