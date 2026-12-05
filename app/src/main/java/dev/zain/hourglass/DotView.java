package dev.zain.hourglass;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.animation.LinearInterpolator;

import java.util.Locale;
import java.util.Random;

/**
 * {@link DotFont} text drawn live: a colour per character, optional unlit dots behind the lit
 * ones, digits that scramble into place left to right, and a column-by-column reveal (boot).
 */
public class DotView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rng = new Random();
    private String text = "", shown = "";
    private float pitch;
    private int color = Ui.FG_BRIGHT, dim;
    private int[] colors; // per character index, 0 = the base colour
    private int revealCols = Integer.MAX_VALUE;
    private ValueAnimator anim;

    public DotView(Context c) {
        super(c);
        pitch = 3 * c.getResources().getDisplayMetrics().density;
    }

    DotView(Context c, String text, float pitchDp, int color) {
        this(c);
        this.pitch = pitchDp * c.getResources().getDisplayMetrics().density;
        this.color = color;
        setText(text);
    }

    DotView setText(String t) {
        stop();
        text = t == null ? "" : t.toUpperCase(Locale.UK);
        shown = text;
        setContentDescription(t);
        requestLayout();
        invalidate();
        return this;
    }

    String text() {
        return text;
    }

    DotView setPitchDp(float dp) {
        pitch = dp * getResources().getDisplayMetrics().density;
        requestLayout();
        invalidate();
        return this;
    }

    DotView setColor(int c) {
        color = c;
        invalidate();
        return this;
    }

    /** Colour for one character (by index in the text, spaces counted). */
    DotView charColor(int index, int c) {
        if (colors == null || colors.length <= index) {
            int[] n = new int[Math.max(index + 1, text.length())];
            if (colors != null) System.arraycopy(colors, 0, n, 0, colors.length);
            colors = n;
        }
        colors[index] = c;
        invalidate();
        return this;
    }

    DotView clearCharColors() {
        colors = null;
        invalidate();
        return this;
    }

    /** Draw the unlit dots of every glyph too, in this colour (0 = don't). */
    DotView dim(int c) {
        dim = c;
        invalidate();
        return this;
    }

    /** Light only dot columns below n (counted across the whole text); the rest show as unlit. */
    void revealColumns(int n) {
        revealCols = n;
        invalidate();
    }

    /** How many dot columns the text spans, for revealColumns. */
    int columns() {
        int n = 0;
        for (char ch : text.toCharArray()) n += ch == ' ' ? 3 : DotFont.glyph(ch) != null ? 6 : 0;
        return n;
    }

    /** Settle text into place left to right, random letters and digits running ahead of it. */
    void scramble(String to, long ms) {
        stop();
        text = to.toUpperCase(Locale.UK);
        setContentDescription(to);
        requestLayout();
        final int n = text.length();
        anim = ValueAnimator.ofFloat(0, 1);
        anim.setDuration(ms);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            int settled = (int) Math.floor((float) a.getAnimatedValue() * (n + 1.5f));
            StringBuilder b = new StringBuilder(n);
            for (int i = 0; i < n; i++) {
                char ch = text.charAt(i);
                if (i < settled || !Character.isLetterOrDigit(ch)) b.append(ch);
                else if (Character.isDigit(ch)) b.append((char) ('0' + rng.nextInt(10)));
                else b.append("ABCDEFGHKMNPRSTUVWXYZ".charAt(rng.nextInt(21)));
            }
            shown = b.toString();
            invalidate();
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator a) {
                shown = text;
                invalidate();
            }
        });
        anim.start();
    }

    private void stop() {
        if (anim != null) anim.cancel();
        anim = null;
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = (int) Math.ceil(DotFont.width(text, pitch)) + getPaddingLeft() + getPaddingRight();
        int h = (int) Math.ceil(pitch * 7) + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(resolveSize(Math.max(1, w), wSpec), resolveSize(h, hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        float x = getPaddingLeft(), y0 = getPaddingTop(), r = pitch * 0.4f;
        int col = 0;
        for (int i = 0; i < shown.length(); i++) {
            char ch = shown.charAt(i);
            if (ch == ' ') { x += pitch * 3; col += 3; continue; }
            String[] g = DotFont.glyph(ch);
            if (g == null) continue;
            int on = colors != null && i < colors.length && colors[i] != 0 ? colors[i] : color;
            for (int cx = 0; cx < 5; cx++) {
                boolean lit = col + cx < revealCols;
                for (int row = 0; row < 7; row++) {
                    boolean dot = g[row].charAt(cx) == '1';
                    int fill = dot && lit ? on : dim;
                    if (fill == 0) continue;
                    paint.setColor(fill);
                    c.drawCircle(x + cx * pitch + pitch / 2, y0 + row * pitch + pitch / 2, r, paint);
                }
            }
            x += pitch * 6;
            col += 6;
        }
    }
}
