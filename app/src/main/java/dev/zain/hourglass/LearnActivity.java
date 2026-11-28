package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;

/**
 * Where every blocked open lands, and its own home-screen icon. With a blocked app it
 * leads with why and how to earn time; below that, always: helm, trivia practice, notes.
 * Extras: pkg, kind (links | refresh | limit | downtime), reason.
 */
public class LearnActivity extends Activity {
    private Ui ui;
    private LinearLayout col; // whichever box is being built
    private LinearLayout pageCol, top, helmBox, mid, readBox;
    private String pkg, kind, reason;
    private boolean animate;
    private MatrixRain rain;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        Config.seedDefaults(this);
        if (!Config.setupDone(this)) { startActivity(new Intent(this, SetupActivity.class)); finish(); return; }
        pageCol = ui.column();
        // a faint red rain behind the page, shown only while something is blocked
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        rain = new MatrixRain(this);
        root.addView(rain, new android.widget.FrameLayout.LayoutParams(-1, -1));
        android.widget.ScrollView page = ui.page(pageCol);
        page.setBackgroundColor(0);
        root.addView(page, new android.widget.FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        take(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        take(i);
    }

    private void take(Intent i) {
        pkg = i.getStringExtra("pkg");
        kind = i.getStringExtra("kind");
        reason = i.getStringExtra("reason");
        animate = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        // a block that's since been paid for (quiz, reading, override) no longer applies
        if (pkg != null && "refresh".equals(kind) && Config.windowPaid(this, pkg)) { pkg = null; kind = null; }
        if ("morning".equals(kind) && !Config.morningActive(this)) { pkg = null; kind = null; }
        if (pkg != null && Config.granted(this, pkg)) { pkg = null; kind = null; } // quiz or override bought time since
        if ("focus".equals(kind) && (Helm.cached() == null || Helm.cached().focus() == null)) { pkg = null; kind = null; }
        long used = pkg == null ? -1 : Usage.compute(this, Config.windowStart(System.currentTimeMillis()), System.currentTimeMillis()).of(pkg);
        render(Helm.cached(), null, used, true);
        Executors.newSingleThreadExecutor().execute(() -> {
            Helm.Status h = Helm.fetch(this);
            List<Notes.Note> notes = Notes.list(this);
            runOnUiThread(() -> render(h, notes, used, false));
        });
    }

    /**
     * full builds the whole page; the later pass (once helm and notes load) only rebuilds the helm
     * and reading boxes, so a tap on an earn button isn't lost to the page being rebuilt under it.
     */
    private void render(Helm.Status helm, List<Notes.Note> notes, long used, boolean full) {
        if (full) {
            pageCol.removeAllViews();
            top = ui.column(); helmBox = ui.column(); mid = ui.column(); readBox = ui.column();
            for (LinearLayout box : new LinearLayout[]{top, helmBox, mid, readBox}) pageCol.addView(box, new LinearLayout.LayoutParams(-1, -2));
            rain.setVisibility(pkg != null && !"morning".equals(kind) ? android.view.View.VISIBLE : android.view.View.GONE);
        }
        if (full || "morning".equals(kind)) {
            top.removeAllViews();
            col = top;
            if ("morning".equals(kind)) morning(helm);
            else if (pkg != null) blocked(used);
            else header();
        }
        helmBox.removeAllViews();
        col = helmBox;
        if (helm != null && helm.now() != null) {
            ui.section(col, "helm");
            TextView now = ui.text(helm.now().replace(" · ", "\n"), 13, Ui.FG_BRIGHT, false);
            now.setLineSpacing(0, 1.2f);
            col.addView(now);
        }

        if (full) flashcards();
        readBox.removeAllViews();
        col = readBox;
        reading(notes);
        if (full && animate) {
            animate = false;
            Ui.stagger(pageCol, ui.dp(10), 20);
        }
    }

    private void flashcards() {
        col = mid;
        ui.section(col, "flashcards");
        TextView play = ui.button("practice cards  ›", Ui.BLUE_BRIGHT);
        play.setOnClickListener(v -> startActivity(new Intent(this, QuizActivity.class).putExtra("topic", Config.practiceTopic(this))));
        ui.addButton(col, play);
        // topic filter: tap to pick, tap again for all
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = ui.row();
        String sel = Config.practiceTopic(this);
        for (String t : Cards.topics(this)) {
            boolean on = t.equals(sel);
            TextView chip = ui.text(t, 11, on ? Ui.PURPLE_BRIGHT : Ui.FG_MID, false);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setStroke(ui.dp(1), on ? Ui.PURPLE_BRIGHT : Ui.GREY0);
            bg.setCornerRadius(ui.dp(12));
            chip.setBackground(bg);
            chip.setPadding(ui.dp(10), ui.dp(5), ui.dp(10), ui.dp(5));
            chip.setOnClickListener(v -> { Config.setPracticeTopic(this, on ? null : t); onResume(); });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.rightMargin = ui.dp(6);
            chips.addView(chip, cp);
        }
        hs.addView(chips);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.topMargin = ui.dp(10);
        col.addView(hs, hp);
        int[] p = Config.practiceToday(this);
        int[] srs = Cards.progress(this);
        TextView deck = ui.text(srs[0] + " of " + Cards.size(this) + " seen · " + srs[1] + " mastered" + (p[0] == 0 ? "" : " · " + p[0] + " today, "
                + Math.round(100f * p[1] / p[0]) + "% right"), 11, Ui.FG_DIM, false);
        deck.setPadding(0, ui.dp(8), 0, 0);
        col.addView(deck);
    }

    private void reading(List<Notes.Note> notes) {
        // no notes set up (or none found): no reading section at all
        if (!Notes.any(this)) return;
        TextView right = ui.section(col, "read");
        boolean earning = pkg != null && "refresh".equals(kind);
        if (earning) {
            right.setText(Ui.mins(Config.readThisWindow(this, pkg)) + " / " + Ui.mins(Config.READ_TO_EARN_MS) + " to earn");
            right.setTextColor(Ui.BLUE_BRIGHT);
        }
        String readFor = earning ? pkg : null;
        if (notes == null) {
            col.addView(ui.text("loading…", 12, Ui.FG_DIM, false));
        } else {
            for (Notes.Note n : notes) {
                LinearLayout r = ui.row();
                r.setPadding(0, ui.dp(11), 0, ui.dp(11));
                r.addView(ui.text(n.title(), 14, Ui.FG, false), new LinearLayout.LayoutParams(0, -2, 1));
                TextView arrow = ui.text("›", 14, Ui.FG_DIM, false);
                arrow.setGravity(Gravity.END);
                r.addView(arrow);
                r.setOnClickListener(v -> startActivity(new Intent(this, ReaderActivity.class).putExtra("path", n.path()).putExtra("pkg", readFor)));
                col.addView(r);
            }
        }
    }

    /** The first unlock after sleeping: 5 cards before anything distracting, or wait it out. */
    private void morning(Helm.Status helm) {
        LinearLayout head = ui.row();
        TextView g = ui.text(Ui.HOURGLASS_START, 22, Ui.PURPLE_BRIGHT, false);
        g.setPadding(0, 0, ui.dp(12), 0);
        head.addView(g);
        head.addView(ui.text("good morning", 26, Ui.FG_BRIGHT, true));
        col.addView(head);
        String opens = Ui.hhmm(Config.minutesOfDay(Config.morningUntil(this)));
        TextView why = ui.text("distracting apps open after " + Config.QUIZ_CARDS + " cards, or at " + opens, 13, Ui.FG_MID, false);
        why.setPadding(0, ui.dp(10), 0, 0);
        why.setLineSpacing(0, 1.2f);
        col.addView(why);
        if (pkg != null) {
            TextView tried = ui.text("you reached for " + Usage.label(this, pkg), 11, Ui.FG_DIM, false);
            tried.setPadding(0, ui.dp(6), 0, 0);
            col.addView(tried);
        }
        // what you're getting up for
        if (helm != null && (helm.nowLabel() != null || helm.nextLabel() != null)) {
            boolean now = helm.nowLabel() != null;
            TextView first = ui.text((now ? "on now: " + helm.nowLabel() : "first up: " + helm.nextLabel() + " at " + Ui.hhmm(helm.nextFrom())),
                    13, Ui.FG, false);
            first.setPadding(0, ui.dp(14), 0, 0);
            first.setLineSpacing(0, 1.2f);
            col.addView(first);
        }
        TextView go = ui.button(Config.QUIZ_CARDS + " cards to start the day  ›", Ui.PURPLE_BRIGHT);
        go.setOnClickListener(v -> startActivity(new Intent(this, QuizActivity.class).putExtra("morning", true)));
        ui.addButton(col, go);
    }

    private void header() {
        LinearLayout head = ui.row();
        head.addView(ui.prompt("learn", 22), new LinearLayout.LayoutParams(0, -2, 1));
        TextView dash = ui.text("screen time ›", 12, Ui.FG_DIM, false);
        dash.setOnClickListener(v -> startActivity(new Intent(this, MainActivity.class)));
        head.addView(dash);
        col.addView(head);
        TextView s = ui.text("a few cards beats a few reels", 11, Ui.FG_DIM, false);
        s.setPadding(0, ui.dp(6), 0, 0);
        s.setLineSpacing(0, 1.2f);
        col.addView(s);
    }

    /** Why it's blocked and the ways out, by kind. */
    private void blocked(long used) {
        String label = Usage.label(this, pkg);
        String glyph = "downtime".equals(kind) ? Ui.MOON : "links".equals(kind) ? Ui.LINK : Ui.LOCK;
        LinearLayout head = ui.row();
        TextView g = ui.text(glyph, 22, "downtime".equals(kind) ? Ui.PURPLE_BRIGHT : Ui.RED, false);
        g.setPadding(0, 0, ui.dp(12), 0);
        head.addView(g);
        head.addView(ui.split(label, 26));
        col.addView(head);
        TextView why = ui.text(reason == null ? "" : reason, 13, Ui.RED_BRIGHT, false);
        why.setPadding(0, ui.dp(10), 0, 0);
        why.setLineSpacing(0, 1.2f);
        col.addView(why);
        if (used >= 0 && !"links".equals(kind)) {
            TextView u = ui.text("this window: " + Ui.mins(used), 11, Ui.FG_DIM, false);
            u.setPadding(0, ui.dp(6), 0, 0);
            col.addView(u);
        }
        if ("focus".equals(kind)) {
            hint("tick it in helm and this lifts (and every app's window is paid)");
            return;
        }
        if ("morning".equals(kind)) return; // handled by morning()
        ui.section(col, "earn time");
        boolean steep = Config.steep(this, pkg);
        String linkHint = Config.linksOnly(this, pkg) ? " · links from chats always work (10m each)" : "";
        if ("links".equals(kind)) {
            hint("links from chats still get 10 minutes each, even when " + label + "'s own time is used up");
            return;
        }
        if (steep) {
            // steep, and never by reading: STEEP_CARDS right, each miss adds more
            String next = Ui.hhmm((Config.window() + 1) * Config.WINDOW_HOURS * 60);
            if ("refresh".equals(kind)) {
                TextView b = ui.button("earn " + label + "'s " + Config.windowLabel() + " refresh · " + Config.STEEP_CARDS + " cards", Ui.BLUE_BRIGHT);
                b.setOnClickListener(v -> startActivity(new Intent(this, QuizActivity.class).putExtra("pkg", pkg).putExtra("refresh", true)));
                ui.addButton(col, b);
            } else if ("limit".equals(kind) && !Config.extraBought(this, pkg)) {
                TextView b = ui.button("+" + Ui.mins(Config.STEEP_EXTRA_MS) + " · get " + Config.STEEP_CARDS + " cards right", Ui.BLUE_BRIGHT);
                b.setOnClickListener(v -> startActivity(new Intent(this, QuizActivity.class).putExtra("pkg", pkg)));
                ui.addButton(col, b);
            } else if ("limit".equals(kind)) {
                hint("this window's extra 10m is used · back at " + next);
            }
            hint("each miss adds " + Config.STEEP_MISS_COST + " cards" + linkHint);
            return;
        }
        if ("refresh".equals(kind)) {
            TextView quiz = ui.button("earn " + label + "'s " + Config.windowLabel() + " refresh · " + Config.QUIZ_CARDS + " cards", Ui.BLUE_BRIGHT);
            quiz.setOnClickListener(v -> startActivity(new Intent(this, QuizActivity.class).putExtra("pkg", pkg).putExtra("refresh", true)));
            ui.addButton(col, quiz);
            String last = Config.readPath(this, pkg);
            if (Config.readEnough(this, pkg) && last != null) {
                TextView chk = ui.button("check · " + Config.PAGE_QUESTIONS + " questions on " + Notes.title(last) + "  ›", Ui.PURPLE_BRIGHT);
                chk.setOnClickListener(v -> startActivity(new Intent(this, QuizActivity.class).putExtra("pkg", pkg).putExtra("page", last)));
                ui.addButton(col, chk);
                hint("you've read " + Ui.mins(Config.readThisWindow(this, pkg)) + ": answer " + Config.PAGE_QUESTIONS + " questions on it to earn the window");
            } else if (Notes.any(this)) {
                hint("or read any note below for " + Ui.mins(Config.READ_TO_EARN_MS) + " (" + Ui.mins(Config.readThisWindow(this, pkg))
                        + " so far), then answer " + Config.PAGE_QUESTIONS + " questions on it");
            }
            return;
        }
        int left = Config.QUIZ_PER_APP_PER_DAY - Config.quizzesToday(this, pkg);
        if ("limit".equals(kind) && left > 0) {
            TextView quiz = ui.button("+" + Ui.mins(Config.GRANT_MS) + " · get " + Config.QUIZ_CARDS + " cards right", Ui.BLUE_BRIGHT);
            quiz.setOnClickListener(v -> startActivity(new Intent(this, QuizActivity.class).putExtra("pkg", pkg)));
            ui.addButton(col, quiz);
            hint(left + " of " + Config.QUIZ_PER_APP_PER_DAY + " left today for " + label);
        }
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.UK);
        switch (Config.override(this, pkg)) {
            case NONE -> {
                TextView req = ui.button("request override · unlocks in 6h", Ui.PURPLE_BRIGHT);
                req.setOnClickListener(v -> {
                    Config.requestOverride(this, pkg);
                    History.add(this, "request", label + " · override ready in 6h");
                    onResume();
                });
                ui.addButton(col, req);
            }
            case PENDING -> {
                long ready = Config.requestedAt(this, pkg) + Config.OVERRIDE_DELAY_MS;
                TextView t = ui.button("override ready " + hm.format(new Date(ready)) + " · tap to cancel", Ui.FG_MID);
                t.setOnClickListener(v -> { Config.cancelOverride(this, pkg); onResume(); });
                ui.addButton(col, t);
            }
            case READY -> {
                TextView use = ui.button("use override · " + Ui.mins(Config.GRANT_MS), Ui.PURPLE_BRIGHT);
                use.setOnClickListener(v -> {
                    Config.useOverride(this, pkg);
                    History.add(this, "override", label + " · " + Ui.mins(Config.GRANT_MS));
                    Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
                    if (launch != null) startActivity(launch);
                    finish();
                });
                ui.addButton(col, use);
            }
        }
    }

    private void hint(String s) {
        TextView t = ui.text(s, 11, Ui.FG_DIM, false);
        t.setPadding(0, ui.dp(8), 0, 0);
        t.setLineSpacing(0, 1.2f);
        col.addView(t);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (pkg == null) { super.onBackPressed(); return; }
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }
}
