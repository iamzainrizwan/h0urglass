package dev.zain.hourglass;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/** Rice look (~/rice/palette.md): true black, BlexMono, red accent, no green. */
final class Ui {
    static final int BG = 0xff000000, SURFACE = 0xff0a0a0a, SELECTION = 0xff1a1a1a, GREY0 = 0xff222222;
    static final int FG = 0xffe0e0e0, FG_BRIGHT = 0xffffffff, FG_MID = 0xffa0a0a0, FG_DIM = 0xff666666, COMMENT = 0xff444444;
    static final int RED = 0xffcc2222, RED_BRIGHT = 0xffff4444, CRIMSON_DARK = 0xff8b0000;
    static final int BLUE_BRIGHT = 0xff5a9fd4, PURPLE_BRIGHT = 0xffa67cff;

    private static Typeface mono, monoBold;
    final Activity a;

    Ui(Activity a) {
        this.a = a;
        if (mono == null) {
            mono = Typeface.createFromAsset(a.getAssets(), "BlexMonoNerdFontMono-Regular.ttf");
            monoBold = Typeface.createFromAsset(a.getAssets(), "BlexMonoNerdFontMono-Bold.ttf");
        }
        a.getWindow().getDecorView().setBackgroundColor(BG);
    }

    int dp(float v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    Typeface mono() {
        return mono;
    }

    TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(bold ? monoBold : mono);
        t.setIncludeFontPadding(false);
        return t;
    }

    LinearLayout row() {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    LinearLayout column() {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        return c;
    }

    /** "── title ─────── right": returns the right-hand label (empty unless set). */
    TextView section(LinearLayout col, String title) {
        LinearLayout r = row();
        r.setPadding(0, dp(28), 0, dp(12));
        r.addView(text("── " + title + " ", 12, COMMENT, false));
        View rule = new View(a);
        rule.setBackgroundColor(GREY0);
        r.addView(rule, new LinearLayout.LayoutParams(0, dp(1), 1));
        TextView right = text("", 12, FG_DIM, false);
        right.setPadding(dp(8), 0, 0, 0);
        r.addView(right);
        col.addView(r);
        return right;
    }

    TextView button(String label, int color) {
        TextView b = text(label, 13, color, false);
        GradientDrawable box = new GradientDrawable();
        box.setStroke(dp(1), color == FG_MID ? GREY0 : color);
        box.setColor(SURFACE);
        b.setBackground(box);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), dp(14), dp(14), dp(14));
        return b;
    }

    void addButton(LinearLayout col, TextView b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(12);
        col.addView(b, p);
    }

    View bar(float f, int color) {
        f = Math.max(0, Math.min(1, f));
        LinearLayout track = new LinearLayout(a);
        track.setBackgroundColor(SELECTION);
        View fill = new View(a);
        fill.setBackgroundColor(color);
        track.addView(fill, new LinearLayout.LayoutParams(0, -1, f));
        track.addView(new View(a), new LinearLayout.LayoutParams(0, -1, 1 - f));
        return track;
    }

    /** label | bar | value | tag, all on one line. */
    LinearLayout barRow(String label, int labelDp, float f, int barColor, String value, String tag, boolean hi) {
        LinearLayout r = row();
        r.setPadding(0, dp(5), 0, dp(5));
        TextView l = text(label, 12, hi ? FG : FG_MID, false);
        l.setSingleLine(true);
        l.setEllipsize(android.text.TextUtils.TruncateAt.END);
        r.addView(l, new LinearLayout.LayoutParams(dp(labelDp), -2));
        r.addView(bar(f, barColor), new LinearLayout.LayoutParams(0, dp(6), 1));
        TextView v = text(value, 12, hi ? FG : FG_MID, false);
        v.setGravity(Gravity.END);
        r.addView(v, new LinearLayout.LayoutParams(dp(56), -2));
        if (tag != null) {
            TextView t = text(tag, 10, RED, false);
            t.setGravity(Gravity.END);
            r.addView(t, new LinearLayout.LayoutParams(dp(40), -2));
        }
        return r;
    }

    /** Scrolling page that pads itself clear of the status and nav bars (targetSdk 35 is edge-to-edge). */
    ScrollView page(LinearLayout col) {
        ScrollView scroll = new ScrollView(a);
        scroll.setBackgroundColor(BG);
        scroll.setClipToPadding(false);
        scroll.addView(col);
        scroll.setOnApplyWindowInsetsListener((v, in) -> {
            var bars = in.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(dp(20) + bars.left, dp(24) + bars.top, dp(20) + bars.right, dp(32) + bars.bottom);
            return WindowInsets.CONSUMED;
        });
        return scroll;
    }

    static String mins(long ms) {
        long m = Math.round(ms / 60_000.0);
        return m < 60 ? m + "m" : (m / 60) + "h" + String.format(Locale.UK, "%02d", m % 60);
    }

    static String hhmm(int minutesOfDay) {
        return String.format(Locale.UK, "%02d:%02d", minutesOfDay / 60 % 24, minutesOfDay % 60);
    }
}
