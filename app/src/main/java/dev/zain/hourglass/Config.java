package dev.zain.hourglass;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;
import java.util.HashSet;
import java.util.Set;

/**
 * All settings and earned-time state, in one SharedPreferences file. The rules: every limited
 * app (or the short-form bucket, see {@link Budget}) has a bank of minutes that empties at
 * midnight. Each 6-hour window offers one refresh (a quiz, or reading plus a check) that adds
 * the budget's allowance; the midnight window's refresh is free. Boosts add a bigger chunk a
 * couple of times a day. Steep budgets cost extra cards per miss and their bank empties at
 * the end of every window.
 */
final class Config {
    static final String IG = "com.instagram.android", YT = "com.google.android.youtube";

    static final int[] LIMIT_CHOICES = {0, 5, 10, 15, 20, 30, 45, 60, 90, 120};
    static final int[] CATEGORY_CHOICES = {0, 30, 60, 90, 120, 180, 240, 300, 360};
    static final int[] CARD_CHOICES = {3, 5, 8, 10, 15, 20};
    static final int[] MISS_CHOICES = {0, 1, 2, 3, 5};

    static final int DEFAULT_CARDS = 5, STEEP_CARDS = 10, STEEP_MISS = 2;
    static final int BOOST_CARDS = 10, BOOSTS_PER_DAY = 2, BOOST_MIN = 30;

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("config", Context.MODE_PRIVATE);
    }

    static void seedDefaults(Context c) {
        SharedPreferences p = p(c);
        if (!p.getBoolean("seeded", false)) {
            // a fresh install: nothing is limited until the setup flow says so
            p.edit().putBoolean("seeded", true).putBoolean("seeded_v2", true).putBoolean("seeded_v3", true)
                    .putBoolean("seeded_v4", true).putBoolean("seeded_v5", true).putBoolean("seeded_v6", true).putBoolean("seeded_v7", true).putBoolean("seeded_v8", true)
                    .putBoolean("downtime_on", false).putInt("downtime_start", 60).putInt("downtime_end", 600).apply();
            return;
        }
        // an install from before the setup flow: keep its behaviour exactly
        if (!p.getBoolean("seeded_v2", false)) p.edit().putBoolean("downtime_on", false).putBoolean("seeded_v2", true).apply();
        if (!p.getBoolean("seeded_v3", false)) {
            SharedPreferences.Editor e = p.edit().putBoolean("seeded_v3", true);
            for (String t : Known.TIKTOK) e.putInt("limit_" + t, 30);
            e.apply();
        }
        if (!p.getBoolean("seeded_v5", false)) {
            // v5: notes come from sources; an install with helm notes keeps them as a helm source
            SharedPreferences.Editor e = p.edit().putBoolean("seeded_v5", true);
            String root = p.getString("notes_root", "");
            if (!root.isEmpty() && !p.contains("note_sources") && !p.getString("helm_url", "").isEmpty()) {
                e.putString("note_sources", "[{\"id\":\"helm1\",\"type\":\"helm\",\"name\":\"helm notes\",\"where\":\"\",\"sub\":\"" + root + "\"}]");
            }
            e.apply();
        }
        if (!p.getBoolean("seeded_v4", false)) {
            p.edit().putBoolean("seeded_v4", true).putBoolean("setup_done", true)
                    .putStringSet("links_only", new HashSet<>(Known.TIKTOK)).putStringSet("steep", new HashSet<>(Known.TIKTOK))
                    .putBoolean("section_ig_reels", p.getBoolean("block_reels", true))
                    .putStringSet("decks_on", Set.of("cs-interview")).apply();
        }
        if (!p.getBoolean("seeded_v6", false)) migrateToBanks(p);
        if (!p.getBoolean("seeded_v7", false)) backfillPractice(c, p);
        if (!p.getBoolean("seeded_v8", false)) {
            // v8: a helm notes source with no folder read the whole server; drop it and its saved copies
            for (Notes.Source s : Notes.sources(c)) if ("helm".equals(s.type()) && Notes.folder(s.sub()).isEmpty()) Notes.remove(c, s.id());
            p.edit().putBoolean("seeded_v8", true).apply();
        }
    }

    /**
     * v7: cards answered to earn time count on the cards heatmap too. Until now only free
     * practice did, so the earning quizzes logged in history ("5/6 cards", "3/3 on note")
     * are added to their days.
     */
    private static void backfillPractice(Context c, SharedPreferences p) {
        SharedPreferences.Editor e = p.edit().putBoolean("seeded_v7", true);
        java.util.Map<String, int[]> add = new java.util.HashMap<>();
        java.util.regex.Pattern score = java.util.regex.Pattern.compile("(\\d+)/(\\d+) (?:cards|on )");
        for (History.Event ev : History.all(c)) {
            if (!ev.type().equals("refresh") && !ev.type().equals("quiz")) continue;
            java.util.regex.Matcher m = score.matcher(ev.detail());
            if (!m.find()) continue;
            int[] day = add.computeIfAbsent(Usage.iso(ev.at()), k -> new int[2]);
            day[0] += Integer.parseInt(m.group(2));
            day[1] += Integer.parseInt(m.group(1));
        }
        for (var d : add.entrySet()) {
            e.putInt("practice_n_" + d.getKey(), p.getInt("practice_n_" + d.getKey(), 0) + d.getValue()[0]);
            e.putInt("practice_ok_" + d.getKey(), p.getInt("practice_ok_" + d.getKey(), 0) + d.getValue()[1]);
        }
        e.apply();
    }

    /**
     * v6: per-6h limits become allowances per refresh; tiktok's limit and the reels/shorts
     * blocks become the short-form bucket (steep); steep becomes per-budget numbers; the
     * downtime list, morning gate, overrides and carry-past-midnight go.
     */
    private static void migrateToBanks(SharedPreferences p) {
        SharedPreferences.Editor e = p.edit().putBoolean("seeded_v6", true);
        Set<String> steep = p.getStringSet("steep", Set.of());
        int shortMin = 0;
        for (var en : p.getAll().entrySet()) {
            String k = en.getKey();
            if (k.startsWith("limit_") && en.getValue() instanceof Integer i) {
                String pkg = k.substring(6);
                if (Known.TIKTOK.contains(pkg)) shortMin = Math.max(shortMin, i);
                else if (i > 0) {
                    e.putInt("allow_" + pkg, i);
                    if (steep.contains(pkg)) e.putInt("cards_" + pkg, STEEP_CARDS).putInt("miss_" + pkg, STEEP_MISS);
                }
            }
            if (k.startsWith("limit_") || k.startsWith("req_") || k.startsWith("until_") || k.startsWith("section_")
                    || k.startsWith("morning_") || k.startsWith("quiz_") || k.startsWith("extra_") || k.startsWith("paid_")) e.remove(k);
        }
        boolean sections = p.getBoolean("section_ig_reels", false) || p.getBoolean("section_yt_shorts", false);
        if (shortMin == 0 && sections) shortMin = 10;
        if (shortMin > 0) e.putInt("allow_" + SHORT, shortMin).putInt("cards_" + SHORT, STEEP_CARDS).putInt("miss_" + SHORT, STEEP_MISS);
        e.remove("steep").remove("distracting").remove("carry_overnight").remove("screen_off").remove("block_reels").apply();
    }

    // ── setup and per-app rules
    static boolean setupDone(Context c) {
        return p(c).getBoolean("setup_done", false);
    }

    static void setSetupDone(Context c, boolean done) {
        p(c).edit().putBoolean("setup_done", done).apply();
    }

    private static boolean inSet(Context c, String key, String v) {
        return p(c).getStringSet(key, Set.of()).contains(v);
    }

    private static void putInSet(Context c, String key, String v, boolean on) {
        Set<String> s = new HashSet<>(p(c).getStringSet(key, Set.of()));
        if (on) s.add(v); else s.remove(v);
        p(c).edit().putStringSet(key, s).apply();
    }

    /** Links to this app open it for SESSION_MS each, past its limit (once per link a day). */
    static boolean linksOnly(Context c, String pkg) {
        return inSet(c, "links_only", pkg);
    }

    static void setLinksOnly(Context c, String pkg, boolean on) {
        putInSet(c, "links_only", pkg, on);
    }

    static Set<String> linksOnlyApps(Context c) {
        return new HashSet<>(p(c).getStringSet("links_only", Set.of()));
    }

    /** helm's API base URLs, tried in order (comma-separated); empty = no helm. */
    static String[] helmBases(Context c) {
        String s = p(c).getString("helm_url", "").trim();
        return s.isEmpty() ? new String[0] : s.split("\\s*,\\s*");
    }

    static void setHelmUrl(Context c, String s) {
        p(c).edit().putString("helm_url", s.trim()).apply();
    }

    static String notesRoot(Context c) {
        return p(c).getString("notes_root", "");
    }

    static void setNotesRoot(Context c, String root) {
        String r = root.trim();
        if (!r.isEmpty() && !r.endsWith("/")) r += "/";
        p(c).edit().putString("notes_root", r).apply();
    }

    // ── budgets: an app's package, or SHORT

    /** The short-form bucket: tiktok, instagram reels and youtube shorts share one budget. */
    static final String SHORT = "short";

    /** Minutes one refresh adds to the bank (0 = not limited). */
    static int allowance(Context c, String id) {
        return p(c).getInt("allow_" + id, 0);
    }

    static void setAllowance(Context c, String id, int min) {
        p(c).edit().putInt("allow_" + id, min).apply();
    }

    static boolean shortOn(Context c) {
        return allowance(c, SHORT) > 0;
    }

    /** Which budget an app's time comes out of. */
    static String budgetOf(Context c, String pkg) {
        return Known.TIKTOK.contains(pkg) && shortOn(c) ? SHORT : pkg;
    }

    static String label(Context c, String id) {
        if (id.startsWith("cat:")) return id.substring(4) + " apps";
        return SHORT.equals(id) ? "short form" : Usage.label(c, id);
    }

    /** Every limited budget (apps and short form). */
    static Set<String> limited(Context c) {
        Set<String> out = new HashSet<>();
        for (var e : p(c).getAll().entrySet()) {
            if (e.getKey().startsWith("allow_") && e.getValue() instanceof Integer i && i > 0) out.add(e.getKey().substring(6));
        }
        return out;
    }

    /** Cards right needed for a refresh. */
    static int cards(Context c, String id) {
        return p(c).getInt("cards_" + id, DEFAULT_CARDS);
    }

    /** Extra cards each wrong guess costs; above 0 makes the budget steep. */
    static int missCost(Context c, String id) {
        return p(c).getInt("miss_" + id, 0);
    }

    static boolean steep(Context c, String id) {
        return missCost(c, id) > 0;
    }

    static void setCards(Context c, String id, int n) {
        p(c).edit().putInt("cards_" + id, n).apply();
    }

    static void setMissCost(Context c, String id, int n) {
        p(c).edit().putInt("miss_" + id, n).apply();
    }

    /** Steep on: STEEP_CARDS and STEEP_MISS; off: DEFAULT_CARDS and no miss cost. */
    static void setSteep(Context c, String id, boolean on) {
        p(c).edit().putInt("cards_" + id, on ? STEEP_CARDS : DEFAULT_CARDS).putInt("miss_" + id, on ? STEEP_MISS : 0).apply();
    }

    static int boostCards(Context c) {
        return p(c).getInt("boost_cards", BOOST_CARDS);
    }

    static int boostMinutes(Context c) {
        return p(c).getInt("boost_min", BOOST_MIN);
    }

    static int boostsPerDay(Context c) {
        return p(c).getInt("boosts_per_day", BOOSTS_PER_DAY);
    }

    /** Boosts a day for one budget (the global number unless set on its page). */
    static int boostsPerDay(Context c, String id) {
        return p(c).getInt("boostsday_" + id, boostsPerDay(c));
    }

    static void setBoostsPerDay(Context c, String id, int n) {
        p(c).edit().putInt("boostsday_" + id, Math.max(0, n)).apply();
    }

    static void setBoost(Context c, int cards, int min, int perDay) {
        p(c).edit().putInt("boost_cards", cards).putInt("boost_min", min).putInt("boosts_per_day", perDay).apply();
    }

    // category caps: minutes a day across every app in an android category
    static int categoryLimit(Context c, String cat) {
        return p(c).getInt("catlimit_" + cat, 0);
    }

    static void setCategoryLimit(Context c, String cat, int min) {
        p(c).edit().putInt("catlimit_" + cat, min).apply();
    }

    static Set<String> limitedCategories(Context c) {
        Set<String> out = new HashSet<>();
        for (var e : p(c).getAll().entrySet()) {
            if (e.getKey().startsWith("catlimit_") && e.getValue() instanceof Integer i && i > 0) out.add(e.getKey().substring(9));
        }
        return out;
    }

    // downtime: every limited app is shut between these times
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
    static boolean allowNotifications(Context c) {
        return p(c).getBoolean("allow_notifications", false);
    }

    static void setAllowNotifications(Context c, boolean on) {
        p(c).edit().putBoolean("allow_notifications", on).apply();
    }

    /** {answered, right} today, every quiz included. */
    static int[] practiceToday(Context c) {
        String d = Usage.iso(System.currentTimeMillis());
        return new int[]{p(c).getInt("practice_n_" + d, 0), p(c).getInt("practice_ok_" + d, 0)};
    }

    /** Cards answered on a given yyyy-MM-dd (practice and earning time alike). */
    static int practiceOn(Context c, String date) {
        return p(c).getInt("practice_n_" + date, 0);
    }

    static void countPractice(Context c, boolean ok) {
        String d = Usage.iso(System.currentTimeMillis());
        p(c).edit().putInt("practice_n_" + d, p(c).getInt("practice_n_" + d, 0) + 1)
                .putInt("practice_ok_" + d, p(c).getInt("practice_ok_" + d, 0) + (ok ? 1 : 0)).apply();
    }

    // ── 6-hour windows
    static final int WINDOW_HOURS = 6, WINDOWS = 24 / WINDOW_HOURS;
    /** Reading this long in one window unlocks a check on the note; passing it is a refresh. */
    static final long READ_TO_EARN_MS = 5 * 60_000L;
    static final int PAGE_QUESTIONS = 3;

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

    /** When the next window (and its refresh) starts, as HH:mm. */
    static String nextWindowLabel() {
        return Ui.hhmm((window() + 1) * WINDOW_HOURS * 60 % (24 * 60));
    }

    /** Whether budget id's refresh for window w today has been earned (midnight's is free). */
    static boolean refreshed(Context c, String id, int w) {
        String k = Usage.iso(System.currentTimeMillis()) + "_" + w;
        return w == 0 || p(c).getBoolean("paidall_" + k, false) || p(c).getBoolean("ref_" + id + "_" + k, false);
    }

    /** This window's refresh is still there to earn. */
    static boolean refreshDue(Context c, String id) {
        return !refreshed(c, id, window());
    }

    static void refresh(Context c, String id, String how) {
        if (!refreshDue(c, id)) return;
        p(c).edit().putBoolean("ref_" + id + "_" + windowKey(), true).apply();
        String label = label(c, id);
        History.add(c, "refresh", label + " · +" + allowance(c, id) + "m · " + windowLabel() + " refresh · " + how);
        GateService.pill(Ui.UNLOCK, label + " · +" + allowance(c, id) + "m", Ui.BLUE_BRIGHT);
    }

    /** Ticking a helm block refreshes every budget this window: real work beats trivia. */
    static void refreshAll(Context c, String how) {
        if (window() == 0 || p(c).getBoolean("paidall_" + windowKey(), false)) return;
        p(c).edit().putBoolean("paidall_" + windowKey(), true).apply();
        History.add(c, "refresh", "every app · " + windowLabel() + " refresh · " + how);
        GateService.pill(Ui.UNLOCK, windowLabel() + " refresh for every app · " + how, Ui.BLUE_BRIGHT);
    }

    /** Boosts taken in window w today. */
    static int boostsIn(Context c, String id, int w) {
        return p(c).getInt("boost_" + id + "_" + Usage.iso(System.currentTimeMillis()) + "_" + w, 0);
    }

    static int boostsLeft(Context c, String id) {
        int used = 0;
        for (int w = 0; w < WINDOWS; w++) used += boostsIn(c, id, w);
        return Math.max(0, boostsPerDay(c, id) - used);
    }

    /** Minutes each boost in window w added (stored, so changing the setting doesn't rewrite the day). */
    static int boostMinutesIn(Context c, String id, int w) {
        return p(c).getInt("boostmin_" + id + "_" + Usage.iso(System.currentTimeMillis()) + "_" + w, 0);
    }

    static void boost(Context c, String id, String how) {
        if (boostsLeft(c, id) <= 0) return;
        String k = id + "_" + windowKey();
        int min = boostMinutes(c);
        p(c).edit().putInt("boost_" + k, p(c).getInt("boost_" + k, 0) + 1)
                .putInt("boostmin_" + k, p(c).getInt("boostmin_" + k, 0) + min).apply();
        String label = label(c, id);
        History.add(c, "quiz", label + " · boost +" + min + "m · " + how);
        GateService.pill(Ui.UNLOCK, label + " · boost +" + min + "m", Ui.BLUE_BRIGHT);
    }

    /** A bypass of the current helm focus block for one budget: lasts until that block ends. */
    static boolean focusPassed(Context c, String id, String focus) {
        return p(c).getString("focuspass_" + id, "").equals(Usage.iso(System.currentTimeMillis()) + "|" + focus);
    }

    static void passFocus(Context c, String id, String focus) {
        p(c).edit().putString("focuspass_" + id, Usage.iso(System.currentTimeMillis()) + "|" + focus).apply();
        History.add(c, "bypass", label(c, id) + " · past helm focus: " + focus);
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

    /** A tick made in the app: remembered as seen, so the service's next look doesn't pay it twice. */
    static void sawTick(Context c, int id) {
        String k = "ticks_" + Usage.iso(System.currentTimeMillis());
        Set<String> known = new HashSet<>(p(c).getStringSet(k, Set.of()));
        known.add(Integer.toString(id));
        p(c).edit().putStringSet(k, known).apply();
    }

    static int minutesOfDay(long t) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(t);
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
    }

    // ── reading towards a refresh: one pot per window, whatever was open and wherever it was
    // opened from; a passed check spends READ_TO_EARN_MS of it on one app's refresh
    static long readThisWindow(Context c) {
        return p(c).getLong("read_any_" + windowKey(), 0);
    }

    /** Adds time on one page to the pot, and to the list of what's been read for it. */
    static void addRead(Context c, String path, long ms) {
        if (ms <= 0) return;
        org.json.JSONObject log = readLog(c);
        try {
            log.put(path, log.optLong(path) + ms);
        } catch (org.json.JSONException ignored) {}
        p(c).edit().putLong("read_any_" + windowKey(), readThisWindow(c) + ms).putString("readlog_" + windowKey(), log.toString()).apply();
    }

    /** A check was passed: its minutes are spent, and what was read has been asked about. */
    static void spendRead(Context c) {
        p(c).edit().putLong("read_any_" + windowKey(), Math.max(0, readThisWindow(c) - READ_TO_EARN_MS)).remove("readlog_" + windowKey()).apply();
    }

    private static org.json.JSONObject readLog(Context c) {
        try {
            return new org.json.JSONObject(p(c).getString("readlog_" + windowKey(), "{}"));
        } catch (org.json.JSONException e) {
            return new org.json.JSONObject();
        }
    }

    /** On screen for less than this, a page was only opened, not read. */
    private static final long READ_THING_MS = 30_000;

    /** Pages read this window since the last passed check, the longest read first. */
    static java.util.List<String> readThings(Context c) {
        org.json.JSONObject log = readLog(c);
        java.util.List<String> out = new java.util.ArrayList<>();
        for (var it = log.keys(); it.hasNext(); ) {
            String k = it.next();
            if (log.optLong(k) >= READ_THING_MS) out.add(k);
        }
        out.sort((x, y) -> Long.compare(log.optLong(y), log.optLong(x)));
        return out;
    }

    /** A steep app's reading check: two questions for each thing read, five at most. */
    static int steepReadQuestions(int things) {
        return Math.min(5, 2 * Math.max(1, things));
    }

    /** Right answers a reading check takes: on everything read for a steep budget, on the one page otherwise. */
    static int readQuestions(Context c, String id) {
        return steep(c, id) ? steepReadQuestions(readThings(c).size()) : PAGE_QUESTIONS;
    }

    static boolean readEnough(Context c) {
        return readThisWindow(c) >= READ_TO_EARN_MS;
    }

    /** The note last read this window, so its check can be taken later from the block screen. */
    static void setReadPath(Context c, String path) {
        p(c).edit().putString("readpath_any_" + windowKey(), path).apply();
    }

    static String readPath(Context c) {
        return p(c).getString("readpath_any_" + windowKey(), null);
    }

    // ── time that doesn't come out of an app's own bank, per app per window
    /** Time in pkg from links (free). */
    static long linkMs(Context c, String pkg, String day, int w) {
        return p(c).getLong("linkms_" + pkg + "_" + day + "_" + w, 0);
    }

    static void addLinkMs(Context c, String pkg, long ms) {
        String k = "linkms_" + pkg + "_" + windowKey();
        if (ms > 0) p(c).edit().putLong(k, p(c).getLong(k, 0) + ms).apply();
    }

    /** Time in pkg's reels/shorts (charged to SHORT instead). */
    static long shortMs(Context c, String pkg, String day, int w) {
        return p(c).getLong("shortms_" + pkg + "_" + day + "_" + w, 0);
    }

    static void addShortMs(Context c, String pkg, long ms) {
        String k = "shortms_" + pkg + "_" + windowKey();
        if (ms > 0) p(c).edit().putLong(k, p(c).getLong(k, 0) + ms).apply();
    }

    // ── shell: animations that play once (per day, per window, per streak change)
    /** True the first time it's asked on a given day (and records that). */
    static boolean firstOpenToday(Context c) {
        String today = Usage.iso(System.currentTimeMillis());
        if (today.equals(p(c).getString("boot_day", ""))) return false;
        p(c).edit().putString("boot_day", today).apply();
        return true;
    }

    /** The window key home was last drawn in; returns the previous one and stores the current. */
    static String swapHomeWindow(Context c) {
        String prev = p(c).getString("home_window", "");
        p(c).edit().putString("home_window", windowKey()).apply();
        return prev;
    }

    /** The streak value last shown on the learn tab (-1 if never). */
    static int streakSeen(Context c) {
        return p(c).getInt("streak_seen", -1);
    }

    static void setStreakSeen(Context c, int n) {
        p(c).edit().putInt("streak_seen", n).apply();
    }

    static String practiceTopic(Context c) {
        return p(c).getString("practice_topic", null);
    }

    static void setPracticeTopic(Context c, String t) {
        p(c).edit().putString("practice_topic", t).apply();
    }

    /** The cards quizzes ask (see Picks); empty for every card. */
    static Set<String> picks(Context c) {
        return new HashSet<>(p(c).getStringSet("card_picks", Set.of()));
    }

    static void setPicks(Context c, Set<String> picks) {
        p(c).edit().putStringSet("card_picks", new HashSet<>(picks)).apply();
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

    /** Sections (## headings) of a note that have been on screen: reading checks ask about these. */
    static Set<String> readSections(Context c, String path) {
        return new HashSet<>(c.getSharedPreferences("reader_pos", Context.MODE_PRIVATE).getStringSet("sections|" + path, Set.of()));
    }

    static void addReadSections(Context c, String path, Set<String> seen) {
        Set<String> all = readSections(c, path);
        if (all.addAll(seen)) c.getSharedPreferences("reader_pos", Context.MODE_PRIVATE).edit().putStringSet("sections|" + path, all).apply();
    }

    private Config() {}
}
