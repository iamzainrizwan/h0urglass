package dev.zain.hourglass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * One budget's bank as the screens show it: what's left, its allowance, a pip per window
 * (earned, missed, refreshed now, due now, to come) and its boosts. Computing it reads usage
 * stats, so build these off the main thread.
 */
record Bank(String id, String label, Budget.Status status, int allow, boolean steep, char[] pips,
            int boostsLeft, int boostsDay, boolean due) {

    static Bank of(Context c, String id) {
        int cur = Config.window();
        char[] pips = new char[Config.WINDOWS];
        for (int w = 0; w < Config.WINDOWS; w++) {
            boolean ref = w <= cur && Config.refreshed(c, id, w);
            pips[w] = w < cur ? (ref ? 'e' : 'x') : w == cur ? (ref ? 'r' : 'd') : '-';
        }
        return new Bank(id, Config.label(c, id), Budget.status(c, id), Config.allowance(c, id), Config.steep(c, id), pips,
                Config.boostsLeft(c, id), Config.boostsPerDay(c, id), Config.refreshDue(c, id));
    }

    /** Limited budgets that exist on this phone (short form, and installed apps), by name. */
    static List<String> ids(Context c) {
        TreeMap<String, String> byName = new TreeMap<>();
        for (String id : Config.limited(c)) {
            if (Config.SHORT.equals(id) || c.getPackageManager().getLaunchIntentForPackage(id) != null) byName.put(Config.label(c, id), id);
        }
        return new ArrayList<>(byName.values());
    }

    long leftMs() {
        return Math.max(0, status.left());
    }

    int leftMin() {
        return (int) Math.round(leftMs() / 60_000.0);
    }

    /** How full the bar is: left against the allowance (or more, after a boost). */
    float fraction() {
        long full = Math.max(allow * 60_000L, leftMs());
        return full == 0 ? 0 : (float) leftMs() / full;
    }

    /** Four little squares, one per window: earned (dim blue), missed (dark red), refreshed now
     *  (bright blue), due now (blinking blue outline), still to come (grey). */
    static final class Pips extends View {
        private final Paint p = new Paint();
        private final float d;
        private char[] pips = new char[0];
        private boolean blinkOn = true;
        private final Runnable blink = new Runnable() {
            @Override
            public void run() {
                blinkOn = !blinkOn;
                invalidate();
                postDelayed(this, 600);
            }
        };

        Pips(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
        }

        void set(char[] pips) {
            this.pips = pips.clone();
            invalidate();
            requestLayout();
        }

        void set(int w, char state) {
            if (w < pips.length) pips[w] = state;
            invalidate();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            post(blink);
        }

        @Override
        protected void onDetachedFromWindow() {
            removeCallbacks(blink);
            super.onDetachedFromWindow();
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension((int) (pips.length * 11 * d), (int) (8 * d));
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = 8 * d;
            for (int i = 0; i < pips.length; i++) {
                float x = i * 11 * d;
                p.setStyle(Paint.Style.FILL);
                switch (pips[i]) {
                    case 'e' -> p.setColor(0xff3a6ea5);
                    case 'r' -> p.setColor(Ui.BLUE_BRIGHT);
                    case 'x' -> p.setColor(0xff2a1010);
                    case 'd' -> {
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(d);
                        p.setColor(blinkOn ? Ui.BLUE_BRIGHT : 0xff1d3a52);
                    }
                    default -> p.setColor(Ui.GREY0);
                }
                float in = p.getStyle() == Paint.Style.STROKE ? d / 2 : 0;
                c.drawRect(x + in, in, x + s - in, s - in, p);
            }
        }
    }
}
