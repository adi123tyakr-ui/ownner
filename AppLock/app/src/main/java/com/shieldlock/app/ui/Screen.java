package com.shieldlock.app.ui;

import android.content.Context;
import android.content.Intent;
import android.view.View;

/** One screen of the single-activity UI. Screens are rebuilt from real data every time they show. */
public abstract class Screen {
    protected MainActivity a;

    public abstract String title();

    /** Builds the content view from current data. */
    public abstract View build();

    /** Bottom-navigation tab this screen belongs to ("home", "apps", "vault", "tools", "more"), or null to hide the bar. */
    public String tab() { return null; }

    /** Tab roots have no back arrow. */
    public boolean isRoot() { return false; }

    public boolean scrolls() { return true; }

    /** Optional trailing header action. */
    public View headerAction() { return null; }

    public void onHidden() { }

    public boolean onBack() { return false; }

    public void onActivityResult(int req, int res, Intent data) { }

    public void onPermissionResult(int req, boolean granted) { }

    protected Context c() { return a; }

    protected void refresh() { a.rebuild(); }

    protected void go(Screen s) { a.push(s); }
}
