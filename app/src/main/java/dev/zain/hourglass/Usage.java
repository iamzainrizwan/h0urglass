package dev.zain.hourglass;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Process;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Per-app screen time from Android's usage events. Android only keeps about a
 * week of events, so every finished day is saved to days.tsv and kept forever.
 */
final class Usage {
    record Day(String date, Map<String, Long> perApp, int pickups, Map<String, Integer> firstAfterUnlock, boolean known) {
        long total() {
            long s = 0;
            for (long v : perApp.values()) s += v;
            return s;
        }

        long of(String pkg) {
            return perApp.getOrDefault(pkg, 0L);
        }

        String topFirst() {
            String best = null;
            int n = 0;
            for (var e : firstAfterUnlock.entrySet()) if (e.getValue() > n) { best = e.getKey(); n = e.getValue(); }
            return best;
        }
    }

    /** Days this far back can be rebuilt from Android's own events. */
    private static final int BACKFILL_DAYS = 6;

    static String iso(long t) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.UK).format(new Date(t));
    }

    static long dayStart(int daysAgo) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.DAY_OF_YEAR, -daysAgo);
        return c.getTimeInMillis();
    }

    @SuppressWarnings("deprecation")
    static boolean hasAccess(Context c) {
        AppOpsManager ops = c.getSystemService(AppOpsManager.class);
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName())
                == AppOpsManager.MODE_ALLOWED;
    }

    private static Set<String> ignored;

    /** Home screen, System UI and ourselves: not "apps" for screen-time purposes. */
    static synchronized Set<String> ignored(Context c) {
        if (ignored == null) {
            ignored = new HashSet<>(Set.of("android", "com.android.systemui", c.getPackageName()));
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            for (ResolveInfo r : c.getPackageManager().queryIntentActivities(home, 0)) ignored.add(r.activityInfo.packageName);
        }
        return ignored;
    }

    static Day compute(Context c, long from, long to) {
        Map<String, Long> per = new HashMap<>();
        Map<String, Integer> first = new HashMap<>();
        int pickups = 0;
        if (!hasAccess(c)) return new Day(iso(from), per, 0, first, false);
        Set<String> skip = ignored(c);
        UsageStatsManager usm = c.getSystemService(UsageStatsManager.class);
        // start a few hours early so an app already open at midnight is counted from midnight
        UsageEvents ev = usm.queryEvents(from - 3 * 3600_000L, to);
        UsageEvents.Event e = new UsageEvents.Event();
        String fg = null;
        long fgStart = 0;
        boolean awaitingFirst = false;
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e);
            long t = e.getTimeStamp();
            String p = e.getPackageName();
            switch (e.getEventType()) {
                case UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (fg != null && !fg.equals(p)) add(per, skip, fg, Math.max(fgStart, from), t);
                    if (!p.equals(fg)) { fg = p; fgStart = t; }
                    if (awaitingFirst && t >= from && !skip.contains(p)) {
                        first.merge(p, 1, Integer::sum);
                        awaitingFirst = false;
                    }
                }
                case UsageEvents.Event.ACTIVITY_PAUSED -> {
                    if (p.equals(fg)) { add(per, skip, fg, Math.max(fgStart, from), t); fg = null; }
                }
                case UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.KEYGUARD_SHOWN -> {
                    if (fg != null) { add(per, skip, fg, Math.max(fgStart, from), t); fg = null; }
                }
                case UsageEvents.Event.KEYGUARD_HIDDEN -> {
                    if (t >= from) { pickups++; awaitingFirst = true; }
                }
                default -> {}
            }
        }
        if (fg != null) add(per, skip, fg, Math.max(fgStart, from), Math.min(to, System.currentTimeMillis()));
        return new Day(iso(from), per, pickups, first, true);
    }

    private static void add(Map<String, Long> per, Set<String> skip, String p, long a, long b) {
        if (b > a && !skip.contains(p)) per.merge(p, b - a, Long::sum);
    }

    static Day today(Context c) {
        return compute(c, dayStart(0), System.currentTimeMillis());
    }

    /** Today first (live), then n-1 earlier days from the saved store. */
    static synchronized List<Day> history(Context c, int n) {
        Map<String, Day> saved = load(c);
        List<Day> out = new ArrayList<>();
        out.add(today(c));
        for (int i = 1; i < n; i++) {
            String date = iso(dayStart(i));
            Day d = saved.get(date);
            if (d == null && i <= BACKFILL_DAYS) {
                d = compute(c, dayStart(i), dayStart(i - 1));
                if (d.total() > 0 || d.pickups() > 0) save(c, d);
            }
            if (d == null) d = new Day(date, new HashMap<>(), 0, new HashMap<>(), false);
            out.add(d);
        }
        return out;
    }

    private static File store(Context c) {
        return new File(c.getFilesDir(), "days.tsv");
    }

    // lines: date \t pkg \t ms | date \t #pickups \t n | date \t >pkg \t n (first app after unlock)
    private static Map<String, Day> load(Context c) {
        Map<String, Day> out = new HashMap<>();
        File f = store(c);
        if (!f.exists()) return out;
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            for (String line; (line = r.readLine()) != null; ) {
                String[] p = line.split("\t");
                if (p.length != 3) continue;
                Day d = out.computeIfAbsent(p[0], k -> new Day(k, new HashMap<>(), 0, new HashMap<>(), true));
                if (p[1].equals("#pickups")) {
                    out.put(p[0], new Day(p[0], d.perApp(), Integer.parseInt(p[2]), d.firstAfterUnlock(), true));
                } else if (p[1].startsWith(">")) {
                    d.firstAfterUnlock().put(p[1].substring(1), Integer.parseInt(p[2]));
                } else {
                    d.perApp().put(p[1], Long.parseLong(p[2]));
                }
            }
        } catch (IOException | NumberFormatException ignored) {
        }
        return out;
    }

    private static void save(Context c, Day d) {
        try (FileWriter w = new FileWriter(store(c), true)) {
            StringBuilder sb = new StringBuilder();
            for (var e : d.perApp().entrySet()) sb.append(d.date()).append('\t').append(e.getKey()).append('\t').append(e.getValue()).append('\n');
            for (var e : d.firstAfterUnlock().entrySet()) sb.append(d.date()).append("\t>").append(e.getKey()).append('\t').append(e.getValue()).append('\n');
            sb.append(d.date()).append("\t#pickups\t").append(d.pickups()).append('\n');
            w.write(sb.toString());
        } catch (IOException ignored) {
        }
    }

    private static final Map<String, String> LABELS = new HashMap<>(), CATS = new HashMap<>();

    static synchronized String label(Context c, String pkg) {
        return LABELS.computeIfAbsent(pkg, p -> {
            try {
                PackageManager pm = c.getPackageManager();
                return pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString().toLowerCase(Locale.UK);
            } catch (PackageManager.NameNotFoundException e) {
                return p.substring(p.lastIndexOf('.') + 1);
            }
        });
    }

    static synchronized String category(Context c, String pkg) {
        return CATS.computeIfAbsent(pkg, p -> {
            // same names android gives its own categories, so these don't split off as duplicates
            if (Known.TIKTOK.contains(p) || p.equals(Config.IG)) return title(c, ApplicationInfo.CATEGORY_SOCIAL);
            if (p.equals(Config.YT)) return title(c, ApplicationInfo.CATEGORY_VIDEO);
            try {
                ApplicationInfo ai = c.getPackageManager().getApplicationInfo(p, 0);
                CharSequence t = ApplicationInfo.getCategoryTitle(c, ai.category);
                return t == null ? "other" : t.toString().toLowerCase(Locale.UK);
            } catch (PackageManager.NameNotFoundException e) {
                return "other";
            }
        });
    }

    private static String title(Context c, int category) {
        CharSequence t = ApplicationInfo.getCategoryTitle(c, category);
        return t == null ? "other" : t.toString().toLowerCase(Locale.UK);
    }

    private Usage() {}
}
