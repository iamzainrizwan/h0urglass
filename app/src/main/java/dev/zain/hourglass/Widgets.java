package dev.zain.hourglass;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.net.Uri;
import android.view.View;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The home-screen widgets: hero (5x1, date + helm), time (3x2, screen time and each limited
 * app's bank), learn (5x3, a due card answered in place). All drawing lives here; the
 * providers only route callbacks. Refreshed by the service (see GateService) as banks move.
 */
final class Widgets {
    static final String ANSWER = "dev.zain.hourglass.widget.ANSWER", NEXT = "dev.zain.hourglass.widget.NEXT";
    private static final ExecutorService BG = Executors.newSingleThreadExecutor();
    private static final int[] OPT = {R.id.opt0, R.id.opt1, R.id.opt2, R.id.opt3};
    /** The "option" index an idk tap sends. */
    private static final int IDK = 9;

    /** Redraw every placed widget, off the main thread (helm and usage queries block). */
    static void updateAll(Context c) {
        Context app = c.getApplicationContext();
        BG.execute(() -> {
            try {
                AppWidgetManager m = AppWidgetManager.getInstance(app);
                for (int id : ids(app, m, HeroWidget.class)) m.updateAppWidget(id, hero(app, size(app, m, id, 320, 60)));
                for (int id : ids(app, m, TimeWidget.class)) m.updateAppWidget(id, time(app, size(app, m, id, 180, 110)));
                for (int id : ids(app, m, LearnWidget.class)) m.updateAppWidget(id, learn(app, id, size(app, m, id, 320, 180)));
            } catch (Throwable e) {
                Crash.note("widgets", e);
            }
        });
    }

    /*
     * Launchers draw widget text in system fonts only, so each widget is built from the app's own
     * views (panes, dot text, dot bars) offscreen and handed over as bitmaps, sized to the widget.
     */

    /** The widget's size in px (portrait: min width, max height), or the given dp if unknown. */
    private static int[] size(Context c, AppWidgetManager m, int id, int wDp, int hDp) {
        android.os.Bundle o = m.getAppWidgetOptions(id);
        int w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0), h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
        float d = c.getResources().getDisplayMetrics().density;
        return new int[]{Math.round((w > 0 ? w : wDp) * d), Math.round((h > 0 ? h : hDp) * d)};
    }

    /** Lay v out at width w (and height h, or its own height when h is 0) and draw it. */
    static Bitmap snap(View v, int w, int h) {
        int ws = w > 0 ? View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY) : View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        v.measure(ws, h > 0 ? View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY) : View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int mw = Math.max(1, v.getMeasuredWidth()), mh = Math.max(1, v.getMeasuredHeight());
        v.layout(0, 0, mw, mh);
        Bitmap b = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        return b;
    }

    private static int measuredHeight(View v, int w) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return v.getMeasuredHeight();
    }

    /**
     * The dot glass for the bank that matters now: the limited app in front if there is one,
     * else the given lowest bank (MAX_VALUE: none). One grain per minute left, up to a full bulb.
     */
    static Bitmap glass(Context c, long lowestLeftMs) {
        String front = GateService.inFront();
        long left = lowestLeftMs;
        if (front != null) {
            String id = Config.budgetOf(c, front);
            if (Config.allowance(c, id) > 0) left = Math.max(0, Budget.left(c, id));
        }
        float pitch = 2 * c.getResources().getDisplayMetrics().density;
        if (left == Long.MAX_VALUE) return DotGlass.bitmap(pitch, 1f, Ui.FG_DIM);
        int grains = (int) Math.min(DotGlass.CAP, Math.round(left / 60_000.0));
        return DotGlass.bitmap(pitch, grains / (float) DotGlass.CAP, grains <= 5 ? Ui.RED_BRIGHT : Ui.RED);
    }

    private static ImageView image(Context c, Bitmap b) {
        ImageView v = new ImageView(c);
        v.setImageBitmap(b);
        return v;
    }

    private static int[] ids(Context c, AppWidgetManager m, Class<?> cls) {
        return m.getAppWidgetIds(new ComponentName(c, cls));
    }

    private static PendingIntent open(Context c, Intent i, int code) {
        return PendingIntent.getActivity(c, code, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    // ── hero (5x1, on the wallpaper): the date in dots; helm's block now and next

    static RemoteViews hero(Context c, int[] px) {
        Ui ui = new Ui(c);
        LinearLayout root = ui.column();
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        String date = new SimpleDateFormat("EEE d MMM", Locale.UK).format(new Date()).toUpperCase(Locale.UK);
        root.addView(new DotView(c, date, 3.4f, Ui.FG_BRIGHT)); // the glass lives on the time widget only

        boolean helm = Config.helmBases(c).length > 0;
        if (helm) {
            Helm.Status h = Helm.recent(c, 4 * 60_000L);
            int nowMin = Config.minutesOfDay(System.currentTimeMillis());
            LinearLayout line = ui.row();
            line.setGravity(Gravity.CENTER_VERTICAL);
            TextView now = ui.text("", 11, Ui.PURPLE_BRIGHT, false);
            now.setSingleLine(true);
            now.setEllipsize(android.text.TextUtils.TruncateAt.END);
            TextView right = ui.text("", 11, Ui.FG_DIM, false);
            DotCells bar = null;
            if (h != null && h.nowLabel() != null && h.nowTo() > nowMin) {
                now.setText(h.nowLabel());
                right.setText(Ui.mins((h.nowTo() - nowMin) * 60_000L) + " left");
                float done = (float) (nowMin - h.nowFrom()) / Math.max(1, h.nowTo() - h.nowFrom());
                bar = DotCells.bar(c, 40, Math.round(40 * Math.max(0, Math.min(1, done))), Ui.PURPLE_BRIGHT);
            } else {
                now.setTextColor(Ui.FG_MID);
                now.setText(h == null ? (Helm.beforeCutoff() ? "nothing before 05:00" : "helm unreachable")
                        : h.nextLabel() == null ? "free · nothing else today" : "free · next " + h.nextLabel());
                if (h != null && h.nextLabel() != null) right.setText(Ui.hhmm(h.nextFrom()));
            }
            line.addView(now, new LinearLayout.LayoutParams(0, -2, 1));
            line.addView(right);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = ui.dp(10);
            root.addView(line, lp);
            if (bar != null) {
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
                bp.topMargin = ui.dp(7);
                root.addView(bar, bp);
            }
        }
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_img);
        v.setImageViewBitmap(R.id.img, snap(root, px[0], px[1]));
        v.setOnClickPendingIntent(R.id.root, helm
                ? open(c, new Intent(Intent.ACTION_VIEW, Uri.parse(Config.helmBases(c)[0].replaceAll("/api/?$", "/"))), 1)
                : open(c, new Intent(c, MainActivity.class).putExtra("tab", "learn"), 1));
        return v;
    }

    // ── time (3x2): a pane with today's total, the glass, and each limited app's bank

    static RemoteViews time(Context c, int[] px) {
        Ui ui = new Ui(c);
        Usage.Day today = Usage.today(c);
        Ui.Pane p = ui.pane("screen time", today.pickups() + " pickups");
        frame(p);
        LinearLayout head = ui.row();
        head.setGravity(Gravity.BOTTOM);
        String total = Ui.mins(today.total()).toUpperCase(Locale.UK);
        DotView big = new DotView(c, total, 3.6f, Ui.FG_BRIGHT);
        for (int i = 0; i < total.length(); i++) if (Character.isLetter(total.charAt(i))) big.charColor(i, Ui.FG_MID);
        head.addView(big, new LinearLayout.LayoutParams(0, -2, 1));
        p.body().addView(head);

        TreeMap<String, String> apps = new TreeMap<>(); // limited budgets (installed apps and short form), by name
        for (String id : Config.limited(c))
            if (Config.SHORT.equals(id) || c.getPackageManager().getLaunchIntentForPackage(id) != null) apps.put(Config.label(c, id), id);
        long tightest = Long.MAX_VALUE;
        for (String id : apps.values()) {
            Budget.Status b = Budget.status(c, id);
            boolean out = b.left() <= 0, locked = out && b.deposited() == 0;
            tightest = Math.min(tightest, Math.max(0, b.left()));
            LinearLayout r = ui.column();
            LinearLayout l = ui.row();
            TextView name = ui.text(Config.label(c, id), 10.5f, Ui.FG_MID, false);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            l.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            l.addView(ui.text(locked ? "locked" : out ? "out" : Ui.mins(b.left()) + " left", 10.5f, out ? Ui.RED_BRIGHT : Ui.FG_BRIGHT, false));
            r.addView(l);
            float frac = b.deposited() == 0 ? 0 : Math.max(0, Math.min(1, (float) b.left() / b.deposited()));
            boolean low = frac < 0.25f && !out;
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
            bp.topMargin = ui.dp(5);
            r.addView(DotCells.bar(c, 24, Math.round(24 * frac), low || out ? Ui.RED_BRIGHT : Ui.RED), bp);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            rp.topMargin = ui.dp(10);
            p.body().addView(r, rp);
            if (measuredHeight(p.root(), px[0]) > px[1]) { p.body().removeView(r); break; } // only as many as fit
        }
        head.addView(image(c, glass(c, tightest)));
        // the next refresh sits on the pane's floor, under however many banks fit
        p.body().addView(new View(c), new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout foot = ui.row();
        foot.addView(ui.text("refresh " + Config.nextWindowLabel(), 10, Ui.FG_DIM, false), new LinearLayout.LayoutParams(0, -2, 1));
        long now = System.currentTimeMillis();
        foot.addView(ui.text("in " + Ui.mins(Config.windowStart(now) + Config.WINDOW_HOURS * 3600_000L - now), 10, Ui.FG_DIM, false));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, -2);
        fp.topMargin = ui.dp(8);
        p.body().addView(foot, fp);
        while (measuredHeight(p.root(), px[0]) > px[1] && p.body().getChildCount() > 3) p.body().removeViewAt(p.body().getChildCount() - 3); // make room for it
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_img);
        v.setImageViewBitmap(R.id.img, snap(p.root(), px[0], px[1]));
        v.setOnClickPendingIntent(R.id.root, open(c, new Intent(c, MainActivity.class), 2));
        return v;
    }

    /** A widget-sized pane: no gap above, and the box fills the widget. */
    private static void frame(Ui.Pane p) {
        android.widget.FrameLayout.LayoutParams bp = (android.widget.FrameLayout.LayoutParams) p.body().getLayoutParams();
        bp.height = -1;
        p.body().setPadding(p.body().getPaddingLeft(), p.body().getPaddingTop() - 4, p.body().getPaddingRight(), p.body().getPaddingBottom());
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.BG);
        bg.setStroke(Math.round(p.body().getResources().getDisplayMetrics().density), Ui.GREY0);
        p.body().setBackground(bg);
    }

    // ── learn: a spaced-repetition card with its four options; tap one to answer in place

    private static SharedPreferences state(Context c) {
        return c.getSharedPreferences("widgets", Context.MODE_PRIVATE);
    }

    private static final char SEP = '\u001f';

    /** An unanswered card is swapped after this long, so the widget doesn't sit on one card all day. */
    private static final long STALE_MS = 3 * 3600_000L;
    /** An answered card is swapped for the next after this long, without waiting for "next". */
    private static final long ANSWERED_MS = 20 * 60_000L;

    /** Drop the widget's card if it's gone stale: answered elsewhere, out of the decks, or simply old. */
    private static void resync(Context c, int id) {
        SharedPreferences s = state(c);
        String q = s.getString("q" + id, null);
        if (q == null) return;
        long now = System.currentTimeMillis();
        boolean answered = s.getInt("p" + id, -1) >= 0;
        boolean stale = answered ? now - s.getLong("pa" + id, 0) > ANSWERED_MS
                : !Cards.stamp(c, q).equals(s.getString("s" + id, "")) // answered in the app (or anywhere) since
                || !Cards.inDeck(c, q) || now - s.getLong("d" + id, 0) > STALE_MS;
        if (stale) s.edit().remove("q" + id).apply();
    }

    /** The card a widget is showing; dealt (and remembered) when it has none. */
    private static Cards.Card card(Context c, int id) {
        SharedPreferences s = state(c);
        String q = s.getString("q" + id, null);
        if (q == null) {
            Cards.Card k = Cards.nextText(c);
            if (k == null) return null;
            s.edit().putString("q" + id, k.question()).putString("a" + id, k.answer()).putString("t" + id, k.topic())
                    .putString("x" + id, k.why()).putString("o" + id, String.join(String.valueOf(SEP), k.options()))
                    .putInt("p" + id, -1).putString("s" + id, Cards.stamp(c, k.question())).putLong("d" + id, System.currentTimeMillis()).apply();
            return k;
        }
        List<String> opts = List.of(s.getString("o" + id, "").split(String.valueOf(SEP), -1));
        return new Cards.Card(s.getString("t" + id, ""), q, s.getString("a" + id, ""), opts, s.getString("x" + id, ""));
    }

    /** One option box, as in the quiz: its letter, then the answer, at width w (and height h if > 0). */
    private static Bitmap option(Ui ui, int i, CharSequence text, int w, int h) {
        LinearLayout r = ui.row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable b = new GradientDrawable();
        b.setStroke(ui.dp(1), Ui.GREY0);
        r.setBackground(b);
        r.setPadding(ui.dp(10), ui.dp(8), ui.dp(8), ui.dp(8));
        r.addView(ui.text(String.valueOf((char) ('a' + i)), 11, Ui.COMMENT, false), new LinearLayout.LayoutParams(ui.dp(16), -2));
        TextView t = ui.text("", 11, Ui.FG, false);
        t.setText(text);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        return snap(r, w, h);
    }

    static RemoteViews learn(Context c, int id, int[] px) {
        Ui ui = new Ui(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_learn);
        resync(c, id);
        Cards.Card k = card(c, id);
        int[] prog = Cards.progress(c);
        Ui.Pane p = ui.pane(k == null ? "learn" : "learn · " + k.topic(), Cards.dueCount(c) + " due · " + prog[1] + " mastered");
        frame(p);
        Ui.setRight(p, Cards.dueCount(c) + " due · " + prog[1] + " mastered", Ui.PURPLE_BRIGHT);
        v.setImageViewBitmap(R.id.frame, snap(p.root(), px[0], px[1]));
        v.setOnClickPendingIntent(R.id.frame, open(c, new Intent(c, MainActivity.class).putExtra("tab", "learn"), 3));
        int w = px[0] - ui.dp(34); // the content sits inside the pane's padding (see w_learn)
        TextView q = ui.text("", 12.5f, Ui.FG_BRIGHT, false);
        q.setLineSpacing(0, 1.25f);
        q.setMaxLines(3);
        q.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (k == null) {
            q.setText("nothing due · practice in the app");
            q.setTextColor(Ui.FG_DIM);
            v.setImageViewBitmap(R.id.question, snap(q, w, 0));
            v.setViewVisibility(R.id.options, View.GONE);
            v.setViewVisibility(R.id.feedback, View.GONE);
            return v;
        }
        q.setText(Markup.forWidget(k.question()));
        v.setImageViewBitmap(R.id.question, snap(q, w, 0));
        int picked = state(c).getInt("p" + id, -1);
        if (picked < 0) {
            v.setViewVisibility(R.id.options, View.VISIBLE);
            v.setViewVisibility(R.id.feedback, View.GONE);
            int ow = (w - ui.dp(8)) / 2, oh = ui.dp(36);
            for (int i = 0; i < OPT.length && i < k.options().size(); i++) oh = Math.max(oh, option(ui, i, Markup.forWidget(k.options().get(i)), ow, 0).getHeight());
            for (int i = 0; i < OPT.length; i++) {
                if (i >= k.options().size()) { v.setViewVisibility(OPT[i], View.INVISIBLE); continue; }
                v.setViewVisibility(OPT[i], View.VISIBLE);
                v.setImageViewBitmap(OPT[i], option(ui, i, Markup.forWidget(k.options().get(i)), ow, oh));
                v.setOnClickPendingIntent(OPT[i], action(c, ANSWER, id, i));
            }
            TextView idk = ui.text("idk · show me", 10.5f, Ui.FG_DIM, false);
            idk.setPadding(0, ui.dp(4), ui.dp(8), ui.dp(4));
            v.setImageViewBitmap(R.id.idk, snap(idk, 0, 0));
            v.setOnClickPendingIntent(R.id.idk, action(c, ANSWER, id, IDK));
        } else {
            boolean right = picked != IDK && k.options().get(picked).equals(k.answer());
            v.setViewVisibility(R.id.options, View.GONE);
            v.setViewVisibility(R.id.feedback, View.VISIBLE);
            LinearLayout f = ui.column();
            TextView verdict = ui.text("", 11.5f, right ? Ui.BLUE_BRIGHT : Ui.RED_BRIGHT, true);
            verdict.setText(right ? "right" : android.text.TextUtils.concat("the answer: ", Markup.forWidget(k.answer())));
            verdict.setSingleLine(true);
            verdict.setEllipsize(android.text.TextUtils.TruncateAt.END);
            f.addView(verdict);
            TextView why = ui.text("", 11, Ui.FG, false);
            why.setText(Markup.forWidget(k.why()));
            why.setLineSpacing(0, 1.2f);
            why.setMaxLines(3);
            why.setEllipsize(android.text.TextUtils.TruncateAt.END);
            why.setPadding(0, ui.dp(5), 0, 0);
            f.addView(why);
            v.setImageViewBitmap(R.id.why, snap(f, w, 0));
            TextView next = ui.text("next ›", 11.5f, Ui.FG_MID, false);
            next.setGravity(Gravity.CENTER);
            GradientDrawable nb = new GradientDrawable();
            nb.setStroke(ui.dp(1), Ui.GREY0);
            next.setBackground(nb);
            v.setImageViewBitmap(R.id.next, snap(next, w, ui.dp(34)));
            v.setOnClickPendingIntent(R.id.next, action(c, NEXT, id, 0));
        }
        return v;
    }

    private static PendingIntent action(Context c, String what, int id, int option) {
        Intent i = new Intent(c, LearnWidget.class).setAction(what)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra("option", option)
                .setData(Uri.parse("h0urglass://widget/" + id + "/" + what + "/" + option)); // distinct per button
        return PendingIntent.getBroadcast(c, id * 10 + option, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** A tap on an option or on next, from LearnWidget. */
    static void handle(Context c, Intent i) {
        int id = i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1);
        if (id < 0) return;
        SharedPreferences s = state(c);
        if (ANSWER.equals(i.getAction())) {
            if (s.getInt("p" + id, -1) >= 0) return; // already answered
            int opt = i.getIntExtra("option", 0);
            Cards.Card k = card(c, id);
            if (k == null) return;
            boolean right = opt != IDK && opt < k.options().size() && k.options().get(opt).equals(k.answer());
            Cards.record(c, k, right);
            if (opt != IDK) Config.countPractice(c, right);
            s.edit().putInt("p" + id, opt).putLong("pa" + id, System.currentTimeMillis()).apply();
        } else if (NEXT.equals(i.getAction())) {
            s.edit().remove("q" + id).apply();
        }
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        m.updateAppWidget(id, learn(c, id, size(c, m, id, 320, 180)));
    }

    static void forget(Context c, int[] ids) {
        SharedPreferences.Editor e = state(c).edit();
        for (int id : ids) for (String k : Set.of("q", "a", "t", "x", "o", "p", "s", "d", "pa")) e.remove(k + id);
        e.apply();
    }

    private Widgets() {}
}
