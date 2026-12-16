package dev.zain.hourglass;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * RemNote cards of the modules being studied, from helm's /remnote (m3m0 sync puts them there,
 * maths already rendered to PNG). Cached in files/remnote for offline use. One way: RemNote's due
 * time comes in, nothing goes back. The phone keeps its own schedule in the "remsrs" prefs
 * ("box,due,at", the same boxes as {@link Cards}), and a card is due only when both RemNote and
 * the phone say so. Self-graded: again, hard, good, easy; a list card is graded from its lines.
 */
final class RemCards {
    /** A card: kind is basic, cloze or list; q and a are lines of parts (see m3m0's sync.rs). */
    record Card(String id, String rem, String dir, String module, String path, String kind, boolean ordered, long remDue, JSONArray q, JSONArray a) {
        boolean list() { return "list".equals(kind); }

        /** Its place in the picker. */
        String key() { return Picks.remKey(module, path); }
    }

    static final String[] GRADES = {"again", "hard", "good", "easy"};
    private static final long[] INTERVAL_MS = {
            2 * 60_000L, 24 * 3600_000L, 3 * 24 * 3600_000L, 8 * 24 * 3600_000L, 21 * 24 * 3600_000L, 60 * 24 * 3600_000L};
    /** Fetch at most this often (the laptop syncs every 30 minutes). */
    private static final long FETCH_EVERY_MS = 10 * 60_000L;
    private static final ExecutorService BG = Executors.newSingleThreadExecutor();
    private static final Random RNG = new Random();

    private static List<Card> deck;
    private static List<String> modules;
    private static String lastId;
    private static long lastFetch;

    private static File dir(Context c) {
        return new File(c.getFilesDir(), "remnote");
    }

    static File image(Context c, String name) {
        return new File(new File(dir(c), "img"), name);
    }

    private static SharedPreferences srs(Context c) {
        return c.getSharedPreferences("remsrs", Context.MODE_PRIVATE);
    }

    /** Lines missed last time, per list card: "0 3". */
    private static SharedPreferences missed(Context c) {
        return c.getSharedPreferences("remmiss", Context.MODE_PRIVATE);
    }

    // ── fetch

    /** Fetch the deck and any new images in the background, if a helm address is set. */
    static void refresh(Context c) {
        Context app = c.getApplicationContext();
        if (Config.helmBases(app).length == 0) return;
        long now = System.currentTimeMillis();
        synchronized (RemCards.class) {
            if (now - lastFetch < FETCH_EVERY_MS) return;
            lastFetch = now;
        }
        BG.execute(() -> fetch(app));
    }

