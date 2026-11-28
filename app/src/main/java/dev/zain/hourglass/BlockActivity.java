package dev.zain.hourglass;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.Executors;

/**
 * Full-screen "you're out of time" page: what helm says, quiz for time, the 6-hour override.
 * Arrives differently depending on how you got here: opening a blocked app (the lock
 * shakes), time running out while you were in it (red flash, hourglass runs out), or downtime.
 */
public class BlockActivity extends Activity {
    /** How long to wait for helm before drawing without it. */
    private static final long HELM_WAIT_MS = 700;

    private Ui ui;
    private String pkg, reason;
    private boolean live, downtime;
    private LinearLayout col;
    private boolean drawn;
    private int generation;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        getWindow().setWindowAnimations(android.R.style.Animation_Toast); // fade, not slide
        col = ui.column();
        setContentView(ui.page(col));
        onNewIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        pkg = i.getStringExtra("pkg");
        reason = i.getStringExtra("reason");
        live = i.getBooleanExtra("live", false);
        downtime = i.getBooleanExtra("downtime", false);
        drawn = false;
        int gen = ++generation;
        col.removeAllViews();
        // draw as soon as helm answers, or after HELM_WAIT_MS without it; redraw quietly if it answers late
        handler.postDelayed(() -> { if (gen == generation && !drawn) render(Helm.cached(), -1, true); }, HELM_WAIT_MS);
        Executors.newSingleThreadExecutor().execute(() -> {
            Helm.Status h = Helm.fetch();
            long used = Usage.today(this).of(pkg);
            runOnUiThread(() -> { if (gen == generation) render(h, used, !drawn); });
        });
    }

    private void render(Helm.Status helm, long used, boolean animate) {
        if (pkg == null) { finish(); return; }
        drawn = true;
        col.removeAllViews();

        String glyph = downtime ? Ui.MOON : live ? Ui.HOURGLASS_END : Ui.LOCK;
        TextView icon = ui.text(glyph, 40, downtime ? Ui.PURPLE_BRIGHT : Ui.RED, false);
        col.addView(icon, new LinearLayout.LayoutParams(-2, -2));
        if (live) {
            TextView up = ui.text("time's up", 12, Ui.RED_BRIGHT, false);
            up.setPadding(0, ui.dp(14), 0, 0);
            col.addView(up);
        }

        String label = Usage.label(this, pkg);
        TextView name = ui.text(animate ? "" : label, 32, Ui.FG_BRIGHT, true);
        name.setPadding(0, ui.dp(live ? 6 : 20), 0, ui.dp(10));
        col.addView(name);
        col.addView(ui.text(reason, 14, Ui.RED_BRIGHT, false));
        if (used >= 0) {
            TextView u = ui.text("used today: " + Ui.mins(used), 12, Ui.FG_MID, false);
            u.setPadding(0, ui.dp(8), 0, 0);
            col.addView(u);
        }

        if (helm != null && (helm.now() != null || helm.next() != null || helm.behind() > 0)) {
            ui.section(col, "helm");
            if (helm.now() != null) helmLine("you're meant to be on", helm.now(), Ui.FG_BRIGHT);
            if (helm.behind() > 0) helmLine("behind", helm.behind() + " floor block" + (helm.behind() == 1 ? "" : "s") + " unticked", Ui.RED_BRIGHT);
            if (helm.next() != null) helmLine("next", helm.next(), Ui.FG);
        }

        ui.section(col, "more time");
        int quizzes = Config.quizzesToday(this, pkg);
        int left = Config.QUIZ_PER_APP_PER_DAY - quizzes;
        if (left > 0 && Cards.size(this) > 0) {
            TextView quiz = ui.button("earn " + Ui.mins(Config.GRANT_MS) + " · get " + Config.QUIZ_CARDS + " cards right", Ui.BLUE_BRIGHT);
            quiz.setOnClickListener(v -> startActivity(new Intent(this, QuizActivity.class).putExtra("pkg", pkg)));
            ui.addButton(col, quiz);
            hint(left + " of " + Config.QUIZ_PER_APP_PER_DAY + " quizzes left today for this app");
        } else {
            hint("no quizzes left today for this app");
        }

        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.UK);
        switch (Config.override(this, pkg)) {
            case NONE -> {
                TextView req = ui.button("request override · unlocks in 6h", Ui.PURPLE_BRIGHT);
                req.setOnClickListener(v -> {
                    Config.requestOverride(this, pkg);
                    History.add(this, "request", label + " · override ready in 6h");
                    GateService.pill(Ui.HOURGLASS_START, label + " · override in 6h", Ui.PURPLE_BRIGHT);
                    render(helm, used, false);
                });
                ui.addButton(col, req);
            }
            case PENDING -> {
                long ready = Config.requestedAt(this, pkg) + Config.OVERRIDE_DELAY_MS;
                TextView t = ui.button("override ready at " + hm.format(new Date(ready)) + " · tap to cancel", Ui.FG_MID);
                t.setOnClickListener(v -> { Config.cancelOverride(this, pkg); render(helm, used, false); });
                ui.addButton(col, t);
            }
            case READY -> {
                TextView use = ui.button("use override · " + Ui.mins(Config.GRANT_MS), Ui.PURPLE_BRIGHT);
                use.setOnClickListener(v -> {
                    Config.useOverride(this, pkg);
                    History.add(this, "override", label + " · " + Ui.mins(Config.GRANT_MS));
                    GateService.pill(Ui.UNLOCK, label + " · +" + Ui.mins(Config.GRANT_MS), Ui.PURPLE_BRIGHT);
                    openApp();
                });
                ui.addButton(col, use);
                // it's been 6 hours: make the button breathe so it's noticed
                android.animation.ObjectAnimator breathe = android.animation.ObjectAnimator.ofFloat(use, "alpha", 1f, .5f);
                breathe.setDuration(900);
                breathe.setStartDelay(1400); // after the entrance has finished with this view's alpha
                breathe.setRepeatCount(ValueAnimator.INFINITE);
                breathe.setRepeatMode(ValueAnimator.REVERSE);
                breathe.start();
            }
        }

        TextView home = ui.button("go home", Ui.FG_MID);
        home.setOnClickListener(v -> goHome());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = ui.dp(32);
        col.addView(home, p);

        if (animate) intro(icon, name, label);
    }

    /** The entrance: everything rises in, then the icon does its thing and the name types itself. */
    private void intro(TextView icon, TextView name, String label) {
        Ui.stagger(col, ui.dp(14), 40);
        if (live) {
            View page = (View) col.getParent();
            ValueAnimator flash = ValueAnimator.ofObject(new ArgbEvaluator(), 0xff4a1a1a, Ui.BG);
            flash.setDuration(1100);
            flash.addUpdateListener(a -> page.setBackgroundColor((int) a.getAnimatedValue()));
            flash.start();
            Ui.flip(icon, 250);
        } else if (downtime) {
            icon.setAlpha(0);
            icon.animate().alpha(1).setStartDelay(150).setDuration(1200).start();
        } else {
            handler.postDelayed(() -> Ui.shake(icon, ui.dp(7)), 380);
        }
        ValueAnimator type = ValueAnimator.ofInt(0, label.length());
        type.setStartDelay(160);
        type.setDuration(Math.min(700, 45L * label.length()));
        type.addUpdateListener(a -> name.setText(label.substring(0, (int) a.getAnimatedValue())));
        type.start();
    }

    private void helmLine(String label, String value, int color) {
        col.addView(ui.text(label, 11, Ui.FG_DIM, false));
        TextView v = ui.text(value.replace(" · ", "\n"), 14, color, false);
        v.setPadding(0, ui.dp(4), 0, ui.dp(12));
        v.setLineSpacing(0, 1.2f);
        col.addView(v);
    }

    private void hint(String s) {
        TextView t = ui.text(s, 11, Ui.FG_DIM, false);
        t.setPadding(0, ui.dp(8), 0, ui.dp(4));
        col.addView(t);
    }

    private void openApp() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch != null) startActivity(launch);
        finish();
    }

    private void goHome() {
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        goHome();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
