package dev.zain.hourglass;

import android.app.Activity;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * Rice look (~/rice/palette.md): true black, BlexMono, red accent, no green.
 * Contrast (WCAG AA on black): text is FG_DIM (#777, helm's text-dim, 4.7:1) or brighter;
 * RED (#cc2222, 3.8:1) only for icons, bars and borders, RED_BRIGHT for red text;
 * COMMENT and GREY0 only for decorative rules and the off-state dot.
 */
final class Ui {
    static final int BG = 0xff000000, SURFACE = 0xff0a0a0a, SELECTION = 0xff1a1a1a, GREY0 = 0xff222222;
    static final int FG = 0xffe0e0e0, FG_BRIGHT = 0xffffffff, FG_MID = 0xffa0a0a0, FG_DIM = 0xff777777, COMMENT = 0xff444444;
    static final int RED = 0xffcc2222, RED_BRIGHT = 0xffff4444, CRIMSON_DARK = 0xff8b0000;
    static final int BLUE_BRIGHT = 0xff5a9fd4, PURPLE_BRIGHT = 0xffa67cff;

    // Nerd Font (Font Awesome) glyphs bundled in BlexMono
    static final String HOURGLASS_START = "", HOURGLASS_HALF = "", HOURGLASS_END = "";
    static final String LOCK = "", UNLOCK = "", LINK = "", BAN = "", MOON = "";

    private static Typeface mono, monoBold;
    /** An activity, or the app context when drawing a widget offscreen. */
    final android.content.Context a;

    static synchronized Typeface font(android.content.Context c, boolean bold) {
        if (mono == null) {
            // in res/font (not assets) so the home-screen widgets can use them too
            mono = c.getResources().getFont(R.font.blex_regular);
            monoBold = c.getResources().getFont(R.font.blex_bold);
        }
        return bold ? monoBold : mono;
    }

    Ui(android.content.Context a) {
        this.a = a;
        font(a, false);
        if (a instanceof Activity act) act.getWindow().getDecorView().setBackgroundColor(BG);
    }

    /** Fade and rise each child in turn, for screens that should arrive rather than appear. */
    static void stagger(LinearLayout col, float rise, long step) {
        for (int i = 0; i < col.getChildCount(); i++) {
            View v = col.getChildAt(i);
            v.setAlpha(0);
            v.setTranslationY(rise);
            v.animate().alpha(1).translationY(0).setStartDelay(80 + i * step).setDuration(320)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(2)).start();
        }
    }

    /** Side-to-side shake, for wrong answers and doors that won't open. */
    static void shake(View v, float px) {
        android.animation.ObjectAnimator.ofFloat(v, "translationX", 0, -px, px, -px * .66f, px * .66f, -px * .33f, 0)
                .setDuration(380).start();
    }

    static final int TICK = 0, THUD = 1, TAP = 2;

    /** A haptic: TICK (light), THUD (landing), TAP (a beat). Follows the system touch-feedback setting. */
    static void buzz(View v, int kind) {
        int c = kind == TICK ? android.view.HapticFeedbackConstants.CLOCK_TICK
                : kind == TAP ? android.view.HapticFeedbackConstants.KEYBOARD_TAP
                : android.os.Build.VERSION.SDK_INT >= 30 ? android.view.HapticFeedbackConstants.CONFIRM
                : android.view.HapticFeedbackConstants.VIRTUAL_KEY;
        v.performHapticFeedback(c);
    }

    /** Flip an hourglass glyph half a turn. */
    static void flip(View v, long delay) {
        v.setRotation(0);
        v.animate().rotation(180).setStartDelay(delay).setDuration(650)
                .setInterpolator(new android.view.animation.AnticipateOvershootInterpolator(1.1f)).start();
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
        r.setPadding(0, dp(28), 0, dp(10));
        r.addView(text("── " + title + " ", 11, FG_DIM, false));
        View rule = new View(a);
        rule.setBackgroundColor(GREY0);
        r.addView(rule, new LinearLayout.LayoutParams(0, dp(1), 1));
        TextView right = text("", 11, FG_DIM, false);
        right.setPadding(dp(8), 0, 0, 0);
        r.addView(right);
        col.addView(r);
        return right;
    }

    /** Text colours for something that fills with its accent when pressed: black text while held. */
    static android.content.res.ColorStateList pressText(int normal) {
        return new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_pressed}, {}}, new int[]{BG, normal});
    }

    /**
     * Square box that fills with fill and turns its text black while pressed, like a terminal
     * selection. border 0 = no border; dashed for "info" boxes. Children that should flip to
     * black need setDuplicateParentStateEnabled and pressText colours (see invertText).
     */
    android.graphics.drawable.StateListDrawable invert(int border, int fill, boolean dashed) {
        GradientDrawable up = new GradientDrawable();
        up.setColor(0);
        if (border != 0) {
            if (dashed) up.setStroke(dp(1), border, dp(4), dp(3));
            else up.setStroke(dp(1), border);
        }
        GradientDrawable down = new GradientDrawable();
        down.setColor(fill);
        if (border != 0) down.setStroke(dp(1), fill);
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, down);
        s.addState(new int[]{}, up);
        s.setExitFadeDuration(120);
        return s;
    }

    /** Every TextView inside v turns black while v is pressed (keeping its own colour otherwise). */
    static void invertText(View v) {
        if (v instanceof TextView t) {
            t.setDuplicateParentStateEnabled(true);
            t.setTextColor(pressText(t.getCurrentTextColor()));
        } else if (v instanceof android.view.ViewGroup g) {
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (!(c instanceof TextView)) c.setDuplicateParentStateEnabled(true);
                invertText(c);
            }
        }
    }

    /** A pressable square button: its accent border and text, filling with the accent on press. */
    TextView button(String label, int color) {
        TextView b = text(label, 13, color, false);
        b.setTextColor(pressText(color));
        b.setBackground(invert(color == FG_MID ? GREY0 : color, color == FG_MID ? FG : color, false));
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), dp(14), dp(14), dp(14));
        return b;
    }

    /** "> label ............ ›" style button: label left, arrow right, inverting on press. */
    LinearLayout bigButton(String label, int color) {
        LinearLayout r = row();
        r.setPadding(dp(14), dp(13), dp(14), dp(13));
        r.addView(text("> " + label, 13, color, false), new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(text("›", 13, color, false));
        r.setBackground(invert(color, color, false));
        r.setClickable(true);
        invertText(r);
        return r;
    }

    /** A box with its title (and an optional right label) cut into the top border, like a tmux pane. */
    record Pane(android.widget.FrameLayout root, LinearLayout body, TextView title, TextView right) {}

    Pane pane(String title, String right) {
        android.widget.FrameLayout f = new android.widget.FrameLayout(a);
        LinearLayout body = column();
        GradientDrawable box = new GradientDrawable();
        box.setColor(0);
        box.setStroke(dp(1), GREY0);
        body.setBackground(box);
        body.setPadding(dp(16), dp(18), dp(16), dp(15));
        android.widget.FrameLayout.LayoutParams bp = new android.widget.FrameLayout.LayoutParams(-1, -2);
        bp.topMargin = dp(8);
        f.addView(body, bp);
        TextView t = text("─ " + title, 11, FG_DIM, false);
        t.setBackgroundColor(BG);
        t.setPadding(dp(6), 0, dp(6), 0);
        android.widget.FrameLayout.LayoutParams tp = new android.widget.FrameLayout.LayoutParams(-2, dp(16));
        tp.leftMargin = dp(10);
        t.setGravity(Gravity.CENTER_VERTICAL);
        f.addView(t, tp);
        TextView r = text(right == null ? "" : right, 11, FG_DIM, false);
        r.setBackgroundColor(BG);
        r.setPadding(dp(6), 0, dp(6), 0);
        r.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.FrameLayout.LayoutParams rp = new android.widget.FrameLayout.LayoutParams(-2, dp(16), Gravity.END);
        rp.rightMargin = dp(10);
        f.addView(r, rp);
        r.setVisibility(right == null || right.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        return new Pane(f, body, t, r);
    }

    /** Adds a pane to col with the usual gap above it. */
    Pane pane(LinearLayout col, String title, String right) {
        Pane p = pane(title, right);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(16);
        col.addView(p.root(), lp);
        return p;
    }

    static void setRight(Pane p, String s, int color) {
        p.right().setText(s);
        p.right().setTextColor(color);
        p.right().setVisibility(s == null || s.isEmpty() ? View.INVISIBLE : View.VISIBLE);
    }

    /** A dotted rule that fills the space between a settings row's name and its value. */
    static final class Leader extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;

        Leader(android.content.Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            paint.setColor(COMMENT);
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            float y = getHeight() - d * 4, step = d * 3;
            for (float x = d; x < getWidth(); x += step) c.drawCircle(x, y, d * 0.5f, paint);
        }
    }

    /**
     * name ........ value: a settings row. sub (optional) is a dim second line under the name.
     * value may be null (a bare row). Pressing the row lights its background.
     */
    LinearLayout leader(String name, String sub, View value) {
        LinearLayout r = row();
        // text values sit on the name's baseline; controls (toggles, steppers) centre on the row
        r.setGravity(value == null || value instanceof TextView && !(value.getBackground() != null) ? Gravity.BOTTOM : Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(11), 0, dp(11));
        LinearLayout k = column();
        k.addView(text(name, 13, FG, false));
        if (sub != null && !sub.isEmpty()) {
            TextView s = text(sub, 10, FG_DIM, false);
            s.setPadding(0, dp(3), 0, 0);
            k.addView(s);
        }
        r.addView(k, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(12), 1);
        lp.leftMargin = dp(8);
        lp.rightMargin = dp(8);
        lp.bottomMargin = dp(1);
        r.addView(new Leader(a), lp);
        if (value != null) r.addView(value);
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed}, new android.graphics.drawable.ColorDrawable(SURFACE));
        bg.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
        r.setBackground(bg);
        return r;
    }

    /** name ........ value text (dim, or blue when ok). */
    LinearLayout leader(String name, String sub, String value, int color) {
        return leader(name, sub, text(value, 11, color, false));
    }

    /** "on" filled red / "off" outlined: a two-state control. */
    TextView toggle(boolean on) {
        TextView t = text(on ? "on" : "off", 11, on ? BG : FG_DIM, false);
        GradientDrawable b = new GradientDrawable();
        b.setColor(on ? RED : 0);
        b.setStroke(dp(1), on ? RED : GREY0);
        t.setBackground(b);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(44));
        t.setPadding(dp(6), dp(2), dp(6), dp(2));
        return t;
    }

    /** "[-] value [+]": minus and plus run the given actions. */
    LinearLayout stepper(String value, Runnable minus, Runnable plus) {
        LinearLayout r = row();
        TextView m = text("[-]", 12, FG_MID, false), p = text("[+]", 12, FG_MID, false);
        for (TextView b : new TextView[]{m, p}) {
            b.setPadding(dp(6), dp(4), dp(6), dp(4));
            b.setTextColor(pressText(FG_MID));
            b.setBackground(invert(0, FG, false));
        }
        m.setOnClickListener(v -> minus.run());
        p.setOnClickListener(v -> plus.run());
        TextView val = text(value, 12, FG_BRIGHT, false);
        val.setGravity(Gravity.CENTER);
        val.setMinWidth(dp(40));
        r.addView(m);
        r.addView(val);
        r.addView(p);
        return r;
    }

    /** A filter chip: purple fill when on. */
    TextView chip(String label, boolean on, int accent) {
        TextView c = text(label, 11, on ? BG : FG_MID, false);
        GradientDrawable b = new GradientDrawable();
        b.setColor(on ? accent : 0);
        b.setStroke(dp(1), on ? accent : GREY0);
        c.setBackground(b);
        c.setPadding(dp(8), dp(4), dp(8), dp(4));
        return c;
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
            TextView t = text(tag, 10, RED_BRIGHT, false);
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
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        // thin red thumb, no track, fades out when still; hidden where it can't be styled
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            GradientDrawable thumb = new GradientDrawable();
            thumb.setColor(RED);
            thumb.setSize(dp(2), dp(40));
            scroll.setVerticalScrollbarThumbDrawable(thumb);
            scroll.setVerticalScrollbarTrackDrawable(null);
            scroll.setScrollBarSize(dp(2));
            scroll.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
            scroll.setScrollbarFadingEnabled(true);
            scroll.setScrollBarDefaultDelayBeforeFade(400);
        } else {
            scroll.setVerticalScrollBarEnabled(false);
        }
        scroll.addView(col);
        // base padding up front: before Android 15 the window keeps its insets, so the listener may never fire
        scroll.setPadding(dp(20), dp(24), dp(20), dp(32));
        scroll.setOnApplyWindowInsetsListener((v, in) -> {
            int[] bars = Ui.bars(in, false);
            v.setPadding(dp(20) + bars[0], dp(24) + bars[1], dp(20) + bars[2], dp(32) + bars[3]);
            return Ui.consumed(in);
        });
        return scroll;
    }

    static String mins(long ms) {
        long m = Math.round(ms / 60_000.0);
        return m < 60 ? m + "m" : (m / 60) + "h" + String.format(Locale.UK, "%02d", m % 60);
    }

    /**
     * A rice-styled pick list in place of Android's default dialog: black square card, hairline
     * border, dim title, rows in BlexMono; the checked row (if any) is purple with a ">".
     */
    void menu(String title, String[] items, int checked, java.util.function.IntConsumer pick) {
        android.app.Dialog d = new android.app.Dialog(a);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout card = column();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG);
        bg.setStroke(dp(1), GREY0);
        card.setBackground(bg);
        card.setPadding(dp(20), dp(18), dp(20), dp(10));
        TextView t = text(title, 12, FG_DIM, false);
        t.setPadding(0, 0, 0, dp(8));
        card.addView(t);
        LinearLayout rows = column();
        for (int i = 0; i < items.length; i++) {
            boolean on = i == checked;
            TextView r = text((on ? "> " : "  ") + items[i], 14, on ? PURPLE_BRIGHT : FG, false);
            r.setPadding(0, dp(12), 0, dp(12));
            r.setLineSpacing(0, 1.2f);
            int which = i;
            r.setOnClickListener(v -> { d.dismiss(); pick.accept(which); });
            rows.addView(r);
            if (i < items.length - 1) {
                View rule = new View(a);
                rule.setBackgroundColor(SELECTION);
                rows.addView(rule, new LinearLayout.LayoutParams(-1, dp(1)));
            }
        }
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(rows);
        card.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        d.setContentView(card);
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            int width = Math.min(a.getResources().getDisplayMetrics().widthPixels - dp(48), dp(380));
            w.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setDimAmount(0.7f);
        }
        d.show();
        // keep tall lists (contents) inside the screen
        int max = (int) (a.getResources().getDisplayMetrics().heightPixels * 0.7f);
        sv.post(() -> { if (sv.getHeight() > max) sv.getLayoutParams().height = max; sv.requestLayout(); });
    }

    /** A terminal-style title: dim "~ $ " prompt, the word, and a blinking block cursor. */
    LinearLayout prompt(String word, float sp) {
        LinearLayout r = row();
        r.setGravity(android.view.Gravity.BOTTOM);
        r.addView(text("~ $ ", sp * 0.55f, FG_DIM, false));
        r.addView(text(word, sp, FG_BRIGHT, true));
        TextView cursor = text("▊", sp * 0.9f, RED, false);
        cursor.setPadding(dp(3), 0, 0, 0);
        r.addView(cursor);
        blink(cursor, 1100);
        return r;
    }

    /** A blocked app's name with a slightly offset red copy behind it, like a misregistered print. */
    android.widget.FrameLayout split(String word, float sp) {
        android.widget.FrameLayout f = new android.widget.FrameLayout(a);
        TextView ghost = text(word, sp, RED, true);
        ghost.setAlpha(0.75f);
        ghost.setTranslationX(dp(2.5f));
        ghost.setTranslationY(dp(1));
        f.addView(ghost);
        f.addView(text(word, sp, FG_BRIGHT, true));
        return f;
    }

    /** Hard on/off blink (a terminal cursor), forever. */
    static void blink(View v, long periodMs) {
        android.animation.ObjectAnimator b = android.animation.ObjectAnimator.ofFloat(v, "alpha", 1f, 1f, 0f, 0f);
        b.setDuration(periodMs);
        b.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        b.start();
    }

    /**
     * Type text into t a character at a time behind a block cursor, at cps characters a second;
     * then() runs once it's all there. A newer type() on the same view cancels this one.
     */
    static void type(TextView t, CharSequence text, int cps, Runnable then) {
        Object token = new Object();
        t.setTag(token);
        long step = Math.max(4, 1000 / Math.max(1, cps));
        for (int i = 0; i <= text.length(); i++) {
            int n = i;
            t.postDelayed(() -> {
                if (t.getTag() != token) return;
                if (n < text.length()) {
                    android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(text.subSequence(0, n));
                    b.append("▌");
                    t.setText(b);
                } else {
                    t.setText(text);
                    if (then != null) then.run();
                }
            }, n * step);
        }
    }

    /** InputStream.transferTo needs Android 13; this works everywhere. */
    static long copy(java.io.InputStream in, java.io.OutputStream out) throws java.io.IOException {
        byte[] buf = new byte[16384];
        long n = 0;
        for (int r; (r = in.read(buf)) != -1; n += r) out.write(buf, 0, r);
        return n;
    }

    /** System-bar insets as {left, top, right, bottom}; the Insets API is Android 11+, so older phones use the legacy getters. */
    @SuppressWarnings("deprecation")
    static int[] bars(WindowInsets in, boolean withIme) {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            int types = WindowInsets.Type.systemBars() | (withIme ? WindowInsets.Type.ime() : 0);
            android.graphics.Insets i = in.getInsets(types);
            return new int[]{i.left, i.top, i.right, i.bottom};
        }
        return new int[]{in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom()};
    }

    /** What an insets listener returns once it has used the insets (CONSUMED is Android 11+). */
    @SuppressWarnings("deprecation")
    static WindowInsets consumed(WindowInsets in) {
        return android.os.Build.VERSION.SDK_INT >= 30 ? WindowInsets.CONSUMED : in.consumeSystemWindowInsets();
    }

    /** A duration as its biggest unit: 2m, 5h, 3d. */
    static String span(long ms) {
        long m = Math.max(1, Math.round(ms / 60_000.0));
        if (m < 60) return m + "m";
        if (m < 48 * 60) return Math.round(m / 60.0) + "h";
        return Math.round(m / 1440.0) + "d";
    }

    static String hhmm(int minutesOfDay) {
        return String.format(Locale.UK, "%02d:%02d", minutesOfDay / 60 % 24, minutesOfDay % 60);
    }
}
