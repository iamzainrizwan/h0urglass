package dev.zain.hourglass;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The app: three tabs (home, learn, settings) under a bottom bar of dot icons, with pages
 * pushed over them (an app's rules, stats, decks...) and back to pop. Tabs swap through a dot
 * dissolve; the first open of the day plays the boot. Extra "tab" opens on a given tab.
 */
public class MainActivity extends Activity {
    static final String[] TABS = {"home", "learn", "settings"};

    Ui ui;
    final ExecutorService bg = Executors.newSingleThreadExecutor();
    private FrameLayout stage;
    private Dissolve dissolve;
    private Boot boot;
    private final Page[] tabs = new Page[3];
    private final Deque<Page> stack = new ArrayDeque<>();
    private final List<NavButton> nav = new ArrayList<>();
    private int tab;
    /** Setup's steps (decks, notes, helm, links), opened as pages; they need activity results. */
    Steps steps;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        Config.seedDefaults(this);
        if (!Config.setupDone(this)) { startActivity(new Intent(this, SetupActivity.class)); finish(); return; }
        steps = new Steps(this, ui, this::refresh);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        LinearLayout column = ui.column();
        stage = new FrameLayout(this);
        column.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bar = navBar();
        column.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        root.addView(column, new FrameLayout.LayoutParams(-1, -1));

        tabs[0] = new HomeTab(this);
        tabs[1] = new LearnTab(this);
        tabs[2] = new SettingsTab(this);
        for (Page p : tabs) {
            p.view().setVisibility(View.GONE);
            stage.addView(p.view(), new FrameLayout.LayoutParams(-1, -1));
        }
        dissolve = new Dissolve(this);
        stage.addView(dissolve, new FrameLayout.LayoutParams(-1, -1));

        root.setOnApplyWindowInsetsListener((v, in) -> {
            int[] bars = Ui.bars(in, false);
            stage.setPadding(bars[0], bars[1], bars[2], 0);
            bar.setPadding(bars[0], 0, bars[2], bars[3]);
            if (boot != null) boot.setPadding(0, bars[1], 0, bars[3]);
            return Ui.consumed(in);
        });
        setContentView(root);

        tab = Math.max(0, java.util.Arrays.asList(TABS).indexOf(getIntent().getStringExtra("tab")));
        tabs[tab].view().setVisibility(View.VISIBLE);
        markNav();
        if (Config.firstOpenToday(this)) playBoot(root);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        int t = java.util.Arrays.asList(TABS).indexOf(i.getStringExtra("tab"));
        if (t >= 0) go(t, true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (steps != null) top().show(); // null: setup hasn't run, and this is closing
        CardSync.now(this); // pick up cards answered in Claude Code
        RemCards.refresh(this); // RemNote cards m3m0 put on helm
    }

    @Override
    protected void onPause() {
        if (steps != null) top().hide();
        super.onPause();
    }

    /** The page in view: the top pushed page, else the current tab. */
    Page top() {
        return stack.isEmpty() ? tabs[tab] : stack.peek();
    }

    /** Re-render what's in view (after a dialog or a step changes something). */
    void refresh() {
        top().render();
    }

    // ── tabs

    void go(int t, boolean instant) {
        if (dissolve.running()) return;
        if (t == tab && stack.isEmpty()) return;
        Runnable swap = () -> {
            while (!stack.isEmpty()) { Page p = stack.pop(); p.hide(); stage.removeView(p.view()); }
            tabs[tab].hide();
            tabs[tab].view().setVisibility(View.GONE);
            tab = t;
            tabs[tab].scroll.scrollTo(0, 0);
            tabs[tab].view().setVisibility(View.VISIBLE);
            markNav();
            tabs[tab].show();
        };
        if (instant) swap.run();
        else dissolve.run(swap);
    }

    private void markNav() {
        for (int i = 0; i < nav.size(); i++) nav.get(i).setOn(i == tab);
    }

    // ── pushed pages

    void push(Page p) {
        top().hide();
        View v = p.view();
        stage.addView(v, stage.indexOfChild(dissolve), new FrameLayout.LayoutParams(-1, -1));
        stack.push(p);
        p.show();
        v.setTranslationX(stage.getWidth() > 0 ? stage.getWidth() : getResources().getDisplayMetrics().widthPixels);
        v.animate().translationX(0).setDuration(380).setInterpolator(new DecelerateInterpolator(2.5f)).start();
    }

    void pop() {
        if (stack.isEmpty()) return;
        Page p = stack.pop();
        p.hide();
        View v = p.view();
        v.animate().translationX(stage.getWidth()).setDuration(260).setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> stage.removeView(v)).start();
        top().show();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (boot != null) { boot.finish(); return; }
        if (!stack.isEmpty()) { pop(); return; }
        if (tab != 0) { go(0, false); return; }
        super.onBackPressed();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == SettingsTab.IMPORT_BACKUP) {
            if (res == RESULT_OK && data != null && data.getData() != null) SettingsTab.importBackup(this, data.getData());
            return;
        }
        steps.onResult(req, res, data);
    }

    @Override
    protected void onDestroy() {
        bg.shutdownNow();
        super.onDestroy();
    }

    // ── boot

    private void playBoot(FrameLayout root) {
        boot = new Boot(this, ui, () -> boot = null);
        root.addView(boot, new FrameLayout.LayoutParams(-1, -1));
        bg.execute(() -> {
            List<Boot.Line> lines = new ArrayList<>();
            boolean on = GateService.instance != null, usage = Usage.hasAccess(this);
            lines.add(new Boot.Line("gate service", on ? "ok" : "off", on ? Ui.BLUE_BRIGHT : Ui.RED_BRIGHT));
            lines.add(new Boot.Line("usage access", usage ? "ok" : "off", usage ? Ui.BLUE_BRIGHT : Ui.RED_BRIGHT));
            int banks = 0;
            for (String id : Config.limited(this)) if (Config.SHORT.equals(id) || getPackageManager().getLaunchIntentForPackage(id) != null) banks++;
            lines.add(new Boot.Line("banks", banks + " loaded", Ui.FG));
            if (Config.helmBases(this).length > 0) {
                Helm.Status h = Helm.recent(this, 5 * 60_000L);
                String v = h == null ? "offline" : h.nowLabel() != null ? h.nowLabel().split(" ")[0] + " now" : "free";
                lines.add(new Boot.Line("helm", v, h == null ? Ui.RED_BRIGHT : Ui.FG));
            }
            lines.add(new Boot.Line("window", Config.windowLabel() + ", refresh " + Config.nextWindowLabel(), Ui.FG));
            runOnUiThread(() -> { if (boot != null) boot.play(lines); });
        });
    }

    // ── nav bar

    private LinearLayout navBar() {
        LinearLayout bar = ui.row();
        bar.setBackgroundColor(Ui.BG);
        View rule = new View(this);
        rule.setBackgroundColor(Ui.GREY0);
        LinearLayout wrap = ui.column();
        wrap.addView(rule, new LinearLayout.LayoutParams(-1, ui.dp(1)));
        LinearLayout row = ui.row();
        for (int i = 0; i < TABS.length; i++) {
            NavButton b = new NavButton(this, ui, TABS[i]);
            int t = i;
            b.setOnClickListener(v -> go(t, false));
            nav.add(b);
            row.addView(b, new LinearLayout.LayoutParams(0, ui.dp(58), 1));
        }
        wrap.addView(row);
        bar.addView(wrap, new LinearLayout.LayoutParams(-1, -2));
        return bar;
    }

    /** A dot-glyph icon over its label; the active tab gets [brackets] and red accent dots. */
    @android.annotation.SuppressLint("ViewConstructor") // built in code only
    static final class NavButton extends LinearLayout {
        private final Icon icon;
        private final TextView label;
        private final String name;

        NavButton(Context c, Ui ui, String name) {
            super(c);
            this.name = name;
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            icon = new Icon(c, name);
            addView(icon, new LayoutParams(ui.dp(21), ui.dp(21)));
            label = ui.text(" " + name + " ", 10.5f, Ui.FG_DIM, false);
            label.setPadding(0, ui.dp(6), 0, 0);
            addView(label, new LayoutParams(-2, -2)); // a vertical LinearLayout would stretch it full width
            setContentDescription(name);
        }

        void setOn(boolean on) {
            icon.on = on;
            icon.invalidate();
            if (on) {
                android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder("[" + name + "]");
                b.setSpan(new android.text.style.ForegroundColorSpan(Ui.RED), 0, 1, 0);
                b.setSpan(new android.text.style.ForegroundColorSpan(Ui.RED), b.length() - 1, b.length(), 0);
                label.setText(b);
                label.setTextColor(Ui.FG_BRIGHT);
            } else {
                label.setText(" " + name + " ");
                label.setTextColor(Ui.FG_DIM);
            }
        }
    }

    /** 7x7 dot glyphs: an hourglass (sand as accent), a book, three sliders (knobs as accent). */
    @android.annotation.SuppressLint("ViewConstructor") // built in code only
    static final class Icon extends View {
        private static final String[] HOME = {"1111111", "0100010", "0011100", "0001000", "0010100", "0111110", "1111111"};
        private static final String[] LEARN = {"0011111", "0010001", "1111101", "1000101", "1000101", "1000111", "1111100"};
        private static final String[] SETTINGS = {"0000000", "1101111", "0000000", "1111011", "0000000", "1011111", "0000000"};
        private static final int[][] HOME_KEY = {{2, 3}, {3, 3}, {4, 3}, {5, 2}, {5, 3}, {5, 4}};
        private static final int[][] SETTINGS_KEY = {{1, 2}, {3, 4}, {5, 1}}, NO_KEY = {};
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String name;
        boolean on;

        Icon(Context c, String name) {
            super(c);
            this.name = name;
        }

        @Override
        protected void onDraw(Canvas c) {
            String[] g = name.equals("home") ? HOME : name.equals("learn") ? LEARN : SETTINGS;
            float pitch = getWidth() / 7f, r = pitch * 0.37f;
            p.setColor(on ? Ui.FG_BRIGHT : Ui.FG_DIM);
            for (int row = 0; row < 7; row++)
                for (int col = 0; col < 7; col++)
                    if (g[row].charAt(col) == '1') c.drawCircle(col * pitch + pitch / 2, row * pitch + pitch / 2, r, p);
            int[][] key = name.equals("home") ? HOME_KEY : name.equals("settings") ? SETTINGS_KEY : NO_KEY;
            p.setColor(on ? Ui.RED : Ui.FG_DIM);
            float kr = name.equals("settings") ? pitch * 0.47f : r;
            for (int[] k : key) c.drawCircle(k[1] * pitch + pitch / 2, k[0] * pitch + pitch / 2, kr, p);
        }
    }

    // ── shared bits for pages

    /** Rows for missing permissions, red, each opening its settings screen. */
    void permissionRows(LinearLayout col) {
        if (GateService.instance == null) {
            LinearLayout b = ui.bigButton("enable in accessibility settings", Ui.RED_BRIGHT);
            b.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = ui.dp(14);
            col.addView(b, lp);
        }
        if (!Usage.hasAccess(this)) {
            LinearLayout b = ui.bigButton("allow usage access", Ui.RED_BRIGHT);
            b.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = ui.dp(14);
            col.addView(b, lp);
        }
    }
}
