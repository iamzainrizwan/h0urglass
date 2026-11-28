package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Get QUIZ_CARDS trivia cards right (wrong ones don't count) to earn time on one app,
 * or, started without a package, endless practice from the learn screen.
 */
public class QuizActivity extends Activity {
    private Ui ui;
    private LinearLayout col;
    private String pkg;
    private int right, asked, streak;
    private boolean answered, justScored;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        getWindow().setWindowAnimations(android.R.style.Animation_Toast);
        pkg = getIntent().getStringExtra("pkg");
        col = ui.column();
        setContentView(ui.page(col));
        next();
    }

    private void next() {
        Cards.Card card = Cards.next(this);
        if (card == null) { finish(); return; }
        answered = false;
        asked++;
        col.removeAllViews();

        boolean practice = pkg == null;
        LinearLayout head = ui.row();
        String title = practice ? "practice · " + Config.practiceToday(this)[0] + " cards today"
                : "earn " + Ui.mins(Config.GRANT_MS) + " of " + Usage.label(this, pkg);
        head.addView(ui.text(title, 12, Ui.FG_DIM, false), new LinearLayout.LayoutParams(0, -2, 1));
        TextView score = ui.text(practice ? (streak > 0 ? streak + " in a row" : "") : right + " / " + Config.QUIZ_CARDS,
                14, Ui.BLUE_BRIGHT, true);
        head.addView(score);
        col.addView(head);
        if (!practice) col.addView(segments());

        LinearLayout body = ui.column();
        TextView topic = ui.text(card.topic(), 11, Ui.RED_BRIGHT, false);
        topic.setPadding(0, ui.dp(36), 0, ui.dp(10));
        body.addView(topic);
        TextView q = ui.text(card.question(), 19, Ui.FG_BRIGHT, false);
        q.setLineSpacing(0, 1.25f);
        q.setPadding(0, 0, 0, ui.dp(24));
        body.addView(q);

        List<TextView> buttons = new ArrayList<>();
        for (String opt : card.options()) {
            TextView o = option(opt);
            o.setOnClickListener(v -> answer(card, opt, (TextView) v, buttons));
            buttons.add(o);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = ui.dp(10);
            body.addView(o, p);
        }
        TextView tally = ui.text(asked == 1 ? "" : right + " right of " + (asked - 1) + " so far", 11, Ui.FG_DIM, false);
        tally.setPadding(0, ui.dp(24), 0, 0);
        body.addView(tally);
        col.addView(body);

        Ui.stagger(body, ui.dp(10), 45);
        if (justScored) {
            score.setScaleX(1.4f);
            score.setScaleY(1.4f);
            score.animate().scaleX(1).scaleY(1).setDuration(350).setInterpolator(new OvershootInterpolator(2)).start();
        }
    }

    /** One bar per card needed; the one just earned fills in. */
    private LinearLayout segments() {
        LinearLayout dots = ui.row();
        dots.setPadding(0, ui.dp(12), 0, 0);
        for (int i = 0; i < Config.QUIZ_CARDS; i++) {
            FrameLayout track = new FrameLayout(this);
            track.setBackgroundColor(Ui.SELECTION);
            View fill = new View(this);
            fill.setBackgroundColor(Ui.BLUE_BRIGHT);
            fill.setPivotX(0);
            boolean earned = i < right, fresh = justScored && i == right - 1;
            fill.setScaleX(earned && !fresh ? 1 : 0);
            if (fresh) fill.animate().scaleX(1).setDuration(450).setInterpolator(new DecelerateInterpolator(2)).start();
            track.addView(fill, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ui.dp(4), 1);
            if (i > 0) p.leftMargin = ui.dp(4);
            dots.addView(track, p);
        }
        return dots;
    }

    private TextView option(String s) {
        TextView o = ui.text(s, 14, Ui.FG, false);
        box(o, 1, Ui.GREY0);
        o.setLineSpacing(0, 1.2f);
        o.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
        return o;
    }

    private void box(TextView o, int strokeDp, int stroke) {
        GradientDrawable box = new GradientDrawable();
        box.setStroke(ui.dp(strokeDp), stroke);
        box.setColor(Ui.SURFACE);
        o.setBackground(box);
    }

    private void answer(Cards.Card card, String picked, TextView chosen, List<TextView> buttons) {
        if (answered) return;
        answered = true;
        boolean ok = picked.equals(card.answer());
        for (TextView b : buttons) {
            String t = b.getText().toString();
            if (t.equals(card.answer())) { box(b, 2, Ui.BLUE_BRIGHT); b.setTextColor(Ui.FG_BRIGHT); }
            else if (t.equals(picked)) { box(b, 2, Ui.RED_BRIGHT); b.setTextColor(Ui.RED_BRIGHT); }
            else b.animate().alpha(.35f).setDuration(200).start();
        }
        if (ok) {
            chosen.animate().scaleX(1.03f).scaleY(1.03f).setDuration(120)
                    .withEndAction(() -> chosen.animate().scaleX(1).scaleY(1).setDuration(160).start()).start();
            right++;
        } else {
            Ui.shake(chosen, ui.dp(8));
        }
        justScored = ok;
        if (pkg == null) {
            streak = ok ? streak + 1 : 0;
            Config.countPractice(this, ok);
            handler.postDelayed(this::next, ok ? 750 : 2200);
            return;
        }
        if (right >= Config.QUIZ_CARDS) {
            Config.countQuiz(this, pkg);
            Config.grant(this, pkg);
            History.add(this, "quiz", Usage.label(this, pkg) + " · " + right + "/" + asked + " right, +" + Ui.mins(Config.GRANT_MS));
            handler.postDelayed(this::won, 500);
        } else {
            // a wrong answer stays on screen longer so the right one sinks in
            handler.postDelayed(this::next, ok ? 750 : 2200);
        }
    }

    /** Full-screen "+30m": hourglass flips, the number pops, then the app opens. */
    private void won() {
        col.removeAllViews();
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView icon = ui.text(Ui.HOURGLASS_START, 48, Ui.BLUE_BRIGHT, false);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-2, -2);
        ip.topMargin = ui.dp(160);
        col.addView(icon, ip);
        TextView plus = ui.text("+" + Ui.mins(Config.GRANT_MS), 56, Ui.FG_BRIGHT, true);
        plus.setPadding(0, ui.dp(24), 0, ui.dp(8));
        col.addView(plus);
        col.addView(ui.text(Usage.label(this, pkg) + " unlocked · " + right + "/" + asked + " right", 12, Ui.FG_MID, false));

        Ui.flip(icon, 0);
        plus.setScaleX(.6f);
        plus.setScaleY(.6f);
        plus.setAlpha(0);
        plus.animate().scaleX(1).scaleY(1).alpha(1).setStartDelay(200).setDuration(450)
                .setInterpolator(new OvershootInterpolator(2.2f)).start();
        handler.postDelayed(() -> {
            GateService.pill(Ui.UNLOCK, Usage.label(this, pkg) + " · +" + Ui.mins(Config.GRANT_MS), Ui.BLUE_BRIGHT);
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
        }, 1500);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
