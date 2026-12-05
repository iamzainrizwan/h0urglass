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

    /**
     * The dot glass for the bank that matters now: the limited app in front if there is one,
     * else the given lowest bank (MAX_VALUE: none). One grain per minute left, up to a full bulb.
     */
    static android.graphics.Bitmap glass(Context c, long lowestLeftMs) {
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
        long lowest = Long.MAX_VALUE;
        for (String id : Config.limited(c)) {
            if (!Config.SHORT.equals(id) && c.getPackageManager().getLaunchIntentForPackage(id) == null) continue;
            lowest = Math.min(lowest, Math.max(0, Budget.left(c, id)));
        }
        v.setImageViewBitmap(R.id.glass, glass(c, lowest));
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
            v.setOnClickPendingIntent(R.id.root, open(c, new Intent(c, MainActivity.class).putExtra("tab", "learn"), 1));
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
        v.setTextViewText(R.id.refresh, "refresh " + Config.nextWindowLabel());

        // limited budgets (installed apps and short form), by name
        TreeMap<String, String> apps = new TreeMap<>();
        for (String id : Config.limited(c)) {
            if (Config.SHORT.equals(id) || c.getPackageManager().getLaunchIntentForPackage(id) != null) apps.put(Config.label(c, id), id);
        }
        List<String> ids = new ArrayList<>(apps.values());
        long tightest = Long.MAX_VALUE; // the lowest bank, if no limited app is in front
        for (int i = 0; i < ROW.length; i++) {
            int[] r = ROW[i];
            if (i >= ids.size()) { v.setViewVisibility(r[0], View.GONE); continue; }
            String id = ids.get(i);
            Budget.Status b = Budget.status(c, id);
            boolean out = b.left() <= 0, locked = out && b.deposited() == 0;
            tightest = Math.min(tightest, Math.max(0, b.left()));
            v.setViewVisibility(r[0], View.VISIBLE);
            v.setTextViewText(r[1], Config.label(c, id));
            v.setTextViewText(r[2], locked ? "locked" : out ? "out" : Ui.mins(b.left()) + " left");
            v.setTextColor(r[2], out ? Ui.RED_BRIGHT : Ui.FG);
            v.setViewVisibility(r[3], out ? View.GONE : View.VISIBLE);
            v.setViewVisibility(r[4], out ? View.VISIBLE : View.GONE);
            v.setProgressBar(r[3], 1000, (int) Math.min(1000, 1000 * b.used() / Math.max(1, b.deposited())), false);
        }
        v.setImageViewBitmap(R.id.glass, glass(c, tightest));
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
        v.setOnClickPendingIntent(R.id.head, open(c, new Intent(c, MainActivity.class).putExtra("tab", "learn"), 3));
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
