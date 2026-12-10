package com.shieldlock.app.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.shieldlock.app.R;

import static com.shieldlock.app.ui.Theme.dp;

/** Small builder toolkit for the programmatic, consistent ShieldLock UI. */
public final class Ui {
    private Ui() {}

    public static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    public static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    public static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    public static final Typeface MONO = Typeface.MONOSPACE;

    // ------------------------------------------------------------------ drawables

    public static GradientDrawable round(int fill, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    public static GradientDrawable roundStroke(int fill, int stroke, float radiusDp) {
        GradientDrawable g = round(fill, radiusDp);
        g.setStroke(Math.max(1, dp(1)), stroke);
        return g;
    }

    public static GradientDrawable gradient(int a, int b, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a, b});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** Frosted "glass" card: translucent gradient surface with a hairline highlight stroke. */
    public static GradientDrawable glass(float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Theme.alpha(Theme.surface2, Theme.dark ? 0.92f : 1f), Theme.alpha(Theme.surface, Theme.dark ? 0.96f : 1f)});
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(Math.max(1, dp(1)), Theme.alpha(Theme.dark ? 0xFFFFFFFF : 0xFF0B1220, Theme.dark ? 0.08f : 0.07f));
        return g;
    }

    public static Drawable ripple(Drawable content, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(Theme.alpha(Theme.accent, 0.25f)), content, round(0xFFFFFFFF, radiusDp));
    }

    // ------------------------------------------------------------------ layout

    public static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    public static LinearLayout.LayoutParams lpMargins(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    public static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    public static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    public static View space(Context c, int dpH) {
        View v = new View(c);
        v.setLayoutParams(lp(1, dp(dpH)));
        return v;
    }

    public static <T extends View> T margin(T v, int l, int t, int r, int b) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        LinearLayout.LayoutParams lp = p instanceof LinearLayout.LayoutParams ? (LinearLayout.LayoutParams) p
                : new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        v.setLayoutParams(lp);
        return v;
    }

    // ------------------------------------------------------------------ text

    public static TextView text(Context c, CharSequence s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * Theme.textScale);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setLineSpacing(0, 1.12f);
        return t;
    }

    public static TextView h1(Context c, CharSequence s) { return text(c, s, 26, Theme.text, BOLD); }
    public static TextView h2(Context c, CharSequence s) { return text(c, s, 19, Theme.text, BOLD); }
    public static TextView title(Context c, CharSequence s) { return text(c, s, 16, Theme.text, MEDIUM); }
    public static TextView body(Context c, CharSequence s) { return text(c, s, 14, Theme.textDim, REGULAR); }
    public static TextView caption(Context c, CharSequence s) { return text(c, s, 12, Theme.textFaint, REGULAR); }

    public static TextView section(Context c, String s) {
        TextView t = text(c, s.toUpperCase(), 12, Theme.textFaint, MEDIUM);
        t.setLetterSpacing(0.08f);
        t.setPadding(dp(4), dp(20), dp(4), dp(8));
        return t;
    }

    // ------------------------------------------------------------------ cards & buttons

    public static LinearLayout card(Context c) {
        LinearLayout l = col(c);
        l.setBackground(glass(20));
        l.setPadding(dp(16), dp(16), dp(16), dp(16));
        l.setLayoutParams(lpMargins(MATCH, WRAP, 0, 0, 0, 12));
        return l;
    }

    public static TextView button(Context c, String label, int style, View.OnClickListener l) {
        TextView b = text(c, label, 15, Theme.WHITE, MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(52));
        b.setPadding(dp(18), dp(12), dp(18), dp(12));
        Drawable bg;
        switch (style) {
            case 1: // secondary
                bg = roundStroke(Theme.surface2, Theme.stroke, 16);
                b.setTextColor(Theme.text);
                break;
            case 2: // danger
                bg = gradient(Theme.RED_DEEP, Theme.RED, 16);
                break;
            case 3: // ghost / text
                bg = round(0x00000000, 16);
                b.setTextColor(Theme.accent);
                break;
            default:
                bg = gradient(Theme.accent, Theme.accent2, 16);
        }
        b.setBackground(ripple(bg, 16));
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(l);
        b.setLayoutParams(lpMargins(MATCH, WRAP, 0, 4, 0, 4));
        return b;
    }

    public static TextView primary(Context c, String s, View.OnClickListener l) { return button(c, s, 0, l); }
    public static TextView secondary(Context c, String s, View.OnClickListener l) { return button(c, s, 1, l); }
    public static TextView danger(Context c, String s, View.OnClickListener l) { return button(c, s, 2, l); }
    public static TextView ghost(Context c, String s, View.OnClickListener l) { return button(c, s, 3, l); }

    public static ImageView icon(Context c, int res, int color, int sizeDp) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(res);
        iv.setImageTintList(ColorStateList.valueOf(color));
        iv.setLayoutParams(lp(dp(sizeDp), dp(sizeDp)));
        return iv;
    }

    /** Icon inside a soft tinted rounded square. */
    public static View iconBadge(Context c, int res, int color, int sizeDp) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(round(Theme.alpha(color, 0.16f), sizeDp * 0.32f));
        ImageView iv = icon(c, res, color, Math.round(sizeDp * 0.55f));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(sizeDp * 0.55f), dp(sizeDp * 0.55f), Gravity.CENTER);
        f.addView(iv, p);
        f.setLayoutParams(lp(dp(sizeDp), dp(sizeDp)));
        return f;
    }

    /** Standard list row: icon badge, title, subtitle, optional trailing view, chevron if clickable. */
    public static LinearLayout listRow(Context c, int iconRes, int color, String title, String sub, View trailing,
                                       View.OnClickListener click) {
        LinearLayout r = row(c);
        r.setMinimumHeight(dp(60));
        r.setPadding(dp(4), dp(8), dp(4), dp(8));
        if (iconRes != 0) {
            View ib = iconBadge(c, iconRes, color, 40);
            r.addView(ib);
        }
        LinearLayout texts = col(c);
        texts.setPadding(dp(iconRes != 0 ? 14 : 0), 0, dp(8), 0);
        texts.addView(title(c, title));
        if (sub != null && !sub.isEmpty()) {
            TextView s = caption(c, sub);
            s.setTextColor(Theme.textDim);
            texts.addView(s);
        }
        r.addView(texts, weight(1));
        if (trailing != null) r.addView(trailing);
        else if (click != null) r.addView(icon(c, R.drawable.ic_chevron, Theme.textFaint, 22));
        if (click != null) {
            r.setBackground(ripple(round(0x00000000, 14), 14));
            r.setOnClickListener(click);
            r.setClickable(true);
        }
        return r;
    }

    public static Switch toggle(Context c, boolean checked, CompoundButton.OnCheckedChangeListener l) {
        Switch s = new Switch(c);
        s.setChecked(checked);
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(states, new int[]{Theme.WHITE, Theme.dark ? 0xFFCBD5E1 : 0xFFFFFFFF}));
        s.setTrackTintList(new ColorStateList(states, new int[]{Theme.accent, Theme.dark ? 0xFF334155 : 0xFFB8C2D8}));
        s.setOnCheckedChangeListener(l);
        s.setMinimumHeight(dp(48));
        return s;
    }

    public static LinearLayout switchRow(Context c, int iconRes, int color, String title, String sub, boolean checked,
                                         CompoundButton.OnCheckedChangeListener l) {
        final Switch s = toggle(c, checked, l);
        LinearLayout r = listRow(c, iconRes, color, title, sub, s, null);
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { s.toggle(); }
        });
        r.setBackground(ripple(round(0x00000000, 14), 14));
        s.setContentDescription(title);
        return r;
    }

    public static TextView chip(Context c, String label, boolean selected, View.OnClickListener l) {
        TextView t = text(c, label, 13, selected ? Theme.WHITE : Theme.textDim, MEDIUM);
        t.setPadding(dp(14), dp(8), dp(14), dp(8));
        t.setMinHeight(dp(40));
        t.setGravity(Gravity.CENTER);
        t.setBackground(ripple(selected ? gradient(Theme.accent, Theme.accent2, 20) : roundStroke(Theme.surface, Theme.stroke, 20), 20));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams p = lp(WRAP, WRAP);
        p.setMargins(0, 0, dp(8), 0);
        t.setLayoutParams(p);
        return t;
    }

    public static TextView pill(Context c, String label, int color) {
        TextView t = text(c, label, 11, color, MEDIUM);
        t.setPadding(dp(10), dp(4), dp(10), dp(4));
        t.setBackground(round(Theme.alpha(color, 0.15f), 12));
        return t;
    }

    public static EditText input(Context c, String hint, int type) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setInputType(type);
        e.setTextColor(Theme.text);
        e.setHintTextColor(Theme.textFaint);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15 * Theme.textScale);
        e.setBackground(roundStroke(Theme.surface2, Theme.stroke, 14));
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        e.setMinHeight(dp(52));
        e.setLayoutParams(lpMargins(MATCH, WRAP, 0, 4, 0, 4));
        if ((type & InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0 || (type & InputType.TYPE_NUMBER_VARIATION_PASSWORD) != 0) {
            e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        }
        return e;
    }

    public static LinearLayout stat(Context c, String value, String label, int iconRes, int color) {
        LinearLayout l = col(c);
        l.setBackground(glass(18));
        l.setPadding(dp(14), dp(14), dp(14), dp(14));
        l.addView(iconBadge(c, iconRes, color, 34));
        TextView v = text(c, value, 22, Theme.text, BOLD);
        v.setPadding(0, dp(10), 0, 0);
        l.addView(v);
        l.addView(caption(c, label));
        return l;
    }

    /** Two equal-width columns. */
    public static LinearLayout pair(Context c, View a, View b) {
        LinearLayout r = row(c);
        r.setBaselineAligned(false);
        LinearLayout.LayoutParams pa = new LinearLayout.LayoutParams(0, WRAP, 1);
        pa.setMargins(0, 0, dp(6), dp(12));
        LinearLayout.LayoutParams pb = new LinearLayout.LayoutParams(0, WRAP, 1);
        pb.setMargins(dp(6), 0, 0, dp(12));
        r.addView(a, pa);
        r.addView(b, pb);
        return r;
    }

    public static LinearLayout banner(Context c, int color, int iconRes, String title, String text, String action,
                                      View.OnClickListener l) {
        LinearLayout b = col(c);
        b.setBackground(roundStroke(Theme.alpha(color, 0.12f), Theme.alpha(color, 0.45f), 18));
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        b.setLayoutParams(lpMargins(MATCH, WRAP, 0, 0, 0, 12));
        LinearLayout r = row(c);
        r.addView(icon(c, iconRes, color, 22));
        TextView t = text(c, title, 15, Theme.text, MEDIUM);
        t.setPadding(dp(10), 0, 0, 0);
        r.addView(t, weight(1));
        b.addView(r);
        if (text != null) {
            TextView d = body(c, text);
            d.setPadding(0, dp(6), 0, 0);
            b.addView(d);
        }
        if (action != null) {
            TextView a = text(c, action, 14, color, MEDIUM);
            a.setPadding(0, dp(10), 0, dp(4));
            a.setMinHeight(dp(40));
            a.setGravity(Gravity.CENTER_VERTICAL);
            a.setOnClickListener(l);
            b.addView(a);
        }
        return b;
    }

    public static LinearLayout empty(Context c, int iconRes, String title, String text) {
        LinearLayout l = col(c);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.setPadding(dp(24), dp(36), dp(24), dp(36));
        l.addView(iconBadge(c, iconRes, Theme.accent, 64));
        TextView t = h2(c, title);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(16), 0, dp(6));
        l.addView(t);
        TextView d = body(c, text);
        d.setGravity(Gravity.CENTER);
        l.addView(d);
        return l;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Theme.alpha(Theme.stroke, 0.7f));
        v.setLayoutParams(lpMargins(MATCH, Math.max(1, dp(1) / 2 + 1), 0, 2, 0, 2));
        return v;
    }

    public static void toast(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); }

    public static String ago(long t) {
        if (t <= 0) return "never";
        long d = (System.currentTimeMillis() - t) / 1000;
        if (d < 60) return "just now";
        if (d < 3600) return (d / 60) + " min ago";
        if (d < 86400) return (d / 3600) + " h ago";
        if (d < 86400 * 30) return (d / 86400) + " d ago";
        return new java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(new java.util.Date(t));
    }

    public static String time(long t) {
        return new java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.getDefault()).format(new java.util.Date(t));
    }

    public static String bytes(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(java.util.Locale.US, "%.1f KB", b / 1024f);
        if (b < 1024L * 1024 * 1024) return String.format(java.util.Locale.US, "%.1f MB", b / 1048576f);
        return String.format(java.util.Locale.US, "%.2f GB", b / 1073741824f);
    }
}