    private static void fetch(Context c) {
        for (String base : Config.helmBases(c)) {
            try {
                String body = new String(get(base + "/remnote"), StandardCharsets.UTF_8);
                JSONObject d = new JSONObject(body);
                File f = new File(dir(c), "deck.json");
                JSONObject old = readDeck(c);
                Set<String> names = imageNames(d);
                File img = new File(dir(c), "img");
                img.mkdirs();
                for (String n : names) {
                    File to = new File(img, n);
                    if (to.exists()) continue;
                    byte[] png = get(base + "/remnote/img/" + n);
                    File tmp = new File(img, n + ".tmp");
                    try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(png); }
                    if (!tmp.renameTo(to)) tmp.delete();
                }
                if (old == null || old.optLong("generated") != d.optLong("generated")) {
                    File tmp = new File(dir(c), "deck.json.tmp");
                    try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(body.getBytes(StandardCharsets.UTF_8)); }
                    if (!tmp.renameTo(f)) tmp.delete();
                    File[] all = img.listFiles();
                    if (all != null) for (File x : all) if (!names.contains(x.getName())) x.delete();
                    synchronized (RemCards.class) { deck = null; }
                    Widgets.updateAll(c);
                }
                return;
            } catch (Exception e) { // next base
                android.util.Log.i("h0urglass", "remnote fetch from " + base + ": " + e);
            }
        }
        synchronized (RemCards.class) { lastFetch = 0; } // nothing answered: try again next open
    }

    private static Set<String> imageNames(JSONObject d) {
        Set<String> out = new HashSet<>();
        JSONArray cards = d.optJSONArray("cards");
        for (int i = 0; cards != null && i < cards.length(); i++) {
            JSONObject k = cards.optJSONObject(i);
            if (k == null) continue;
            for (String side : new String[]{"q", "a"}) {
                JSONArray lines = k.optJSONArray(side);
                for (int l = 0; lines != null && l < lines.length(); l++) {
                    JSONArray parts = lines.optJSONArray(l);
                    for (int p = 0; parts != null && p < parts.length(); p++) {
                        JSONObject o = parts.optJSONObject(p);
                        if (o == null) continue;
                        String n = o.optString("m", o.optString("img", ""));
                        if (n.matches("[0-9a-f]{16,64}\\.png")) out.add(n);
                    }
                }
            }
        }
        return out;
    }

    private static byte[] get(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(2500);
        h.setReadTimeout(10000);
        try (InputStream in = h.getInputStream()) {
            if (h.getResponseCode() != 200) throw new Exception("http " + h.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Ui.copy(in, out);
            return out.toByteArray();
        } finally {
            h.disconnect();
        }
    }

    private static JSONObject readDeck(Context c) {
        String s = Notes.readText(new File(dir(c), "deck.json"));
        try {
            return s == null ? null : new JSONObject(s);
        } catch (Exception e) {
            return null;
        }
    }

    // ── the deck

    private static void load(Context c) {
        if (deck != null) return;
        deck = new ArrayList<>();
        modules = new ArrayList<>();
        JSONObject d = readDeck(c);
        if (d == null) return;
        JSONArray m = d.optJSONArray("modules");
        for (int i = 0; m != null && i < m.length(); i++) modules.add(m.optString(i));
        JSONArray a = d.optJSONArray("cards");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || o.optJSONArray("q") == null) continue;
            deck.add(new Card(o.optString("id"), o.optString("rem"), o.optString("dir", "f"), o.optString("module"), o.optString("path"), o.optString("kind", "basic"),
                    o.optBoolean("ordered"), o.optLong("due"), o.optJSONArray("q"),
                    o.optJSONArray("a") == null ? new JSONArray() : o.optJSONArray("a")));
        }
    }

    /** The modules being studied, as practice topics. */
    static synchronized List<String> modules(Context c) {
        load(c);
        return new ArrayList<>(modules);
    }

    static synchronized boolean isModule(Context c, String topic) {
        load(c);
        return topic != null && modules.contains(topic);
    }

    static synchronized int size(Context c) {
        load(c);
        return deck.size();
    }

    /**
     * A module's cards to read through, in outline order: one per rem (its forward card, the
     * backward one only when there's no other), so a two-way card isn't listed twice.
     */
    static synchronized List<Card> browse(Context c, String module) {
        load(c);
        java.util.LinkedHashMap<String, Card> byRem = new java.util.LinkedHashMap<>();
        for (Card k : deck) {
            if (!module.equals(k.module())) continue;
            Card had = byRem.get(k.rem());
            if (had == null || ("b".equals(had.dir()) && !"b".equals(k.dir()))) byRem.put(k.rem(), k);
        }
        return new ArrayList<>(byRem.values());
    }

    // a week read through (RemBrowseActivity) is a page like a note: "remnote:FC2 / Week 1 - Automata"
    private static final String PAGE = "remnote:";

    static String page(String module, String week) {
        return PAGE + module + " / " + week;
    }

    static boolean isPage(String id) {
        return id != null && id.startsWith(PAGE) && id.contains(" / ");
    }

    static String pageTitle(String id) {
        return id.substring(PAGE.length()).replaceFirst(" / ", " · ").toLowerCase(java.util.Locale.UK);
    }

    /** The week's place in the picker. */
    static String pageKey(String id) {
        String[] p = id.substring(PAGE.length()).split(" / ", 2);
        return Picks.key("rem", p[0], p[1]);
    }

    /** What a check on a week asks: the topics that were on screen, or the whole week if they have too few cards. */
    static Set<String> pagePicks(Context c, String id) {
        Set<String> read = Config.readSections(c, id);
        int n = 0;
        for (String k : keys(c)) if (read.contains(k)) n++;
        return n >= Config.PAGE_QUESTIONS ? read : Set.of(pageKey(id));
    }

    /** Every card's place in the picker, in outline order. */
    static synchronized List<String> keys(Context c) {
        load(c);
        List<String> out = new ArrayList<>();
        for (Card k : deck) out.add(k.key());
        return out;
    }

    /** When the phone last graded it, 0 if never. */
    private static long phoneAt(SharedPreferences s, String id) {
        String[] st = s.getString(id, "").split(",");
        return st.length < 3 ? 0 : Long.parseLong(st[2]);
    }

    /** Phone due time, 0 if never answered here. */
    private static long phoneDue(SharedPreferences s, String id) {
        String st = s.getString(id, null);
        return st == null ? 0 : Long.parseLong(st.split(",")[1]);
    }

    private static int box(SharedPreferences s, String id) {
        String st = s.getString(id, null);
        return st == null ? 0 : Integer.parseInt(st.split(",")[0]);
    }

    private static boolean due(SharedPreferences s, Card k, long now) {
        return k.remDue() <= now && phoneDue(s, k.id()) <= now;
    }

    static synchronized int dueCount(Context c) {
        load(c);
        SharedPreferences s = srs(c);
        long now = System.currentTimeMillis();
        int n = 0;
        for (Card k : deck) if (due(s, k, now)) n++;
        return n;
    }

    /**
     * A due card (lowest phone box first, then at random), from one module or any; never the same
     * card twice in a row. When none is due: null, or with anyway the card answered here longest ago
     * (never, first), soonest due between equals, so a short list goes round instead of repeating two.
     */
    static Card next(Context c, String module, boolean anyway) {
        return next(c, k -> module == null || module.equals(k.module()), anyway);
    }

    /** The same, from the picked weeks and topics. */
    static Card nextPicked(Context c, Set<String> picks, boolean anyway) {
        return next(c, k -> Picks.has(picks, k.key()), anyway);
    }

    private static synchronized Card next(Context c, java.util.function.Predicate<Card> only, boolean anyway) {
        load(c);
        SharedPreferences s = srs(c);
        long now = System.currentTimeMillis();
        List<Card> due = new ArrayList<>();
        int dueBox = Integer.MAX_VALUE;
        Card soonest = null;
        long soonestAt = Long.MAX_VALUE, soonestLast = Long.MAX_VALUE;
        for (Card k : deck) {
            if (!only.test(k)) continue;
            if (k.id().equals(lastId) && deck.size() > 1) continue;
            if (due(s, k, now)) {
                int b = box(s, k.id());
                if (b < dueBox) { due.clear(); dueBox = b; }
                if (b == dueBox) due.add(k);
            } else {
                long at = Math.max(k.remDue(), phoneDue(s, k.id()));
                long last = phoneAt(s, k.id());
                if (last < soonestLast || last == soonestLast && at < soonestAt) { soonestLast = last; soonestAt = at; soonest = k; }
            }
        }
        Card k = !due.isEmpty() ? due.get(RNG.nextInt(due.size())) : anyway ? soonest : null;
        if (k != null) lastId = k.id();
        return k;
    }

    /** Record a grade (0 again .. 3 easy) and, for a list card, which lines were missed. */
    static synchronized void grade(Context c, Card k, int g, Set<Integer> missedLines) {
        SharedPreferences s = srs(c);
        int box = box(s, k.id());
        box = g == 0 ? 0 : g == 1 ? Math.max(box, 1) : Math.min(box + g - 1, INTERVAL_MS.length - 1);
        long now = System.currentTimeMillis();
        s.edit().putString(k.id(), box + "," + (now + INTERVAL_MS[box]) + "," + now).apply();
        if (missedLines != null) {
            StringBuilder b = new StringBuilder();
            for (int i : missedLines) b.append(b.length() == 0 ? "" : " ").append(i);
            if (b.length() == 0) missed(c).edit().remove(k.id()).apply();
            else missed(c).edit().putString(k.id(), b.toString()).apply();
        }
    }

    /** Lines of a list card missed the last time it was answered. */
    static synchronized Set<Integer> missedLines(Context c, Card k) {
        Set<Integer> out = new HashSet<>();
        for (String p : missed(c).getString(k.id(), "").split(" ")) {
            if (!p.isEmpty()) out.add(Integer.parseInt(p));
        }
        return out;
    }

    /** All ticked: good; one cross: hard; more: again. */
    static int gradeForLines(int lines, int crosses) {
        return crosses == 0 ? 2 : crosses == 1 && lines > 1 ? 1 : 0;
    }

    /** How long until a card comes back: the later of the phone's and RemNote's due. */
    static synchronized long dueIn(Context c, Card k) {
        return Math.max(0, Math.max(k.remDue(), phoneDue(srs(c), k.id())) - System.currentTimeMillis());
    }

    private RemCards() {}
}
