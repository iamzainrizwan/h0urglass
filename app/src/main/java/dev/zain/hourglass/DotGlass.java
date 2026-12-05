package dev.zain.hourglass;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.animation.PathInterpolator;

import java.util.ArrayList;
import java.util.List;

/**
 * The dot hourglass: an 11x15 grid whose glass, caps and sand are all dots. Sand sits in each
 * bulb in fill order (bottom row first, centre out); drain drops grains one at a time down the
 * neck, flip turns it over, recolor repaints the sand row by row from the bottom (the front row
 * flashing white). Used by the
 * block and unlock screens, home's pull-to-refresh, and (as a bitmap) the time widget.
 */
public class DotGlass extends View {
    static final int COLS = 11, ROWS = 15;
    /** Interior half-widths of rows 1..13; row 7 is the neck. */
    private static final int[] HALF = {4, 4, 3, 2, 1, 0, 0, 0, 1, 2, 3, 4, 4};
    private static final int[][] TOP = cells(6, 1), BOT = cells(13, 8);
    /** Sand cells per bulb. */
    static final int CAP = TOP.length;

    private static int[][] cells(int from, int to) {
        List<int[]> out = new ArrayList<>();
        for (int r = from; from > to ? r >= to : r <= to; r += from > to ? -1 : 1) {
            int h = HALF[r - 1];
            for (int d = 0; d <= h; d++) {
                out.add(new int[]{r, 5 - d});
                if (d > 0) out.add(new int[]{r, 5 + d});
            }
        }
        return out.toArray(new int[0][]);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float pitch;
    private int top, bot = CAP, color = Ui.RED, next;
    /** Rows at or below this are drawn in `next` (a recolour in progress); ROWS = none. */
    private int recolorFrom = ROWS;
    private final List<Integer> grains = new ArrayList<>();
    private int falling; // grains still to drop in the current drain
    private int gen;
    private ValueAnimator turning;

    /** postDelayed that's dropped if set() has been called since. */
    private void later(Runnable r, long ms) {
        int g = gen;
        postDelayed(() -> { if (g == gen) r.run(); }, ms);
    }

    public DotGlass(Context c) {
        super(c);
        pitch = 6 * c.getResources().getDisplayMetrics().density;
    }

    DotGlass(Context c, float pitchDp, int color) {
        this(c);
        pitch = pitchDp * c.getResources().getDisplayMetrics().density;
        this.color = color;
    }

    void setPitchDp(float dp) {
        pitch = dp * getResources().getDisplayMetrics().density;
        requestLayout();
    }

    /** Sand in the top and bottom bulbs, 0..CAP each. */
    void set(int top, int bot) {
        gen++; // drops any drain, fall or recolour still scheduled
        grains.clear();
        falling = 0;
        this.top = clamp(top);
        this.bot = clamp(bot);
        invalidate();
    }

    int top() {
        return top;
    }

    void setColor(int c) {
        color = c;
        recolorFrom = ROWS;
        invalidate();
    }

    private static int clamp(int n) {
        return Math.max(0, Math.min(CAP, n));
    }

    /** Drop n grains from the top bulb, one every gapMs, each falling to the pile; then() after the last lands. */
    void drain(int n, long gapMs, Runnable then) {
        int count = Math.min(n, top);
        if (count <= 0) { if (then != null) later(then, 0); return; }
        falling = count;
        for (int i = 0; i < count; i++) {
            boolean last = i == count - 1;
            later(() -> {
                if (top <= 0) return;
                top--;
                fall(last ? then : null);
            }, i * gapMs);
        }
    }

    /** True while grains are still dropping. */
    boolean draining() {
        return falling > 0 || !grains.isEmpty();
    }

    private int surface() {
        int[] b = BOT[Math.min(bot, CAP - 1)];
        return bot >= CAP ? 8 : b[0];
    }

    private void fall(Runnable then) {
        final int[] at = {7};
        grains.add(7);
        invalidate();
        Runnable step = new Runnable() {
            @Override
            public void run() {
                int idx = grains.indexOf(at[0]);
                if (at[0] + 1 < surface() && idx >= 0) {
                    at[0]++;
                    grains.set(idx, at[0]);
                    invalidate();
                    later(this, 28);
                    return;
                }
                if (idx >= 0) grains.remove(idx);
                bot = clamp(bot + 1);
                falling = Math.max(0, falling - 1);
                invalidate();
                if (then != null) later(then, 200);
            }
        };
        later(step, 28);
    }

    /** Turn over (half a turn with a little wind-up and overshoot), then swap the bulbs. */
    void flip(long ms, Runnable then) {
        flip(ms, null, then);
    }

    /**
     * Turn over. The bulbs swap the moment the glass first comes upright (land() runs then), so
     * sand can start falling while the overshoot settles; then() runs once it's still.
     */
    void flip(long ms, Runnable land, Runnable then) {
        if (turning != null) turning.cancel();
        setPivotX(getWidth() / 2f);
        setPivotY(getHeight() / 2f);
        boolean[] landed = {false};
        Runnable swap = () -> {
            landed[0] = true;
            int t = top;
            top = bot;
            bot = t;
            invalidate();
            if (land != null) land.run();
        };
        ValueAnimator va = ValueAnimator.ofFloat(0, 1).setDuration(ms);
        va.setInterpolator(new PathInterpolator(0.6f, -0.45f, 0.3f, 1.4f));
        va.addUpdateListener(a -> {
            float p = (float) a.getAnimatedValue();
            if (!landed[0] && p >= 1f) swap.run();
            // the glass is symmetric, so half a turn with the bulbs swapped looks the same as none
            setRotation(landed[0] ? 180 * (p - 1) : 180 * p);
        });
        va.addListener(new AnimatorListenerAdapter() {
            boolean cancelled;
            @Override public void onAnimationCancel(Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(Animator a) {
                turning = null;
                if (cancelled) return;
                if (!landed[0]) swap.run();
                setRotation(0);
                if (then != null) then.run();
            }
        });
        turning = va;
        va.start();
    }

    /** Repaint the sand in c, a row at a time from the bottom, over ms. */
    void recolor(int c, long ms, Runnable then) {
        next = c;
        for (int i = 0; i <= ROWS; i++) {
            int row = ROWS - i;
            boolean end = i == ROWS;
            later(() -> {
                if (end) { color = next; recolorFrom = ROWS; } else recolorFrom = row;
                invalidate();
                if (end && then != null) then.run();
            }, i * ms / ROWS);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        gen++;
        if (turning != null) turning.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(resolveSize((int) Math.ceil(COLS * pitch), wSpec), resolveSize((int) Math.ceil(ROWS * pitch), hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        // centred in whatever box we're given, so the pivot (the view's centre) is the glass's centre
        c.save();
        c.translate((getWidth() - COLS * pitch) / 2f, (getHeight() - ROWS * pitch) / 2f);
        paint(c, paint, pitch, top, bot, color, next, recolorFrom, grains);
        c.restore();
    }

    private static void paint(Canvas c, Paint p, float pitch, int top, int bot, int color, int next, int recolorFrom, List<Integer> grains) {
        float r = pitch * 0.38f;
        p.setColor(Ui.FG);
        for (int col = 0; col < COLS; col++) {
            dot(c, p, pitch, r, 0, col);
            dot(c, p, pitch, r, ROWS - 1, col);
        }
        for (int row = 1; row <= 13; row++) {
            int h = HALF[row - 1];
            p.setColor(0xff555555);
            dot(c, p, pitch, r, row, 4 - h);
            dot(c, p, pitch, r, row, 6 + h);
            p.setColor(0xff141414);
            for (int col = 5 - h; col <= 5 + h; col++) dot(c, p, pitch, r, row, col);
        }
        for (int i = 0; i < top; i++) sand(c, p, pitch, r, TOP[i], color, next, recolorFrom);
        for (int i = 0; i < bot; i++) sand(c, p, pitch, r, BOT[i], color, next, recolorFrom);
        if (grains != null) for (int g : grains) sand(c, p, pitch, r, new int[]{g, 5}, color, next, recolorFrom);
    }

    /** A grain of sand: old colour above the recolour front, white on it (with a halo), new below. */
    private static void sand(Canvas c, Paint p, float pitch, float r, int[] cell, int color, int next, int recolorFrom) {
        int d = cell[0] - recolorFrom;
        if (d == 0) {
            p.setColor(0x40ffffff);
            c.drawCircle(cell[1] * pitch + pitch / 2, cell[0] * pitch + pitch / 2, r * 1.9f, p);
        }
        p.setColor(d < 0 ? color : d == 0 ? Ui.FG_BRIGHT : d == 1 ? mix(Ui.FG_BRIGHT, next, 0.5f) : next);
        dot(c, p, pitch, r, cell[0], cell[1]);
    }

    /** a blended towards b by t (0..1), per channel. */
    static int mix(int a, int b, float t) {
        int out = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int x = (a >> sh) & 0xff, y = (b >> sh) & 0xff;
            out |= Math.round(x + (y - x) * t) << sh;
        }
        return out;
    }

    private static void dot(Canvas c, Paint p, float pitch, float r, int row, int col) {
        c.drawCircle(col * pitch + pitch / 2, row * pitch + pitch / 2, r, p);
    }

    /** The glass as a bitmap, for widgets: `left` (0..1) of the sand still in the top bulb. */
    static Bitmap bitmap(float pitchPx, float left, int color) {
        int top = Math.round(CAP * Math.max(0, Math.min(1, left)));
        Bitmap b = Bitmap.createBitmap((int) Math.ceil(COLS * pitchPx), (int) Math.ceil(ROWS * pitchPx), Bitmap.Config.ARGB_8888);
        paint(new Canvas(b), new Paint(Paint.ANTI_ALIAS_FLAG), pitchPx, top, CAP - top, color, color, ROWS, null);
        return b;
    }
}
