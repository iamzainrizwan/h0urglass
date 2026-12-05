package dev.zain.hourglass;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * The learning streak, top right of the learn tab: two dot digits in a box. When the number
 * has changed since it was last on screen (a new day, or today just earned), it shows the old
 * number and ticks over to the new one like a flip clock, so the change is seen, not missed.
 */
final class Streak {
    static View view(Context c, Ui ui, int n) {
        LinearLayout box = ui.row();
        GradientDrawable b = new GradientDrawable();
        b.setStroke(ui.dp(1), Ui.GREY0);
        box.setBackground(b);
        box.setPadding(ui.dp(9), ui.dp(5), ui.dp(9), ui.dp(5));
        TextView l = ui.text("streak", 11, Ui.PURPLE_BRIGHT, false);
        l.setPadding(0, 0, ui.dp(7), 0);
        box.addView(l);
        if (n < 0) {
            box.addView(new DotView(c, "--", 1.8f, Ui.COMMENT));
            return box;
        }
        int seen = Config.streakSeen(c);
        DotView digits = new DotView(c, two(seen >= 0 ? seen : n), 1.8f, Ui.PURPLE_BRIGHT);
        box.addView(digits);
        if (seen >= 0 && seen != n) digits.postDelayed(() -> flip(digits, n), 450);
        Config.setStreakSeen(c, n);
        return box;
    }

    private static String two(int n) {
        return String.format(Locale.UK, "%02d", Math.min(99, n));
    }

    /** Fold the old digits away, then swing the new ones down, bright for a moment. */
    private static void flip(DotView d, int to) {
        d.setPivotY(d.getHeight() / 2f);
        d.animate().scaleY(0).setDuration(130).setInterpolator(new AccelerateInterpolator()).withEndAction(() -> {
            d.setText(two(to));
            d.setColor(Ui.FG_BRIGHT);
            d.animate().scaleY(1).setDuration(220).setInterpolator(new DecelerateInterpolator(2)).withEndAction(() ->
                    d.postDelayed(() -> d.setColor(Ui.PURPLE_BRIGHT), 350)).start();
        }).start();
    }

    private Streak() {}
}
