package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Get QUIZ_CARDS trivia cards right (wrong ones don't count) to earn time on one app. */
public class QuizActivity extends Activity {
    private Ui ui;
    private LinearLayout col;
    private String pkg;
    private int right, asked;
    private boolean answered;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        pkg = getIntent().getStringExtra("pkg");
        col = ui.column();
        setContentView(ui.page(col));
        next();
    }

    private void next() {
        Cards.Card card = Cards.next(this);
        if (card == null || pkg == null) { finish(); return; }
        answered = false;
        asked++;
        col.removeAllViews();

        LinearLayout head = ui.row();
        head.addView(ui.text("earn " + Ui.mins(Config.GRANT_MS) + " of " + Usage.label(this, pkg), 12, Ui.FG_DIM, false),
                new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(ui.text(right + " / " + Config.QUIZ_CARDS, 14, Ui.BLUE_BRIGHT, true));
        col.addView(head);

        LinearLayout dots = ui.row();
        dots.setPadding(0, ui.dp(12), 0, 0);
        for (int i = 0; i < Config.QUIZ_CARDS; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ui.dp(4), 1);
            if (i > 0) p.leftMargin = ui.dp(4);
            dots.addView(ui.bar(i < right ? 1 : 0, Ui.BLUE_BRIGHT), p);
        }
        col.addView(dots);

        TextView topic = ui.text(card.topic(), 11, Ui.RED, false);
        topic.setPadding(0, ui.dp(36), 0, ui.dp(10));
        col.addView(topic);
        TextView q = ui.text(card.question(), 19, Ui.FG_BRIGHT, false);
        q.setLineSpacing(0, 1.25f);
        q.setPadding(0, 0, 0, ui.dp(24));
        col.addView(q);

        List<TextView> buttons = new ArrayList<>();
        for (String opt : card.options()) {
            TextView o = option(opt, Ui.GREY0, Ui.FG);
            o.setOnClickListener(v -> answer(card, opt, buttons));
            buttons.add(o);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = ui.dp(10);
            col.addView(o, p);
        }

        TextView tally = ui.text(asked - 1 == 0 ? "" : right + " right of " + (asked - 1) + " so far", 11, Ui.FG_DIM, false);
        tally.setPadding(0, ui.dp(24), 0, 0);
        col.addView(tally);
    }

    private TextView option(String s, int stroke, int color) {
        TextView o = ui.text(s, 14, color, false);
        GradientDrawable box = new GradientDrawable();
        box.setStroke(ui.dp(1), stroke);
        box.setColor(Ui.SURFACE);
        o.setBackground(box);
        o.setLineSpacing(0, 1.2f);
        o.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
        return o;
    }

    private void restyle(TextView o, int stroke, int color) {
        GradientDrawable box = new GradientDrawable();
        box.setStroke(ui.dp(2), stroke);
        box.setColor(Ui.SURFACE);
        o.setBackground(box);
        o.setTextColor(color);
    }

    private void answer(Cards.Card card, String picked, List<TextView> buttons) {
        if (answered) return;
        answered = true;
        boolean ok = picked.equals(card.answer());
        for (TextView b : buttons) {
            String t = b.getText().toString();
            if (t.equals(card.answer())) restyle(b, Ui.BLUE_BRIGHT, Ui.FG_BRIGHT);
            else if (t.equals(picked)) restyle(b, Ui.RED_BRIGHT, Ui.RED_BRIGHT);
            else b.setTextColor(Ui.COMMENT);
        }
        if (ok) right++;
        if (right >= Config.QUIZ_CARDS) {
            Config.countQuiz(this, pkg);
            Config.grant(this, pkg);
            History.add(this, "quiz", Usage.label(this, pkg) + " · " + right + "/" + asked + " right, +" + Ui.mins(Config.GRANT_MS));
            Toast.makeText(this, "+" + Ui.mins(Config.GRANT_MS), Toast.LENGTH_SHORT).show();
            handler.postDelayed(() -> {
                Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
                if (launch != null) startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                finish();
            }, 700);
        } else {
            // a wrong answer stays on screen longer so the right one sinks in
            handler.postDelayed(this::next, ok ? 700 : 2200);
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
