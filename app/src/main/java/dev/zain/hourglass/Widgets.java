package dev.zain.hourglass;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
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
 * The home-screen widgets (layout "I"): hero (5x1, date + helm), time (3x2, screen time and
 * each limited app's window), learn (5x3, a due card answered in place). All drawing lives
 * here; the providers only route callbacks. Refreshed by the service about once a minute.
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
                for (int id : ids(app, m, HeroWidget.class)) m.updateAppWidget(id, hero(app));
                for (int id : ids(app, m, TimeWidget.class)) m.updateAppWidget(id, time(app));
                for (int id : ids(app, m, LearnWidget.class)) m.updateAppWidget(id, learn(app, id));
            } catch (Throwable e) {
                Crash.note("widgets", e);
            }
        });
    }

    /**
     * Big white BlexMono bold text as a bitmap. Launchers draw widget text with system fonts
     * only, so the two headline numbers are images; everything small stays real text.
     */
    static android.graphics.Bitmap big(Context c, String s, float sp) {
        // dot-matrix, to sit with the Nothing launcher's type and the music widget
        float pitch = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, sp * 0.12f, c.getResources().getDisplayMetrics());
        return DotFont.draw(s, pitch, Ui.FG_BRIGHT);
    }

    /** A small hourglass: sand in the top bulb = left (0..1), the rest piled in the bottom. */
    static android.graphics.Bitmap hourglass(Context c, float left) {
        float d = c.getResources().getDisplayMetrics().density;
        int w = Math.round(16 * d), h = Math.round(24 * d);
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        float cap = 2 * d, top = cap + d, bot = h - cap - d, mid = h / 2f, inset = 2 * d, neck = 1.2f * d;
        float cx = w / 2f, half = w / 2f - inset;
        left = Math.max(0, Math.min(1, left));
        // top sand: the lower part of the top bulb, down to the neck
        p.setColor(left > 0.15f ? Ui.RED : Ui.RED_BRIGHT);
        if (left > 0) {
            float level = mid - (mid - top) * left;
            float hw = neck + (half - neck) * (mid - level) / (mid - top);
            android.graphics.Path s = new android.graphics.Path();
            s.moveTo(cx - hw, level); s.lineTo(cx + hw, level); s.lineTo(cx + neck, mid); s.lineTo(cx - neck, mid); s.close();
            cv.drawPath(s, p);
        }
        // bottom pile grows with what's been used, plus the falling stream while it's running
        float ph = (bot - mid) * (1 - left) * 0.85f;
        if (ph > 0) {
            android.graphics.Path pile = new android.graphics.Path();
            pile.moveTo(cx - half, bot); pile.lineTo(cx + half, bot); pile.lineTo(cx, bot - ph); pile.close();
            cv.drawPath(pile, p);
        }
        if (left > 0 && left < 1) {
            p.setStrokeWidth(d);
            cv.drawLine(cx, mid, cx, bot - ph, p);
        }
        // glass and caps
        p.setStyle(android.graphics.Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * d);
        p.setColor(Ui.FG_DIM);
        android.graphics.Path g = new android.graphics.Path();
        g.moveTo(cx - half, top); g.lineTo(cx - neck, mid); g.lineTo(cx - half, bot);
        g.moveTo(cx + half, top); g.lineTo(cx + neck, mid); g.lineTo(cx + half, bot);
        cv.drawPath(g, p);
        p.setStrokeWidth(2 * d);
        p.setColor(Ui.FG_MID);
        cv.drawLine(d, cap, w - d, cap, p);
        cv.drawLine(d, h - cap, w - d, h - cap, p);
        return b;
    }

    /** BlexMono bold as a bitmap (kept for anything that shouldn't be dots). */
    static android.graphics.Bitmap bigMono(Context c, String s, float sp) {
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.SUBPIXEL_TEXT_FLAG);
        p.setTypeface(Ui.font(c, true));
        p.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, sp, dm));
        p.setColor(Ui.FG_BRIGHT);
        android.graphics.Paint.FontMetrics fm = p.getFontMetrics();
        int w = (int) Math.ceil(p.measureText(s)) + 2, h = (int) Math.ceil(fm.descent - fm.ascent);
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), android.graphics.Bitmap.Config.ARGB_8888);
        new android.graphics.Canvas(b).drawText(s, 0, -fm.ascent, p);
        return b;
    }

    private static int[] ids(Context c, AppWidgetManager m, Class<?> cls) {
        return m.getAppWidgetIds(new ComponentName(c, cls));
    }

    private static PendingIntent open(Context c, Intent i, int code) {
        return PendingIntent.getActivity(c, code, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    // ── hero: the date, what helm says you're on and for how long, and what's next

    static RemoteViews hero(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_hero);
        v.setImageViewBitmap(R.id.date, big(c, new SimpleDateFormat("EEE d MMM", Locale.UK).format(new Date()).toLowerCase(Locale.UK), 24));
        Helm.Status h = Helm.recent(c, 4 * 60_000L);
        int nowMin = Config.minutesOfDay(System.currentTimeMillis());
        if (h != null && h.nowLabel() != null && h.nowTo() > nowMin) {
            v.setTextViewText(R.id.now, h.nowLabel() + " · " + Ui.mins((h.nowTo() - nowMin) * 60_000L) + " left");
            v.setProgressBar(R.id.bar, 1000, 1000 * (nowMin - h.nowFrom()) / Math.max(1, h.nowTo() - h.nowFrom()), false);
            v.setViewVisibility(R.id.bar, View.VISIBLE);
        } else {
            String free = h == null ? "" : h.nextFrom() > nowMin ? "free · next in " + Ui.mins((h.nextFrom() - nowMin) * 60_000L) : "free";
            v.setTextViewText(R.id.now, free);
            v.setTextColor(R.id.now, Ui.FG_DIM);
            v.setViewVisibility(R.id.bar, View.INVISIBLE);
        }
        if (Config.helmBases(c).length == 0) { // no helm: just the date
            v.setViewVisibility(R.id.now, View.GONE);
            v.setViewVisibility(R.id.bar, View.GONE);
            v.setViewVisibility(R.id.next, View.GONE);
            v.setOnClickPendingIntent(R.id.root, open(c, new Intent(c, LearnActivity.class), 1));
            return v;
        }
        v.setTextViewText(R.id.next, h == null ? "helm offline"
                : h.nextLabel() == null ? "nothing else today"
                : "next  " + h.nextLabel() + " · " + Ui.hhmm(h.nextFrom()));
        v.setOnClickPendingIntent(R.id.root, open(c, new Intent(Intent.ACTION_VIEW, Uri.parse(Config.helmBases(c)[0].replaceAll("/api/?$", "/"))), 1));
        return v;
    }

    // ── time: today's total, then each limited app's allowance left in this window

    private static final int[][] ROW = {
            {R.id.row1, R.id.name1, R.id.val1, R.id.bar1, R.id.out1},
            {R.id.row2, R.id.name2, R.id.val2, R.id.bar2, R.id.out2},
            {R.id.row3, R.id.name3, R.id.val3, R.id.bar3, R.id.out3}};

    static RemoteViews time(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_time);
        long now = System.currentTimeMillis();
        v.setImageViewBitmap(R.id.total, big(c, Ui.mins(Usage.today(c).total()), 22));
        v.setTextViewText(R.id.refresh, "refresh " + Ui.hhmm((Config.window() + 1) * Config.WINDOW_HOURS * 60 % (24 * 60)));
        Usage.Day win = Usage.compute(c, Config.windowStart(now), now);

        // installed limited apps, by name
        TreeMap<String, String> apps = new TreeMap<>();
        for (String p : Config.limitedApps(c)) {
            if (c.getPackageManager().getLaunchIntentForPackage(p) != null) apps.put(Usage.label(c, p), p);
        }
        List<String> pkgs = new ArrayList<>(apps.values());
        float sand = 1f; // tightest remaining fraction across limited apps
        for (int i = 0; i < ROW.length; i++) {
            int[] r = ROW[i];
            if (i >= pkgs.size()) { v.setViewVisibility(r[0], View.GONE); continue; }
            String p = pkgs.get(i);
            long lim = Config.allowanceMs(c, p); // banked time plus this window's limit once earned
            long used = win.of(p);
            used = Math.max(0, used - Config.linkMs(c, p)); // link time is free
            boolean locked = !Config.windowPaid(c, p) && used >= lim, out = !locked && used >= lim;
            sand = Math.min(sand, locked || out ? 0f : 1f - (float) used / Math.max(1, lim));
            v.setViewVisibility(r[0], View.VISIBLE);
            v.setTextViewText(r[1], Usage.label(c, p));
            v.setTextViewText(r[2], locked ? "locked" : out ? "out" : Ui.mins(lim - used) + " left");
            v.setTextColor(r[2], locked || out ? Ui.RED_BRIGHT : Ui.FG);
            v.setViewVisibility(r[3], locked || out ? View.GONE : View.VISIBLE);
            v.setViewVisibility(r[4], locked || out ? View.VISIBLE : View.GONE);
            v.setProgressBar(r[3], 1000, (int) Math.min(1000, 1000 * used / Math.max(1, lim)), false);
        }
        v.setImageViewBitmap(R.id.glass, hourglass(c, pkgs.isEmpty() ? 1f : sand));
        v.setOnClickPendingIntent(R.id.root, open(c, new Intent(c, MainActivity.class), 2));
        return v;
    }

    // ── learn: a spaced-repetition card with its four options; tap one to answer in place

    private static SharedPreferences state(Context c) {
        return c.getSharedPreferences("widgets", Context.MODE_PRIVATE);
    }

    private static final char SEP = '\u001f';

    /** The card a widget is showing; dealt (and remembered) when it has none. */
    private static Cards.Card card(Context c, int id) {
        SharedPreferences s = state(c);
        String q = s.getString("q" + id, null);
        if (q == null) {
            Cards.Card k = Cards.nextText(c);
            if (k == null) return null;
            s.edit().putString("q" + id, k.question()).putString("a" + id, k.answer()).putString("t" + id, k.topic())
                    .putString("x" + id, k.why()).putString("o" + id, String.join(String.valueOf(SEP), k.options()))
                    .putInt("p" + id, -1).apply();
            return k;
        }
        List<String> opts = List.of(s.getString("o" + id, "").split(String.valueOf(SEP), -1));
        return new Cards.Card(s.getString("t" + id, ""), q, s.getString("a" + id, ""), opts, s.getString("x" + id, ""));
    }

    static RemoteViews learn(Context c, int id) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_learn);
        Cards.Card k = card(c, id);
        v.setOnClickPendingIntent(R.id.head, open(c, new Intent(c, LearnActivity.class), 3));
        if (k == null) return v;
        int[] prog = Cards.progress(c);
        v.setTextViewText(R.id.topic, "learn · " + k.topic());
        v.setTextViewText(R.id.due, Cards.dueCount(c) + " due · " + prog[1] + " mastered");
        v.setTextViewText(R.id.question, Markup.forWidget(k.question()));
        int picked = state(c).getInt("p" + id, -1);
        if (picked < 0) {
            v.setViewVisibility(R.id.options, View.VISIBLE);
            v.setViewVisibility(R.id.feedback, View.GONE);
            for (int i = 0; i < OPT.length; i++) {
                if (i >= k.options().size()) { v.setViewVisibility(OPT[i], View.INVISIBLE); continue; }
                v.setTextViewText(OPT[i], Markup.forWidget(k.options().get(i)));
                v.setOnClickPendingIntent(OPT[i], action(c, ANSWER, id, i));
            }
            v.setViewVisibility(R.id.idk, View.VISIBLE);
            v.setOnClickPendingIntent(R.id.idk, action(c, ANSWER, id, IDK));
        } else {
            boolean right = picked != IDK && k.options().get(picked).equals(k.answer());
            v.setViewVisibility(R.id.idk, View.GONE);
            v.setViewVisibility(R.id.options, View.GONE);
            v.setViewVisibility(R.id.feedback, View.VISIBLE);
            v.setTextViewText(R.id.verdict, right ? "right" : android.text.TextUtils.concat("the answer: ", Markup.forWidget(k.answer())));
            v.setTextColor(R.id.verdict, right ? Ui.BLUE_BRIGHT : Ui.RED_BRIGHT);
            v.setTextViewText(R.id.why, Markup.forWidget(k.why()));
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
            s.edit().putInt("p" + id, opt).apply();
        } else if (NEXT.equals(i.getAction())) {
            s.edit().remove("q" + id).apply();
        }
        AppWidgetManager.getInstance(c).updateAppWidget(id, learn(c, id));
    }

    static void forget(Context c, int[] ids) {
        SharedPreferences.Editor e = state(c).edit();
        for (int id : ids) for (String k : Set.of("q", "a", "t", "x", "o", "p")) e.remove(k + id);
        e.apply();
    }

    private Widgets() {}
}
