package com.shieldlock.app.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ScrollView;

import com.shieldlock.app.core.AppLockManager;
import com.shieldlock.app.core.Auth;

/** Full-screen lock shown over a protected app (or over a Settings screen about ShieldLock). */
public class LockActivity extends Activity {
    public static final String EXTRA_PKG = "pkg", EXTRA_MODE = "mode";
    public static final int MODE_APP = 0, MODE_GUARD = 1;

    private static long guardUnlockedAt = 0;
    private LockPanel panel;
    private String pkg;
    private boolean done = false;

    /** After confirming on a guarded Settings screen, don't ask again for 2 minutes. */
    public static boolean guardUnlockedRecently() { return System.currentTimeMillis() - guardUnlockedAt < 120_000; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); // no screenshots / recents preview
        Theme.apply(this);
        getWindow().setStatusBarColor(Theme.bg2);
        getWindow().setNavigationBarColor(Theme.bg2);
        show(getIntent());
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        show(i);
    }

    private void show(Intent i) {
        if (panel != null) panel.dispose();
        done = false;
        pkg = i.getStringExtra(EXTRA_PKG);
        final int mode = i.getIntExtra(EXTRA_MODE, MODE_APP);
        if (pkg == null || !Auth.isSetUp(this)) { finish(); return; }
        panel = new LockPanel(this, mode == MODE_GUARD ? LockPanel.GUARD : LockPanel.APP, pkg, new LockPanel.Callback() {
            @Override public void onResult(Auth.Outcome o) {
                if (o == Auth.Outcome.OK) {
                    done = true;
                    if (mode == MODE_GUARD) guardUnlockedAt = System.currentTimeMillis();
                    else AppLockManager.markUnlocked(pkg);
                    finish();
                    overridePendingTransition(0, android.R.anim.fade_out);
                } else if (o == Auth.Outcome.DECOY) {
                    goHome(); // decoy PIN: the app simply closes, nothing is revealed
                }
            }
        });
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackground(Ui.gradient(Theme.bg, Theme.bg2, 0));
        FrameLayout f = new FrameLayout(this);
        f.addView(panel, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER));
        sv.addView(f, new ScrollView.LayoutParams(Ui.MATCH, Ui.MATCH));
        setContentView(sv);
    }

    private void goHome() {
        done = true;
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    @Override public void onBackPressed() { goHome(); }

    @Override protected void onStop() {
        super.onStop();
        // Leaving the lock screen without unlocking (recents, home) must not leave the app open.
        if (!done && !isFinishing()) finish();
    }

    @Override protected void onDestroy() {
        if (panel != null) panel.dispose();
        super.onDestroy();
    }
}
