package com.shieldlock.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import com.shieldlock.app.core.Settings;

import java.util.ArrayList;
import java.util.List;

import static com.shieldlock.app.ui.Theme.dp;

/** 3x3 pattern lock. "Invisible" mode draws neither dots being selected nor the connecting line. */
public final class PatternView extends View {

    public interface Listener { void onPattern(List<Integer> nodes); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Integer> nodes = new ArrayList<>();
    private final boolean invisible, haptics;
    private float fx = -1, fy = -1;
    private boolean error = false, locked = false;
    private Listener listener;

    public PatternView(Context c, boolean invisible) {
        super(c);
        this.invisible = invisible;
        haptics = Settings.bool(c, Settings.HAPTICS, true);
        setContentDescription("Pattern lock. Draw your pattern by connecting the dots.");
    }

    public void setListener(Listener l) { listener = l; }

    public void setLocked(boolean l) { locked = l; setAlpha(l ? 0.35f : 1f); }

    private float cx(int i) { return getWidth() * (0.2f + 0.3f * (i % 3)); }
    private float cy(int i) { return getHeight() * (0.2f + 0.3f * (i / 3)); }

    @Override protected void onMeasure(int w, int h) {
        int size = Math.min(MeasureSpec.getSize(w), dp(300));
        setMeasuredDimension(size, size);
    }

    private int hit(float x, float y) {
        float r = getWidth() * 0.12f;
        for (int i = 0; i < 9; i++) {
            float dx = x - cx(i), dy = y - cy(i);
            if (dx * dx + dy * dy < r * r) return i;
        }
        return -1;
    }

    private void add(int n) {
        if (nodes.contains(n)) return;
        if (!nodes.isEmpty()) { // include a skipped middle node, as Android does
            int last = nodes.get(nodes.size() - 1);
            int r1 = last / 3, c1 = last % 3, r2 = n / 3, c2 = n % 3;
            if ((r1 + r2) % 2 == 0 && (c1 + c2) % 2 == 0) {
                int mid = ((r1 + r2) / 2) * 3 + (c1 + c2) / 2;
                if (!nodes.contains(mid)) nodes.add(mid);
            }
        }
        nodes.add(n);
        if (haptics) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (locked) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                nodes.clear();
                error = false;
                getParent().requestDisallowInterceptTouchEvent(true);
                // fall through
            case MotionEvent.ACTION_MOVE:
                fx = e.getX(); fy = e.getY();
                int h = hit(fx, fy);
                if (h >= 0) add(h);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                fx = -1;
                invalidate();
                if (!nodes.isEmpty() && listener != null) listener.onPattern(new ArrayList<>(nodes));
                return true;
            case MotionEvent.ACTION_CANCEL:
                nodes.clear(); fx = -1; invalidate();
                return true;
            default:
                return false;
        }
    }

    public void showError() {
        error = true;
        invalidate();
        postDelayed(new Runnable() { @Override public void run() { clear(); } }, 700);
    }

    public void clear() { nodes.clear(); error = false; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        int col = error ? Theme.RED : Theme.accent;
        boolean show = !invisible || error;
        if (show && !nodes.isEmpty()) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(5));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Theme.alpha(col, 0.75f));
            for (int i = 1; i < nodes.size(); i++) {
                c.drawLine(cx(nodes.get(i - 1)), cy(nodes.get(i - 1)), cx(nodes.get(i)), cy(nodes.get(i)), p);
            }
            if (fx >= 0) {
                int last = nodes.get(nodes.size() - 1);
                c.drawLine(cx(last), cy(last), fx, fy, p);
            }
        }
        for (int i = 0; i < 9; i++) {
            boolean sel = show && nodes.contains(i);
            p.setStyle(Paint.Style.FILL);
            if (sel) {
                p.setColor(Theme.alpha(col, 0.22f));
                c.drawCircle(cx(i), cy(i), dp(24), p);
            }
            p.setColor(sel ? col : Theme.textDim);
            c.drawCircle(cx(i), cy(i), sel ? dp(9) : dp(6), p);
        }
    }
}
