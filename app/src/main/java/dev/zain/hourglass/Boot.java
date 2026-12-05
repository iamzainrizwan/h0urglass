package dev.zain.hourglass;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * The first open of the day: the logo lights column by column over its unlit dots, then a few
 * status lines type out (service, usage access, banks, helm, window). A tap skips it.
 */
@android.annotation.SuppressLint("ViewConstructor") // built in code only
final class Boot extends FrameLayout {
    /** One status line: name, value, and whether the value is good (blue), bad (red) or plain. */
    record Line(String name, String value, int color) {}

    private final DotView logo;
    private final LinearLayout lines;
    private final Ui ui;
    private final Runnable done;
    private boolean finished;

    Boot(Context c, Ui ui, Runnable done) {
        super(c);
        this.ui = ui;
        this.done = done;
        setBackgroundColor(Ui.BG);
        setClickable(true);
        LinearLayout col = ui.column();
        col.setGravity(Gravity.CENTER_VERTICAL);
        col.setPadding(ui.dp(34), 0, ui.dp(34), 0);
        logo = new DotView(c, "H0URGLASS", 5.4f, Ui.FG_BRIGHT).dim(0xff141414);
        logo.charColor(1, Ui.RED);
        logo.revealColumns(0);
        col.addView(logo);
        lines = ui.column();
        lines.setPadding(0, ui.dp(30), 0, 0);
        lines.setMinimumHeight(ui.dp(140));
        col.addView(lines);
        addView(col, new LayoutParams(-1, -1));
        setOnClickListener(v -> finish());
    }

    void play(List<Line> status) {
        int cols = logo.columns();
        for (int i = 0; i <= cols; i++) {
            int n = i;
            postDelayed(() -> { if (!finished) logo.revealColumns(n); }, i * 14L);
        }
        postDelayed(() -> line(status, 0), cols * 14L + 120);
    }

    private void line(List<Line> status, int i) {
        if (finished) return;
        if (i >= status.size()) { postDelayed(this::finish, 380); return; }
        Line l = status.get(i);
        TextView t = ui.text("", 11.5f, Ui.FG_MID, false);
        t.setPadding(0, ui.dp(4), 0, ui.dp(4));
        lines.addView(t);
        StringBuilder name = new StringBuilder("> " + l.name() + " ");
        while (name.length() < 18) name.append('.');
        name.append(' ');
        Ui.type(t, name, 160, () -> {
            SpannableStringBuilder b = new SpannableStringBuilder(name);
            int at = b.length();
            b.append(l.value());
            b.setSpan(new ForegroundColorSpan(l.color()), at, b.length(), 0);
            t.setText(b);
            postDelayed(() -> line(status, i + 1), 70);
        });
    }

    void finish() {
        if (finished) return;
        finished = true;
        if (done != null) done.run();
        animate().alpha(0).setDuration(350).withEndAction(() -> {
            if (getParent() instanceof android.view.ViewGroup g) g.removeView(this);
        }).start();
    }
}
