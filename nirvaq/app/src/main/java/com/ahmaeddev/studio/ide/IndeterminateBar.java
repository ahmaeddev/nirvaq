package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.core.content.ContextCompat;

/** Thin looping progress bar shown on cards that are building. */
public class IndeterminateBar extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private ValueAnimator anim;
    private float t;
    private boolean determinate;
    private float progress;

    public IndeterminateBar(Context c) {
        this(c, null);
    }

    public IndeterminateBar(Context c, AttributeSet a) {
        super(c, a);
        track.setColor(ContextCompat.getColor(c, R.color.surface2));
        bar.setColor(ContextCompat.getColor(c, R.color.accent));
    }

    /** Switches to a fixed progress value (0..1) instead of the looping animation. */
    public void setProgress(float p) {
        determinate = true;
        stop();
        progress = Math.max(0f, Math.min(1f, p));
        invalidate();
    }

    /** Back to the looping animation, for work that reports no percentage yet. */
    public void setIndeterminate() {
        determinate = false;
        progress = 0f;
        start();
        invalidate();
    }

    private void start() {
        if (anim != null || determinate) return;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(1300);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    private void stop() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
    }

    @Override
    protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility == VISIBLE && isAttachedToWindow()) start(); else stop();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getVisibility() == VISIBLE) start();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), rad = h / 2f;
        r.set(0, 0, w, h);
        c.drawRoundRect(r, rad, rad, track);
        if (determinate) {
            r.set(0, 0, w * progress, h);
            c.drawRoundRect(r, rad, rad, bar);
            return;
        }
        float seg = w * 0.4f;
        float x = -seg + (w + seg) * t;
        c.save();
        c.clipRect(0, 0, w, h);
        r.set(x, 0, x + seg, h);
        c.drawRoundRect(r, rad, rad, bar);
        c.restore();
    }
}
