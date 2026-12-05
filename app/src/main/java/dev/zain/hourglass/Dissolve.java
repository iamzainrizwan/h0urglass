package dev.zain.hourglass;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.animation.LinearInterpolator;

import java.util.Random;

/**
 * The tab switch: black square cells fill the screen in random order (a few red dots on the
 * leading edge), the tab swaps underneath, then the cells clear. About 350ms in all.
 */
public class Dissolve extends View {
    private static final long IN_MS = 150, OUT_MS = 190;
    private final Paint black = new Paint(), red = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float cell, dotR;
    private int cols, rows, n;
    private int[] order, pos;
    private boolean filling, running;
    private int shown;
    private ValueAnimator anim;

    public Dissolve(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        cell = 15 * d;
        dotR = 1.7f * d;
        black.setColor(Ui.BG);
        red.setColor(0xe6cc2222);
        setWillNotDraw(false);
        setClickable(false);
    }

    boolean running() {
        return running;
    }

    /** Fill, run mid (the swap), clear. */
    void run(Runnable mid) {
        if (getWidth() == 0) { mid.run(); return; }
        cols = (int) Math.ceil(getWidth() / cell);
        rows = (int) Math.ceil(getHeight() / cell);
        n = cols * rows;
        order = new int[n];
        pos = new int[n];
        for (int i = 0; i < n; i++) order[i] = i;
        Random r = new Random();
        for (int i = n - 1; i > 0; i--) { int j = r.nextInt(i + 1), t = order[i]; order[i] = order[j]; order[j] = t; }
        for (int i = 0; i < n; i++) pos[order[i]] = i;
        running = true;
        filling = true;
        step(IN_MS, () -> {
            mid.run();
            filling = false;
            step(OUT_MS, () -> { running = false; shown = 0; invalidate(); });
        });
    }

    private void step(long ms, Runnable then) {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofInt(0, n);
        anim.setDuration(ms);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> { shown = (int) a.getAnimatedValue(); invalidate(); });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator a) {
                then.run();
            }
        });
        anim.start();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!running || order == null) return;
        for (int i = 0; i < n; i++) {
            boolean on = filling ? pos[i] < shown : pos[i] >= shown;
            if (on) c.drawRect((i % cols) * cell, (i / cols) * cell, (i % cols + 1) * cell, (i / cols + 1) * cell, black);
        }
        if (!filling) return;
        for (int j = Math.max(0, shown - 30); j < shown && j < n; j++) {
            int i = order[j];
            c.drawCircle((i % cols) * cell + cell / 2, (i / cols) * cell + cell / 2, dotR, red);
        }
    }
}
