package dev.zain.hourglass;

import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Home: the logo and whether the service is on, today's screen time (with the week's dots and
 * the four windows), helm's block now, a row per bank, then the 12-week heatmaps. Everything
 * else from the old dashboard lives under settings › stats.
 */
final class HomeTab extends Page {
    record Snapshot(List<Usage.Day> days, Helm.Status helm, List<Bank> banks) {}

    private Snapshot last;
    private boolean visible;
    private final android.os.Handler tick = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable refresher = new Runnable() {
        @Override
        public void run() {
            load();
            tick.postDelayed(this, 60_000);
        }
    };
    /** Each bank row's dot bar, for the sweeps (window change, helm tick). */
    final List<BankRow> rows = new ArrayList<>();

    record BankRow(Bank bank, View row, DotCells bar, TextView value, Bank.Pips pips, TextView sub) {}

    private final FrameLayout frame;
    private final DotGlass pullGlass;
    private boolean refreshing;

    HomeTab(MainActivity s) {
        super(s);
        frame = new FrameLayout(s);
        frame.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        pullGlass = new DotGlass(s, 3, Ui.RED);
        pullGlass.set(0, 0);
        pullGlass.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        gp.topMargin = ui.dp(14);
        frame.addView(pullGlass, gp);
        ((PullScroll) scroll).listener = new PullScroll.Listener() {
            @Override
            public void pulled(float px) {
                if (refreshing) return;
                col.setTranslationY(px);
                pullGlass.setVisibility(px > 0 ? View.VISIBLE : View.INVISIBLE);
                int grains = (int) Math.min(DotGlass.CAP, px / threshold() * DotGlass.CAP);
                pullGlass.set(grains, 0);
            }

            @Override
            public void released(float px) {
                if (refreshing) return;
                if (px < threshold()) { settle(); return; }
                refreshing = true;
                col.animate().translationY(threshold()).setDuration(150).start();
                pour();
                s.bg.execute(() -> {
                    List<Usage.Day> days = Usage.history(s, 84);
                    Helm.Status h = Helm.fetch(s);
                    List<Bank> banks = new ArrayList<>();
                    for (String id : Bank.ids(s)) banks.add(Bank.of(s, id));
                    Snapshot snap = new Snapshot(days, h, banks);
                    s.runOnUiThread(() -> {
                        last = snap;
                        // let the grains finish falling before the page comes back up
                        pullGlass.postDelayed(() -> { refreshing = false; settle(); render(); }, 600);
                    });
                });
            }
        };
    }

    /** Pull this far (content shift) to refresh; the glass is full at it. */
    private float threshold() {
        return ui.dp(84);
    }

    /** While loading: the sand keeps falling, refilled each time the top bulb runs out. */
    private void pour() {
        if (!refreshing) return;
        if (pullGlass.top() == 0) pullGlass.set(DotGlass.CAP, 0);
        pullGlass.drain(DotGlass.CAP, 40, this::pour);
    }

    private void settle() {
        col.animate().translationY(0).setDuration(220).withEndAction(() -> pullGlass.setVisibility(View.INVISIBLE)).start();
    }

    @Override
    android.widget.ScrollView makeScroll() {
        return new PullScroll(s);
    }

    @Override
    View view() {
        return frame;
    }

    /** A ScrollView that, at the top, turns a downward drag into a pull (reported in px of content shift). */
    static final class PullScroll extends android.widget.ScrollView {
        interface Listener {
            void pulled(float px);
            void released(float px);
        }

        Listener listener;
        private float downY, pull;
        private boolean pulling;
        private final int slop;

        PullScroll(android.content.Context c) {
            super(c);
            slop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
        }

        private boolean starts(android.view.MotionEvent e) {
            return listener != null && getScrollY() == 0 && e.getY() - downY > slop;
        }

