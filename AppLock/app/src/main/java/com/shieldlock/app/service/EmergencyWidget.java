package com.shieldlock.app.service;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import com.shieldlock.app.R;
import com.shieldlock.app.core.Emergency;
import com.shieldlock.app.ui.MainActivity;

/** Home-screen panic button. Tap = activate emergency lock; when active, tap opens the app. */
public class EmergencyWidget extends AppWidgetProvider {

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { render(c, m, ids); }

    public static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        int[] ids = m.getAppWidgetIds(new ComponentName(c, EmergencyWidget.class));
        if (ids != null && ids.length > 0) render(c, m, ids);
    }

    private static void render(Context c, AppWidgetManager m, int[] ids) {
        boolean on = Emergency.isActive(c);
        PendingIntent pi;
        if (on) {
            Intent i = new Intent(c, MainActivity.class).putExtra(MainActivity.EXTRA_SCREEN, "emergency")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            pi = PendingIntent.getActivity(c, 31, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        } else {
            Intent i = new Intent(c, ActionReceiver.class).setAction(ActionReceiver.ACTION_PANIC);
            pi = PendingIntent.getBroadcast(c, 32, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        }
        for (int id : ids) {
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_emergency);
            v.setTextViewText(R.id.widget_title, on ? "EMERGENCY ON" : "PANIC LOCK");
            v.setTextViewText(R.id.widget_sub, on ? "Tap to manage" : "Tap to lock all apps");
            v.setInt(R.id.widget_root, "setBackgroundResource", on ? R.drawable.widget_bg_on : R.drawable.widget_bg);
            v.setOnClickPendingIntent(R.id.widget_root, pi);
            m.updateAppWidget(id, v);
        }
    }
}
