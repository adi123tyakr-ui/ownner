package com.shieldlock.app.service;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import com.shieldlock.app.core.Auth;
import com.shieldlock.app.core.Emergency;
import com.shieldlock.app.ui.MainActivity;

/** Quick Settings tile: one tap activates emergency lock; turning it off requires the app + PIN. */
public class EmergencyTileService extends TileService {

    @Override public void onStartListening() { update(); }

    private void update() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean on = Emergency.isActive(this);
        t.setState(!Auth.isSetUp(this) ? Tile.STATE_UNAVAILABLE : on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel(on ? "Emergency ON" : "Emergency lock");
        if (Build.VERSION.SDK_INT >= 29) t.setSubtitle(on ? "Tap to manage" : "Tap to lock all");
        t.updateTile();
    }

    @Override public void onClick() {
        if (!Auth.isSetUp(this)) return;
        if (!Emergency.isActive(this)) {
            Emergency.activate(this, "Quick Settings tile");
            EmergencyActions.lockScreenIfAllowed(this);
            update();
            return;
        }
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_SCREEN, "emergency");
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 7, i, PendingIntent.FLAG_IMMUTABLE));
        } else {
            //noinspection deprecation
            startActivityAndCollapse(i);
        }
    }
}
