package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Time earned: the red glass winds up and flips (a thud and a spray of dots as it lands, sand
 * pouring while it wobbles), recolours blue row by row behind a white front, "+20M" scrambles in
 * and punches, and the bank fills behind a white glint; then the screen powers off like a CRT and
 * the app opens with no system transition. Each beat has a haptic.
 */
final class Unlock {
    /**
     * Play over root. gainMin is what was earned; caption the line under it. The bank bar fills
     * from fromMin to fromMin + gainMin (fromMin may arrive late: see setFrom). app opens at the end.
     */
    static Unlock play(Activity a, Ui ui, FrameLayout root, String label, int gainMin, String caption, String app) {
        return new Unlock(a, ui, root, label, gainMin, caption, app);
    }

    private final Activity a;
    private final Ui ui;
    private final DotCells bar;
    private final TextView bankValue;
    private final int gain;
    private int from = -1;
    private boolean filling;

    private Unlock(Activity a, Ui ui, FrameLayout root, String label, int gainMin, String caption, String app) {
        this.a = a;
        this.ui = ui;
        this.gain = gainMin;
        View black = new View(a); // what's left once the screen collapses
        black.setBackgroundColor(Ui.BG);
        black.setClickable(true);
        root.addView(black, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout layer = new FrameLayout(a);
        layer.setBackgroundColor(Ui.BG);
        layer.setClickable(true);
        View glow = new View(a);
        GradientDrawable g = new GradientDrawable();
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setColors(new int[]{0x335a9fd4, 0x005a9fd4});
        g.setGradientRadius(ui.dp(150));
        glow.setBackground(g);
        glow.setAlpha(0);
        FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(ui.dp(300), ui.dp(300), Gravity.CENTER);
        gp.bottomMargin = ui.dp(200);
        layer.addView(glow, gp);

        LinearLayout col = ui.column();
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setClipChildren(false); // the glass's corners swing outside its box while it turns
        DotGlass glass = new DotGlass(a, 10, Ui.RED);
        glass.set(0, DotGlass.CAP);
        col.addView(glass, new LinearLayout.LayoutParams(-2, -2)); // wrap, or it spans the screen and turns about its centre
        DotView plus = new DotView(a, "+" + gainMin + "M", 10, Ui.FG_BRIGHT);
        plus.setAlpha(0);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-2, -2);
        pp.topMargin = ui.dp(36);
        col.addView(plus, pp);
        TextView cap = ui.text(caption, 12, Ui.FG_MID, false);
        cap.setAlpha(0);
        cap.setPadding(0, ui.dp(14), 0, 0);
        col.addView(cap);
        LinearLayout bank = ui.column();
        bank.setAlpha(0);
        LinearLayout l = ui.row();
        l.addView(ui.text(label, 11, Ui.FG_DIM, false), new LinearLayout.LayoutParams(0, -2, 1));
        bankValue = ui.text("", 11, Ui.BLUE_BRIGHT, false);
        l.addView(bankValue);
        bank.addView(l);
        bar = DotCells.bar(a, 30, 0, Ui.BLUE_BRIGHT).glow(true);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = ui.dp(9);
        bank.addView(bar, bp);
        LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(ui.dp(240), -2);
        kp.topMargin = ui.dp(30);
        col.addView(bank, kp);
        layer.addView(col, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        View wash = new View(a);
        wash.setBackgroundColor(0xffffffff);
        wash.setAlpha(0);
        layer.addView(wash, new FrameLayout.LayoutParams(-1, -1));
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));

        glass.setScaleX(0.5f);
        glass.setScaleY(0.5f);
        glass.setAlpha(0);
        glass.animate().scaleX(1).scaleY(1).alpha(1).setDuration(400).setInterpolator(new OvershootInterpolator(1.6f))
                .withEndAction(() -> glass.postDelayed(() -> {
                    Ui.buzz(glass, Ui.TICK); // the wind-up
                    glass.flip(820, () -> {
                        // upright: thud, spray, and the sand starts pouring while it wobbles
                        Ui.buzz(glass, Ui.THUD);
                        Burst.fire(layer, layer.indexOfChild(wash), col.getLeft() + glass.getLeft() + glass.getWidth() / 2f,
                                col.getTop() + glass.getTop() + glass.getHeight() / 2f, 40, 28, Ui.BLUE_BRIGHT, 750);
                        glow.animate().alpha(1).setDuration(800).start();
                        glass.drain(DotGlass.CAP, 240, null);
                    }, () -> glass.recolor(Ui.BLUE_BRIGHT, 560, () -> {
                        plus.setAlpha(1);
                        plus.scramble("+" + gainMin + "M", 800);
                        plus.postDelayed(() -> punch(plus), 800);
                        cap.animate().alpha(1).setDuration(400).start();
                        bank.animate().alpha(1).setDuration(400).start();
                        filling = true;
                        fill();
                        glass.postDelayed(() -> Crt.collapse(layer, wash, () -> launch(a, app)), 1700);
                    }));
                }, 50)).start();
    }

    /** The gain lands: a beat, a swell and an overshooting settle. */
    private static void punch(View v) {
        Ui.buzz(v, Ui.TAP);
        v.animate().scaleX(1.2f).scaleY(1.2f).setDuration(80).setInterpolator(new android.view.animation.DecelerateInterpolator())
                .withEndAction(() -> v.animate().scaleX(1).scaleY(1).setDuration(280).setInterpolator(new OvershootInterpolator(3)).start())
                .start();
    }

    /** The bank before this gain, once known (it's read off the main thread). */
    void setFrom(int fromMin) {
        from = Math.max(0, fromMin);
        fill();
    }

    private void fill() {
        if (!filling || from < 0) return;
        int to = from + gain;
        int start = Math.round(30f * from / Math.max(1, to));
        bar.setLit(start);
        bankValue.setText(from + "m");
        for (int i = start; i < 30; i++) {
            int n = i + 1;
            bar.postDelayed(() -> {
                bar.setLit(n);
                bar.head(n < 30 ? n - 1 : -1); // a white glint leads the fill
                if (n == 30) bar.pulse(29);
                else if ((n - start) % 3 == 0) Ui.buzz(bar, Ui.TICK);
                bankValue.setText(Math.round(from + gain * (n - start) / (float) Math.max(1, 30 - start)) + "m");
            }, (i - start) * 28L);
        }
    }

    /** Open app (if any) with no system transition, and close the screen that launched it. */
    static void launch(Activity a, String app) {
        Intent launch = app == null ? null : a.getPackageManager().getLaunchIntentForPackage(app);
        if (launch != null) a.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        a.finish();
        a.overridePendingTransition(0, 0);
    }
}
