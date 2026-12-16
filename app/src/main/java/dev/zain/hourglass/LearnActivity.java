package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Where every blocked open lands: the dot glass, what was blocked and why, every way back in
 * as a tile, a countdown to the next refresh, then the learn tab's content below. Extras: pkg
 * (the budget: an app, short form or "cat:x"), app (the app that was blocked), kind (empty |
 * category | downtime | focus), reason. With nothing blocked it hands over to the learn tab.
 */
public class LearnActivity extends Activity {
    private Ui ui;
    private LinearLayout col;
    private ScrollView scroll;
    private FrameLayout root;
    private String pkg, app, kind, reason;
    /** True until the arrival sequence has played for the current block. */
    private boolean fresh;
    private MatrixRain rain;
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private LearnContent content;
    private List<Bank> due = new ArrayList<>();
    private Block block;

    /** The parts of the block screen the arrival sequence moves. */
    record Block(DotGlass glass, View meta, FrameLayout title, View ghost, TextView reason, List<View> rest) {}

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        getWindow().setWindowAnimations(0);
        Config.seedDefaults(this);
        if (!Config.setupDone(this)) { startActivity(new Intent(this, SetupActivity.class)); finish(); return; }
        content = new LearnContent(this, ui);
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        rain = new MatrixRain(this);
        rain.setAlpha(0.6f);
        root.addView(rain, new FrameLayout.LayoutParams(-1, -1));
        col = ui.column();
        scroll = ui.page(col);
        scroll.setBackgroundColor(0);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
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
        fresh = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        // a block that's since been paid for (a refresh or boost) or has ended no longer applies
        if ("empty".equals(kind) && pkg != null && Budget.left(this, pkg) > 0) pkg = null;
        if ("focus".equals(kind) && (Helm.cached() == null || Helm.cached().focus() == null)) pkg = null;
        if ("downtime".equals(kind) && !Config.inDowntime(this)) pkg = null;
        if (pkg == null) {
            startActivity(new Intent(this, MainActivity.class).putExtra("tab", "learn").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            return;
        }
        render(Helm.cached());
        if (fresh) { fresh = false; Arrival.play(this, root, block); }
        bg.execute(() -> {
            Helm.Status h = Helm.fetch(this);
            List<Bank> d = new ArrayList<>();
            for (String id : Bank.ids(this)) if (Config.refreshDue(this, id) && !id.equals(pkg)) d.add(Bank.of(this, id));
            LearnContent.loadNotes(this);
            runOnUiThread(() -> { due = d; refreshBelow(h); });
        });
    }

    @Override
    protected void onDestroy() {
        bg.shutdownNow();
        super.onDestroy();
    }

    private LinearLayout below;

    private void render(Helm.Status helm) {
        col.removeAllViews();
        rain.setVisibility(View.VISIBLE);
        blocked(helm);
        below = ui.column();
        col.addView(below, new LinearLayout.LayoutParams(-1, -2));
        content.build(below, canRead() ? pkg : null, due, () -> refreshBelow(Helm.cached()));
    }

    /** Rebuild only the learn content under the ways (a tap up top isn't lost to a rebuild). */
    private void refreshBelow(Helm.Status helm) {
        if (below == null) return;
        below.removeAllViews();
        content.build(below, canRead() ? pkg : null, due, () -> refreshBelow(Helm.cached()));
    }

    /** Reading earns this window's refresh for a budget that still has one to earn. */
    private boolean canRead() {
        return pkg != null && "empty".equals(kind) && Config.refreshDue(this, pkg) && (Notes.any(this) || !RemCards.modules(this).isEmpty());
    }

    private boolean downtime() {
        return "downtime".equals(kind);
    }

    // ── the block

    private void blocked(Helm.Status helm) {
        int accent = downtime() ? Ui.PURPLE_BRIGHT : Ui.RED;
        DotGlass glass = new DotGlass(this, 6, accent);
        glass.set(0, DotGlass.CAP);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-2, -2);
        gp.topMargin = ui.dp(24);
        col.addView(glass, gp);

