package dev.zain.hourglass;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * A grid of round dots, each with its own colour: a bar (one row, the first n lit), the window
 * strip, sparkline columns and heatmap cells. A bar stretches its dots across the width it's
 * given; anything else sits at a fixed pitch. fillTo sweeps a bar's lit count dot by dot; a bar
 * can show a white head dot (a glint leading a fill) and pulse one dot.
 */
public class DotCells extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private int cols, rows;
    private int[] cells; // row-major colours; 0 = nothing drawn
    private float dot, gap;
    private boolean stretch, square, fit;
    /** Bar mode: lit count, lit and unlit colours, glow on the lit dots. */
    private int lit, on = Ui.RED, off = Ui.SELECTION;
    private boolean bar, glow;
    /** A cell with a ring round it (today, on a heatmap), -1 for none. */
    private int ring = -1, ringColor;
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** A cell that blinks (the window strip's "now"), -1 for none. */
    private int blink = -1;
    private boolean blinkOn = true;
    private ValueAnimator sweep, pulser;
    /** Bars: the dot drawn white (-1 none), and the dot pulsing with its strength 0..1. */
    private int head = -1, pulseAt = -1;
    private float pulse;
    private final Runnable blinker = new Runnable() {
        @Override
        public void run() {
            blinkOn = !blinkOn;
            invalidate();
            postDelayed(this, 550);
        }
    };

    public DotCells(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        dot = 5 * density;
        gap = 2 * density;
    }

    /** A bar of n dots stretched across the width; the first lit are on. */
    static DotCells bar(Context c, int n, int lit, int on) {
        DotCells d = new DotCells(c);
        d.cols = n;
        d.rows = 1;
        d.bar = true;
        d.stretch = true;
        d.lit = lit;
        d.on = on;
        return d;
    }

    /** A fixed-pitch grid; set colours with set(). */
    static DotCells grid(Context c, int cols, int rows, float dotDp, float gapDp) {
        DotCells d = new DotCells(c);
        d.cols = cols;
        d.rows = rows;
        d.cells = new int[cols * rows];
        d.dot = dotDp * d.density;
        d.gap = gapDp * d.density;
        return d;
    }

    DotCells size(float dotDp, float gapDp) {
        dot = dotDp * density;
        gap = gapDp * density;
        requestLayout();
        return this;
    }

    /** Spread the dots across the given width (space-between) instead of a fixed pitch. */
    DotCells stretch(boolean s) {
        stretch = s;
        requestLayout();
        return this;
    }

    /** Square cells (heatmaps) instead of round dots. */
    DotCells square(boolean q) {
        square = q;
        invalidate();
        return this;
    }

    /** Size the cells to fill the given width, keeping the gap; the height follows. */
    DotCells fit(boolean f) {
        fit = f;
        requestLayout();
        return this;
    }

    DotCells glow(boolean g) {
        glow = g;
        if (g) setLayerType(LAYER_TYPE_SOFTWARE, null); // shadow layers need software drawing before API 28
        invalidate();
        return this;
    }

    DotCells colors(int onColor, int offColor) {
        on = onColor;
        off = offColor;
        invalidate();
        return this;
    }

    int count() {
        return cols;
    }

    int lit() {
        return lit;
    }

    /** Bars: change how many dots there are (a quiz that grows on a miss). */
    void setCount(int n) {
        cols = Math.max(1, n);
        requestLayout();
        invalidate();
    }

    void set(int col, int row, int color) {
        cells[row * cols + col] = color;
        invalidate();
    }

    /** Per-cell override in a bar (e.g. a dot flashing red as a quiz grows). */
    private int[] over;

    void override(int i, int color) {
        if (over == null || over.length < cols) {
            int[] n = new int[Math.max(cols, i + 1)];
            if (over != null) System.arraycopy(over, 0, n, 0, Math.min(over.length, n.length));
            over = n;
        }
        over[i] = color;
        invalidate();
    }

    void setLit(int n) {
        if (sweep != null) sweep.cancel();
        lit = n;
        invalidate();
    }

    /** Bars: draw dot i white, a glint at the front of a fill (-1 for none). */
    void head(int i) {
        head = i;
        invalidate();
    }

    /** Bars: dot i swells and flashes white once. */
    void pulse(int i) {
        if (pulser != null) pulser.cancel();
        pulseAt = i;
        pulser = ValueAnimator.ofFloat(0, 1, 0).setDuration(380);
        pulser.addUpdateListener(a -> { pulse = (float) a.getAnimatedValue(); invalidate(); });
        pulser.start();
    }

    /** Sweep the lit count from where it is to n, msPerDot apart; then() runs at the end. */
    void fillTo(int n, long msPerDot, Runnable then) {
        if (sweep != null) sweep.cancel();
        int from = lit;
        if (from == n) { if (then != null) then.run(); return; }
        sweep = ValueAnimator.ofInt(from, n);
        sweep.setDuration(Math.abs(n - from) * msPerDot);
        sweep.setInterpolator(new LinearInterpolator());
        sweep.addUpdateListener(a -> { lit = (int) a.getAnimatedValue(); invalidate(); });
        if (then != null) sweep.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator a) { if (!cancelled) then.run(); }
        });
        sweep.start();
    }

    void ring(int index, int color) {
        ring = index;
        ringColor = color;
        invalidate();
    }

    /** The cell at index (row-major) blinks on and off, drawn in color when on. */
    void blink(int index, int color) {
        blink = index;
        if (index >= 0 && cells != null) cells[index] = color;
        removeCallbacks(blinker);
        if (index >= 0 && isAttachedToWindow()) post(blinker);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (blink >= 0) { removeCallbacks(blinker); post(blinker); }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(blinker);
        if (sweep != null) sweep.cancel();
        if (pulser != null) pulser.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        if (fit && MeasureSpec.getMode(wSpec) != MeasureSpec.UNSPECIFIED)
            dot = Math.max(density, (MeasureSpec.getSize(wSpec) - getPaddingLeft() - getPaddingRight() - (cols - 1) * gap) / cols);
        int natural = (int) Math.ceil(cols * dot + (cols - 1) * gap) + getPaddingLeft() + getPaddingRight();
        int h = (int) Math.ceil(rows * dot + (rows - 1) * gap) + getPaddingTop() + getPaddingBottom();
        if (glow) h += (int) (4 * density);
        int w = (stretch || fit) && MeasureSpec.getMode(wSpec) != MeasureSpec.UNSPECIFIED ? MeasureSpec.getSize(wSpec) : natural;
        setMeasuredDimension(resolveSize(w, wSpec), resolveSize(h, hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        float inner = getWidth() - getPaddingLeft() - getPaddingRight();
        float step = stretch && !fit && cols > 1 ? (inner - dot) / (cols - 1) : dot + gap;
        float r = dot / 2, top = getPaddingTop() + (glow ? 2 * density : 0);
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                int i = row * cols + col;
                int color;
                boolean litDot = false;
                if (bar) {
                    litDot = col < lit;
                    color = litDot ? on : off;
                    if (over != null && col < over.length && over[col] != 0) color = over[col];
                    if (col == head) color = Ui.FG_BRIGHT;
                    if (col == pulseAt) color = DotGlass.mix(color, Ui.FG_BRIGHT, pulse);
                } else {
                    color = cells[i];
                }
                if (i == blink && !blinkOn) color = off;
                if (color == 0) continue;
                paint.setColor(color);
                if (glow && litDot) paint.setShadowLayer(3 * density, 0, 0, (color & 0x00ffffff) | 0xaa000000);
                else paint.clearShadowLayer();
                float cx = getPaddingLeft() + col * step + r, cy = top + row * (dot + gap) + r;
                float rr = bar && col == pulseAt ? r * (1 + 0.45f * pulse) : r;
                if (square) c.drawRect(cx - rr, cy - rr, cx + rr, cy + rr, paint);
                else c.drawCircle(cx, cy, rr, paint);
                if (i == ring) {
                    ringPaint.setStyle(Paint.Style.STROKE);
                    ringPaint.setStrokeWidth(density);
                    ringPaint.setColor(ringColor);
                    if (square) c.drawRect(cx - r - density / 2, cy - r - density / 2, cx + r + density / 2, cy + r + density / 2, ringPaint);
                    else c.drawCircle(cx, cy, r + 2 * density, ringPaint);
                }
            }
        }
    }
}
