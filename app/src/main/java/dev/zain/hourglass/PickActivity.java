package dev.zain.hourglass;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pick the cards quizzes ask (see {@link Picks}): each RemNote module with its weeks, a week
 * opening to its topics, then the decks' topics. Every tap is saved; nothing picked means
 * every card.
 */
public class PickActivity extends Activity {
    private Ui ui;
    private LinearLayout col;
    private ScrollView scroll;
    private List<String> leaves;
    private Set<String> picks;
    private final Set<String> open = new HashSet<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        col = ui.column();
        scroll = ui.page(col);
        scroll.setOnApplyWindowInsetsListener((v, in) -> {
            int[] bars = Ui.bars(in, false);
            v.setPadding(ui.dp(20) + bars[0], ui.dp(24) + bars[1], ui.dp(20) + bars[2], ui.dp(24) + bars[3]);
            return Ui.consumed(in);
        });
        setContentView(scroll);
        leaves = leaves(this);
        picks = Config.picks(this);
        if (b != null) {
            List<String> was = b.getStringArrayList("open");
            if (was != null) open.addAll(was);
        }
        render();
        if (b != null) scroll.post(() -> scroll.scrollTo(0, b.getInt("y")));
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putStringArrayList("open", new ArrayList<>(open));
        b.putInt("y", scroll.getScrollY());
    }

    /** Every card's key: RemNote's in outline order, then the decks'. */
    static List<String> leaves(Activity a) {
        List<String> out = RemCards.keys(a);
        out.addAll(Cards.keys(a));
        return out;
    }

    /** How many of these cards are picked. */
    static int count(Set<String> picks, List<String> leaves) {
        int n = 0;
        for (String l : leaves) if (Picks.has(picks, l)) n++;
        return n;
    }

    private void render() {
        int y = scroll.getScrollY();
        col.removeAllViews();
        LinearLayout head = ui.row();
        TextView close = ui.text("[x]", 12, Ui.FG_MID, false);
        close.setTextColor(Ui.pressText(Ui.FG_MID));
        close.setPadding(ui.dp(4), ui.dp(2), ui.dp(4), ui.dp(2));
        close.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams xp = new LinearLayout.LayoutParams(-2, -2);
        xp.leftMargin = -ui.dp(4);
        head.addView(close, xp);
        TextView t = ui.text("cards to ask", 12, Ui.FG_DIM, false);
        t.setPadding(ui.dp(10), 0, 0, 0);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        int n = count(picks, leaves);
        head.addView(ui.text((n == 0 ? leaves.size() : n) + " cards", 12, Ui.PURPLE_BRIGHT, true));
        col.addView(head);
        TextView note = ui.text("for refreshes, boosts and practice on \"all\". picked cards that aren't due are asked too.", 11, Ui.FG_DIM, false);
        note.setLineSpacing(0, 1.3f);
        note.setPadding(0, ui.dp(14), 0, ui.dp(6));
        col.addView(note);
        row("everything", n == 0 ? 'x' : ' ', leaves.size(), 0, () -> save(new HashSet<>()), null, false);

        for (String module : Picks.children("rem", leaves)) {
            ui.section(col, Picks.name(module).toLowerCase(Locale.UK)).setText("remnote");
            node(module, "all of " + Picks.name(module), 0, false);
            for (String week : Picks.children(module, leaves)) {
                node(week, Picks.name(week), 0, true);
                if (open.contains(week)) for (String topic : Picks.children(week, leaves)) node(topic, Picks.name(topic), 1, false);
            }
        }
        Set<String> topics = Picks.children("deck", leaves);
        if (!topics.isEmpty()) {
            ui.section(col, "decks").setText("topics");
            for (String topic : topics) node(topic, Picks.name(topic), 0, false);
        }
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void save(Set<String> next) {
        picks = next;
        Config.setPicks(this, next);
        render();
    }

    private void node(String key, String name, int depth, boolean opens) {
        int n = 0;
        for (String c : leaves) if (Picks.has(Set.of(key), c)) n++;
        Runnable fold = !opens ? null : () -> { if (!open.remove(key)) open.add(key); render(); };
        row(name.isEmpty() ? "(no heading)" : name, Picks.state(picks, key, leaves), n, depth,
                () -> save(Picks.toggle(picks, key, leaves)), fold, open.contains(key));
    }

    /** "[x] name ..... 24 ›": the row ticks, the count and arrow on the right open a week's topics. */
    private void row(String name, char state, int n, int depth, Runnable tick, Runnable fold, boolean opened) {
        LinearLayout r = ui.row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(ui.dp(depth * 30), 0, 0, 0);
        TextView box = ui.text("[" + state + "]", 13, state == ' ' ? Ui.FG_DIM : Ui.PURPLE_BRIGHT, false);
        box.setMinWidth(ui.dp(34));
        r.addView(box);
        TextView t = ui.text(name.toLowerCase(Locale.UK).replaceAll(":$", ""), 13, state == ' ' ? Ui.FG_MID : Ui.FG, false);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(0, ui.dp(12), 0, ui.dp(12));
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        // the arrow keeps its column on rows without one, so the counts line up
        LinearLayout more = ui.row();
        more.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        more.setPadding(ui.dp(14), ui.dp(12), 0, ui.dp(12));
        more.addView(ui.text(String.valueOf(n), 11, Ui.FG_DIM, false));
        TextView arrow = ui.text(fold == null ? "" : opened ? "−" : "+", 14, Ui.PURPLE_BRIGHT, false);
        arrow.setGravity(Gravity.END);
        more.addView(arrow, new LinearLayout.LayoutParams(ui.dp(22), -2));
        if (fold != null) {
            more.setContentDescription(opened ? "hide topics" : "show topics");
            more.setOnClickListener(v -> fold.run());
        }
        r.addView(more);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed}, new ColorDrawable(Ui.SURFACE));
        r.setBackground(bg);
        r.setOnClickListener((View v) -> tick.run());
        col.addView(r);
    }
}
