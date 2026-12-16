package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Read a RemNote module's cards like notes: extra "module" lists its weeks (the first part of a
 * card's path); with "week" too, that week's cards in outline order, under their sub-headings,
 * each question with its answer below. A week counts as reading like a note does (see
 * {@link ReadTimer}): its check asks cards from the topics that were on screen.
 */
public class RemBrowseActivity extends Activity {
    private Ui ui;
    private LinearLayout col;
    private ScrollView scroll;
    /** A week only: its page id, reading clock, and the first card of each topic with that topic's key. */
    private String page;
    private ReadTimer timer;
    private final Map<String, View> topics = new LinkedHashMap<>();
    private final java.util.Set<String> seen = new java.util.HashSet<>();
    private boolean placed;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        String module = getIntent().getStringExtra("module"), week = getIntent().getStringExtra("week");
        col = ui.column();
        scroll = ui.page(col);
        // the bar stays put while the cards scroll, so the root takes the system-bar insets
        LinearLayout root = ui.column(), bar = ui.column();
        root.setBackgroundColor(Ui.BG);
        bar.setPadding(ui.dp(20), ui.dp(24), ui.dp(20), ui.dp(week == null ? 0 : 12));
        root.addView(bar);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        scroll.setOnApplyWindowInsetsListener(null);
        scroll.setPadding(ui.dp(20), 0, ui.dp(20), ui.dp(24));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            int[] bars = Ui.bars(in, false);
            v.setPadding(bars[0], bars[1], bars[2], 0);
            scroll.setPadding(ui.dp(20), 0, ui.dp(20), ui.dp(24) + bars[3]);
            return Ui.consumed(in);
        });
        setContentView(root);
        LinearLayout head = ui.row();
        TextView close = ui.text("[x]", 12, Ui.FG_MID, false);
        close.setTextColor(Ui.pressText(Ui.FG_MID));
        close.setPadding(ui.dp(4), ui.dp(2), ui.dp(4), ui.dp(2));
        close.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams xp = new LinearLayout.LayoutParams(-2, -2);
        xp.leftMargin = -ui.dp(4);
        head.addView(close, xp);
        TextView t = ui.text("remnote · " + module + (week == null ? "" : " · " + lower(week)), 12, Ui.FG_DIM, false);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(ui.dp(10), 0, 0, 0);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(head);
        Map<String, List<RemCards.Card>> weeks = new LinkedHashMap<>();
        for (RemCards.Card k : RemCards.browse(this, module)) {
            String w = top(k.path());
            if (week == null || week.equals(w)) weeks.computeIfAbsent(w, x -> new ArrayList<>()).add(k);
        }
        if (weeks.isEmpty()) {
            TextView none = ui.text("no cards here yet", 13, Ui.FG_DIM, false);
            none.setPadding(0, ui.dp(28), 0, 0);
            col.addView(none);
            return;
        }
        if (week == null) {
            ui.section(col, "weeks").setText(RemCards.browse(this, module).size() + " cards");
            for (Map.Entry<String, List<RemCards.Card>> e : weeks.entrySet()) weekRow(col, module, e.getKey(), e.getValue().size());
        } else {
            page = RemCards.page(module, week);
            timer = new ReadTimer(this, ui, page, getIntent().getStringExtra("pkg"), b, this::markSeen);
            timer.addClock(bar, ui.dp(14));
            timer.addCheck(bar);
            cards(col, weeks.getOrDefault(week, new ArrayList<>()));
            // reopen where you left off
            float pos = Config.readerPos(this, page);
            scroll.post(() -> { scroll.scrollTo(0, (int) (pos * col.getHeight())); placed = true; });
        }
    }

    /** Notes every topic that has reached the screen. */
    private void markSeen() {
        if (!placed) return;
        int bottom = scroll.getScrollY() + scroll.getHeight();
        for (Map.Entry<String, View> t : topics.entrySet()) if (t.getValue().getHeight() > 0 && t.getValue().getTop() < bottom) seen.add(t.getKey());
        Config.addReadSections(this, page, seen);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (timer != null) timer.resume();
    }

    @Override
    protected void onPause() {
        if (placed && col.getHeight() > 0) Config.setReaderPos(this, page, (float) scroll.getScrollY() / col.getHeight());
        if (timer != null) timer.pause();
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        if (timer != null) timer.save(b);
    }

    @Override
    protected void onDestroy() {
        if (timer != null) timer.destroy();
        super.onDestroy();
    }

    private void weekRow(LinearLayout col, String module, String week, int n) {
        LinearLayout r = ui.row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, ui.dp(12), 0, ui.dp(12));
        TextView name = ui.text(week.isEmpty() ? "(module)" : lower(week), 13, Ui.FG, false);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        r.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        TextView count = ui.text(n + "  ›", 11, Ui.PURPLE_BRIGHT, false);
        count.setPadding(ui.dp(12), 0, 0, 0);
        r.addView(count);
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed}, new android.graphics.drawable.ColorDrawable(Ui.SURFACE));
        r.setBackground(bg);
        r.setOnClickListener(v -> startActivity(new Intent(this, RemBrowseActivity.class).putExtra("module", module).putExtra("week", week)
                .putExtra("pkg", getIntent().getStringExtra("pkg"))));
        col.addView(r);
    }

    /** A week's cards, a sub-heading wherever the path below the week changes. */
    private void cards(LinearLayout col, List<RemCards.Card> cards) {
        String at = null;
        for (RemCards.Card k : cards) {
            String sub = rest(k.path());
            if (!sub.equals(at)) {
                at = sub;
                if (!sub.isEmpty()) ui.section(col, lower(sub));
                else if (col.getChildCount() == 0) col.addView(new View(this), new LinearLayout.LayoutParams(1, ui.dp(16)));
            }
            LinearLayout card = ui.column();
            card.setPadding(0, ui.dp(10), 0, ui.dp(14));
            for (int i = 0; i < k.q().length(); i++) card.addView(RemView.line(ui, k.q().optJSONArray(i), 15, Ui.FG_BRIGHT));
            for (int i = 0; i < k.a().length(); i++) {
                LinearLayout r = ui.row();
                r.setGravity(Gravity.TOP);
                r.setPadding(0, ui.dp(6), 0, 0);
                String mark = k.list() ? (k.ordered() ? (i + 1) + "." : "•") : "→";
                TextView m = ui.text(mark, 14, Ui.COMMENT, false);
                m.setMinWidth(ui.dp(26));
                r.addView(m);
                r.addView(RemView.line(ui, k.a().optJSONArray(i), 14, Ui.FG), new LinearLayout.LayoutParams(0, -2, 1));
                card.addView(r);
            }
            col.addView(card);
            topics.putIfAbsent(k.key(), card);
            View rule = new View(this);
            rule.setBackgroundColor(Ui.SELECTION);
            col.addView(rule, new LinearLayout.LayoutParams(-1, 1));
        }
    }

    private static String top(String path) {
        int i = path.indexOf(" / ");
        return i < 0 ? path : path.substring(0, i);
    }

    private static String rest(String path) {
        int i = path.indexOf(" / ");
        return i < 0 ? "" : path.substring(i + 3);
    }

    private static String lower(String s) {
        return s.toLowerCase(Locale.UK);
    }
}
