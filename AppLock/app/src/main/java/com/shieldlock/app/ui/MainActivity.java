package com.shieldlock.app.ui;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.shieldlock.app.R;
import com.shieldlock.app.core.Auth;
import com.shieldlock.app.core.Emergency;
import com.shieldlock.app.core.Notifier;
import com.shieldlock.app.core.SecureStore;
import com.shieldlock.app.core.Settings;
import com.shieldlock.app.core.Vault;
import com.shieldlock.app.service.CheckupJobService;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static com.shieldlock.app.ui.Theme.dp;

/** Single-activity host: splash, authentication gate, navigation stack and bottom navigation. */
public class MainActivity extends Activity {
    public static final String EXTRA_SCREEN = "screen";

    private final Deque<Screen> stack = new ArrayDeque<>();
    private FrameLayout root;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private String pendingScreen;
    private boolean gateShowing = false, splashDone = false;
    private LockPanel gatePanel;
    /** True while the user is inside the decoy space (entered with the decoy PIN). */
    public static boolean decoy = false;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.apply(this);
        applySecureFlag();
        Notifier.createChannels(this);
        CheckupJobService.schedule(this);
        Vault.cleanupTemp(this);
        root = new FrameLayout(this);
        setContentView(root);
        pendingScreen = getIntent().getStringExtra(EXTRA_SCREEN);
        if (Notifier.canPost(this)) Settings.set(this, "notif_was_allowed", true);
        showSplash();
    }

    public void applySecureFlag() {
        if (Settings.blockScreenshots(this)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(Theme.bg);
        getWindow().setNavigationBarColor(Theme.bg2);
        if (!Theme.dark) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(0);
        }
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        String s = i.getStringExtra(EXTRA_SCREEN);
        if (s != null) {
            pendingScreen = s;
            if (splashDone && !gateShowing && Auth.sessionValid()) openPending();
        }
    }

    // ------------------------------------------------------------------ splash & gate

    private void showSplash() {
        LinearLayout l = Ui.col(this);
        l.setGravity(Gravity.CENTER);
        l.setBackground(Ui.gradient(Theme.bg, Theme.bg2, 0));
        Views.ShieldView sv = new Views.ShieldView(this);
        sv.setState(0);
        l.addView(sv, Ui.lp(dp(160), dp(160)));
        TextView t = Ui.h1(this, "ShieldLock");
        t.setPadding(0, dp(16), 0, dp(4));
        l.addView(t);
        l.addView(Ui.body(this, "App lock · Privacy vault · Device security"));
        root.removeAllViews();
        root.addView(l, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        h.postDelayed(new Runnable() {
            @Override public void run() {
                splashDone = true;
                start();
            }
        }, Theme.reduceMotion ? 150 : 900);
    }

    private void start() {
        if (!Auth.isSetUp(this)) {
            setRoot(new OnboardingScreens.Welcome());
        } else if (!Auth.sessionValid()) {
            showGate();
        } else {
            openPending();
        }
    }

    private void showGate() {
        gateShowing = true;
        if (gatePanel != null) gatePanel.dispose();
        gatePanel = new LockPanel(this, LockPanel.SELF, null, new LockPanel.Callback() {
            @Override public void onResult(Auth.Outcome o) {
                gateShowing = false;
                if (o == null) { setRoot(new OnboardingScreens.RecoverAccess()); return; }
                if (o == Auth.Outcome.DECOY) {
                    decoy = true;
                    Auth.startSession();
                    Vault.unlock(Vault.DECOY);
                    setRoot(new VaultScreens.DecoyHome());
                    return;
                }
                decoy = false;
                Vault.lockNow();
                Vault.unlock(Vault.MAIN);
                Vault.lockNow();
                Auth.startSession();
                openPending();
            }
        });
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackground(Ui.gradient(Theme.bg, Theme.bg2, 0));
        FrameLayout f = new FrameLayout(this);
        f.addView(gatePanel, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.CENTER));
        sv.addView(f, new ScrollView.LayoutParams(Ui.MATCH, Ui.MATCH));
        root.removeAllViews();
        root.addView(sv);
    }

    private void openPending() {
        String s = pendingScreen;
        pendingScreen = null;
        if (decoy) { setRoot(new VaultScreens.DecoyHome()); return; }
        setRoot(new HomeScreens.Dashboard());
        if (s == null) return;
        switch (s) {
            case "intruder": push(new SecurityScreens.Intruder()); break;
            case "protection": push(new SecurityScreens.Protection()); break;
            case "emergency": push(new EmergencyScreen()); break;
            case "apps": setRoot(new AppScreens.InstalledApps()); break;
            case "theft": push(new SecurityScreens.AntiTheft()); break;
            case "reports": push(new SecurityScreens.Reports()); break;
            case "recover": push(new OnboardingScreens.RecoverAccess()); break;
            default: break;
        }
    }

    @Override protected void onPause() {
        super.onPause();
        Auth.backgrounded();
    }

    @Override protected void onResume() {
        super.onResume();
        Auth.foregrounded();
        if (splashDone && Auth.isSetUp(this) && !Auth.sessionValid() && !gateShowing) {
            Screen cur = stack.peek();
            if (!(cur instanceof OnboardingScreens.RecoverAccess)) {
                if (cur != null) pendingScreen = null;
                stack.clear();
                showGate();
            }
        } else if (splashDone && !gateShowing && stack.peek() != null) {
            rebuild(); // data may have changed while we were away (permissions, events)
        }
    }

    @Override protected void onDestroy() {
        if (gatePanel != null) gatePanel.dispose();
        bg.shutdown();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ navigation

    public void setRoot(Screen s) {
        for (Screen o : stack) o.onHidden();
        stack.clear();
        push(s);
    }

    public void push(Screen s) {
        Screen cur = stack.peek();
        if (cur != null) cur.onHidden();
        s.a = this;
        stack.push(s);
        render(true);
    }

    public void replace(Screen s) {
        Screen cur = stack.poll();
        if (cur != null) cur.onHidden();
        push(s);
    }

    public void pop() {
        Screen cur = stack.poll();
        if (cur != null) cur.onHidden();
        if (stack.isEmpty()) { finish(); return; }
        render(false);
    }

    public void rebuild() { if (!stack.isEmpty() && !gateShowing) render(false); }

    public Screen current() { return stack.peek(); }

    @Override public void onBackPressed() {
        if (gateShowing) { moveTaskToBack(true); return; }
        Screen cur = stack.peek();
        if (cur != null && cur.onBack()) return;
        if (stack.size() > 1) { pop(); return; }
        if (cur != null && !(cur instanceof HomeScreens.Dashboard) && Auth.isSetUp(this) && !decoy) {
            setRoot(new HomeScreens.Dashboard());
            return;
        }
        moveTaskToBack(true);
    }

    private void render(boolean animate) {
        Theme.apply(this);
        final Screen s = stack.peek();
        if (s == null) return;
        LinearLayout page = Ui.col(this);
        page.setBackground(Ui.gradient(Theme.bg, Theme.bg2, 0));

        // header
        LinearLayout head = Ui.row(this);
        head.setPadding(dp(8), dp(10), dp(12), dp(6));
        head.setMinimumHeight(dp(60));
        if (!s.isRoot() && stack.size() > 1) {
            FrameLayout back = new FrameLayout(this);
            back.addView(Ui.icon(this, R.drawable.ic_back, Theme.text, 24), new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
            back.setBackground(Ui.ripple(Ui.round(0x00000000, 24), 24));
            back.setContentDescription("Back");
            back.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { onBackPressed(); } });
            head.addView(back, Ui.lp(dp(48), dp(48)));
        } else {
            View pad = new View(this);
            head.addView(pad, Ui.lp(dp(8), 1));
        }
        TextView t = Ui.text(this, s.title(), s.isRoot() ? 24 : 20, Theme.text, Ui.BOLD);
        t.setPadding(dp(6), 0, 0, 0);
        t.setAccessibilityHeading(true);
        head.addView(t, Ui.weight(1));
        if (Emergency.isActive(this) && !decoy) {
            TextView em = Ui.pill(this, "EMERGENCY", Theme.RED);
            em.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { push(new EmergencyScreen()); } });
            head.addView(em);
        }
        View act = s.headerAction();
        if (act != null) head.addView(act);
        page.addView(head);

        // content
        View content = s.build();
        if (s.scrolls()) {
            ScrollView sv = new ScrollView(this);
            sv.setFillViewport(true);
            sv.setClipToPadding(false);
            LinearLayout wrap = Ui.col(this);
            wrap.setPadding(dp(16), dp(4), dp(16), dp(24));
            wrap.addView(content, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
            sv.addView(wrap);
            page.addView(sv, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        } else {
            page.addView(content, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        }

        // bottom navigation
        if (s.tab() != null && !decoy && Auth.isSetUp(this)) page.addView(nav(s.tab()));

        if (animate && !Theme.reduceMotion) {
            page.setAlpha(0f);
            page.setTranslationY(dp(12));
            page.animate().alpha(1f).translationY(0).setDuration(180).start();
        }
        root.removeAllViews();
        root.addView(page, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
    }

    private View nav(String active) {
        LinearLayout bar = Ui.row(this);
        bar.setBackground(Ui.roundStroke(Theme.alpha(Theme.surface, 0.97f), Theme.alpha(Theme.stroke, 0.8f), 0));
        bar.setPadding(dp(6), dp(6), dp(6), dp(8));
        String[][] tabs = {{"home", "Home"}, {"apps", "Apps"}, {"vault", "Vault"}, {"tools", "Tools"}, {"more", "More"}};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_apps, R.drawable.ic_vault, R.drawable.ic_radar, R.drawable.ic_menu};
        for (int i = 0; i < tabs.length; i++) {
            final String key = tabs[i][0];
            boolean on = key.equals(active);
            LinearLayout item = Ui.col(this);
            item.setGravity(Gravity.CENTER);
            item.setMinimumHeight(dp(56));
            ImageView0.add(this, item, icons[i], on ? Theme.accent : Theme.textFaint);
            TextView l = Ui.text(this, tabs[i][1], 11, on ? Theme.accent : Theme.textFaint, Ui.MEDIUM);
            l.setPadding(0, dp(2), 0, 0);
            item.addView(l);
            item.setBackground(Ui.ripple(Ui.round(0x00000000, 16), 16));
            item.setContentDescription(tabs[i][1] + (on ? ", selected" : ""));
            item.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openTab(key); }
            });
            bar.addView(item, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        }
        return bar;
    }

    /** Tiny helper so the nav icon gets a pill highlight when active. */
    private static final class ImageView0 {
        static void add(Activity a, LinearLayout parent, int res, int color) {
            FrameLayout f = new FrameLayout(a);
            if (color == Theme.accent) f.setBackground(Ui.round(Theme.alpha(Theme.accent, 0.15f), 14));
            f.addView(Ui.icon(a, res, color, 22), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
            parent.addView(f, Ui.lp(dp(56), dp(30)));
        }
    }

    public void openTab(String key) {
        switch (key) {
            case "home": setRoot(new HomeScreens.Dashboard()); break;
            case "apps": setRoot(new AppScreens.InstalledApps()); break;
            case "vault": setRoot(new VaultScreens.VaultHome()); break;
            case "tools": setRoot(new SecurityScreens.Scanner()); break;
            default: setRoot(new HomeScreens.More()); break;
        }
    }

    /** Called after the main credential is reset via recovery, or on full reset. */
    public void restartFlow() {
        SecureStore.clearCache();
        Auth.endSession();
        stack.clear();
        start();
    }

    // ------------------------------------------------------------------ background work & results

    public interface Bg<T> { T run() throws Exception; }
    public interface Done<T> { void done(T result, Exception error); }

    public <T> void work(final Bg<T> job, final Done<T> done) {
        bg.execute(new Runnable() {
            @Override public void run() {
                T r = null;
                Exception err = null;
                try { r = job.run(); } catch (Exception e) { err = e; }
                final T fr = r;
                final Exception fe = err;
                h.post(new Runnable() {
                    @Override public void run() { if (!isDestroyed()) done.done(fr, fe); }
                });
            }
        });
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        Auth.foregrounded();
        Screen s = stack.peek();
        if (s != null) s.onActivityResult(req, res, data);
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        boolean ok = results.length > 0;
        for (int r : results) ok &= r == PackageManager.PERMISSION_GRANTED;
        Screen s = stack.peek();
        if (s != null) s.onPermissionResult(req, ok);
    }

    /** Opening a system screen keeps the in-app session alive for the grace period. */
    public void openExternal(Intent i) {
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            Ui.toast(this, "This screen is not available on your device");
        }
    }
}
