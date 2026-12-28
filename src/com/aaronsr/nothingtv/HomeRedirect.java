package com.aaronsr.nothingtv;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

public final class HomeRedirect extends AccessibilityService {
    @Override protected void onServiceConnected() {
        // Si el inicio ya apareció antes de conectar el servicio, abrir una vez por arranque.
        int boot = Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        SharedPreferences prefs = getSharedPreferences("config", MODE_PRIVATE);
        if (boot >= 0 && prefs.getInt("home_boot", -1) != boot) {
            openHome();
            prefs.edit().putInt("home_boot", boot).apply();
        }
    }

    @Override protected boolean onKeyEvent(KeyEvent event) {
        if (event.getKeyCode() != KeyEvent.KEYCODE_HOME) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) openHome();
        return true;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if ("com.google.android.apps.tv.launcherx.home.HomeActivity".equals(event.getClassName()))
            openHome();
    }

    private void openHome() {
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @Override public void onInterrupt() {}
}
