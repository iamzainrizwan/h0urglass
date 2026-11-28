package dev.zain.hourglass;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;
import java.util.HashSet;
import java.util.Set;

/** Limits, downtime and override state, all in one SharedPreferences file. */
final class Config {
    static final String IG = "com.instagram.android", YT = "com.google.android.youtube";

    /** An override unlocks this long after it's requested... */
    static final long OVERRIDE_DELAY_MS = 6 * 3600_000L;
    /** ...stays claimable for a day after that... */
    static final long OVERRIDE_EXPIRY_MS = 24 * 3600_000L;
    /** ...and, like a quiz, buys this much time. */
    static final long GRANT_MS = 30 * 60_000L;
    static final int QUIZ_CARDS = 5;
    static final int QUIZ_PER_APP_PER_DAY = 2;

    static final int[] LIMIT_CHOICES = {0, 5, 10, 15, 20, 30, 45, 60, 90, 120};

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("config", Context.MODE_PRIVATE);
    }

    static void seedDefaults(Context c) {
        SharedPreferences p = p(c);
        if (p.getBoolean("seeded", false)) {
            // v2: downtime off by default (nights are YouTube on the iPad, not this phone)
            if (!p.getBoolean("seeded_v2", false)) p.edit().putBoolean("downtime_on", false).putBoolean("seeded_v2", true).apply();
            if (!p.getBoolean("seeded_v3", false)) seedTiktokLimit(p);
            return;
        }
        Set<String> distracting = new HashSet<>(GateService.TIKTOK);
        distracting.add(IG);
        distracting.add(YT);
        p.edit()
                .putInt("limit_" + IG, 30)
                .putInt("limit_" + YT, 15)
                .putStringSet("distracting", distracting)
                .putBoolean("downtime_on", false)
                .putBoolean("seeded_v2", true)
                .putInt("downtime_start", 60)
                .putInt("downtime_end", 600)
                .putBoolean("block_reels", true)
                .putBoolean("seeded", true)
                .apply();
        seedTiktokLimit(p);
    }

    // limits (minutes, 0 = none)
    static int limit(Context c, String pkg) {
        return p(c).getInt("limit_" + pkg, 0);
    }

    static void setLimit(Context c, String pkg, int min) {
        p(c).edit().putInt("limit_" + pkg, min).apply();
    }

    static int categoryLimit(Context c, String cat) {
        return p(c).getInt("catlimit_" + cat, 0);
    }

    static void setCategoryLimit(Context c, String cat, int min) {
        p(c).edit().putInt("catlimit_" + cat, min).apply();
    }

    static Set<String> limitedApps(Context c) {
        Set<String> out = new HashSet<>();
        for (var e : p(c).getAll().entrySet()) {
            if (e.getKey().startsWith("limit_") && e.getValue() instanceof Integer i && i > 0) out.add(e.getKey().substring(6));
        }
        return out;
    }

    static Set<String> limitedCategories(Context c) {
        Set<String> out = new HashSet<>();
        for (var e : p(c).getAll().entrySet()) {
            if (e.getKey().startsWith("catlimit_") && e.getValue() instanceof Integer i && i > 0) out.add(e.getKey().substring(9));
        }
        return out;
    }

    // downtime
    static Set<String> distracting(Context c) {
        return new HashSet<>(p(c).getStringSet("distracting", Set.of()));
    }

    static void setDistracting(Context c, String pkg, boolean on) {
        Set<String> s = distracting(c);
        if (on) s.add(pkg); else s.remove(pkg);
        p(c).edit().putStringSet("distracting", s).apply();
    }

    static boolean downtimeOn(Context c) {
        return p(c).getBoolean("downtime_on", false);
    }

    static void setDowntimeOn(Context c, boolean on) {
        p(c).edit().putBoolean("downtime_on", on).apply();
    }

    static int downtimeStart(Context c) {
        return p(c).getInt("downtime_start", 60);
    }

    static int downtimeEnd(Context c) {
        return p(c).getInt("downtime_end", 600);
    }

    static void setDowntime(Context c, int start, int end) {
        p(c).edit().putInt("downtime_start", start).putInt("downtime_end", end).apply();
    }

    static boolean inDowntime(Context c) {
        if (!downtimeOn(c)) return false;
        Calendar now = Calendar.getInstance();
        int m = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int s = downtimeStart(c), e = downtimeEnd(c);
        return s <= e ? m >= s && m < e : m >= s || m < e;
    }

    // toggles
    static boolean blockReels(Context c) {
        return p(c).getBoolean("block_reels", true);
    }

    static void setBlockReels(Context c, boolean on) {
        p(c).edit().putBoolean("block_reels", on).apply();
    }

    static boolean allowNotifications(Context c) {
        return p(c).getBoolean("allow_notifications", false);
    }

    static void setAllowNotifications(Context c, boolean on) {
        p(c).edit().putBoolean("allow_notifications", on).apply();
    }

    // overrides and quiz grants
    enum Override { NONE, PENDING, READY }

    /** Wall-clock time until which pkg is let through regardless of limits and downtime. */
    static long grantedUntil(Context c, String pkg) {
        return p(c).getLong("until_" + pkg, 0);
    }

    static boolean granted(Context c, String pkg) {
        return System.currentTimeMillis() < grantedUntil(c, pkg);
    }

    static void grant(Context c, String pkg) {
        grant(c, pkg, GRANT_MS);
    }

    static void grant(Context c, String pkg, long ms) {
        p(c).edit().putLong("until_" + pkg, System.currentTimeMillis() + ms).apply();
    }

    static long requestedAt(Context c, String pkg) {
        return p(c).getLong("req_" + pkg, 0);
    }

    static Override override(Context c, String pkg) {
        long req = requestedAt(c, pkg), now = System.currentTimeMillis();
        if (req == 0) return Override.NONE;
        if (now < req + OVERRIDE_DELAY_MS) return Override.PENDING;
        if (now < req + OVERRIDE_DELAY_MS + OVERRIDE_EXPIRY_MS) return Override.READY;
        p(c).edit().remove("req_" + pkg).apply();
        return Override.NONE;
    }

    static void requestOverride(Context c, String pkg) {
        p(c).edit().putLong("req_" + pkg, System.currentTimeMillis()).apply();
    }

    static void cancelOverride(Context c, String pkg) {
        p(c).edit().remove("req_" + pkg).apply();
    }

    static void useOverride(Context c, String pkg) {
        p(c).edit().remove("req_" + pkg).apply();
        grant(c, pkg);
    }

    static Set<String> overridePackages(Context c) {
        Set<String> out = new HashSet<>();
        for (String k : p(c).getAll().keySet()) if (k.startsWith("req_")) out.add(k.substring(4));
        return out;
    }

    static int quizzesToday(Context c, String pkg) {
        return p(c).getInt("quiz_" + pkg + "_" + Usage.iso(System.currentTimeMillis()), 0);
    }

    static void countQuiz(Context c, String pkg) {
        String k = "quiz_" + pkg + "_" + Usage.iso(System.currentTimeMillis());
        p(c).edit().putInt(k, p(c).getInt(k, 0) + 1).apply();
    }

    /** {answered, right} on the learn screen today. */
    static int[] practiceToday(Context c) {
        String d = Usage.iso(System.currentTimeMillis());
        return new int[]{p(c).getInt("practice_n_" + d, 0), p(c).getInt("practice_ok_" + d, 0)};
    }

    /** Cards answered on a given yyyy-MM-dd. */
    static int practiceOn(Context c, String date) {
        return p(c).getInt("practice_n_" + date, 0);
    }

    static void countPractice(Context c, boolean ok) {
        String d = Usage.iso(System.currentTimeMillis());
        p(c).edit().putInt("practice_n_" + d, p(c).getInt("practice_n_" + d, 0) + 1)
                .putInt("practice_ok_" + d, p(c).getInt("practice_ok_" + d, 0) + (ok ? 1 : 0)).apply();
    }

    // ── 6-hour windows: limits count per window; midnight's is free, the rest are earned
    static final int WINDOW_HOURS = 6;
    /** Reading this long in one window pays for it, same as a quiz. */
    static final long READ_TO_EARN_MS = 5 * 60_000L;

    static int window() {
        return Calendar.getInstance().get(Calendar.HOUR_OF_DAY) / WINDOW_HOURS;
    }

    static long windowStart(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, c.get(Calendar.HOUR_OF_DAY) / WINDOW_HOURS * WINDOW_HOURS);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    static String windowKey() {
        return Usage.iso(System.currentTimeMillis()) + "_" + window();
    }

    static String windowLabel() {
        return Ui.hhmm(window() * WINDOW_HOURS * 60);
    }

    /** Each limited app earns each window separately; the midnight window is free. */
    static boolean windowPaid(Context c, String pkg) {
        return window() == 0 || p(c).getBoolean("paidall_" + windowKey(), false)
                || p(c).getBoolean("paid_" + pkg + "_" + windowKey(), false);
    }

    /** Ticking a helm block pays the current window for every app: real work beats trivia. */
    static void payAll(Context c, String how) {
        if (window() == 0 || p(c).getBoolean("paidall_" + windowKey(), false)) return;
        p(c).edit().putBoolean("paidall_" + windowKey(), true).apply();
        History.add(c, "refresh", "all apps · " + windowLabel() + " refresh earned · " + how);
        GateService.pill(Ui.UNLOCK, windowLabel() + " refresh earned · " + how, Ui.BLUE_BRIGHT);
    }

    /** Helm block ids seen ticked today; returns the ones that are newly ticked. */
    static Set<Integer> newTicks(Context c, Set<Integer> doneNow) {
        String k = "ticks_" + Usage.iso(System.currentTimeMillis());
        Set<String> known = new HashSet<>(p(c).getStringSet(k, Set.of()));
        boolean first = !p(c).contains(k); // first look of the day: just learn what's already ticked
        Set<Integer> fresh = new HashSet<>();
        for (int id : doneNow) if (known.add(Integer.toString(id))) fresh.add(id);
        p(c).edit().putStringSet(k, known).apply();
        return first ? Set.of() : fresh;
    }

    // ── morning gate: the first unlock after a long screen-off opens learn, and distracting
    // apps wait for 5 cards right or MORNING_WAIT_MS, whichever comes first
    static final long MORNING_GAP_MS = 5 * 3600_000L;
    static final long MORNING_WAIT_MS = 45 * 60_000L;

    static void setScreenOff(Context c, long t) {
        p(c).edit().putLong("screen_off", t).apply();
    }

    static long screenOff(Context c) {
        return p(c).getLong("screen_off", 0);
    }

    static void startMorning(Context c) {
        p(c).edit().putLong("morning_until", System.currentTimeMillis() + MORNING_WAIT_MS)
                .putBoolean("morning_done", false).apply();
        History.add(c, "morning", "morning gate until " + Ui.hhmm(minutesOfDay(System.currentTimeMillis() + MORNING_WAIT_MS)));
    }

    static boolean morningActive(Context c) {
        return !p(c).getBoolean("morning_done", true) && System.currentTimeMillis() < p(c).getLong("morning_until", 0);
    }

    static long morningUntil(Context c) {
        return p(c).getLong("morning_until", 0);
    }

    static void morningDone(Context c, String how) {
        p(c).edit().putBoolean("morning_done", true).apply();
        History.add(c, "refresh", "morning gate passed · " + how);
    }

    static int minutesOfDay(long t) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(t);
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
    }

    static void payWindow(Context c, String pkg, String how) {
        if (windowPaid(c, pkg)) return;
        p(c).edit().putBoolean("paid_" + pkg + "_" + windowKey(), true).apply();
        String label = Usage.label(c, pkg);
        History.add(c, "refresh", label + " · " + windowLabel() + " refresh earned · " + how);
        GateService.pill(Ui.UNLOCK, label + " · " + windowLabel() + " refresh earned", Ui.BLUE_BRIGHT);
    }

    static long readThisWindow(Context c, String pkg) {
        return p(c).getLong("read_" + pkg + "_" + windowKey(), 0);
    }

    /**
     * Reading opened from a blocked app's screen counts towards that app's window. Reaching
     * READ_TO_EARN_MS only unlocks a PAGE_QUESTIONS check on the page; passing it pays.
     */
    static void addRead(Context c, String pkg, long ms) {
        if (pkg == null || ms <= 0) return;
        p(c).edit().putLong("read_" + pkg + "_" + windowKey(), readThisWindow(c, pkg) + ms).apply();
    }

    static final int PAGE_QUESTIONS = 3;

    static boolean readEnough(Context c, String pkg) {
        return readThisWindow(c, pkg) >= READ_TO_EARN_MS;
    }

    /** The note last read for pkg this window, so its check can be taken later from learn. */
    static void setReadPath(Context c, String pkg, String path) {
        p(c).edit().putString("readpath_" + pkg + "_" + windowKey(), path).apply();
    }

    static String readPath(Context c, String pkg) {
        return p(c).getString("readpath_" + pkg + "_" + windowKey(), null);
    }

    // ── TikTok's steep way in: TIKTOK_CARDS right, each miss adds TIKTOK_MISS_COST more,
    // for one 10-minute session, once per window
    static final int TIKTOK_CARDS = 10, TIKTOK_MISS_COST = 2;

    /** TikTok: 30m per window like other apps; links override it (v3). */
    private static void seedTiktokLimit(SharedPreferences p) {
        SharedPreferences.Editor e = p.edit().putBoolean("seeded_v3", true);
        for (String t : GateService.TIKTOK) e.putInt("limit_" + t, 30);
        e.apply();
    }

    static final long TIKTOK_EXTRA_MS = 10 * 60_000L;

    /** TikTok time watched from links this window; it doesn't count against the limit. */
    static long linkMsThisWindow(Context c) {
        return p(c).getLong("linkms_" + windowKey(), 0);
    }

    static void addLinkMs(Context c, long ms) {
        if (ms > 0) p(c).edit().putLong("linkms_" + windowKey(), linkMsThisWindow(c) + ms).apply();
    }

    static boolean tiktokBought(Context c) {
        return p(c).getBoolean("tiktok_" + windowKey(), false);
    }

    static void buyTiktok(Context c) {
        p(c).edit().putBoolean("tiktok_" + windowKey(), true).apply();
    }

    static String practiceTopic(Context c) {
        return p(c).getString("practice_topic", null);
    }

    static void setPracticeTopic(Context c, String t) {
        p(c).edit().putString("practice_topic", t).apply();
    }

    // ── reader: text size, and where each note was left
    static float readerScale(Context c) {
        return p(c).getFloat("reader_scale", 1f);
    }

    static void setReaderScale(Context c, float s) {
        p(c).edit().putFloat("reader_scale", s).apply();
    }

    static float readerPos(Context c, String path) {
        return c.getSharedPreferences("reader_pos", Context.MODE_PRIVATE).getFloat(path, 0);
    }

    static void setReaderPos(Context c, String path, float at) {
        c.getSharedPreferences("reader_pos", Context.MODE_PRIVATE).edit().putFloat(path, at).apply();
    }

    private Config() {}
}
