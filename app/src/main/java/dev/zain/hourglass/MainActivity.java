package dev.zain.hourglass;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Dashboard: today, 7 and 30 days, limits, apps, categories, downtime, history, settings. */
public class MainActivity extends Activity {
    private Ui ui;
    private LinearLayout col;
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Handler tick = new Handler(Looper.getMainLooper());
    private final Runnable refresher = new Runnable() {
        @Override
        public void run() {
            load();
            tick.postDelayed(this, 60_000);
        }
    };
    private boolean showAllApps, showDebug;

    private record Snapshot(List<Usage.Day> days, Helm.Status helm, List<History.Event> events) {}

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        Config.seedDefaults(this);
        if (!Config.setupDone(this)) { startActivity(new Intent(this, SetupActivity.class)); finish(); return; }
        col = ui.column();
        setContentView(ui.page(col));
    }

    @Override
    protected void onResume() {
        super.onResume();
        tick.post(refresher);
    }

    @Override
    protected void onPause() {
        tick.removeCallbacks(refresher);
        super.onPause();
    }

    private void load() {
        bg.execute(() -> {
            Snapshot s = new Snapshot(Usage.history(this, 84), Helm.fetch(this), History.all(this));
            runOnUiThread(() -> render(s));
        });
    }

    private Snapshot last;

    private void rerender() {
        if (last != null) render(last);
        load();
    }

    private void render(Snapshot s) {
        last = s;
        col.removeAllViews();
        header();
        if (s.helm() != null && (s.helm().now() != null || s.helm().next() != null)) helm(s.helm());
        Usage.Day today = s.days().get(0);
        today(today);
        week(s.days());
        month(s.days().subList(0, 30));
        heatmap(s.days());
        limits(today);
        apps(today, s.days());
        categories(today);
        downtime();
        overrides();
        history(s.events());
        settings();
        debug();
    }

    // ── sections

    private void header() {
        LinearLayout head = ui.row();
        head.addView(ui.prompt("h0urglass", 22), new LinearLayout.LayoutParams(0, -2, 1));
        boolean on = GateService.instance != null;
        head.addView(ui.text("●", 12, on ? Ui.RED : Ui.COMMENT, false));
        TextView st = ui.text(on ? "on" : "off", 13, on ? Ui.FG : Ui.RED_BRIGHT, false);
        st.setPadding(ui.dp(6), 0, 0, 0);
        head.addView(st);
        col.addView(head);
        TextView tag = ui.text("screen time · limits · downtime", 11, Ui.FG_DIM, false);
        tag.setPadding(0, ui.dp(6), 0, 0);
        col.addView(tag);
        TextView learn = ui.button("learn instead  ›", Ui.BLUE_BRIGHT);
        learn.setOnClickListener(v -> startActivity(new Intent(this, LearnActivity.class)));
        ui.addButton(col, learn);

        if (!on) {
            TextView b = ui.button("enable in accessibility settings  ›", Ui.RED_BRIGHT);
            b.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
            ui.addButton(col, b);
        }
        if (!Usage.hasAccess(this)) {
            TextView b = ui.button("allow usage access  ›", Ui.RED_BRIGHT);
            b.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
            ui.addButton(col, b);
        }
    }

    private void helm(Helm.Status h) {
        TextView right = ui.section(col, "helm");
        if (h.behind() > 0) {
            right.setText(h.behind() + " behind");
            right.setTextColor(Ui.RED_BRIGHT);
        }
        if (h.now() != null) line("now", h.now(), Ui.FG_BRIGHT);
        if (h.next() != null) line("next", h.next(), Ui.FG_MID);
    }

    private void line(String label, String value, int color) {
        LinearLayout r = ui.row();
        r.setGravity(Gravity.TOP);
        r.setPadding(0, ui.dp(3), 0, ui.dp(3));
        r.addView(ui.text(label, 12, Ui.FG_DIM, false), new LinearLayout.LayoutParams(ui.dp(48), -2));
        TextView v = ui.text(value.replace(" · ", "\n"), 12, color, false);
        v.setLineSpacing(0, 1.2f);
        r.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(r);
    }

    private void today(Usage.Day d) {
        ui.section(col, "today");
        col.addView(ui.text(Ui.mins(d.total()), 48, Ui.FG_BRIGHT, true));
        List<String> bits = new ArrayList<>();
        bits.add(d.pickups() + " pickups");
        String first = d.topFirst();
        if (first != null) bits.add("first: " + Usage.label(this, first));
        String sess = GateService.activeSession();
        if (sess != null) bits.add(Usage.label(this, sess) + " link " + Ui.mins(GateService.sessionRemainingMs(sess)) + " left");
        TextView sub = ui.text(String.join("  ·  ", bits), 12, Ui.FG_MID, false);
        sub.setPadding(0, ui.dp(8), 0, 0);
        col.addView(sub);
    }

    private void week(List<Usage.Day> days) {
        ui.section(col, "last 7 days");
        long max = 1;
        for (int i = 0; i < 7; i++) max = Math.max(max, days.get(i).total());
        SimpleDateFormat fmt = new SimpleDateFormat("EEE d", Locale.UK);
        for (int i = 0; i < 7; i++) {
            Usage.Day d = days.get(i);
            String label = i == 0 ? "today" : fmt.format(new Date(Usage.dayStart(i))).toLowerCase(Locale.UK);
            col.addView(ui.barRow(label, 64, (float) d.total() / max, i == 0 ? Ui.RED_BRIGHT : Ui.RED,
                    d.known() ? Ui.mins(d.total()) : "–", null, i == 0));
        }
    }

    /** 12 weeks, Monday-first columns: screen time in reds, and cards answered in purples below. */
    private void heatmap(List<Usage.Day> days) {
        TextView right = ui.section(col, "12 weeks");
        right.setText("less ▪ more");
        java.util.Calendar cal = java.util.Calendar.getInstance();
        int dow = (cal.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7; // mon=0 .. sun=6
        int weeks = 12, todayIdx = (weeks - 1) * 7 + dow;          // today's cell, counting from the first monday
        int[] reds = {0xff3a1414, 0xff6b0a1a, 0xff8b0000, Ui.RED, Ui.RED_BRIGHT};
        long[] lo = {Long.MAX_VALUE}, hi = {0};
        for (Usage.Day d : days) if (d.known() && d.total() > 0) { lo[0] = Math.min(lo[0], d.total()); hi[0] = Math.max(hi[0], d.total()); }
        if (lo[0] == Long.MAX_VALUE) lo[0] = 0;
        int[] purples = {0xff2a2240, 0xff3d2d66, 0xff5b44a0, 0xff7c4dff, Ui.PURPLE_BRIGHT};
        col.addView(grid(weeks, todayIdx, i -> {
            if (i >= days.size() || !days.get(i).known()) return Ui.SELECTION;
            // five shades across your own range, so 8h and 14h days look different
            long v = days.get(i).total();
            return v == 0 ? Ui.SELECTION : reds[(int) Math.min(4, 5 * (v - lo[0]) / Math.max(1, hi[0] - lo[0] + 1))];
        }));
        TextView lbl = ui.text("cards answered", 10, Ui.FG_DIM, false);
        lbl.setPadding(0, ui.dp(12), 0, ui.dp(6));
        col.addView(lbl);
        col.addView(grid(weeks, todayIdx, i -> {
            int n = Config.practiceOn(this, Usage.iso(Usage.dayStart(i)));
            return n == 0 ? Ui.SELECTION : purples[Math.min(4, n / 5)];
        }));
    }

    private interface Shade { int of(int daysAgo); }

    private LinearLayout grid(int weeks, int todayIdx, Shade shade) {
        LinearLayout cols = ui.row();
        cols.setGravity(Gravity.TOP);
        int cell = ui.dp(15), gap = ui.dp(3);
        for (int w = 0; w < weeks; w++) {
            LinearLayout c = ui.column();
            for (int d = 0; d < 7; d++) {
                int idx = w * 7 + d, ago = todayIdx - idx;
                View sq = new View(this);
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setCornerRadius(ui.dp(3));
                bg.setColor(ago < 0 ? Ui.BG : shade.of(ago));
                if (ago == 0) bg.setStroke(ui.dp(1), Ui.FG_MID); // today
                sq.setBackground(bg);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(cell, cell);
                p.bottomMargin = gap;
                c.addView(sq, p);
            }
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.rightMargin = gap;
            cols.addView(c, cp);
        }
        return cols;
    }

    private void month(List<Usage.Day> days) {
        TextView right = ui.section(col, "last 30 days");
        long max = 1, sum = 0;
        int known = 0;
        for (Usage.Day d : days) {
            max = Math.max(max, d.total());
            if (d.known()) { sum += d.total(); known++; }
        }
        right.setText(known > 0 ? "avg " + Ui.mins(sum / known) : "");
        LinearLayout chart = ui.row();
        chart.setGravity(Gravity.BOTTOM);
        int h = ui.dp(72);
        for (int i = days.size() - 1; i >= 0; i--) {
            Usage.Day d = days.get(i);
            LinearLayout slot = new LinearLayout(this);
            slot.setGravity(Gravity.BOTTOM);
            View bar = new View(this);
            bar.setBackgroundColor(!d.known() ? Ui.SELECTION : i == 0 ? Ui.RED_BRIGHT : Ui.RED);
            int bh = d.known() ? Math.max(ui.dp(2), (int) (h * (float) d.total() / max)) : ui.dp(2);
            slot.addView(bar, new LinearLayout.LayoutParams(-1, bh));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, h, 1);
            p.leftMargin = ui.dp(1);
            p.rightMargin = ui.dp(1);
            chart.addView(slot, p);
        }
        col.addView(chart);
        LinearLayout axis = ui.row();
        axis.setPadding(0, ui.dp(6), 0, 0);
        axis.addView(ui.text("30d ago", 10, Ui.FG_DIM, false), new LinearLayout.LayoutParams(0, -2, 1));
        axis.addView(ui.text("today", 10, Ui.FG_DIM, false));
        col.addView(axis);
        TextView note = ui.text("saved on this phone from the day you installed it; android only keeps ~a week", 10, Ui.FG_DIM, false);
        note.setPadding(0, ui.dp(8), 0, 0);
        col.addView(note);
    }

    private void limits(Usage.Day dayUsage) {
        TextView right = ui.section(col, "limits · this window");
        right.setText("refreshes " + Ui.hhmm((Config.window() + 1) * Config.WINDOW_HOURS * 60));
        long now = System.currentTimeMillis();
        Usage.Day today = Usage.compute(this, Config.windowStart(now), now);
        Set<String> apps = Config.limitedApps(this);
        Set<String> cats = Config.limitedCategories(this);
        if (apps.isEmpty() && cats.isEmpty()) {
            col.addView(ui.text("none yet: tap an app or category below", 12, Ui.FG_DIM, false));
            return;
        }
        for (String p : apps) {
            if (getPackageManager().getLaunchIntentForPackage(p) == null) continue; // e.g. a regional build that isn't installed
            long used = Math.max(0, today.of(p) - Config.linkMs(this, p)); // link time is free, as when blocking
            long lim = Config.allowanceMs(this, p); // banked time plus this window's limit once earned
            LinearLayout r = ui.barRow(Usage.label(this, p), 120, (float) used / Math.max(1, lim), used >= lim ? Ui.RED_BRIGHT : Ui.RED,
                    Ui.mins(used), lim > 0 ? Ui.mins(lim) : "locked", true);
            r.setOnClickListener(v -> appDialog(p));
            col.addView(r);
        }
        Map<String, Long> byCat = byCategory(today);
        for (String c : cats) {
            long used = byCat.getOrDefault(c, 0L);
            long lim = Config.categoryLimit(this, c) * 60_000L;
            LinearLayout r = ui.barRow(c + " (all)", 120, (float) used / lim, used >= lim ? Ui.RED_BRIGHT : Ui.RED,
                    Ui.mins(used), Ui.mins(lim), true);
            r.setOnClickListener(v -> categoryDialog(c));
            col.addView(r);
        }
    }

    private void apps(Usage.Day today, List<Usage.Day> days) {
        TextView right = ui.section(col, "apps today");
        right.setText(showAllApps ? "top only" : "all 7d");
        right.setOnClickListener(v -> { showAllApps = !showAllApps; rerender(); });
        Map<String, Long> per = new HashMap<>(today.perApp());
        if (showAllApps) for (int i = 1; i < 7; i++) for (String p : days.get(i).perApp().keySet()) per.putIfAbsent(p, 0L);
        List<Map.Entry<String, Long>> rows = new ArrayList<>(per.entrySet());
        rows.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        long max = rows.isEmpty() ? 1 : Math.max(1, rows.get(0).getValue());
        Set<String> distracting = Config.distracting(this);
        int n = 0;
        for (var e : rows) {
            if (!showAllApps && (n >= 12 || e.getValue() < 60_000)) break;
            n++;
            String p = e.getKey();
            int lim = Config.limit(this, p);
            String tag = lim > 0 ? lim + "m" : distracting.contains(p) ? "dt" : null;
            LinearLayout r = ui.barRow(Usage.label(this, p), 120, (float) e.getValue() / max, Ui.RED,
                    Ui.mins(e.getValue()), tag == null ? "" : tag, true);
            r.setOnClickListener(v -> appDialog(p));
            col.addView(r);
        }
        if (n == 0) col.addView(ui.text(Usage.hasAccess(this) ? "nothing over a minute yet" : "needs usage access", 12, Ui.FG_DIM, false));
        TextView hint = ui.text("tap an app to set a limit or block it in downtime · dt = downtime", 10, Ui.FG_DIM, false);
        hint.setPadding(0, ui.dp(8), 0, 0);
        col.addView(hint);
    }

    private Map<String, Long> byCategory(Usage.Day d) {
        Map<String, Long> out = new HashMap<>();
        for (var e : d.perApp().entrySet()) out.merge(Usage.category(this, e.getKey()), e.getValue(), Long::sum);
        return out;
    }

    private void categories(Usage.Day today) {
        ui.section(col, "categories today");
        List<Map.Entry<String, Long>> rows = new ArrayList<>(byCategory(today).entrySet());
        rows.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        long max = rows.isEmpty() ? 1 : Math.max(1, rows.get(0).getValue());
        for (var e : rows) {
            if (e.getValue() < 60_000) continue;
            String c = e.getKey();
            int lim = Config.categoryLimit(this, c);
            LinearLayout r = ui.barRow(c, 120, (float) e.getValue() / max, Ui.RED, Ui.mins(e.getValue()),
                    lim > 0 ? lim + "m" : "", true);
            r.setOnClickListener(v -> categoryDialog(c));
            col.addView(r);
        }
    }

    private void downtime() {
        TextView right = ui.section(col, "downtime");
        boolean on = Config.downtimeOn(this);
        right.setText(on ? "on" : "off");
        right.setTextColor(on ? Ui.RED_BRIGHT : Ui.FG_DIM);
        TextView t = ui.text(Ui.hhmm(Config.downtimeStart(this)) + " – " + Ui.hhmm(Config.downtimeEnd(this)), 20, on ? Ui.FG_BRIGHT : Ui.FG_DIM, true);
        col.addView(t);
        List<String> names = new ArrayList<>();
        for (String p : Config.distracting(this)) {
            if (getPackageManager().getLaunchIntentForPackage(p) == null) continue;
            String l = Usage.label(this, p);
            if (!names.contains(l)) names.add(l);
        }
        TextView apps = ui.text("blocks: " + (names.isEmpty() ? "nothing yet" : String.join(", ", names)), 12, Ui.FG_MID, false);
        apps.setPadding(0, ui.dp(8), 0, 0);
        apps.setLineSpacing(0, 1.2f);
        col.addView(apps);
        View.OnClickListener edit = v -> ui.menu("downtime", new String[]{on ? "turn off" : "turn on",
                "start " + Ui.hhmm(Config.downtimeStart(this)), "end " + Ui.hhmm(Config.downtimeEnd(this))}, -1, which -> {
            if (which == 0) { Config.setDowntimeOn(this, !on); rerender(); }
            else pickTime(which == 1);
        });
        t.setOnClickListener(edit);
        right.setOnClickListener(edit);
    }

    private void pickTime(boolean start) {
        int cur = start ? Config.downtimeStart(this) : Config.downtimeEnd(this);
        new TimePickerDialog(this, android.R.style.Theme_DeviceDefault_Dialog_Alert, (v, h, m) -> {
            int val = h * 60 + m;
            if (start) Config.setDowntime(this, val, Config.downtimeEnd(this));
            else Config.setDowntime(this, Config.downtimeStart(this), val);
            rerender();
        }, cur / 60, cur % 60, true).show();
    }

    private void overrides() {
        Set<String> pkgs = Config.overridePackages(this);
        List<String> lines = new ArrayList<>();
        SimpleDateFormat hm = new SimpleDateFormat("EEE HH:mm", Locale.UK);
        for (String p : pkgs) {
            Config.Override o = Config.override(this, p);
            if (o == Config.Override.NONE) continue;
            long ready = Config.requestedAt(this, p) + Config.OVERRIDE_DELAY_MS;
            lines.add(Usage.label(this, p) + (o == Config.Override.READY ? "  ready now" : "  ready " + hm.format(new Date(ready)).toLowerCase(Locale.UK)));
        }
        if (lines.isEmpty()) return;
        ui.section(col, "overrides");
        for (String l : lines) {
            TextView t = ui.text(l, 12, Ui.PURPLE_BRIGHT, false);
            t.setPadding(0, ui.dp(3), 0, ui.dp(3));
            col.addView(t);
        }
    }

    private void history(List<History.Event> events) {
        ui.section(col, "history");
        SimpleDateFormat time = new SimpleDateFormat("EEE HH:mm", Locale.UK);
        int shown = 0;
        for (int i = events.size() - 1; i >= 0 && shown < 80; i--) {
            History.Event e = events.get(i);
            if (e.type().equals("screen")) continue;
            shown++;
            LinearLayout r = ui.row();
            r.setPadding(0, ui.dp(4), 0, ui.dp(4));
            r.addView(ui.text(time.format(new Date(e.at())).toLowerCase(Locale.UK), 11, Ui.FG_DIM, false),
                    new LinearLayout.LayoutParams(ui.dp(84), -2));
            r.addView(ui.text(e.type(), 11, History.color(e.type()), false), new LinearLayout.LayoutParams(ui.dp(68), -2));
            TextView det = ui.text(pretty(e.detail()), 11, Ui.FG, false);
            det.setSingleLine(true);
            det.setEllipsize(TextUtils.TruncateAt.END);
            r.addView(det, new LinearLayout.LayoutParams(0, -2, 1));
            col.addView(r);
        }
        if (shown == 0) col.addView(ui.text("nothing yet", 12, Ui.FG_DIM, false));
    }

    /** URLs as host/path, package names as app labels. */
    private String pretty(String d) {
        int http = d.indexOf("http");
        if (http >= 0) { // "tiktok · https://..." or a bare url
            Uri u = Uri.parse(d.substring(http));
            return d.substring(0, http) + u.getHost() + u.getPath();
        }
        int i = d.indexOf("opened from ");
        if (i >= 0) {
            String pkg = d.substring(i + 12);
            return d.substring(0, i) + (pkg.equals("null") ? "opened directly" : "from " + Usage.label(this, pkg));
        }
        return d;
    }

    private void settings() {
        ui.section(col, "settings");
        TextView setup = ui.button("apps, decks and helm · run setup  ›", Ui.BLUE_BRIGHT);
        setup.setOnClickListener(v -> startActivity(new Intent(this, SetupActivity.class)));
        ui.addButton(col, setup);
        View gap = new View(this);
        col.addView(gap, new LinearLayout.LayoutParams(1, ui.dp(12)));
        check("notifications from links-only apps open them", "a tap on their notification counts as a link (10 minutes)",
                Config.allowNotifications(this), on -> Config.setAllowNotifications(this, on));
        for (Sections.Section s : Sections.ALL) {
            if (getPackageManager().getLaunchIntentForPackage(s.pkg()) == null) continue;
            check("block " + Usage.label(this, s.pkg()) + " " + s.label(), "the rest of the app still works",
                    Config.sectionOn(this, s.id()), on -> Config.setSection(this, s.id(), on));
        }
        TextView deck = ui.text("limits reset every 6h: midnight free, 06:00 / 12:00 / 18:00 earned with "
                + Config.QUIZ_CARDS + " cards or " + Ui.mins(Config.READ_TO_EARN_MS) + " reading · when out, "
                + Config.QUIZ_CARDS + " cards = +" + Ui.mins(Config.GRANT_MS) + " · overrides unlock after 6h", 10, Ui.FG_DIM, false);
        deck.setLineSpacing(0, 1.2f);
        deck.setPadding(0, ui.dp(16), 0, 0);
        col.addView(deck);

        ui.section(col, "backup");
        String last = getSharedPreferences("config", MODE_PRIVATE).getString("backup_day", null);
        TextView info = ui.text("saved nightly to Downloads/" + Backup.NAME + (last == null ? "" : " · last " + last)
                + ". it survives an uninstall: import it after reinstalling.", 11, Ui.FG_DIM, false);
        info.setLineSpacing(0, 1.2f);
        col.addView(info);
        LinearLayout row = ui.row();
        TextView exp = ui.button("export now", Ui.FG_MID);
        exp.setOnClickListener(v -> bg.execute(() -> {
            boolean ok = Backup.export(this);
            runOnUiThread(() -> { android.widget.Toast.makeText(this, ok ? "saved to Downloads" : "export failed", android.widget.Toast.LENGTH_SHORT).show(); rerender(); });
        }));
        TextView imp = ui.button("import backup", Ui.FG_MID);
        imp.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json"), IMPORT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.rightMargin = ui.dp(6);
        row.addView(exp, lp);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, -2, 1);
        rp.leftMargin = ui.dp(6);
        row.addView(imp, rp);
        LinearLayout.LayoutParams rowp = new LinearLayout.LayoutParams(-1, -2);
        rowp.topMargin = ui.dp(12);
        col.addView(row, rowp);
    }

    private static final int IMPORT = 41;

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != IMPORT || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        bg.execute(() -> {
            String msg;
            try {
                Backup.restore(this, uri);
                msg = "backup restored";
            } catch (Exception e) {
                Crash.note("backup import", e);
                msg = "couldn't read that file";
            }
            String m = msg;
            runOnUiThread(() -> { android.widget.Toast.makeText(this, m, android.widget.Toast.LENGTH_SHORT).show(); rerender(); });
        });
    }

    private interface Toggle { void set(boolean on); }

    private void check(String label, String hint, boolean value, Toggle t) {
        CheckBox c = new CheckBox(this);
        c.setText(label);
        c.setTextColor(Ui.FG);
        c.setTextSize(13);
        c.setTypeface(ui.mono());
        c.setButtonTintList(ColorStateList.valueOf(Ui.RED));
        c.setChecked(value);
        c.setOnCheckedChangeListener((v, on) -> t.set(on));
        col.addView(c);
        TextView h = ui.text(hint, 11, Ui.FG_DIM, false);
        h.setPadding(ui.dp(32), 0, 0, ui.dp(8));
        col.addView(h);
    }

    private void debug() {
        TextView toggle = ui.text((showDebug ? "⌄" : "›") + " debug log", 12, Ui.FG_DIM, false);
        toggle.setPadding(0, ui.dp(28), 0, ui.dp(8));
        toggle.setOnClickListener(v -> { showDebug = !showDebug; render(last); });
        col.addView(toggle);
        if (!showDebug) return;
        TextView log = ui.text("", 10, Ui.FG_DIM, false);
        log.setTextIsSelectable(true);
        synchronized (GateService.class) {
            log.setText(String.join("\n", GateService.LOG));
        }
        col.addView(log);
        String crashes = Crash.read();
        if (!crashes.isEmpty()) {
            TextView c = ui.text("crashes\n" + crashes, 10, Ui.RED_BRIGHT, false);
            c.setTextIsSelectable(true);
            c.setPadding(0, ui.dp(16), 0, 0);
            col.addView(c);
        }
    }

    // ── dialogs

    private String[] limitLabels() {
        String[] out = new String[Config.LIMIT_CHOICES.length];
        for (int i = 0; i < out.length; i++) out[i] = Config.LIMIT_CHOICES[i] == 0 ? "no limit" : Config.LIMIT_CHOICES[i] + " min per 6h";
        return out;
    }

    private int limitIndex(int min) {
        for (int i = 0; i < Config.LIMIT_CHOICES.length; i++) if (Config.LIMIT_CHOICES[i] == min) return i;
        return 0;
    }

    private void appDialog(String pkg) {
        int lim = Config.limit(this, pkg);
        boolean dt = Config.distracting(this).contains(pkg);
        ui.menu(Usage.label(this, pkg), new String[]{"limit: " + (lim == 0 ? "none" : lim + "m per 6h"),
                dt ? "downtime: blocked (tap to allow)" : "downtime: allowed (tap to block)"}, -1, which -> {
            if (which == 0) {
                ui.menu(Usage.label(this, pkg) + " limit", limitLabels(), limitIndex(lim), i -> {
                    Config.setLimit(this, pkg, Config.LIMIT_CHOICES[i]);
                    rerender();
                });
            } else {
                Config.setDistracting(this, pkg, !dt);
                rerender();
            }
        });
    }

    private void categoryDialog(String cat) {
        ui.menu(cat + " apps, combined", limitLabels(), limitIndex(Config.categoryLimit(this, cat)), i -> {
            Config.setCategoryLimit(this, cat, Config.LIMIT_CHOICES[i]);
            rerender();
        });
    }
}
