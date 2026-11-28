package dev.zain.hourglass;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A small banner that drops in at the top of whatever is on screen, drawn as an
 * accessibility overlay (no "draw over other apps" permission needed). One at a time.
 */
final class Pill {
    private static final long HOLD_MS = 2600;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static View showing;

    /**
     * @param barFrom,barTo used fraction to animate the little bar between; barTo &lt; 0 hides it
     * @param flip          spin the glyph half a turn (hourglass)
     */
    static void show(Context c, String glyph, String text, int accent, float barFrom, float barTo, boolean flip) {
        MAIN.post(() -> {
            WindowManager wm = c.getSystemService(WindowManager.class);
            dismissNow(wm);
            float d = c.getResources().getDisplayMetrics().density;

            LinearLayout card = new LinearLayout(c);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Ui.BG);
            bg.setStroke(Math.round(d), accent);
            bg.setCornerRadius(3 * d);
            card.setBackground(bg);
            card.setPadding(Math.round(14 * d), Math.round(10 * d), Math.round(16 * d), Math.round(10 * d));
            card.setElevation(8 * d);

            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView g = new TextView(c);
            g.setText(glyph);
            g.setTextSize(16);
            g.setTextColor(accent);
            g.setTypeface(Ui.font(c, false));
            row.addView(g);
            TextView t = new TextView(c);
            t.setText(text);
            t.setTextSize(13);
            t.setTextColor(Ui.FG);
            t.setTypeface(Ui.font(c, false));
            t.setPadding(Math.round(10 * d), 0, 0, 0);
            row.addView(t);
            card.addView(row);

            View fill = null;
            if (barTo >= 0) {
                FrameLayout track = new FrameLayout(c);
                track.setBackgroundColor(Ui.SELECTION);
                fill = new View(c);
                fill.setBackgroundColor(accent);
                fill.setPivotX(0);
                fill.setScaleX(clamp(barFrom));
                track.addView(fill, new FrameLayout.LayoutParams(-1, -1));
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, Math.round(3 * d));
                tp.topMargin = Math.round(8 * d);
                card.addView(track, tp);
            }

            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.y = statusBar(c) + Math.round(10 * d);
            lp.windowAnimations = 0;
            try {
                wm.addView(card, lp);
            } catch (RuntimeException e) {
                return; // service not connected yet
            }
            showing = card;

            card.setTranslationY(-80 * d);
            card.setAlpha(0);
            card.animate().translationY(0).alpha(1).setDuration(420).setInterpolator(new OvershootInterpolator(1.3f)).start();
            if (flip) Ui.flip(g, 120);
            if (fill != null) {
                fill.animate().scaleX(clamp(barTo)).setStartDelay(350).setDuration(700)
                        .setInterpolator(new DecelerateInterpolator(1.5f)).start();
            }
            final View me = card;
            MAIN.postDelayed(() -> {
                if (showing != me) return;
                me.animate().translationY(-80 * d).alpha(0).setDuration(260).setInterpolator(new AccelerateInterpolator())
                        .withEndAction(() -> dismissNow(wm)).start();
            }, HOLD_MS);
        });
    }

    private static void dismissNow(WindowManager wm) {
        if (showing == null) return;
        try {
            wm.removeViewImmediate(showing);
        } catch (RuntimeException ignored) {
        }
        showing = null;
    }

    private static float clamp(float f) {
        return Math.max(0, Math.min(1, f));
    }

    private static int statusBar(Context c) {
        int id = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? c.getResources().getDimensionPixelSize(id) : 0;
    }

    private Pill() {}
}
