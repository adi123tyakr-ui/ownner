package com.cleanguard.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/** Animated circular safety-score gauge. */
public class ScoreRing extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG),
            big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private int score = -1;
    private float shown;
    private String caption = "";

    public ScoreRing(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        track.setStyle(Paint.Style.STROKE); track.setStrokeWidth(12 * d); track.setColor((MainActivity.MUTED & 0xFFFFFF) | 0x33000000);
        arc.setStyle(Paint.Style.STROKE); arc.setStrokeWidth(12 * d); arc.setStrokeCap(Paint.Cap.ROUND);
        big.setColor(MainActivity.TEXT); big.setTextAlign(Paint.Align.CENTER); big.setTextSize(44 * d); big.setTypeface(Typeface.DEFAULT_BOLD);
        small.setColor(MainActivity.MUTED); small.setTextAlign(Paint.Align.CENTER); small.setTextSize(13 * d);
    }

    public void set(int s, String cap) {
        score = s;
        caption = cap;
        if (s < 0) { shown = 0; invalidate(); return; }
        ValueAnimator a = ValueAnimator.ofFloat(0, s);
        a.setDuration(900);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator v) { shown = (Float) v.getAnimatedValue(); invalidate(); }
        });
        a.start();
    }

    @Override
    protected void onMeasure(int w, int h) {
        int size = Math.min(MeasureSpec.getSize(w), (int) (190 * getResources().getDisplayMetrics().density));
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onDraw(Canvas c) {
        float pad = arc.getStrokeWidth();
        box.set(pad, pad, getWidth() - pad, getHeight() - pad);
        c.drawArc(box, 0, 360, false, track);
        int col = score < 0 ? MainActivity.PRIMARY : shown >= 80 ? MainActivity.GREEN : shown >= 50 ? MainActivity.ORANGE : MainActivity.RED;
        arc.setColor(col);
        c.drawArc(box, -90, 360f * (score < 0 ? 0 : shown) / 100f, false, arc);
        c.drawText(score < 0 ? "--" : String.valueOf(Math.round(shown)), getWidth() / 2f, getHeight() / 2f + big.getTextSize() * 0.3f, big);
        c.drawText(caption, getWidth() / 2f, getHeight() / 2f + big.getTextSize() * 0.3f + small.getTextSize() * 1.6f, small);
    }
}
