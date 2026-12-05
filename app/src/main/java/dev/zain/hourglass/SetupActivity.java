package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * First-run setup (and "run setup" from settings): permissions, which apps to limit and how,
 * flashcard decks, an optional helm server and downtime, then the per-app
 * "open by default" steps that links-only apps need. Every choice is also editable later.
 */
public class SetupActivity extends Activity {
    private static final String[] STEPS = {"welcome", "permissions", "apps", "decks", "notes", "plan", "habits", "links", "done"};

    private Ui ui;
    private LinearLayout col, segs;
    private ScrollView scroll;
    private TextView back, next;
    private int step;
    private Steps steps;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        Config.seedDefaults(this);
        col = ui.column();
        scroll = ui.page(col);
        steps = new Steps(this, ui, this::draw);
        LinearLayout root = ui.column();
        root.setBackgroundColor(Ui.BG);

        segs = ui.row();
        segs.setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(4));
        root.addView(segs);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout nav = ui.row();
        back = ui.button("‹ back", Ui.FG_MID);
        back.setOnClickListener(v -> go(step - 1));
        next = ui.button("next  ›", Ui.BLUE_BRIGHT);
        next.setOnClickListener(v -> go(step + 1));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, -2, 1);
        bp.rightMargin = ui.dp(6);
        nav.addView(back, bp);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 2);
        np.leftMargin = ui.dp(6);
        nav.addView(next, np);
        root.addView(nav);

        scroll.setOnApplyWindowInsetsListener(null);
        scroll.setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(16));
        nav.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), ui.dp(16));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            int[] bars = Ui.bars(in, true);
            v.setPadding(bars[0], bars[1], bars[2], 0);
            scroll.setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(16));
            nav.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), ui.dp(16) + bars[3]);
            return Ui.consumed(in);
        });
        setContentView(root);
        String at = getIntent().getStringExtra("step");
        go(at == null ? 0 : java.util.Arrays.asList(STEPS).indexOf(at));
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw(); // permission states may have changed in settings
    }

    private void go(int to) {
        if (to < 0) return;
        if (to >= STEPS.length) { finishSetup(); return; }
        // the links step only matters when some app is links-only
        if (STEPS[to].equals("links") && Config.linksOnlyApps(this).isEmpty()) to += to > step ? 1 : -1;
        step = Math.max(0, Math.min(STEPS.length - 1, to));
        draw();
        scroll.scrollTo(0, 0);
        Ui.stagger(col, ui.dp(8), 25);
    }

    private void finishSetup() {
        Config.setSetupDone(this, true);
        Cards.invalidate();
        Widgets.updateAll(this);
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }

    private void draw() {
        segs.removeAllViews();
        for (int i = 0; i < STEPS.length; i++) {
            View s = new View(this);
            s.setBackgroundColor(i <= step ? Ui.PURPLE_BRIGHT : Ui.SELECTION);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ui.dp(3), 1);
            if (i > 0) p.leftMargin = ui.dp(4);
            segs.addView(s, p);
        }
        back.setVisibility(step == 0 ? View.INVISIBLE : View.VISIBLE);
        next.setText(step == STEPS.length - 1 ? "finish  ›" : step == 0 ? "start  ›" : "next  ›");
        col.removeAllViews();
        switch (STEPS[step]) {
            case "welcome" -> welcome();
            case "permissions" -> permissions();
            case "apps" -> apps();
            case "decks" -> decks();
            case "notes" -> notes();
            case "plan" -> plan();
            case "habits" -> habits();
            case "links" -> links();
            default -> done();
        }
    }

    // ── steps

    private void title(String word, String sub) {
        col.addView(ui.prompt(word, 24));
        TextView s = ui.text(sub, 13, Ui.FG_MID, false);
        s.setLineSpacing(0, 1.3f);
        s.setPadding(0, ui.dp(10), 0, ui.dp(6));
        col.addView(s);
    }

    private void para(String s) {
        TextView t = ui.text(s, 12, Ui.FG_DIM, false);
        t.setLineSpacing(0, 1.3f);
        t.setPadding(0, ui.dp(8), 0, ui.dp(4));
        col.addView(t);
    }

    private void welcome() {
        title("h0urglass", "screen time that makes you earn it");
        para("limits reset every 6 hours. the midnight window is free; the others are earned by answering flashcards or reading.");
        para("blocked apps send you to a learn screen with your own flashcards and notes: anki, quizlet, word, pdf, an obsidian vault, or anything you paste in. links from friends can still open an app for 10 minutes.");
        para("it takes about two minutes to set up, and everything can be changed later from the main screen.");
    }

    private void permissions() {
        title("permissions", "two switches in android settings");
        boolean acc = GateService.instance != null, usage = Usage.hasAccess(this);
        // the restricted-settings hint only applies on android 13+, and only until it's on
        String restricted = !acc && android.os.Build.VERSION.SDK_INT >= 33 ? " if the switch is greyed out: app info → ⋮ → allow restricted settings first." : "";
        perm("accessibility", "sees which app is open, to enforce limits." + restricted,
                acc, () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        perm("usage access", "reads how long each app has been open today (android's own screen-time records).",
                usage, () -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        if (!acc || !usage) para("you can carry on and come back to this step; nothing is enforced until both are on.");
    }

    private void perm(String name, String why, boolean on, Runnable open) {
        LinearLayout r = ui.row();
        r.setPadding(0, ui.dp(16), 0, ui.dp(4));
        r.addView(ui.text(on ? "✓" : "✗", 16, on ? Ui.BLUE_BRIGHT : Ui.RED_BRIGHT, true), new LinearLayout.LayoutParams(ui.dp(26), -2));
        r.addView(ui.text(name, 15, Ui.FG_BRIGHT, true));
        col.addView(r);
        para(why);
        if (!on) {
            TextView b = ui.button("open settings  ›", Ui.RED_BRIGHT);
            b.setOnClickListener(v -> open.run());
            ui.addButton(col, b);
        }
    }

    private void apps() {
        title("apps", "tap an app to set its rules");
        steps.apps(col);
    }

    private void decks() {
        title("flashcards", "what the quizzes ask you");
        steps.decks(col);
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        steps.onResult(req, res, data);
    }

    private void notes() {
        title("notes", "what you read to earn time");
        steps.notes(col);
    }

    private void plan() {
        title("plan server", "advanced, optional: skip this if you don't run one");
        steps.plan(col);
    }

    private void habits() {
        title("habits", "the gentler rules");
        toggle("downtime " + Ui.hhmm(Config.downtimeStart(this)) + "–" + Ui.hhmm(Config.downtimeEnd(this)),
                "every limited app stays shut overnight. the times are editable on the main screen.",
                Config.downtimeOn(this), on -> Config.setDowntimeOn(this, on));
        if (!Config.linksOnlyApps(this).isEmpty()) toggle("notification taps count as links", "tapping a links-only app's notification opens it for 10 minutes, like a link.",
                Config.allowNotifications(this), on -> Config.setAllowNotifications(this, on));
    }

    private interface Toggle { void set(boolean on); }

    private void toggle(String name, String why, boolean value, Toggle t) {
        LinearLayout r = ui.row();
        r.setPadding(0, ui.dp(16), 0, 0);
        r.addView(ui.text(value ? "●" : "○", 14, value ? Ui.PURPLE_BRIGHT : Ui.FG_DIM, false), new LinearLayout.LayoutParams(ui.dp(24), -2));
        r.addView(ui.text(name, 14, Ui.FG, false));
        r.setOnClickListener(v -> { t.set(!value); draw(); });
        col.addView(r);
        TextView w = ui.text(why, 11, Ui.FG_DIM, false);
        w.setLineSpacing(0, 1.3f);
        w.setPadding(ui.dp(24), ui.dp(4), 0, 0);
        col.addView(w);
    }

    private void links() {
        title("links", "let h0urglass catch links for links-only apps");
        steps.links(col);
    }

    private void done() {
        title("done", "you can change any of this from the main screen");
        int limited = 0;
        for (String p : Config.limited(this)) if (p.equals(Config.SHORT) || getPackageManager().getLaunchIntentForPackage(p) != null) limited++;
        para(limited + " limited app" + (limited == 1 ? "" : "s") + " · " + Decks.enabled(this).size() + " deck" + (Decks.enabled(this).size() == 1 ? "" : "s")
                + " · " + Notes.sources(this).size() + " notes source" + (Notes.sources(this).size() == 1 ? "" : "s")
                + " · plan server " + (Config.helmBases(this).length == 0 ? "off" : "on"));
        para("add the widgets from your home screen: long-press → widgets → h0urglass. h0urglass itself is a good thing to put where your most-scrolled app used to be.");
    }
}
