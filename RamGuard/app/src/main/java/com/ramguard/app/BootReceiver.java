package com.ramguard.app;

import android.content.*;

public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (Cleaner.prefs(c).getBoolean("enabled", false)) {
            try { c.startForegroundService(new Intent(c, CleanService.class)); } catch (Exception ignored) {}
        }
    }
}
