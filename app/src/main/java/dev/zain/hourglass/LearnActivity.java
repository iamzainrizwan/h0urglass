package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.concurrent.Executors;

/**
 * Where every blocked open lands, and its own home-screen icon. With a blocked app it
 * leads with why and how to earn time; below that, always: helm, trivia practice, notes.
 * Extras: pkg (the budget: an app or short form), app (the app that was blocked),
 * kind (empty | category | downtime | focus), reason.
 */
public class LearnActivity extends Activity {
    private Ui ui;
    private LinearLayout col; // whichever box is being built
    private LinearLayout pageCol, top, helmBox, mid, readBox;
    private String pkg, app, kind, reason;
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
        app = i.getStringExtra("app");
        kind = i.getStringExtra("kind");
        reason = i.getStringExtra("reason");
        animate = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        // a block that's since been paid for (a refresh or boost) no longer applies
        if ("empty".equals(kind) && Budget.left(this, pkg) > 0) { pkg = null; kind = null; }
        if ("focus".equals(kind) && (Helm.cached() == null || Helm.cached().focus() == null)) { pkg = null; kind = null; }
        if ("downtime".equals(kind) && !Config.inDowntime(this)) { pkg = null; kind = null; }
        render(Helm.cached(), null, true);
        Executors.newSingleThreadExecutor().execute(() -> {
            Helm.Status h = Helm.fetch(this);
            List<Notes.Note> notes = Notes.list(this);
            runOnUiThread(() -> render(h, notes, false));
        });
    }

    /**
     * full builds the whole page; the later pass (once helm and notes load) only rebuilds the helm
     * and reading boxes, so a tap on an earn button isn't lost to the page being rebuilt under it.
     */
    private void render(Helm.Status helm, List<Notes.Note> notes, boolean full) {
        if (full) {
            pageCol.removeAllViews();
            top = ui.column(); helmBox = ui.column(); mid = ui.column(); readBox = ui.column();
            for (LinearLayout box : new LinearLayout[]{top, helmBox, mid, readBox}) pageCol.addView(box, new LinearLayout.LayoutParams(-1, -2));
            rain.setVisibility(pkg != null ? android.view.View.VISIBLE : android.view.View.GONE);
        }
        // the block card names helm's block, so it's redrawn once helm has loaded
        if (full || pkg != null) {
            top.removeAllViews();
            col = top;
            if (pkg != null) blocked(helm);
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
        boolean earning = canRead();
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

    /** Reading earns this window's refresh for a non-steep budget that still has one to earn. */
    private boolean canRead() {
        return pkg != null && "empty".equals(kind) && !Config.steep(this, pkg) && Config.refreshDue(this, pkg) && Notes.any(this);
    }

    /** Why it's blocked, then every way out that applies right now. */
    private void blocked(Helm.Status helm) {
        boolean cat = pkg.startsWith("cat:");
        String label = cat ? pkg.substring(4) + " apps" : Config.label(this, pkg);
        String glyph = "downtime".equals(kind) ? Ui.MOON : Ui.LOCK;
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
        if (cat || "downtime".equals(kind)) return; // nothing earns past a daily cap or downtime

        ui.section(col, "ways back in");
        boolean helmOn = Config.helmBases(this).length > 0;
        if ("focus".equals(kind)) {
            way(null, "tick the block in helm", "lifts the block, and refreshes every app this window", null);
            if (helm != null && helm.focus() != null) {
                String focus = helm.focus();
                way(Ui.FG_MID, "open anyway", "until this helm block ends · time still comes out of the bank", () -> {
                    Config.passFocus(this, pkg, focus);
                    Intent launch = app == null ? null : getPackageManager().getLaunchIntentForPackage(app);
                    if (launch != null) startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    finish();
                });
            }
            return;
        }
        int cost = Config.missCost(this, pkg);
        String misses = cost > 0 ? " · each miss adds " + cost : "";
        if (Config.refreshDue(this, pkg)) {
            way(Ui.BLUE_BRIGHT, "refresh · +" + Config.allowance(this, pkg) + "m",
                    Config.cards(this, pkg) + " cards right" + misses + saved("refresh"), () -> quiz("refresh", null));
            if (canRead()) {
                String last = Config.readPath(this, pkg);
                if (Config.readEnough(this, pkg) && last != null) {
                    way(Ui.BLUE_BRIGHT, "refresh · +" + Config.allowance(this, pkg) + "m",
                            Config.PAGE_QUESTIONS + " questions on " + Notes.title(last), () -> quiz("refresh", last));
                } else {
                    way(null, "or read any note below for " + Ui.mins(Config.READ_TO_EARN_MS),
                            Ui.mins(Config.readThisWindow(this, pkg)) + " so far, then " + Config.PAGE_QUESTIONS + " questions on it", null);
                }
            }
        } else {
            way(null, "refresh · used", "the next one opens at " + Config.nextWindowLabel(), null);
        }
        int boosts = Config.boostsLeft(this, pkg);
        if (boosts > 0) {
            way(Ui.PURPLE_BRIGHT, "boost · +" + Config.boostMinutes(this) + "m",
                    Config.boostCards(this) + " cards right" + misses + " · " + boosts + " of " + Config.boostsPerDay(this) + " left today" + saved("boost"),
                    () -> quiz("boost", null));
        } else {
            way(null, "boosts · used", "back tomorrow", null);
        }
        if (helmOn) {
            String block = helm != null && helm.nowLabel() != null ? "on now: " + helm.nowLabel() : "refreshes every app this window";
            way(null, "tick a helm block", block, null);
        }
        if (app != null && Config.linksOnly(this, app)) {
            way(null, "links from chats", "open " + Usage.label(this, app) + " for 10m each, free", null);
        }
    }

    /** " · n saved" when a quiz of this mode has progress waiting, so it's clear leaving didn't lose it. */
    private String saved(String mode) {
        String[] v = getSharedPreferences("quiz_progress", MODE_PRIVATE).getString(pkg + "|" + mode, "").split(",");
        if (v.length != 4) return "";
        try {
            if (System.currentTimeMillis() >= Long.parseLong(v[3]) || Integer.parseInt(v[0]) == 0) return "";
            return " · " + v[0] + " done";
        } catch (NumberFormatException e) {
            return "";
        }
    }

    private void quiz(String mode, String page) {
        Intent i = new Intent(this, QuizActivity.class).putExtra("pkg", pkg).putExtra("mode", mode).putExtra("app", app);
        if (page != null) i.putExtra("page", page);
        startActivity(i);
    }

    /** One way back in: a button when go != null, otherwise a line saying what else works. */
    private void way(Integer accent, String title, String detail, Runnable go) {
        if (go != null) {
            TextView b = ui.button(title + "  ›", accent);
            b.setOnClickListener(v -> go.run());
            ui.addButton(col, b);
            TextView d = ui.text(detail, 11, Ui.FG_DIM, false);
            d.setPadding(ui.dp(2), ui.dp(4), 0, 0);
            col.addView(d);
            return;
        }
        LinearLayout r = ui.column();
        r.setPadding(0, ui.dp(12), 0, 0);
        r.addView(ui.text(title, 13, Ui.FG, false));
        TextView d = ui.text(detail, 11, Ui.FG_DIM, false);
        d.setPadding(0, ui.dp(2), 0, 0);
        r.addView(d);
        col.addView(r);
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
