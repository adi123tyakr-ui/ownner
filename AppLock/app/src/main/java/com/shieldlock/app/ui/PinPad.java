package com.shieldlock.app.ui;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.SoundEffectConstants;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.shieldlock.app.R;
import com.shieldlock.app.core.CryptoCore;
import com.shieldlock.app.core.Settings;

import java.security.SecureRandom;
import java.util.Arrays;

import static com.shieldlock.app.ui.Theme.dp;

/** Modern PIN keypad with optional randomized digit order (defeats smudge/shoulder-surfing). */
public final class PinPad extends LinearLayout {

    public interface Listener { void onSubmit(char[] pin); }

    private final char[] buf = new char[6];
    private int len = 0;
    private final int autoLen;
    private final boolean random, haptics, sounds;
    private final LinearLayout dots;
    private final LinearLayout grid;
    private Listener listener;
    private final TextView[] digitKeys = new TextView[10];

    /** @param autoSubmitLength submit automatically at this length (0 = only via the OK key) */
    public PinPad(Context c, int autoSubmitLength, boolean randomOrder) {
        super(c);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        autoLen = autoSubmitLength;
        random = randomOrder;
        haptics = Settings.bool(c, Settings.HAPTICS, true);
        sounds = Settings.bool(c, Settings.SOUNDS, false);
        dots = Ui.row(c);
        dots.setGravity(Gravity.CENTER);
        dots.setMinimumHeight(dp(36));
        addView(dots, Ui.lp(Ui.MATCH, Ui.WRAP));
        grid = Ui.col(c);
        grid.setPadding(0, dp(12), 0, 0);
        addView(grid, Ui.lp(Ui.WRAP, Ui.WRAP));
        build();
        renderDots();
    }

    public void setListener(Listener l) { listener = l; }

    private void build() {
        grid.removeAllViews();
        int[] order = {1, 2, 3, 4, 5, 6, 7, 8, 9, 0};
        if (random) {
            SecureRandom r = new SecureRandom();
            for (int i = order.length - 1; i > 0; i--) {
                int j = r.nextInt(i + 1);
                int t = order[i]; order[i] = order[j]; order[j] = t;
            }
        }
        for (int row = 0; row < 3; row++) {
            LinearLayout rl = Ui.row(getContext());
            for (int col = 0; col < 3; col++) rl.addView(key(order[row * 3 + col]));
            grid.addView(rl);
        }
        LinearLayout last = Ui.row(getContext());
        last.addView(action(R.drawable.ic_back, "Delete", new OnClickListener() {
            @Override public void onClick(View v) { feedback(v); if (len > 0) { buf[--len] = 0; renderDots(); } }
        }));
        last.addView(key(order[9]));
        last.addView(action(R.drawable.ic_check, "Confirm", new OnClickListener() {
            @Override public void onClick(View v) { feedback(v); submit(); }
        }));
        grid.addView(last);
    }

    private View key(final int digit) {
        TextView t = Ui.text(getContext(), String.valueOf(digit), 28, Theme.text, Ui.REGULAR);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.ripple(Ui.glass(40), 40));
        t.setContentDescription(String.valueOf(digit));
        t.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                feedback(v);
                if (len >= buf.length) return;
                buf[len++] = (char) ('0' + digit);
                renderDots();
                if (autoLen > 0 && len == autoLen) submit();
            }
        });
        digitKeys[digit] = t;
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(74), dp(74));
        p.setMargins(dp(10), dp(8), dp(10), dp(8));
        t.setLayoutParams(p);
        return t;
    }

    private View action(int icon, String desc, OnClickListener l) {
        FrameLayout f = new FrameLayout(getContext());
        f.setBackground(Ui.ripple(Ui.round(0x00000000, 40), 40));
        f.addView(Ui.icon(getContext(), icon, Theme.textDim, 28),
                new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER));
        f.setContentDescription(desc);
        f.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(74), dp(74));
        p.setMargins(dp(10), dp(8), dp(10), dp(8));
        f.setLayoutParams(p);
        return f;
    }

    private void feedback(View v) {
        if (haptics) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        if (sounds) v.playSoundEffect(SoundEffectConstants.CLICK);
    }

    private void renderDots() {
        dots.removeAllViews();
        int n = Math.max(autoLen > 0 ? autoLen : 4, len);
        for (int i = 0; i < n; i++) {
            View d = new View(getContext());
            boolean on = i < len;
            d.setBackground(on ? Ui.gradient(Theme.accent, Theme.accent2, 8) : Ui.roundStroke(0x00000000, Theme.textFaint, 8));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(14), dp(14));
            p.setMargins(dp(8), 0, dp(8), 0);
            dots.addView(d, p);
        }
        dots.setContentDescription(len + " digits entered");
    }

    private void submit() {
        if (len < 4) { error(); return; }
        char[] out = Arrays.copyOf(buf, len);
        clear();
        if (listener != null) listener.onSubmit(out);
        else CryptoCore.wipe(out);
    }

    public void clear() {
        Arrays.fill(buf, '\0');
        len = 0;
        renderDots();
    }

    public void error() {
        clear();
        if (haptics) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (!Theme.reduceMotion) {
            ObjectAnimator.ofFloat(dots, "translationX", 0, dp(16), -dp(16), dp(10), -dp(10), dp(4), 0)
                    .setDuration(380).start();
        }
        if (random) build();
    }

    public void setLocked(boolean locked) {
        setAlpha(locked ? 0.35f : 1f);
        for (int i = 0; i < grid.getChildCount(); i++) {
            LinearLayout r = (LinearLayout) grid.getChildAt(i);
            for (int j = 0; j < r.getChildCount(); j++) r.getChildAt(j).setEnabled(!locked);
        }
    }
}
