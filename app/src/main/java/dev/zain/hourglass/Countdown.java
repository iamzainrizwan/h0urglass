package dev.zain.hourglass;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;

/**
 * A bank's last minute, inside the app: a small pill at the top counting down in seconds,
 * blinking for the last ten, until the block fires. An accessibility overlay (no extra
 * permission) that never takes touches. One at a time; the service hides it on any switch.
 */
@android.annotation.SuppressLint({"StaticFieldLeak", "DiscouragedApi", "InternalInsetResource"}) // as Pill: one overlay, the status bar's height
final class Countdown {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static TextView showing;
    private static String label;
    private static long endAt;
    private static Runnable onZero;

    /**
     * Show (or retarget) the countdown for label, ending at endElapsed (elapsedRealtime);
     * zero runs once when it reaches 0.
     */
    static void show(Context c, String name, long endElapsed, Runnable zero) {
        MAIN.post(() -> {
            label = name;
            endAt = endElapsed;
            onZero = zero;
            if (showing != null) { draw(); return; }
            float d = c.getResources().getDisplayMetrics().density;
            TextView t = new TextView(c);
            t.setTypeface(Ui.font(c, false));
            t.setTextSize(12);
            t.setTextColor(Ui.FG);
            t.setPadding(Math.round(12 * d), Math.round(7 * d), Math.round(12 * d), Math.round(7 * d));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Ui.BG);
            bg.setStroke(Math.round(d), Ui.RED);
            t.setBackground(bg);
            t.setElevation(8 * d);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            int sb = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
            lp.y = (sb > 0 ? c.getResources().getDimensionPixelSize(sb) : 0) + Math.round(48 * d);
            lp.windowAnimations = 0;
            try {
                c.getSystemService(WindowManager.class).addView(t, lp);
            } catch (RuntimeException e) {
                return;
            }
            showing = t;
            t.setTranslationY(-30 * d);
            t.setAlpha(0);
            t.animate().translationY(0).alpha(1).setDuration(400).setInterpolator(new OvershootInterpolator(1.4f)).start();
            MAIN.post(TICK);
        });
    }

    private static final Runnable TICK = new Runnable() {
        @Override
        public void run() {
            if (showing == null) return;
            long left = endAt - SystemClock.elapsedRealtime();
            draw();
            if (left <= 0) {
                Runnable z = onZero;
                onZero = null;
                if (z != null) z.run();
                MAIN.postDelayed(this, 1000); // keeps showing 0s until the block lands
                return;
            }
            // the last ten seconds blink: on for most of each second, off briefly
            if (left <= 10_000) {
                showing.setAlpha(1);
                MAIN.postDelayed(() -> { if (showing != null) showing.setAlpha(0.25f); }, 700);
            }
            MAIN.postDelayed(this, Math.max(50, left % 1000 == 0 ? 1000 : left % 1000));
        }
    };

    private static void draw() {
        if (showing == null) return;
        long secs = Math.max(0, (endAt - SystemClock.elapsedRealtime() + 999) / 1000);
        SpannableStringBuilder b = new SpannableStringBuilder(label + "  ");
        b.setSpan(new ForegroundColorSpan(Ui.FG_MID), 0, b.length(), 0);
        int at = b.length();
        b.append(secs + "s left");
        b.setSpan(new ForegroundColorSpan(Ui.RED_BRIGHT), at, b.length(), 0);
        showing.setText(b);
    }

    static boolean showing() {
        return showing != null;
    }

    static void hide() {
        MAIN.post(() -> {
            if (showing == null) return;
            View v = showing;
            showing = null;
            onZero = null;
            MAIN.removeCallbacks(TICK);
            try {
                v.getContext().getSystemService(WindowManager.class).removeViewImmediate(v);
            } catch (RuntimeException ignored) {
            }
        });
    }

    private Countdown() {}
}
