package dev.zain.hourglass;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * One screen inside the shell ({@link MainActivity}): a tab, or a page pushed over the tabs.
 * render() rebuilds col from scratch; the shell calls show() when the page comes into view
 * (and on resume), so a page reads fresh state each time it's looked at.
 */
abstract class Page {
    final MainActivity s;
    final Ui ui;
    final LinearLayout col;
    final ScrollView scroll;

    Page(MainActivity s) {
        this.s = s;
        this.ui = s.ui;
        col = ui.column();
        scroll = makeScroll();
        scroll.setBackgroundColor(Ui.BG);
        scroll.setClipToPadding(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(col);
        scroll.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(32));
    }

    /** The scroll container; home swaps in one that can be pulled down. */
    ScrollView makeScroll() {
        return new ScrollView(s);
    }

    View view() {
        return scroll;
    }

    abstract void render();

    /** Coming into view: tabs on a switch, pages on push, everything on resume. */
    void show() {
        render();
    }

    /** Leaving view (tab switched away, page popped, activity paused). */
    void hide() {}

    /** A pushed page's "‹ cd .." line, popping it. */
    void back() {
        TextView b = ui.text("‹ cd ..", 12, Ui.FG_MID, false);
        b.setTextColor(Ui.pressText(Ui.FG_MID));
        b.setPadding(0, ui.dp(4), ui.dp(16), ui.dp(4));
        b.setOnClickListener(v -> s.pop());
        col.addView(b, new LinearLayout.LayoutParams(-2, -2));
    }

    /** "~/name $▊" with a blinking red cursor, and a dim line under it. */
    void prompt(String name, String sub, View right) {
        LinearLayout head = ui.row();
        head.setPadding(0, ui.dp(8), 0, 0);
        LinearLayout p = ui.row();
        p.addView(ui.text("~/" + name + " $", 12, Ui.FG_DIM, false));
        View cur = new View(s);
        cur.setBackgroundColor(Ui.RED);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ui.dp(9), ui.dp(17));
        cp.leftMargin = ui.dp(4);
        p.addView(cur, cp);
        Ui.blink(cur, 1100);
        head.addView(p, new LinearLayout.LayoutParams(0, -2, 1));
        if (right != null) head.addView(right);
        col.addView(head);
        if (sub != null) {
            TextView d = ui.text(sub, 11, Ui.FG_DIM, false);
            d.setPadding(0, ui.dp(8), 0, 0);
            col.addView(d);
        }
    }

    TextView hint(String text) {
        TextView t = ui.text(text, 10.5f, Ui.FG_DIM, false);
        t.setLineSpacing(0, 1.3f);
        t.setPadding(0, ui.dp(8), 0, 0);
        col.addView(t);
        return t;
    }
}
