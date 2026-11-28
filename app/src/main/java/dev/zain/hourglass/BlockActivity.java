package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.Executors;

/** Full-screen "you're out of time" page: what helm says, quiz for time, the 6-hour override. */
public class BlockActivity extends Activity {
    private Ui ui;
    private String pkg, reason;
    private LinearLayout col;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        col = ui.column();
        setContentView(ui.page(col));
        onNewIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        pkg = i.getStringExtra("pkg");
        reason = i.getStringExtra("reason");
        render(Helm.cached(), -1);
        Executors.newSingleThreadExecutor().execute(() -> {
            Helm.Status h = Helm.fetch();
            long used = Usage.today(this).of(pkg);
            runOnUiThread(() -> render(h, used));
        });
    }

    private void render(Helm.Status helm, long used) {
        if (pkg == null) { finish(); return; }
        col.removeAllViews();
        col.addView(ui.text("h0urglass", 12, Ui.FG_DIM, false));
        TextView name = ui.text(Usage.label(this, pkg), 32, Ui.FG_BRIGHT, true);
        name.setPadding(0, ui.dp(20), 0, ui.dp(10));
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
                    History.add(this, "request", Usage.label(this, pkg) + " · override ready in 6h");
                    render(helm, used);
                });
                ui.addButton(col, req);
            }
            case PENDING -> {
                long ready = Config.requestedAt(this, pkg) + Config.OVERRIDE_DELAY_MS;
                TextView t = ui.button("override ready at " + hm.format(new Date(ready)) + " · tap to cancel", Ui.FG_MID);
                t.setOnClickListener(v -> { Config.cancelOverride(this, pkg); render(helm, used); });
                ui.addButton(col, t);
            }
            case READY -> {
                TextView use = ui.button("use override · " + Ui.mins(Config.GRANT_MS), Ui.PURPLE_BRIGHT);
                use.setOnClickListener(v -> {
                    Config.useOverride(this, pkg);
                    History.add(this, "override", Usage.label(this, pkg) + " · " + Ui.mins(Config.GRANT_MS));
                    openApp();
                });
                ui.addButton(col, use);
            }
        }

        TextView home = ui.button("go home", Ui.FG_MID);
        home.setOnClickListener(v -> goHome());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = ui.dp(32);
        col.addView(home, p);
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
}
