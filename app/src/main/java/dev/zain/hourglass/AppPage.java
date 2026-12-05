package dev.zain.hourglass;

import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One budget (an app, or short form): its bank now, "earn now" when it's empty, and every rule:
 * allowance, steep (cards and extra per miss), boosts a day, links from chats, category cap.
 */
final class AppPage extends Page {
    private final String id;
    private Bank bank;
    private long todayMs = -1, weekAvgMs = -1;

    AppPage(MainActivity s, String id) {
        super(s);
        this.id = id;
    }

    @Override
    void show() {
        render();
        s.bg.execute(() -> {
            Bank b = Config.allowance(s, id) > 0 ? Bank.of(s, id) : null;
            List<Usage.Day> days = Usage.history(s, 7);
            long today = Budget.used(s, id, days.get(0), 0, Config.window()), sum = 0; // reels/shorts and links counted as the bank counts them
            int n = 0;
            for (Usage.Day d : days) if (d.known()) { sum += usedOn(d); n++; }
            long avg = n == 0 ? 0 : sum / n;
            s.runOnUiThread(() -> { bank = b; todayMs = today; weekAvgMs = avg; render(); });
        });
    }

    private long usedOn(Usage.Day d) {
        if (!Config.SHORT.equals(id)) return d.of(id);
        long t = 0;
        for (String p : Known.TIKTOK) t += d.of(p);
        return t;
    }

