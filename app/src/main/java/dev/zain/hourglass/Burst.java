package dev.zain.hourglass;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

import java.util.Random;

/**
 * A spray of dots flying out from a point and fading, snapped to a coarse grid so it moves like
 * the dot matrix. Covers its parent; removes itself when done. The unlock fires one as the glass
 * lands.
 */
@android.annotation.SuppressLint("ViewConstructor") // only ever made in code, by fire()
final class Burst extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] ang, dist;
    private final float cx, cy, from, grid, dot;
    private final int color;
    private float t;

    private Burst(Context c, float cx, float cy, float fromDp, int n, int color) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        this.cx = cx;
        this.cy = cy;
        this.color = color;
        from = fromDp * d;
        grid = 6 * d;
        dot = 3f * d;
        Random rng = new Random();
        ang = new float[n];
        dist = new float[n];
        for (int i = 0; i < n; i++) {
            ang[i] = (float) (2 * Math.PI * (i + rng.nextFloat() * 0.8f) / n);
            dist[i] = (50 + rng.nextFloat() * 110) * d;
        }
    }

    /** Spray n dots of color out of (cx, cy) in parent's coordinates, starting fromDp out. */
    static void fire(ViewGroup parent, int index, float cx, float cy, float fromDp, int n, int color, long ms) {
        Burst b = new Burst(parent.getContext(), cx, cy, fromDp, n, color);
        parent.addView(b, index, new ViewGroup.LayoutParams(-1, -1));
        ValueAnimator va = ValueAnimator.ofFloat(0, 1).setDuration(ms);
        va.setInterpolator(new DecelerateInterpolator(1.6f));
        va.addUpdateListener(a -> { b.t = (float) a.getAnimatedValue(); b.invalidate(); });
        va.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) { parent.removeView(b); }
        });
        va.start();
    }

    @Override
    protected void onDraw(Canvas c) {
        paint.setColor(color);
        paint.setAlpha(Math.round(255 * (1 - t * t)));
        float r = dot * (1 - 0.5f * t);
        for (int i = 0; i < ang.length; i++) {
            float k = from + dist[i] * t;
            float x = Math.round((cx + (float) Math.cos(ang[i]) * k) / grid) * grid;
            float y = Math.round((cy + (float) Math.sin(ang[i]) * k) / grid) * grid;
            c.drawCircle(x, y, r, paint);
        }
    }
}