        String name = app != null ? Usage.label(this, app) : Config.label(this, pkg);
        String at = new SimpleDateFormat("HH:mm", Locale.UK).format(new Date());
        TextView meta = ui.text("$ blocked --at " + at + " --app " + name.replace(' ', '-'), 11, Ui.FG_DIM, false);
        meta.setPadding(0, ui.dp(20), 0, 0);
        col.addView(meta);

        String big = name.toUpperCase(Locale.UK);
        int w = getResources().getDisplayMetrics().widthPixels - ui.dp(44);
        float pitch = Math.max(2.5f, Math.min(6, w / (ui.dp(1) * Math.max(1f, big.length() * 6f))));
        FrameLayout title = new FrameLayout(this);
        DotView ghost = new DotView(this, big, pitch, downtime() ? Ui.PURPLE_BRIGHT : Ui.RED);
        ghost.setAlpha(0.85f);
        ghost.setTranslationX(ui.dp(3));
        ghost.setTranslationY(ui.dp(2));
        title.addView(ghost);
        title.addView(new DotView(this, big, pitch, Ui.FG_BRIGHT));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.topMargin = ui.dp(12);
        col.addView(title, tp);

        TextView why = ui.text("", 13, downtime() ? Ui.PURPLE_BRIGHT : Ui.RED_BRIGHT, false);
        why.setLineSpacing(0, 1.3f);
        why.setPadding(0, ui.dp(14), 0, 0);
        why.setMinHeight(ui.dp(40));
        why.setText(reasonText());
        col.addView(why);

