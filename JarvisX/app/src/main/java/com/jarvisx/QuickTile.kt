package com.jarvisx

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService

/** Quick Settings tile: opens Jarvis on the voice assistant screen (the app's own PIN lock still applies). */
class QuickTile : TileService() {
    override fun onClick() {
        val i = Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, "assistant").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 1, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        else startLegacy(i)
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun startLegacy(i: Intent) = startActivityAndCollapse(i)
}
