package dev.zain.hourglass;

import android.app.TimePickerDialog;
import android.content.Intent;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings as grouped dotted-leader lists: protection, apps, caps, learning, data, stats.
 * Apps open their own page; decks, notes, helm and links open setup's steps as pages.
 */
final class SettingsTab extends Page {
    SettingsTab(MainActivity s) {
        super(s);
    }

    @Override
    void render() {
        int y = scroll.getScrollY();
        col.removeAllViews();
        prompt("settings", "everything stays on this phone", null);

        ui.section(col, "protection");
        boolean acc = GateService.instance != null, usage = Usage.hasAccess(s);
        row("accessibility", null, acc ? "[ok]" : "[off]", acc ? Ui.BLUE_BRIGHT : Ui.RED_BRIGHT,
                () -> s.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        row("usage access", null, usage ? "[ok]" : "[off]", usage ? Ui.BLUE_BRIGHT : Ui.RED_BRIGHT,
                () -> s.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));

        List<String> ids = Bank.ids(s);
        TextView appsRight = ui.section(col, "apps");
        appsRight.setText(ids.size() + " limited");
        for (String id : ids) {
            List<String> bits = new ArrayList<>();
            bits.add(Config.allowance(s, id) + "m");
            if (Config.steep(s, id)) bits.add("steep");
            if (Config.linksOnly(s, id) || (Config.SHORT.equals(id) && anyLinks())) bits.add("links");
            row(Config.label(s, id), null, String.join(" · ", bits) + " ›", Ui.FG_DIM, () -> s.push(new AppPage(s, id)));
        }
        TextView add = ui.text("+ limit another app", 13, Ui.BLUE_BRIGHT, false);
        add.setPadding(0, ui.dp(11), 0, ui.dp(11));
        add.setOnClickListener(v -> s.push(new StepPage(s, "apps", "tap an app to set its rules", (st, c) -> st.apps(c))));
        col.addView(add);
        if (!Config.linksOnlyApps(s).isEmpty()) {
            boolean n = Config.allowNotifications(s);
            LinearLayout r = ui.leader("notification taps count as links", "a links-only app's notification opens it for 10m", ui.toggle(n));
            r.setOnClickListener(v -> { Config.setAllowNotifications(s, !n); render(); });
            col.addView(r);
        }

        ui.section(col, "caps");
        for (String c : new java.util.TreeSet<>(Config.limitedCategories(s))) {
            int lim = Config.categoryLimit(s, c);
            if (lim == 0) continue;
            row(c, members(c), Ui.mins(lim * 60_000L) + "/day ›", Ui.FG_DIM, () -> categoryMenu(c));
        }
        row("+ cap a category", null, "", Ui.FG_DIM, this::pickCategory);
        boolean dt = Config.downtimeOn(s);
        row("downtime", "every limited app", dt ? Ui.hhmm(Config.downtimeStart(s)) + "-" + Ui.hhmm(Config.downtimeEnd(s)) : "off",
                dt ? Ui.FG : Ui.FG_DIM, this::downtimeMenu);

        ui.section(col, "learning");
        int decks = Decks.enabled(s).size();
        row("flashcards", Cards.size(s) + " cards", decks + " deck" + (decks == 1 ? "" : "s") + " ›", Ui.FG_DIM,
                () -> s.push(new StepPage(s, "flashcards", "what the quizzes ask you", (st, c) -> st.decks(c))));
        int srcs = Notes.sources(s).size();
        row("notes", null, srcs + " source" + (srcs == 1 ? "" : "s") + " ›", Ui.FG_DIM,
                () -> s.push(new StepPage(s, "notes", "what you read to earn time", (st, c) -> st.notes(c))));
        boolean helm = Config.helmBases(s).length > 0;
        row("helm", "focus blocks and ticks", helm ? "[connected]" : "off ›", helm ? Ui.BLUE_BRIGHT : Ui.FG_DIM,
                () -> s.push(new StepPage(s, "helm", "advanced, optional: a self-hosted planner", (st, c) -> st.plan(c))));
        if (!Config.linksOnlyApps(s).isEmpty())
            row("links", "open by default, per app", "›", Ui.FG_DIM,
                    () -> s.push(new StepPage(s, "links", "let h0urglass catch links for links-only apps", (st, c) -> st.links(c))));
        TextView rules = hint("each app has a bank that empties at midnight. every 6h (00 free, 06, 12, 18) one refresh adds its minutes: "
                + Config.DEFAULT_CARDS + " cards, or " + Ui.mins(Config.READ_TO_EARN_MS) + " reading + " + Config.PAGE_QUESTIONS
                + " questions. boosts: " + Config.boostCards(s) + " cards for +" + Config.boostMinutes(s) + "m. short form = tiktok + reels + shorts.");
        rules.setPadding(0, ui.dp(10), 0, 0);

        ui.section(col, "data");
        String last = s.getSharedPreferences("config", MainActivity.MODE_PRIVATE).getString("backup_day", null);
        row("backup", "downloads/" + Backup.NAME, last == null ? "nightly ›" : last + " ›", Ui.FG_DIM, this::backupMenu);

        ui.section(col, "stats");
        row("screen time", "30 days, apps, categories", "›", Ui.FG_DIM, () -> s.push(new StatsPage(s, false)));
        row("history", "every block, refresh and link", "›", Ui.FG_DIM, () -> s.push(new StatsPage(s, true)));
        row("setup again", "the first-run walkthrough", "›", Ui.FG_DIM, () -> s.startActivity(new Intent(s, SetupActivity.class)));

        String version = "";
        try { version = s.getPackageManager().getPackageInfo(s.getPackageName(), 0).versionName; } catch (Exception ignored) {}
        TextView v = ui.text("h0urglass " + version, 10.5f, Ui.FG_DIM, false);
        v.setGravity(android.view.Gravity.CENTER);
        v.setPadding(0, ui.dp(24), 0, 0);
        col.addView(v, new LinearLayout.LayoutParams(-1, -2));
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void row(String name, String sub, String value, int color, Runnable tap) {
        LinearLayout r = ui.leader(name, sub, value, color);
        if (tap != null) r.setOnClickListener(v -> tap.run());
        col.addView(r);
    }

    private boolean anyLinks() {
        for (String t : Known.TIKTOK) if (Config.linksOnly(s, t)) return true;
        return false;
    }

    private String members(String cat) {
        List<String> names = new ArrayList<>();
        for (String id : Bank.ids(s)) if (!Config.SHORT.equals(id) && Usage.category(s, id).equals(cat)) names.add(Config.label(s, id));
        return names.isEmpty() ? null : String.join(", ", names);
    }

    private void categoryMenu(String cat) {
        String[] labels = new String[Config.CATEGORY_CHOICES.length];
        int at = 0;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = Config.CATEGORY_CHOICES[i] == 0 ? "no cap" : Ui.mins(Config.CATEGORY_CHOICES[i] * 60_000L) + " a day, combined";
            if (Config.CATEGORY_CHOICES[i] == Config.categoryLimit(s, cat)) at = i;
        }
        ui.menu(cat + " apps", labels, at, i -> { Config.setCategoryLimit(s, cat, Config.CATEGORY_CHOICES[i]); render(); });
    }

