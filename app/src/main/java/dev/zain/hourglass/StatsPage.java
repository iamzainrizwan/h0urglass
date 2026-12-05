package dev.zain.hourglass;

import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** settings › stats: screen time (today, 7 and 30 days, apps, categories), or the history and debug log. */
final class StatsPage extends Page {
    private final boolean historyOnly;
    private List<Usage.Day> days;
    private List<History.Event> events;
    private boolean showAllApps, showDebug;

    StatsPage(MainActivity s, boolean historyOnly) {
        super(s);
        this.historyOnly = historyOnly;
    }

    @Override
    void show() {
        render();
        s.bg.execute(() -> {
            List<Usage.Day> d = Usage.history(s, 30);
            List<History.Event> e = History.all(s);
            s.runOnUiThread(() -> { days = d; events = e; render(); });
        });
    }

    @Override
    void render() {
        int y = scroll.getScrollY();
        col.removeAllViews();
        back();
        prompt(historyOnly ? "history" : "stats", historyOnly ? "blocks, refreshes, links and boosts" : "screen time, from the day you installed it", null);
        if (days == null) {
            col.addView(ui.text("loading…", 12, Ui.FG_DIM, false));
            return;
        }
        if (historyOnly) {
            history(events);
            debug();
        } else {
            Usage.Day today = days.get(0);
            today(today);
            week(days);
            month(days.subList(0, Math.min(30, days.size())));
            apps(today, days);
            categories(today);
        }
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void week(List<Usage.Day> days) {
        ui.section(col, "last 7 days");
        long max = 1;
        for (int i = 0; i < 7; i++) max = Math.max(max, days.get(i).total());
        SimpleDateFormat fmt = new SimpleDateFormat("EEE d", Locale.UK);
        for (int i = 0; i < 7; i++) {
            Usage.Day d = days.get(i);
            String label = i == 0 ? "today" : fmt.format(new Date(Usage.dayStart(i))).toLowerCase(Locale.UK);
            LinearLayout r = ui.row();
            r.setPadding(0, ui.dp(5), 0, ui.dp(5));
            r.addView(ui.text(label, 12, i == 0 ? Ui.FG : Ui.FG_MID, false), new LinearLayout.LayoutParams(ui.dp(64), -2));
            r.addView(DotCells.bar(s, 24, Math.round(24f * d.total() / max), i == 0 ? Ui.RED_BRIGHT : Ui.RED), new LinearLayout.LayoutParams(0, -2, 1));
            TextView v = ui.text(d.known() ? Ui.mins(d.total()) : "–", 12, i == 0 ? Ui.FG : Ui.FG_MID, false);
            v.setGravity(Gravity.END);
            r.addView(v, new LinearLayout.LayoutParams(ui.dp(56), -2));
            col.addView(r);
        }
    }

    private void today(Usage.Day d) {
        ui.section(col, "today");
        col.addView(ui.text(Ui.mins(d.total()), 48, Ui.FG_BRIGHT, true));
        List<String> bits = new ArrayList<>();
        bits.add(d.pickups() + " pickups");
        String first = d.topFirst();
        if (first != null) bits.add("first: " + Usage.label(s, first));
        String sess = GateService.activeSession();
        if (sess != null) bits.add(Usage.label(s, sess) + " link " + Ui.mins(GateService.sessionRemainingMs(sess)) + " left");
        TextView sub = ui.text(String.join("  ·  ", bits), 12, Ui.FG_MID, false);
        sub.setPadding(0, ui.dp(8), 0, 0);
        col.addView(sub);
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
            LinearLayout slot = new LinearLayout(s);
            slot.setGravity(Gravity.BOTTOM);
            View bar = new View(s);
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

    private void apps(Usage.Day today, List<Usage.Day> days) {
        TextView right = ui.section(col, "apps today");
        right.setText(showAllApps ? "top only" : "all 7d");
        right.setOnClickListener(v -> { showAllApps = !showAllApps; render(); });
        Map<String, Long> per = new HashMap<>(today.perApp());
        if (showAllApps) for (int i = 1; i < 7; i++) for (String p : days.get(i).perApp().keySet()) per.putIfAbsent(p, 0L);
        List<Map.Entry<String, Long>> rows = new ArrayList<>(per.entrySet());
        rows.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        long max = rows.isEmpty() ? 1 : Math.max(1, rows.get(0).getValue());
        int n = 0;
        for (var e : rows) {
            if (!showAllApps && (n >= 12 || e.getValue() < 60_000)) break;
            n++;
            String p = e.getKey();
            int lim = Config.allowance(s, Config.budgetOf(s, p));
            String tag = lim > 0 ? lim + "m" : null;
            LinearLayout r = ui.barRow(Usage.label(s, p), 120, (float) e.getValue() / max, Ui.RED,
                    Ui.mins(e.getValue()), tag == null ? "" : tag, true);
            r.setOnClickListener(v -> s.push(new AppPage(s, Config.budgetOf(s, p))));
            col.addView(r);
        }
        if (n == 0) col.addView(ui.text(Usage.hasAccess(s) ? "nothing over a minute yet" : "needs usage access", 12, Ui.FG_DIM, false));
        TextView hint = ui.text("tap an app to set its limit · the number is minutes per refresh", 10, Ui.FG_DIM, false);
        hint.setPadding(0, ui.dp(8), 0, 0);
        col.addView(hint);
    }

    private Map<String, Long> byCategory(Usage.Day d) {
        Map<String, Long> out = new HashMap<>();
        for (var e : d.perApp().entrySet()) out.merge(Usage.category(s, e.getKey()), e.getValue(), Long::sum);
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
            int lim = Config.categoryLimit(s, c);
            LinearLayout r = ui.barRow(c, 120, (float) e.getValue() / max, Ui.RED, Ui.mins(e.getValue()),
                    lim > 0 ? Ui.mins(lim * 60_000L) + "/day" : "", true);
            
            col.addView(r);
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
            return d.substring(0, i) + (pkg.equals("null") ? "opened directly" : "from " + Usage.label(s, pkg));
        }
        return d;
    }

    private void debug() {
        TextView toggle = ui.text((showDebug ? "⌄" : "›") + " debug log", 12, Ui.FG_DIM, false);
        toggle.setPadding(0, ui.dp(28), 0, ui.dp(8));
        toggle.setOnClickListener(v -> { showDebug = !showDebug; render(); });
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
}