        @Override
        public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) { downY = e.getY(); pulling = false; }
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE && !pulling && starts(e)) { pulling = true; return true; }
            return pulling || super.onInterceptTouchEvent(e);
        }

        @Override
        @android.annotation.SuppressLint("ClickableViewAccessibility") // a pull, not a click
        public boolean onTouchEvent(android.view.MotionEvent e) {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN -> { downY = e.getY(); pulling = false; }
                case android.view.MotionEvent.ACTION_MOVE -> {
                    if (!pulling && starts(e)) pulling = true;
                    if (pulling) {
                        pull = Math.max(0, (e.getY() - downY - slop) * 0.5f);
                        listener.pulled(pull);
                        return true;
                    }
                }
                case android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    if (pulling) {
                        pulling = false;
                        listener.released(pull);
                        pull = 0;
                        return true;
                    }
                }
                default -> {}
            }
            return super.onTouchEvent(e);
        }
    }

    @Override
    void show() {
        visible = true;
        render();
        tick.removeCallbacks(refresher);
        tick.post(refresher);
    }

    @Override
    void hide() {
        visible = false;
        tick.removeCallbacks(refresher);
    }

    void load() {
        s.bg.execute(() -> {
            List<Usage.Day> days = Usage.history(s, 84);
            Helm.Status h = Helm.fetch(s);
            List<Bank> banks = new ArrayList<>();
            for (String id : Bank.ids(s)) banks.add(Bank.of(s, id));
            Snapshot snap = new Snapshot(days, h, banks);
            s.runOnUiThread(() -> { last = snap; if (visible) render(); });
        });
    }

    @Override
    void render() {
        int y = scroll.getScrollY();
        col.removeAllViews();
        rows.clear();
        header();
        if (last == null) {
            TextView t = ui.text("loading…", 12, Ui.FG_DIM, false);
            t.setPadding(0, ui.dp(24), 0, 0);
            col.addView(t);
            return;
        }
        screenTime(last.days());
        helm(last.helm());
        banks(last.banks());
        caps(last.days().get(0));
        heatmaps(last.days());
        scroll.post(() -> scroll.scrollTo(0, y));
        sweepIfNewWindow();
    }

    // ── header

    private void header() {
        LinearLayout top = ui.row();
        top.setPadding(0, ui.dp(8), 0, 0);
        DotView logo = new DotView(s, "H0URGLASS", 3.1f, Ui.FG_BRIGHT);
        logo.charColor(1, Ui.RED);
        top.addView(logo, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(status());
        col.addView(top);
        String date = new SimpleDateFormat("EEE dd MMM", Locale.UK).format(new Date()).toLowerCase(Locale.UK);
        TextView d = ui.text(date + " · " + Config.windowLabel() + " window", 11, Ui.FG_DIM, false);
        d.setPadding(0, ui.dp(8), 0, 0);
        col.addView(d);
        s.permissionRows(col);
    }

    /** "● on" in a box, the dot pulsing; red "off" when the service isn't running. */
    private View status() {
        boolean on = GateService.instance != null;
        LinearLayout box = ui.row();
        GradientDrawable b = new GradientDrawable();
        b.setStroke(ui.dp(1), Ui.GREY0);
        box.setBackground(b);
        box.setPadding(ui.dp(9), ui.dp(4), ui.dp(9), ui.dp(4));
        View dot = new View(s);
        GradientDrawable c = new GradientDrawable();
        c.setShape(GradientDrawable.OVAL);
        c.setColor(on ? Ui.RED : Ui.COMMENT);
        dot.setBackground(c);
        box.addView(dot, new LinearLayout.LayoutParams(ui.dp(6), ui.dp(6)));
        if (on) {
            android.animation.ObjectAnimator pulse = android.animation.ObjectAnimator.ofFloat(dot, "alpha", 1f, 0.55f, 1f);
            pulse.setDuration(2400);
            pulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            pulse.start();
        }
        TextView t = ui.text(on ? "on" : "off", 11, on ? Ui.FG : Ui.RED_BRIGHT, false);
        t.setPadding(ui.dp(7), 0, 0, 0);
        box.addView(t);
        return box;
    }

    // ── screen time

    private void screenTime(List<Usage.Day> days) {
        Usage.Day today = days.get(0);
        Ui.Pane p = ui.pane(col, "screen time today", today.pickups() + " pickups");
        LinearLayout row = ui.row();
        row.setGravity(Gravity.BOTTOM);
        LinearLayout left = ui.column();
        String total = Ui.mins(today.total()).toUpperCase(Locale.UK);
        DotView big = new DotView(s, total, 7, Ui.FG_BRIGHT);
        for (int i = 0; i < total.length(); i++) if (Character.isLetter(total.charAt(i))) big.charColor(i, Ui.FG_MID);
        left.addView(big);
        long avg = 0;
        int known = 0;
        for (int i = 1; i <= 7 && i < days.size(); i++) if (days.get(i).known()) { avg += days.get(i).total(); known++; }
        if (known > 0) {
            avg /= known;
            // today is still going, so show the average plainly; red once today has passed it
            SpannableStringBuilder sb = new SpannableStringBuilder("7 day average ");
            int at = sb.length();
            sb.append(Ui.mins(avg));
            sb.setSpan(new ForegroundColorSpan(today.total() > avg ? Ui.RED_BRIGHT : Ui.FG_BRIGHT), at, sb.length(), 0);
            TextView sub = ui.text("", 11, Ui.FG_MID, false);
            sub.setText(sb);
            sub.setPadding(0, ui.dp(12), 0, 0);
            left.addView(sub);
        }
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(spark(days));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = ui.dp(4);
        p.body().addView(row, rp);
        p.body().addView(windows());
        LinearLayout sub = ui.row();
        sub.setPadding(0, ui.dp(12), 0, 0);
        SpannableStringBuilder next = new SpannableStringBuilder("next refresh ");
        int at = next.length();
        next.append(Config.nextWindowLabel());
        next.setSpan(new ForegroundColorSpan(Ui.FG_BRIGHT), at, next.length(), 0);
        TextView n = ui.text("", 11, Ui.FG_MID, false);
        n.setText(next);
        sub.addView(n, new LinearLayout.LayoutParams(0, -2, 1));
        long now = System.currentTimeMillis();
        long to = Config.windowStart(now) + Config.WINDOW_HOURS * 3600_000L - now;
        sub.addView(ui.text("in " + Ui.mins(to), 11, Ui.FG_MID, false));
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, ui.dp(1));
        dp.topMargin = ui.dp(14);
        p.body().addView(dashed(), dp);
        p.body().addView(sub);
    }

    /** A dashed hairline. */
    private View dashed() {
        View v = new View(s) {
            final android.graphics.Paint pt = new android.graphics.Paint();
            @Override
            protected void onDraw(android.graphics.Canvas c) {
                pt.setColor(Ui.GREY0);
                float d = getResources().getDisplayMetrics().density;
                for (float x = 0; x < getWidth(); x += 6 * d) c.drawRect(x, 0, x + 3 * d, getHeight(), pt);
            }
        };
        return v;
    }

    /** The last 7 days as dot columns, today brightest, a day letter under each. */
    private View spark(List<Usage.Day> days) {
        LinearLayout r = ui.row();
        r.setGravity(Gravity.BOTTOM);
        long max = 1;
        for (int i = 0; i < 7 && i < days.size(); i++) max = Math.max(max, days.get(i).total());
        for (int i = 6; i >= 0; i--) {
            Usage.Day d = i < days.size() ? days.get(i) : null;
            int n = d == null || !d.known() || d.total() == 0 ? 0 : Math.max(1, Math.round(10f * d.total() / max));
            LinearLayout c = ui.column();
            c.setGravity(Gravity.CENTER_HORIZONTAL);
            DotCells dots = DotCells.grid(s, 1, 10, 5, 2);
            for (int k = 0; k < n; k++) dots.set(0, 9 - k, i == 0 ? Ui.RED_BRIGHT : Ui.CRIMSON_DARK);
            c.addView(dots);
            String letter = new SimpleDateFormat("EEEEE", Locale.UK).format(new Date(Usage.dayStart(i))).toLowerCase(Locale.UK);
            TextView l = ui.text(letter, 8.5f, i == 0 ? Ui.FG_MID : Ui.COMMENT, false);
            l.setPadding(0, ui.dp(4), 0, 0);
            c.addView(l);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            if (i < 6) lp.leftMargin = ui.dp(4);
            r.addView(c, lp);
        }
        return r;
    }

    /** Four segments of ten dots, one per 6h window: gone, so far (a blinking head on now), to come. */
    private View windows() {
        LinearLayout r = ui.row();
        r.setGravity(Gravity.TOP);
        int cur = Config.window();
        long now = System.currentTimeMillis();
        float through = (now - Config.windowStart(now)) / (Config.WINDOW_HOURS * 3600_000f);
        for (int w = 0; w < Config.WINDOWS; w++) {
            LinearLayout seg = ui.column();
            DotCells cells = DotCells.grid(s, 10, 1, 5, 2).stretch(true);
            int head = Math.min(9, (int) (through * 10));
            for (int k = 0; k < 10; k++) {
                int color = w < cur ? 0xff3a1414 : w == cur ? (k < head ? Ui.RED : Ui.SELECTION) : Ui.SELECTION;
                cells.set(k, 0, color);
            }
            if (w == cur) cells.blink(head, Ui.FG_BRIGHT);
            seg.addView(cells, new LinearLayout.LayoutParams(-1, -2));
            TextView l = ui.text(Ui.hhmm(w * Config.WINDOW_HOURS * 60), 9, w == cur ? Ui.FG : Ui.COMMENT, false);
            l.setPadding(0, ui.dp(7), 0, 0);
            seg.addView(l);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (w > 0) lp.leftMargin = ui.dp(10);
            r.addView(seg, lp);
        }
        r.setPadding(0, ui.dp(20), 0, 0);
        return r;
    }

    // ── helm

    TextView helmToast;

    private void helm(Helm.Status h) {
        if (Config.helmBases(s).length == 0) return;
        if (h == null) { // nothing to show: one ruled line, not an empty box
            TextView right = ui.section(col, "helm");
            right.setText(Helm.beforeCutoff() ? "nothing before 05:00" : "unreachable");
            ((View) right.getParent()).setPadding(0, ui.dp(24), 0, 0);
            return;
        }
        Ui.Pane p = ui.pane(col, "helm · now", null);
        if (h.behind() > 0) Ui.setRight(p, h.behind() + " behind", Ui.RED_BRIGHT);
        int nowMin = Config.minutesOfDay(System.currentTimeMillis());
        FrameLayout f = new FrameLayout(s);
        LinearLayout body = ui.column();
        if (h.nowLabel() != null) {
            TextView t = ui.text(h.nowLabel(), 13, Ui.FG_BRIGHT, false);
            t.setLineSpacing(0, 1.3f);
            t.setPadding(0, 0, ui.dp(44), 0);
            body.addView(t);
            LinearLayout m = ui.row();
            m.setPadding(0, ui.dp(10), 0, 0);
            m.addView(ui.text(Ui.hhmm(h.nowFrom()), 11, Ui.FG_DIM, false));
            float done = (float) (nowMin - h.nowFrom()) / Math.max(1, h.nowTo() - h.nowFrom());
            DotCells cells = DotCells.bar(s, 22, Math.round(22 * Math.max(0, Math.min(1, done))), Ui.RED);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
            cp.leftMargin = ui.dp(10);
            cp.rightMargin = ui.dp(10);
            m.addView(cells, cp);
            m.addView(ui.text(Ui.hhmm(h.nowTo()), 11, Ui.FG_DIM, false));
            body.addView(m);
        } else {
            TextView t = ui.text(h.nextLabel() == null ? "free · nothing else today" : "free · next " + h.nextLabel() + " at " + Ui.hhmm(h.nextFrom()), 13, Ui.FG_MID, false);
            t.setLineSpacing(0, 1.3f);
            body.addView(t);
        }
        helmToast = ui.text("", 11, Ui.BLUE_BRIGHT, false);
        helmToast.setPadding(0, ui.dp(10), 0, 0);
        helmToast.setVisibility(View.GONE);
        body.addView(helmToast);
        f.addView(body, new FrameLayout.LayoutParams(-1, -2));
        View tick = helmTick(h);
        if (tick != null) f.addView(tick, new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.TOP));
        p.body().addView(f);
    }

    /** The [ ] that ticks helm's block now; null when there's no block to tick. */
    View helmTick(Helm.Status h) {
        if (h.nowId() < 0) return null;
        boolean done = h.done().contains(h.nowId());
        TextView t = ui.text(done ? "[x]" : "[ ]", 13, done ? Ui.BLUE_BRIGHT : Ui.FG_MID, false);
        t.setPadding(ui.dp(4), ui.dp(2), ui.dp(4), ui.dp(2));
        if (done) return t;
        t.setTextColor(Ui.pressText(Ui.FG_MID));
        t.setBackground(ui.invert(0, Ui.FG, false));
        t.setOnClickListener(v -> tickHelm(t, h.nowId()));
        return t;
    }

    private boolean ticking;

    /**
     * Tick helm's block from here: [x] at once, then (once helm says yes) the window is paid
     * like a tick seen in /plan, a line types out, and every bank that was due fills with a sweep.
     * If helm can't be reached it goes back to [ ] and says so.
     */
    private void tickHelm(TextView box, int id) {
        if (ticking) return;
        ticking = true;
        box.setText("[x]");
        box.setTextColor(Ui.BLUE_BRIGHT);
        box.setClickable(false);
        List<BankRow> due = new ArrayList<>();
        for (BankRow r : rows) if (r.bank().due()) due.add(r);
        s.bg.execute(() -> {
            boolean ok = Helm.tick(s, id);
            List<Bank> after = new ArrayList<>();
            if (ok) {
                Config.sawTick(s, id);
                Config.refreshAll(s, "ticked #" + id + " in h0urglass"); // its banner posts to the main thread itself
                for (BankRow r : due) after.add(Bank.of(s, r.bank().id()));
            }
            s.runOnUiThread(() -> {
                ticking = false;
                if (!ok) {
                    box.setText("[ ]");
                    box.setTextColor(Ui.pressText(Ui.FG_MID));
                    box.setClickable(true);
                    if (helmToast != null) { helmToast.setVisibility(View.VISIBLE); helmToast.setTextColor(Ui.RED_BRIGHT); helmToast.setText("helm unreachable"); }
                    return;
                }
                if (helmToast != null) {
                    helmToast.setVisibility(View.VISIBLE);
                    helmToast.setTextColor(Ui.BLUE_BRIGHT);
                    Ui.type(helmToast, "ticked · every app refreshed this window", 70, null);
                }
                refill(due, after, 0);
                Widgets.updateAll(s);
            });
        });
    }

    /** Fill each newly refreshed bank in turn, blue while it fills, then back to red. */
    private void refill(List<BankRow> rowsDue, List<Bank> after, int i) {
        if (i >= rowsDue.size() || i >= after.size()) { load(); return; }
        BankRow r = rowsDue.get(i);
        Bank b = after.get(i);
        r.pips().set(Config.window(), 'r');
        r.sub().setText(Config.SHORT.equals(b.id()) ? r.sub().getText() : "");
        r.bar().colors(Ui.BLUE_BRIGHT, Ui.SELECTION);
        r.row().setBackgroundColor(0x335a9fd4);
        r.row().animate().setDuration(1400).withEndAction(() -> r.row().setBackgroundColor(0)).start();
        int target = Math.round(r.bar().count() * b.fraction());
        int from = r.bar().lit();
        r.bar().fillTo(target, 22, () -> {
            r.value().setText(valueText(b, b.leftMin()));
            r.bar().postDelayed(() -> { r.bar().colors(Ui.RED, Ui.SELECTION); refill(rowsDue, after, i + 1); }, 300);
        });
        // count the minutes up alongside the dots
        int steps = Math.max(1, target - from);
        for (int k = 1; k <= steps; k++) {
            int n = k;
            r.value().postDelayed(() -> r.value().setText(valueText(b, Math.round(b.leftMin() * (float) n / steps))), k * 22L);
        }
    }

    // ── banks

    private void banks(List<Bank> banks) {
        TextView right = ui.section(col, "banks");
        right.setText("empty at midnight");
        if (banks.isEmpty()) {
            TextView t = ui.text("nothing limited yet: settings › apps", 12, Ui.FG_DIM, false);
            t.setPadding(0, ui.dp(4), 0, 0);
            col.addView(t);
            return;
        }
        for (int i = 0; i < banks.size(); i++) col.addView(bankRow(banks.get(i), i));
    }

    private View bankRow(Bank b, int i) {
        LinearLayout r = ui.column();
        r.setPadding(0, ui.dp(11), 0, ui.dp(12));
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed}, new android.graphics.drawable.ColorDrawable(Ui.SURFACE));
        r.setBackground(bg);

        LinearLayout l1 = ui.row();
        l1.setGravity(Gravity.BOTTOM);
        TextView ix = ui.text(String.format(Locale.UK, "%02d", i + 1), 11, Ui.COMMENT, false);
        l1.addView(ix, new LinearLayout.LayoutParams(ui.dp(26), -2));
        TextView name = ui.text(b.label(), 13.5f, Ui.FG, false);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        l1.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        if (b.steep()) {
            TextView tag = ui.text("steep", 9.5f, Ui.RED_BRIGHT, false);
            GradientDrawable tb = new GradientDrawable();
            tb.setStroke(ui.dp(1), 0xff3a1414);
            tag.setBackground(tb);
            tag.setPadding(ui.dp(5), ui.dp(1), ui.dp(5), ui.dp(1));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
            tp.rightMargin = ui.dp(8);
            l1.addView(tag, tp);
        }
        TextView value = ui.text("", 13.5f, Ui.FG_BRIGHT, true);
        value.setText(valueText(b, b.leftMin()));
        l1.addView(value);
        if (b.leftMs() == 0) {
            TextView earn = ui.text("earn", 11, Ui.BLUE_BRIGHT, false);
            GradientDrawable eb = new GradientDrawable();
            eb.setStroke(ui.dp(1), Ui.BLUE_BRIGHT);
            earn.setBackground(eb);
            earn.setPadding(ui.dp(6), ui.dp(1), ui.dp(6), ui.dp(1));
            LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-2, -2);
            ep.leftMargin = ui.dp(8);
            l1.addView(earn, ep);
        }
        r.addView(l1);

        boolean low = b.fraction() < 0.25f && b.leftMs() > 0;
        DotCells bar = DotCells.bar(s, 36, Math.round(36 * b.fraction()), low ? Ui.RED_BRIGHT : Ui.RED).glow(low);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.leftMargin = ui.dp(26);
        bp.topMargin = ui.dp(9);
        r.addView(bar, bp);

        LinearLayout l3 = ui.row();
        Bank.Pips pips = new Bank.Pips(s);
        pips.set(b.pips());
        l3.addView(pips);
        TextView boosts = ui.text("", 10, Ui.PURPLE_BRIGHT, false);
        boosts.setText(boosts(b));
        boosts.setLetterSpacing(0.15f);
        LinearLayout.LayoutParams xp = new LinearLayout.LayoutParams(-2, -2);
        xp.leftMargin = ui.dp(12);
        l3.addView(boosts, xp);
        TextView sub = ui.text(Config.SHORT.equals(b.id()) ? "tiktok · reels · shorts" : b.due() ? "refresh due" : "", 10, Ui.FG_DIM, false);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
        sp.leftMargin = ui.dp(12);
        l3.addView(sub, sp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.leftMargin = ui.dp(26);
        lp.topMargin = ui.dp(8);
        r.addView(l3, lp);

        r.setOnClickListener(v -> s.push(new AppPage(s, b.id())));
        LinearLayout wrap = ui.column();
        wrap.addView(r);
        wrap.addView(dashed(), new LinearLayout.LayoutParams(-1, ui.dp(1)));
        rows.add(new BankRow(b, r, bar, value, pips, sub));
        return wrap;
    }

    /** "14m /20m", or a red "0m" when it's empty. */
    static CharSequence valueText(Bank b, int leftMin) {
        SpannableStringBuilder v = new SpannableStringBuilder(leftMin + "m");
        if (leftMin <= 0) {
            v.setSpan(new ForegroundColorSpan(Ui.RED_BRIGHT), 0, v.length(), 0);
            return v;
        }
        int at = v.length();
        v.append(" /").append(String.valueOf(b.allow())).append("m");
        v.setSpan(new ForegroundColorSpan(Ui.FG_DIM), at, v.length(), 0);
        v.setSpan(new android.text.style.RelativeSizeSpan(0.75f), at, v.length(), 0);
        v.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.NORMAL), at, v.length(), 0);
        return v;
    }

    /** ◆ per boost a day, the used ones dim. */
    static CharSequence boosts(Bank b) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (int k = 0; k < b.boostsDay(); k++) {
            int at = sb.length();
            sb.append("◆");
            if (k >= b.boostsLeft()) sb.setSpan(new ForegroundColorSpan(Ui.COMMENT), at, sb.length(), 0);
        }
        return sb;
    }

    // ── category caps

    private void caps(Usage.Day today) {
        var cats = Config.limitedCategories(s);
        if (cats.isEmpty()) return;
        TextView right = ui.section(col, "caps");
        right.setText("a day, combined");
        for (String c : cats) {
            long used = Budget.categoryUsed(s, c, today), lim = Config.categoryLimit(s, c) * 60_000L;
            LinearLayout r = ui.column();
            r.setPadding(0, ui.dp(8), 0, ui.dp(8));
            LinearLayout l = ui.row();
            l.addView(ui.text(c, 13, Ui.FG, false), new LinearLayout.LayoutParams(0, -2, 1));
            l.addView(ui.text(Ui.mins(used) + " / " + Ui.mins(lim), 11, used >= lim ? Ui.RED_BRIGHT : Ui.FG_MID, false));
            r.addView(l);
            DotCells bar = DotCells.bar(s, 36, Math.round(36f * Math.min(1, (float) used / lim)), used >= lim ? Ui.RED_BRIGHT : Ui.RED);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
            bp.topMargin = ui.dp(8);
            r.addView(bar, bp);
            col.addView(r);
        }
    }

    // ── heatmaps

    static final int[] REDS = {0xff3a1414, 0xff6b0a1a, 0xff8b0000, Ui.RED, Ui.RED_BRIGHT};
    static final int[] PURPLES = {0xff35285a, 0xff4f3c8c, 0xff6a50c0, 0xff8a66f0, Ui.PURPLE_BRIGHT};

    /** Screen time and cards answered side by side: 12 Monday-first weeks of square cells each. */
    private void heatmaps(List<Usage.Day> days) {
        Ui.Pane p = ui.pane(col, "12 weeks", null);
        int dow = (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) + 5) % 7; // mon=0
        int todayIdx = 11 * 7 + dow;
        long lo = Long.MAX_VALUE, hi = 0;
        for (Usage.Day d : days) if (d.known() && d.total() > 0) { lo = Math.min(lo, d.total()); hi = Math.max(hi, d.total()); }
        if (lo == Long.MAX_VALUE) lo = 0;
        long flo = lo, fhi = hi;
        LinearLayout row = ui.row();
        row.addView(heatColumn("screen time", REDS, heat(todayIdx, ago -> {
            if (ago >= days.size() || !days.get(ago).known()) return Ui.SELECTION;
            long v = days.get(ago).total();
            return v == 0 ? Ui.SELECTION : REDS[(int) Math.min(4, 5 * (v - flo) / Math.max(1, fhi - flo + 1))];
        })), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, -2, 1);
        rp.leftMargin = ui.dp(18);
        row.addView(heatColumn("cards", PURPLES, heat(todayIdx, ago -> {
            int n = Config.practiceOn(s, Usage.iso(Usage.dayStart(ago)));
            return n == 0 ? Ui.SELECTION : PURPLES[n < 5 ? 0 : n < 10 ? 1 : n < 20 ? 2 : n < 30 ? 3 : 4];
        })), rp);
        p.body().addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    /** A heatmap with its name and a five-shade key above it. */
    private View heatColumn(String name, int[] shades, DotCells grid) {
        LinearLayout c = ui.column();
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(ui.text(name, 10, Ui.FG_DIM, false), new LinearLayout.LayoutParams(0, -2, 1));
        DotCells key = DotCells.grid(s, shades.length, 1, 5, 2).square(true);
        for (int i = 0; i < shades.length; i++) key.set(i, 0, shades[i]);
        head.addView(key);
        c.addView(head);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, -2);
        gp.topMargin = ui.dp(10);
        c.addView(grid, gp);
        return c;
    }

    private interface Shade { int of(int daysAgo); }

    /** 12 Monday-first week columns of 7 squares; days to come are left out, today outlined. */
    private DotCells heat(int todayIdx, Shade shade) {
        DotCells g = DotCells.grid(s, 12, 7, 9, 2).square(true).fit(true);
        for (int w = 0; w < 12; w++)
            for (int d = 0; d < 7; d++) {
                int ago = todayIdx - (w * 7 + d);
                g.set(w, d, ago < 0 ? 0 : shade.of(ago));
            }
        g.ring(dowIndex(todayIdx), Ui.FG_BRIGHT);
        return g;
    }

    /** DotCells indexes row-major (day rows, week columns): today's cell. */
    private static int dowIndex(int todayIdx) {
        return (todayIdx % 7) * 12 + todayIdx / 7;
    }

    // ── window change: the first look in a new window sweeps each refreshed bank up from empty

    private void sweepIfNewWindow() {
        String prev = Config.swapHomeWindow(s);
        if (prev.isEmpty() || prev.equals(Config.windowKey())) return;
        sweep(rows, 0);
    }

    /** Empty every bank refreshed this window, then fill them back one after another. */
    void sweep(List<BankRow> list, int unused) {
        List<BankRow> fresh = new ArrayList<>();
        for (BankRow r : list) if (r.bank().pips()[Config.window()] == 'r') fresh.add(r);
        for (BankRow r : fresh) r.bar().setLit(0);
        sweepFrom(fresh, 0);
    }

    private void sweepFrom(List<BankRow> l, int i) {
        if (i >= l.size()) return;
        BankRow r = l.get(i);
        r.bar().fillTo(Math.round(r.bar().count() * r.bank().fraction()), 22, () -> sweepFrom(l, i + 1));
    }
}