        List<View> rest = new ArrayList<>();
        LinearLayout ways = ui.column();
        ways.setPadding(0, ui.dp(14), 0, 0);
        col.addView(ways);
        ways(ways, helm, rest);
        View wait = waitLine();
        if (wait != null) { col.addView(wait); rest.add(wait); }
        TextView home = ui.text("[ go home ]", 12, Ui.FG_DIM, false);
        home.setTextColor(Ui.pressText(Ui.FG_DIM));
        home.setGravity(Gravity.CENTER);
        home.setPadding(0, ui.dp(22), 0, ui.dp(10));
        home.setOnClickListener(v -> goHome());
        col.addView(home, new LinearLayout.LayoutParams(-1, -2));
        rest.add(home);
        block = new Block(glass, meta, title, ghost, why, rest);
    }

    /** "bank empty · 20m of 20m used today": the headline and the detail, the detail in grey. */
    CharSequence reasonText() {
        String head = switch (kind == null ? "" : kind) {
            case "focus" -> "helm focus block";
            case "downtime" -> "downtime";
            case "category" -> "daily cap reached";
            default -> Config.SHORT.equals(pkg) ? "short form is out" : "bank empty";
        };
        String detail = reason == null ? "" : reason;
        if (downtime()) detail = "every limited app rests until " + Ui.hhmm(Config.downtimeEnd(this));
        SpannableStringBuilder b = new SpannableStringBuilder(head);
        if (!detail.isEmpty()) {
            int at = b.length();
            b.append(" · ").append(detail);
            b.setSpan(new ForegroundColorSpan(Ui.FG_MID), at, b.length(), 0);
        }
        return b;
    }

    private void ways(LinearLayout ways, Helm.Status helm, List<View> rest) {
        if (pkg.startsWith("cat:")) {
            rest.add(info(ways, "nothing earns past a daily cap", "it resets at midnight"));
            return;
        }
        if (downtime()) {
            rest.add(tile(ways, Ui.PURPLE_BRIGHT, "learn instead", "›", (Cards.dueCount(this) + RemCards.dueCount(this)) + " cards due · nothing earns past downtime", 0, 0,
                    () -> scroll.smoothScrollTo(0, below == null ? 0 : below.getTop())));
            return;
        }
        if ("focus".equals(kind)) {
            String block = helm != null && helm.nowLabel() != null ? helm.nowLabel().split(" ")[0] : "the block";
            rest.add(info(ways, "tick " + block + " in helm", "lifts the block and refreshes every app this window"));
            if (helm != null && helm.focus() != null) {
                String focus = helm.focus();
                rest.add(tile(ways, Ui.FG, "open anyway", helm.nowTo() > 0 ? "until " + Ui.hhmm(helm.nowTo()) : "", "time still comes out of the bank", 0, 0, () -> {
                    Config.passFocus(this, pkg, focus);
                    Unlock.launch(this, app);
                }));
            }
            return;
        }
        int cost = Config.missCost(this, pkg);
        String misses = cost > 0 ? " · each miss adds " + cost : "";
        if (Config.refreshDue(this, pkg)) {
            int need = Config.cards(this, pkg), done = saved("refresh");
            rest.add(tile(ways, Ui.BLUE_BRIGHT, "refresh", "+" + Config.allowance(this, pkg) + "m",
                    need + " cards right" + misses + (done > 0 ? " · " + done + " done" : ""), need, done, () -> quiz("refresh", null)));
            if (canRead()) {
                String last = Config.readPath(this);
                if (Config.readEnough(this) && last != null) {
                    rest.add(tile(ways, Ui.BLUE_BRIGHT, "check", "+" + Config.allowance(this, pkg) + "m",
                            Config.readQuestions(this, pkg) + " questions on " + (Config.steep(this, pkg) ? "what you read" : Notes.title(last)), 0, 0, () -> quiz("refresh", last)));
                } else {
                    View t = tile(ways, Ui.BLUE_BRIGHT, "read " + Ui.mins(Config.READ_TO_EARN_MS), "+" + Config.allowance(this, pkg) + "m",
                            "any note or remnote week below, then " + (Config.steep(this, pkg) ? "up to 5 questions on what you read" : Config.PAGE_QUESTIONS + " questions on it") + " · " + Ui.mins(Config.readThisWindow(this)) + " so far",
                            0, 0, () -> scroll.smoothScrollTo(0, below == null ? 0 : below.getTop()));
                    t.setBackground(ui.invert(Ui.BLUE_BRIGHT, Ui.BLUE_BRIGHT, true));
                    rest.add(t);
                }
            }
        } else {
            rest.add(info(ways, "refresh · used", "the next one opens at " + Config.nextWindowLabel()));
        }
        int boosts = Config.boostsLeft(this, pkg);
        if (boosts > 0) {
            int done = saved("boost");
            rest.add(tile(ways, Ui.PURPLE_BRIGHT, "boost", "+" + Config.boostMinutes(this) + "m",
                    Config.boostCards(this) + " cards right" + misses + " · " + boosts + " left today" + (done > 0 ? " · " + done + " done" : ""),
                    0, 0, () -> quiz("boost", null)));
        } else {
            rest.add(info(ways, "boosts · used", "back tomorrow"));
        }
        if (Config.helmBases(this).length > 0) {
            String on = helm != null && helm.nowLabel() != null ? " · on now: " + helm.nowLabel().split(" ")[0] : "";
            rest.add(info(ways, "tick a helm block", "refreshes every app this window" + on));
        }
        if (app != null && Config.linksOnly(this, app)) {
            rest.add(info(ways, "links from chats", "open " + Usage.label(this, app) + " for 10m each, free"));
        }
    }

    /** Right answers already saved for an earning quiz of this mode (0 if none or lapsed). */
    private int saved(String mode) {
        String[] v = getSharedPreferences("quiz_progress", MODE_PRIVATE).getString(pkg + "|" + mode, "").split(",");
        if (v.length != 4) return 0;
        try {
            return System.currentTimeMillis() >= Long.parseLong(v[3]) ? 0 : Integer.parseInt(v[0]);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** A way back in: "> name ....... gain", a detail line, optional progress dots; inverts on press. */
    private View tile(LinearLayout into, int color, String name, String gain, String detail, int dots, int lit, Runnable go) {
        LinearLayout t = ui.column();
        t.setPadding(ui.dp(14), ui.dp(13), ui.dp(14), ui.dp(13));
        LinearLayout top = ui.row();
        top.setGravity(Gravity.BOTTOM);
        top.addView(ui.text("> " + name, 14, color, false), new LinearLayout.LayoutParams(0, -2, 1));
        if (gain != null && !gain.isEmpty()) top.addView(ui.text(gain, gain.startsWith("+") ? 18 : 12, gain.startsWith("+") ? color : Ui.FG_DIM, gain.startsWith("+")));
        t.addView(top);
        TextView d = ui.text(detail, 11, Ui.FG_MID, false);
        d.setLineSpacing(0, 1.3f);
        d.setPadding(0, ui.dp(6), 0, 0);
        t.addView(d);
        DotCells cells = null;
        if (dots > 0) {
            cells = DotCells.bar(this, dots, lit, color).stretch(false).size(7, 5);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.topMargin = ui.dp(11);
            t.addView(cells, cp);
        }
        t.setBackground(ui.invert(color == Ui.FG ? Ui.GREY0 : color, color, false));
        t.setClickable(true);
        Ui.invertText(t);
        if (cells != null) cells.setDuplicateParentStateEnabled(false);
        t.setOnClickListener(v -> go.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = ui.dp(8);
        into.addView(t, lp);
        return t;
    }

    /** Something else that works, not a button: a dashed box with "# name" and a detail. */
    private View info(LinearLayout into, String name, String detail) {
        LinearLayout t = ui.column();
        t.setPadding(ui.dp(14), ui.dp(13), ui.dp(14), ui.dp(13));
        SpannableStringBuilder b = new SpannableStringBuilder("# ");
        b.setSpan(new ForegroundColorSpan(Ui.COMMENT), 0, 2, 0);
        b.append(name);
        TextView n = ui.text("", 14, Ui.FG_MID, false);
        n.setText(b);
        t.addView(n);
        TextView d = ui.text(detail, 11, Ui.FG_MID, false);
        d.setLineSpacing(0, 1.3f);
        d.setPadding(0, ui.dp(6), 0, 0);
        t.addView(d);
        GradientDrawable bg = new GradientDrawable();
        bg.setStroke(ui.dp(1), Ui.GREY0, ui.dp(4), ui.dp(3));
        t.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = ui.dp(8);
        into.addView(t, lp);
        return t;
    }

    /** "or wait for the 18:00 refresh" with a dot countdown, for an empty bank. */
    private View waitLine() {
        if (!"empty".equals(kind)) return null;
        LinearLayout r = ui.row();
        r.setPadding(0, ui.dp(14), 0, 0);
        r.addView(ui.text("or wait for the " + Config.nextWindowLabel() + " refresh", 11, Ui.FG_DIM, false), new LinearLayout.LayoutParams(0, -2, 1));
        DotView cd = new DotView(this, "", 2.4f, Ui.FG);
        r.addView(cd);
        Runnable tick = new Runnable() {
            @Override
            public void run() {
                long now = System.currentTimeMillis();
                long left = Math.max(0, Config.windowStart(now) + Config.WINDOW_HOURS * 3600_000L - now) / 1000;
                cd.setText(String.format(Locale.UK, "%d:%02d:%02d", left / 3600, left / 60 % 60, left % 60));
                if (cd.isAttachedToWindow()) cd.postDelayed(this, 1000);
            }
        };
        tick.run();
        cd.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { v.removeCallbacks(tick); v.post(tick); }
            @Override public void onViewDetachedFromWindow(View v) { v.removeCallbacks(tick); }
        });
        LinearLayout wrap = ui.column();
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, ui.dp(1));
        dp.topMargin = ui.dp(18);
        View rule = new View(this);
        rule.setBackground(dashed());
        wrap.addView(rule, dp);
        wrap.addView(r);
        return wrap;
    }

    private android.graphics.drawable.Drawable dashed() {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.LINE);
        g.setStroke(ui.dp(1), Ui.GREY0, ui.dp(3), ui.dp(3));
        return g;
    }

    private void quiz(String mode, String page) {
        Intent i = new Intent(this, QuizActivity.class).putExtra("pkg", pkg).putExtra("mode", mode).putExtra("app", app);
        if (page != null) i.putExtra("page", page);
        startActivity(i);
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
