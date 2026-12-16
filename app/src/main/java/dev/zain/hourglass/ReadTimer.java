package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The reading clock of a page (a note, or a week of RemNote cards): one purple segment per
 * minute, like the quiz. Every minute goes into this window's pot, so it survives rotating,
 * leaving and switching pages; a full pot shows a short check on this page (for a steep app, on
 * everything read), and passing that, not the minutes alone, earns a refresh (for the app it was opened from, or one you choose).
 * The screen passes on resume, pause, save and destroy.
 */
final class ReadTimer {
    private static final int SEGMENTS = (int) (Config.READ_TO_EARN_MS / 60_000);

    private final Activity a;
    private final Ui ui;
    private final String path;
    private String pkg;
    /** Notes what's been on screen: run every second, and before a check is offered. */
    private final Runnable saw;
    /** Apps whose refresh reading can earn in this window (worked out again when it changes). */
    private List<String> earns = new ArrayList<>();
    private String earnsIn;
    /** When this stretch on screen began, and this page's time before it. */
    private long resumedAt, readMs;
    private TextView label, count, check;
    private final View[] fills = new View[SEGMENTS];
    private final Handler tick = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            update();
            tick.postDelayed(this, 1000);
        }
    };

    ReadTimer(Activity a, Ui ui, String path, String pkg, Bundle saved, Runnable saw) {
        this.a = a;
        this.ui = ui;
        this.path = path;
        this.pkg = pkg;
        this.saw = saw;
        if (saved != null) readMs = saved.getLong("readMs");
        Config.setReadPath(a, path);
    }

    /** The label, clock and segments. */
    void addClock(LinearLayout bar, int top) {
        LinearLayout head = ui.row();
        head.setPadding(0, top, 0, 0);
        label = ui.text("", 12, Ui.FG_DIM, false);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        count = ui.text("", 14, Ui.PURPLE_BRIGHT, true);
        count.setPadding(ui.dp(10), 0, 0, 0);
        head.addView(count);
        bar.addView(head);
        LinearLayout segs = ui.row();
        segs.setPadding(0, ui.dp(12), 0, 0);
        for (int i = 0; i < SEGMENTS; i++) {
            FrameLayout track = new FrameLayout(a);
            track.setBackgroundColor(Ui.SELECTION);
            View fill = new View(a);
            fill.setBackgroundColor(Ui.PURPLE_BRIGHT);
            fill.setPivotX(0);
            fill.setScaleX(0);
            track.addView(fill, new FrameLayout.LayoutParams(-1, -1));
            fills[i] = fill;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ui.dp(4), 1);
            if (i > 0) p.leftMargin = ui.dp(4);
            segs.addView(track, p);
        }
        bar.addView(segs);
    }

    /** The check button, there once the pot is full. */
    void addCheck(LinearLayout bar) {
        check = ui.button("", Ui.PURPLE_BRIGHT);
        check.setVisibility(View.GONE);
        check.setOnClickListener(v -> {
            if (pkg != null) { quiz(pkg); return; }
            if (earns.size() == 1) { quiz(earns.get(0)); return; }
            List<String> ids = earns;
            String[] names = new String[ids.size()];
            for (int i = 0; i < names.length; i++) names[i] = Config.label(a, ids.get(i)) + " · +" + Config.allowance(a, ids.get(i)) + "m · " + Config.readQuestions(a, ids.get(i)) + " questions";
            ui.menu("refresh which app?", names, -1, i -> quiz(ids.get(i)));
        });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = ui.dp(10);
        bar.addView(check, cp);
    }

    private void quiz(String id) {
        a.startActivity(new Intent(a, QuizActivity.class).putExtra("pkg", id).putExtra("page", path));
    }

    private void update() {
        saw.run();
        long now = System.currentTimeMillis();
        if (!Config.windowKey().equals(earnsIn)) {
            earnsIn = Config.windowKey();
            earns = new ArrayList<>();
            for (String id : Bank.ids(a)) if (Config.refreshDue(a, id)) earns.add(id);
            if (pkg != null && !earns.contains(pkg)) pkg = null; // earned: the rest of the read goes towards another
        }
        if (now - resumedAt >= 30_000) bank(now); // what's been read stays current on a long stretch
        long total = Config.readThisWindow(a) + (now - resumedAt);
        boolean toEarn = !earns.isEmpty();
        label.setText(pkg != null ? "reading for " + Config.label(a, pkg) + "'s " + Config.windowLabel() + " refresh"
                : toEarn ? "reading for a " + Config.windowLabel() + " refresh" : "reading this window");
        count.setText(toEarn ? clock(Math.min(total, Config.READ_TO_EARN_MS)) + " / " + clock(Config.READ_TO_EARN_MS) : clock(total));
        boolean done = toEarn && total >= Config.READ_TO_EARN_MS;
        if (!done) {
            check.setVisibility(View.GONE);
        } else if (check.getVisibility() != View.VISIBLE) {
            bank(now);
            check.setVisibility(View.VISIBLE);
            check.setAlpha(0);
            check.animate().alpha(1).setDuration(250).start();
        }
        if (done) {
            String one = pkg != null ? pkg : earns.size() == 1 ? earns.get(0) : null;
            check.setText(one == null ? "check · a few questions on what you read  ›"
                    : "check · " + Config.readQuestions(a, one) + " questions on " + (Config.steep(a, one) ? "what you read" : "this page") + "  ›");
        }
        float minutes = total / 60_000f;
        for (int i = 0; i < SEGMENTS; i++) fills[i].setScaleX(Math.max(0, Math.min(1, minutes - i)));
    }

    static String clock(long ms) {
        long s = ms / 1000;
        return (s / 60) + ":" + String.format(Locale.UK, "%02d", s % 60);
    }

    /** Moves on-screen time since resume into this page's total and the window's pot. */
    private void bank(long now) {
        long ms = now - resumedAt;
        resumedAt = now;
        readMs += ms;
        Config.addRead(a, path, ms);
    }

    void resume() {
        resumedAt = System.currentTimeMillis();
        earnsIn = null; // a check may have just been passed
        tick.post(ticker);
    }

    /** Only time with the page on screen counts, towards both the history and the window. */
    void pause() {
        tick.removeCallbacks(ticker);
        saw.run();
        bank(System.currentTimeMillis());
    }

    void save(Bundle b) {
        b.putLong("readMs", readMs);
    }

    void destroy() {
        if (readMs >= 20_000 && !a.isChangingConfigurations()) History.add(a, "read", Notes.title(path) + " · " + Ui.mins(readMs));
    }
}