    /** Categories of the apps on this phone, to cap one. */
    private void pickCategory() {
        s.bg.execute(() -> {
            java.util.TreeSet<String> cats = new java.util.TreeSet<>();
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (android.content.pm.ResolveInfo r : s.getPackageManager().queryIntentActivities(main, 0)) {
                String c = Usage.category(s, r.activityInfo.packageName);
                if (c != null && !c.isEmpty()) cats.add(c);
            }
            String[] list = cats.toArray(new String[0]);
            s.runOnUiThread(() -> ui.menu("cap which category", list, -1, i -> categoryMenu(list[i])));
        });
    }

    private void downtimeMenu() {
        boolean on = Config.downtimeOn(s);
        ui.menu("downtime", new String[]{on ? "turn off" : "turn on", "start " + Ui.hhmm(Config.downtimeStart(s)), "end " + Ui.hhmm(Config.downtimeEnd(s))}, -1, which -> {
            if (which == 0) { Config.setDowntimeOn(s, !on); render(); return; }
            boolean start = which == 1;
            int cur = start ? Config.downtimeStart(s) : Config.downtimeEnd(s);
            new TimePickerDialog(s, android.R.style.Theme_DeviceDefault_Dialog_Alert, (v, h, m) -> {
                int val = h * 60 + m;
                if (start) Config.setDowntime(s, val, Config.downtimeEnd(s));
                else Config.setDowntime(s, Config.downtimeStart(s), val);
                render();
            }, cur / 60, cur % 60, true).show();
        });
    }

    static final int IMPORT_BACKUP = 41;

    private void backupMenu() {
        ui.menu("backup · survives an uninstall", new String[]{"export now", "import a backup"}, -1, i -> {
            if (i == 0) s.bg.execute(() -> {
                boolean ok = Backup.export(s);
                s.runOnUiThread(() -> { android.widget.Toast.makeText(s, ok ? "saved to Downloads" : "export failed", android.widget.Toast.LENGTH_SHORT).show(); render(); });
            });
            else s.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json"), IMPORT_BACKUP);
        });
    }

    /** A backup picked from the import menu (forwarded by the shell). */
    static void importBackup(MainActivity s, android.net.Uri uri) {
        s.bg.execute(() -> {
            String msg;
            try {
                Backup.restore(s, uri);
                msg = "backup restored";
            } catch (Exception e) {
                Crash.note("backup import", e);
                msg = "couldn't read that file";
            }
            String m = msg;
            s.runOnUiThread(() -> { android.widget.Toast.makeText(s, m, android.widget.Toast.LENGTH_SHORT).show(); s.refresh(); });
        });
    }
}