    @Override
    void render() {
        int y = scroll.getScrollY();
        col.removeAllViews();
        back();
        String name = Config.label(s, id);
        DotView title = new DotView(s, name, 5, Ui.FG_BRIGHT);
        // long names shrink to fit the width
        int w = s.getResources().getDisplayMetrics().widthPixels - ui.dp(40);
        float pitch = Math.min(5, w / (ui.dp(1) * Math.max(1f, name.length() * 6f)));
        title.setPitchDp(Math.max(2, pitch));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.topMargin = ui.dp(16);
        col.addView(title, tp);
        List<String> bits = new ArrayList<>();
        if (Config.SHORT.equals(id)) bits.add("tiktok · reels · shorts");
        if (todayMs >= 0) bits.add(Ui.mins(todayMs) + " today · " + Ui.mins(weekAvgMs) + " a day this week");
        TextView d = ui.text(String.join(" · ", bits), 11, Ui.FG_DIM, false);
        d.setPadding(0, ui.dp(8), 0, 0);
        col.addView(d);

        int allow = Config.allowance(s, id);
        if (allow > 0) bankPane();
        rules(allow);
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void bankPane() {
        StringBuilder windows = new StringBuilder();
        if (bank != null) {
            for (int w = 0; w < Config.WINDOWS; w++) {
                char c = bank.pips()[w];
                windows.append(w == 0 ? "" : " ").append(String.format(Locale.UK, "%02d", w * Config.WINDOW_HOURS))
                        .append(c == 'e' || c == 'r' ? "+" : c == 'd' ? "?" : c == 'x' ? "-" : " ");
            }
        }
        Ui.Pane p = ui.pane(col, "bank", windows.toString().trim());
        if (bank == null) {
            p.body().addView(ui.text("loading…", 12, Ui.FG_DIM, false));
            return;
        }
        LinearLayout r = ui.row();
        r.setGravity(Gravity.BOTTOM);
        int left = bank.leftMin();
        r.addView(new DotView(s, left + "M", 6, left > 0 ? Ui.FG_BRIGHT : Ui.RED_BRIGHT));
        TextView of = ui.text("/ " + bank.allow() + "m", 12, Ui.FG_DIM, false);
        of.setPadding(ui.dp(10), 0, 0, 0);
        r.addView(of);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = ui.dp(4);
        p.body().addView(r, rp);
        boolean low = bank.fraction() < 0.25f && left > 0;
        DotCells bar = DotCells.bar(s, 36, Math.round(36 * bank.fraction()), low ? Ui.RED_BRIGHT : Ui.RED).glow(low);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = ui.dp(14);
        p.body().addView(bar, bp);
        if (bank.due()) earn(p.body(), "refresh", "earn " + bank.allow() + "m · " + Config.cards(s, id) + " cards", Ui.BLUE_BRIGHT);
        if (bank.boostsLeft() > 0 && left == 0)
            earn(p.body(), "boost", "boost +" + Config.boostMinutes(s) + "m · " + Config.boostCards(s) + " cards", Ui.PURPLE_BRIGHT);
    }

    private void earn(LinearLayout into, String mode, String label, int color) {
        LinearLayout b = ui.bigButton(label, color);
        b.setOnClickListener(v -> s.startActivity(new Intent(s, QuizActivity.class).putExtra("pkg", id).putExtra("mode", mode)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = ui.dp(14);
        into.addView(b, lp);
    }

    private void rules(int allow) {
        ui.section(col, "rules");
        add(ui.leader("allowance", allow == 0 ? "not limited: set minutes to limit it" : "added by each window's refresh",
                ui.stepper(allow == 0 ? "off" : allow + "m", () -> setAllow(allow - 5), () -> setAllow(allow + 5))));
        if (allow > 0) {
            boolean steep = Config.steep(s, id);
            LinearLayout st = ui.leader("steep", "misses cost cards; empties each window", ui.toggle(steep));
            st.setOnClickListener(v -> { Config.setSteep(s, id, !steep); render(); });
            add(st);
            int cards = Config.cards(s, id), miss = Config.missCost(s, id);
            add(ui.leader("cards to refresh", null, ui.stepper(String.valueOf(cards),
                    () -> { Config.setCards(s, id, Math.max(1, cards - 1)); render(); },
                    () -> { Config.setCards(s, id, Math.min(30, cards + 1)); render(); })));
            if (steep) add(ui.leader("extra per miss", null, ui.stepper(String.valueOf(miss),
                    () -> { Config.setMissCost(s, id, Math.max(0, miss - 1)); render(); },
                    () -> { Config.setMissCost(s, id, Math.min(10, miss + 1)); render(); })));
            int boosts = Config.boostsPerDay(s, id);
            add(ui.leader("boosts a day", Config.boostCards(s) + " cards for +" + Config.boostMinutes(s) + "m", ui.stepper(String.valueOf(boosts),
                    () -> { Config.setBoostsPerDay(s, id, boosts - 1); render(); },
                    () -> { Config.setBoostsPerDay(s, id, Math.min(6, boosts + 1)); render(); })));
        }
        List<String> linkable = new ArrayList<>();
        if (!Config.SHORT.equals(id) && Known.linkable(id)) linkable.add(id);
        if (Config.SHORT.equals(id)) for (String t : Known.TIKTOK) if (s.getPackageManager().getLaunchIntentForPackage(t) != null) linkable.add(t);
        for (String p : linkable) {
            boolean on = Config.linksOnly(s, p);
            LinearLayout r = ui.leader(linkable.size() > 1 || !p.equals(id) ? Usage.label(s, p) + " links" : "links from chats",
                    "10m free per link", ui.toggle(on));
            r.setOnClickListener(v -> { Config.setLinksOnly(s, p, !on); render(); });
            add(r);
        }
        if (!Config.SHORT.equals(id)) {
            String cat = Usage.category(s, id);
            int lim = Config.categoryLimit(s, cat);
            LinearLayout r = ui.leader("category", lim > 0 ? "capped at " + Ui.mins(lim * 60_000L) + " a day across " + cat : null,
                    ui.text(cat + " ›", 11, Ui.FG_DIM, false));
            r.setOnClickListener(v -> categoryMenu(cat));
            add(r);
        }
        if (allow > 0) {
            TextView stop = ui.text("> stop limiting " + Config.label(s, id), 12, Ui.RED_BRIGHT, false);
            stop.setPadding(0, ui.dp(20), 0, ui.dp(20));
            stop.setOnClickListener(v -> { Config.setAllowance(s, id, 0); Widgets.updateAll(s); s.pop(); });
            col.addView(stop);
        }
    }

    private void add(View v) {
        col.addView(v);
    }

    private void setAllow(int min) {
        Config.setAllowance(s, id, Math.max(0, Math.min(240, min)));
        if (bank == null && min > 0) show(); else render();
        Widgets.updateAll(s);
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
}
