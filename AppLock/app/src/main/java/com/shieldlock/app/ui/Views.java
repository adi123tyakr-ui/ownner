package com.shieldlock.app.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import static com.shieldlock.app.ui.Theme.dp;

/** Custom-drawn, animated views. All animations stop when "Reduce motion" is on. */
public final class Views {
    private Views() {}

    /** Animated shield with pulsing "live protection" rings. state: 0 protected, 1 warning, 2 off. */
    public static final class ShieldView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path shield = new Path(), mark = new Path();
        private float phase = 0;
        private int state = 0;
        private ValueAnimator anim;

        public ShieldView(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        public void setState(int s) {
            state = s;
            setContentDescription(s == 0 ? "Protection active" : s == 1 ? "Protection needs attention" : "Protection off");
            invalidate();
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (Theme.reduceMotion) return;
            anim = ValueAnimator.ofFloat(0, 1);
            anim.setDuration(2400);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) { phase = (float) a.getAnimatedValue(); invalidate(); }
            });
            anim.start();
        }

        @Override protected void onDetachedFromWindow() {
            if (anim != null) anim.cancel();
            super.onDetachedFromWindow();
        }

        private int color() { return state == 0 ? Theme.GREEN : state == 1 ? Theme.AMBER : Theme.RED; }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2, r = Math.min(w, h) / 2;
            int col = color();
            p.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < 3; i++) {
                float t = (phase + i / 3f) % 1f;
                p.setStrokeWidth(dp(2));
                p.setColor(Theme.alpha(col, (1 - t) * 0.45f));
                c.drawCircle(cx, cy, r * (0.55f + 0.45f * t), p);
            }
            // shield body
            float s = r * 0.62f;
            shield.reset();
            shield.moveTo(cx, cy - s);
            shield.lineTo(cx + s * 0.82f, cy - s * 0.62f);
            shield.lineTo(cx + s * 0.82f, cy - s * 0.02f);
            shield.cubicTo(cx + s * 0.82f, cy + s * 0.55f, cx + s * 0.4f, cy + s * 0.88f, cx, cy + s);
            shield.cubicTo(cx - s * 0.4f, cy + s * 0.88f, cx - s * 0.82f, cy + s * 0.55f, cx - s * 0.82f, cy - s * 0.02f);
            shield.lineTo(cx - s * 0.82f, cy - s * 0.62f);
            shield.close();
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(cx - s, cy - s, cx + s, cy + s,
                    state == 2 ? Theme.RED_DEEP : Theme.accent, state == 2 ? Theme.RED : Theme.accent2, Shader.TileMode.CLAMP));
            c.drawPath(shield, p);
            p.setShader(null);
            // glyph
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(s * 0.16f);
            p.setColor(Theme.WHITE);
            mark.reset();
            if (state == 0) {
                mark.moveTo(cx - s * 0.36f, cy + s * 0.02f);
                mark.lineTo(cx - s * 0.08f, cy + s * 0.3f);
                mark.lineTo(cx + s * 0.4f, cy - s * 0.24f);
                c.drawPath(mark, p);
            } else {
                c.drawLine(cx, cy - s * 0.36f, cx, cy + s * 0.12f, p);
                c.drawPoint(cx, cy + s * 0.4f, p);
            }
        }
    }

    /** Circular, animated score ring (0..100). */
    public static final class ScoreRing extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private float shown = 0;
        private int score = 0;
        private String label = "";

        public ScoreRing(Context c) { super(c); }

        public void setScore(int s, String label) {
            score = s;
            this.label = label;
            setContentDescription("Security score " + s + " out of 100, " + label);
            if (Theme.reduceMotion) { shown = s; invalidate(); return; }
            ValueAnimator a = ValueAnimator.ofFloat(0, s);
            a.setDuration(1100);
            a.setInterpolator(new AccelerateDecelerateInterpolator());
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator v) { shown = (float) v.getAnimatedValue(); invalidate(); }
            });
            a.start();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), sw = dp(10);
            float d = Math.min(w, h) - sw;
            oval.set((w - d) / 2, (h - d) / 2, (w + d) / 2, (h + d) / 2);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(sw);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setShader(null);
            p.setColor(Theme.alpha(Theme.textFaint, 0.25f));
            c.drawArc(oval, 0, 360, false, p);
            int col = score >= 85 ? Theme.GREEN : score >= 70 ? Theme.accent : score >= 50 ? Theme.AMBER : Theme.RED;
            p.setShader(new SweepGradient(w / 2, h / 2, new int[]{Theme.accent2, col, Theme.accent2}, null));
            c.save();
            c.rotate(-90, w / 2, h / 2);
            c.drawArc(oval, 0, 360 * shown / 100f, false, p);
            c.restore();
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(Theme.text);
            p.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            p.setTextSize(d * 0.3f);
            c.drawText(String.valueOf(Math.round(shown)), w / 2, h / 2 + d * 0.06f, p);
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            p.setTextSize(d * 0.1f);
            p.setColor(Theme.textDim);
            c.drawText(label, w / 2, h / 2 + d * 0.24f, p);
        }
    }

    /** Minimal bar chart for daily counts. */
    public static final class BarChart extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int[] values = new int[0];
        private String[] labels = new String[0];
        private final RectF r = new RectF();

        public BarChart(Context c) { super(c); }

        public void setData(int[] v, String[] l) {
            values = v; labels = l;
            StringBuilder sb = new StringBuilder("Chart: ");
            for (int i = 0; i < v.length; i++) sb.append(l[i]).append(' ').append(v[i]).append(", ");
            setContentDescription(sb.toString());
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            if (values.length == 0) return;
            int max = 1;
            for (int v : values) max = Math.max(max, v);
            float w = getWidth(), h = getHeight(), lh = dp(18), top = dp(18);
            float slot = w / values.length, bw = slot * 0.5f;
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(dp(11));
            for (int i = 0; i < values.length; i++) {
                float bh = (h - lh - top) * values[i] / (float) max;
                float x = slot * i + (slot - bw) / 2;
                r.set(x, h - lh - Math.max(bh, dp(3)), x + bw, h - lh);
                p.setShader(new LinearGradient(0, r.top, 0, r.bottom, Theme.accent2, Theme.accent, Shader.TileMode.CLAMP));
                if (values[i] == 0) { p.setShader(null); p.setColor(Theme.alpha(Theme.textFaint, 0.3f)); }
                c.drawRoundRect(r, dp(6), dp(6), p);
                p.setShader(null);
                p.setColor(Theme.textFaint);
                c.drawText(labels[i], slot * i + slot / 2, h - dp(4), p);
                if (values[i] > 0) { p.setColor(Theme.text); c.drawText(String.valueOf(values[i]), slot * i + slot / 2, r.top - dp(4), p); }
            }
        }
    }

    /** Icon with expanding rings (fingerprint / scanning animation). */
    public static final class PulseIcon extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Drawable d;
        private float phase;
        private ValueAnimator anim;
        private int color;

        public PulseIcon(Context c, int res, int color) {
            super(c);
            this.color = color;
            d = c.getDrawable(res).mutate();
            d.setTint(color);
        }

        public void setColor(int col) { color = col; d.setTint(col); invalidate(); }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (Theme.reduceMotion) return;
            anim = ValueAnimator.ofFloat(0, 1);
            anim.setDuration(1800);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) { phase = (float) a.getAnimatedValue(); invalidate(); }
            });
            anim.start();
        }

        @Override protected void onDetachedFromWindow() {
            if (anim != null) anim.cancel();
            super.onDetachedFromWindow();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2;
            p.setStyle(Paint.Style.FILL);
            p.setColor(Theme.alpha(color, 0.12f));
            c.drawCircle(w / 2, h / 2, r * 0.62f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            for (int i = 0; i < 2; i++) {
                float t = (phase + i * 0.5f) % 1f;
                p.setColor(Theme.alpha(color, (1 - t) * 0.5f));
                c.drawCircle(w / 2, h / 2, r * (0.62f + 0.38f * t), p);
            }
            int s = (int) (r * 0.7f);
            d.setBounds((int) (w / 2 - s / 2f), (int) (h / 2 - s / 2f), (int) (w / 2 + s / 2f), (int) (h / 2 + s / 2f));
            d.draw(c);
        }
    }
}
