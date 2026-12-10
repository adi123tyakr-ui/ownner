package com.shieldlock.app.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import static com.shieldlock.app.ui.Theme.dp;

/** Themed dialogs. */
public final class Dialogs {
    private Dialogs() {}

    public interface Text { void onText(String s); }
    public interface Choice { void onChoice(int index); }

    private static AlertDialog.Builder b(Context c) {
        return new AlertDialog.Builder(c, Theme.dark ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert);
    }

    public static void confirm(Context c, String title, String msg, String ok, final Runnable r) {
        b(c).setTitle(title).setMessage(msg)
                .setPositiveButton(ok, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { r.run(); }
                })
                .setNegativeButton("Cancel", null).show();
    }

    public static void info(Context c, String title, String msg) {
        b(c).setTitle(title).setMessage(msg).setPositiveButton("OK", null).show();
    }

    public static void input(Context c, String title, String hint, String initial, int type, final Text cb) {
        final EditText e = Ui.input(c, hint, type);
        if (initial != null) e.setText(initial);
        LinearLayout wrap = Ui.col(c);
        wrap.setPadding(dp(20), dp(8), dp(20), 0);
        wrap.addView(e);
        b(c).setTitle(title).setView(wrap)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { cb.onText(e.getText().toString().trim()); }
                })
                .setNegativeButton("Cancel", null).show();
    }

    public static void choice(Context c, String title, String[] items, int selected, final Choice cb) {
        b(c).setTitle(title).setSingleChoiceItems(items, selected, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { d.dismiss(); cb.onChoice(w); }
        }).setNegativeButton("Cancel", null).show();
    }

    public static AlertDialog view(Context c, String title, View v, String ok, final Runnable onOk) {
        AlertDialog.Builder bb = b(c).setTitle(title).setView(v);
        if (ok != null) bb.setPositiveButton(ok, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { if (onOk != null) onOk.run(); }
        });
        bb.setNegativeButton(ok == null ? "Close" : "Cancel", null);
        return bb.show();
    }
}
