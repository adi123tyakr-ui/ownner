package com.shieldlock.app.ui;

import android.app.StatusBarManager;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.shieldlock.app.R;
import com.shieldlock.app.core.Auth;
import com.shieldlock.app.core.DeviceSecurity;
import com.shieldlock.app.core.Emergency;
import com.shieldlock.app.core.EventLog;
import com.shieldlock.app.core.Settings;
import com.shieldlock.app.service.EmergencyActions;
import com.shieldlock.app.service.EmergencyTileService;
import com.shieldlock.app.service.EmergencyWidget;

import java.util.List;

import static com.shieldlock.app.ui.Theme.dp;

/** Emergency dashboard: activation, secure exit, emergency PINs, shortcuts and history. */
public final class EmergencyScreen extends Screen {

    @Override public String title() { return "Emergency"; }

    @Override public View build() {
        LinearLayout l = Ui.col(a);
        final boolean active = Emergency.isActive(a);

        LinearLayout hero = Ui.card(a);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setBackground(Ui.gradient(Theme.alpha(Theme.RED, active ? 0.35f : 0.18f), Theme.alpha(Theme.PURPLE, 0.18f), 24));
        Views.PulseIcon pi = new Views.PulseIcon(a, R.drawable.ic_emergency, active ? Theme.RED : Theme.WHITE);
        hero.addView(pi, Ui.lp(dp(120), dp(120)));
        TextView h = Ui.h2(a, active ? "Emergency lock is ACTIVE" : "Emergency lock");
        h.setGravity(Gravity.CENTER);
        hero.addView(h);
        long tmp = Emergency.temporaryRemainingMs(a);
        TextView d = Ui.body(a, active
                ? "Since " + Ui.time(Emergency.activatedAt(a)) + (tmp > 0 ? " · ends automatically in " + (tmp / 60000 + 1) + " min" : "")
                + ". All protected apps relock on every exit, schedules and trusted Wi-Fi are ignored, biometrics are disabled and the vault is locked."
                : "One tap locks every protected app, ends all unlock sessions, locks the vault, hides notification content and — if device admin is on — locks the screen.");
        d.setGravity(Gravity.CENTER);
        d.setPadding(0, dp(6), 0, dp(12));
        hero.addView(d);
        if (!active) {
            TextView b = Ui.danger(a, "ACTIVATE EMERGENCY LOCK", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Emergency.activate(a, "Activated from the emergency dashboard");
                    boolean screen = EmergencyActions.lockScreenIfAllowed(a);
                    Ui.toast(a, screen ? "Emergency lock on — screen locked" : "Emergency lock on");
                    a.restartFlow();
                }
            });
            b.setMinHeight(dp(64));
            b.setLetterSpacing(0.08f);
            hero.addView(b);
            hero.addView(Ui.secondary(a, "Temporary security mode…", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    final int[] mins = {15, 30, 60, 120, 480};
                    Dialogs.choice(a, "Strict mode for", new String[]{"15 minutes", "30 minutes", "1 hour", "2 hours", "8 hours"}, -1,
                            new Dialogs.Choice() {
                                @Override public void onChoice(int i) { Emergency.activateTemporary(a, mins[i]); refresh(); }
                            });
                }
            }));
        } else {
            hero.addView(Ui.primary(a, "Turn off (secure unlock)", new View.OnClickListener() {
                @Override public void onClick(View v) { go(new Exit()); }
            }));
        }
        l.addView(hero);

        // PINs
        l.addView(Ui.section(a, "Emergency PINs"));
        LinearLayout pc = Ui.card(a);
        boolean pin = Auth.PIN.equals(Auth.type(a));
        pc.addView(pinRow(OnboardingScreens.EMERGENCY, R.drawable.ic_emergency, Theme.RED,
                pin ? "Looks like a wrong PIN on any lock screen but silently activates emergency lock." : "Requires a PIN as your main lock."));
        pc.addView(pinRow(OnboardingScreens.RECOVERY_PIN, R.drawable.ic_key, Theme.accent,
                "Required to turn emergency lock off. Without it, your main " + Auth.typeName(a) + " is used."));
        final String[] autoNames = {"Off", "After 3 failed attempts", "After 5 failed attempts", "After 10 failed attempts"};
        final int[] autoVals = {0, 3, 5, 10};
        int cur = Settings.autoEmergencyAfter(a), idx = 0;
        for (int i = 0; i < autoVals.length; i++) if (autoVals[i] == cur) idx = i;
        final int fi = idx;
        pc.addView(Ui.listRow(a, R.drawable.ic_bolt, Theme.AMBER, "Automatic emergency lock", autoNames[idx], null, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Dialogs.choice(a, "Automatic emergency lock", autoNames, fi, new Dialogs.Choice() {
                    @Override public void onChoice(int i) { Settings.set(a, Settings.AUTO_EMERGENCY_AFTER, autoVals[i]); refresh(); }
                });
            }
        }));
        l.addView(pc);

        // shortcuts
        l.addView(Ui.section(a, "One-tap shortcuts"));
        LinearLayout sc = Ui.card(a);
        sc.addView(Ui.listRow(a, R.drawable.ic_bolt, Theme.accent, "Quick Settings tile", "Add \"Emergency lock\" to your quick settings panel",
                null, new View.OnClickListener() {
                    @Override public void onClick(View v) { addTile(); }
                }));
        sc.addView(Ui.listRow(a, R.drawable.ic_apps, Theme.accent, "Home-screen panic widget", "A red button that locks everything",
                null, new View.OnClickListener() {
                    @Override public void onClick(View v) { addWidget(); }
                }));
        sc.addView(Ui.listRow(a, R.drawable.ic_shield, DeviceSecurity.adminActive(a) ? Theme.GREEN : Theme.AMBER, "Lock screen on activation",
                DeviceSecurity.adminActive(a) ? "On (device admin active)" : "Needs device admin — tap to enable", null, new View.OnClickListener() {
                    @Override public void onClick(View v) { go(new OnboardingScreens.Permissions(false)); }
                }));
        l.addView(sc);

        // privacy
        l.addView(Ui.section(a, "Emergency privacy mode"));
        LinearLayout pv = Ui.card(a);
        pv.addView(Ui.switchRow(a, R.drawable.ic_eye, Theme.PURPLE, "Hide ShieldLock notification content",
                "Lock-screen notifications show only \"Security notification\"", Settings.bool(a, Settings.PRIVATE_NOTIFICATIONS, true),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) { Settings.set(a, Settings.PRIVATE_NOTIFICATIONS, on); }
                }));
        pv.addView(Ui.listRow(a, R.drawable.ic_tune, Theme.PURPLE, "Hide previews for all apps",
                "Android doesn't let apps change this for other apps — open notification settings and choose \"Hide sensitive content\".",
                null, new View.OnClickListener() {
                    @Override public void onClick(View v) { a.openExternal(new Intent("android.settings.NOTIFICATION_SETTINGS")); }
                }));
        pv.addView(Ui.listRow(a, R.drawable.ic_person, Theme.accent, "Trusted emergency contacts", "Optional SMS alerts on emergency",
                null, new View.OnClickListener() { @Override public void onClick(View v) { go(new SecurityScreens.AntiTheft()); } }));
        l.addView(pv);

        // history
        List<EventLog.Event> hist = EventLog.ofTypes(a, EventLog.EMERGENCY_ON, EventLog.EMERGENCY_OFF, EventLog.THEFT_MODE);
        l.addView(Ui.section(a, "Emergency history"));
        LinearLayout hc = Ui.card(a);
        if (hist.isEmpty()) hc.addView(Ui.caption(a, "Emergency lock has never been used."));
        for (int i = 0; i < Math.min(20, hist.size()); i++) hc.addView(SecurityScreens.eventRow(a, hist.get(i)));
        l.addView(hc);
        return l;
    }

    private View pinRow(final int purpose, int icon, int color, String sub) {
        final String key = OnboardingScreens.purposeKey(purpose);
        boolean has = Auth.hasSecondary(a, key);
        final boolean enabled = purpose != OnboardingScreens.EMERGENCY || Auth.PIN.equals(Auth.type(a));
        View trailing = Ui.pill(a, has ? "SET" : "NOT SET", has ? Theme.GREEN : Theme.textFaint);
        return Ui.listRow(a, icon, color, OnboardingScreens.purposeName(purpose), sub, trailing, !enabled ? null : new View.OnClickListener() {
            @Override public void onClick(View v) { managePin(a, purpose); }
        });
    }

    /** Set / change / remove a secondary PIN (always after re-authentication). */
    static void managePin(final MainActivity a, final int purpose) {
        final String key = OnboardingScreens.purposeKey(purpose);
        if (!Auth.hasSecondary(a, key)) {
            OnboardingScreens.requireConfirm(a, new Runnable() {
                @Override public void run() { a.push(new OnboardingScreens.CredentialSetup(purpose, Auth.PIN)); }
            });
            return;
        }
        Dialogs.choice(a, OnboardingScreens.purposeName(purpose), new String[]{"Change", "Remove"}, -1, new Dialogs.Choice() {
            @Override public void onChoice(final int i) {
                OnboardingScreens.requireConfirm(a, new Runnable() {
                    @Override public void run() {
                        if (i == 0) a.push(new OnboardingScreens.CredentialSetup(purpose, Auth.PIN));
                        else { Auth.clearSecondary(a, key); a.rebuild(); }
                    }
                });
            }
        });
    }

    private void addTile() {
        if (Build.VERSION.SDK_INT >= 33) {
            StatusBarManager sbm = a.getSystemService(StatusBarManager.class);
            if (sbm != null) {
                sbm.requestAddTileService(new ComponentName(a, EmergencyTileService.class), "Emergency lock",
                        Icon.createWithResource(a, R.drawable.ic_stat_shield), a.getMainExecutor(),
                        new java.util.function.Consumer<Integer>() {
                            @Override public void accept(Integer r) { }
                        });
                return;
            }
        }
        Dialogs.info(a, "Add the tile", "Swipe down twice from the top of the screen, tap the pencil (edit) icon, and drag \"Emergency lock\" into your tiles.");
    }

    private void addWidget() {
        AppWidgetManager m = a.getSystemService(AppWidgetManager.class);
        if (m != null && m.isRequestPinAppWidgetSupported()) {
            m.requestPinAppWidget(new ComponentName(a, EmergencyWidget.class), null, null);
        } else {
            Dialogs.info(a, "Add the widget", "Long-press an empty area of your home screen, choose Widgets, find ShieldLock and drag \"Panic lock\" to your home screen.");
        }
    }

    /** Secure emergency unlock: Recovery PIN (or main credential) required. */
    public static final class Exit extends Screen {
        private LockPanel panel;

        @Override public String title() { return "Secure unlock"; }

        @Override public void onHidden() { if (panel != null) panel.dispose(); }

        @Override public View build() {
            if (panel != null) panel.dispose();
            panel = new LockPanel(a, LockPanel.EMERGENCY_EXIT, null, new LockPanel.Callback() {
                @Override public void onResult(Auth.Outcome o) {
                    if (o == Auth.Outcome.OK) {
                        Emergency.deactivate(a);
                        Ui.toast(a, "Emergency lock turned off");
                        a.pop();
                    }
                }
            });
            return panel;
        }
    }
}
