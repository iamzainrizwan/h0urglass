package dev.zain.hourglass;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * The cards of every switched-on deck ({t topic, q question, a answer, w [3 wrong], x why}),
 * dealt by spaced repetition (Leitner boxes): a miss sends a card back to box 0 to return in
 * minutes; each hit moves it up a box and pushes it further out. Due cards come first, lowest
 * box first; then cards never seen; then whatever is closest to due.
 */
final class Cards {
    record Card(String topic, String question, String answer, List<String> options, String why) {}

    /** How long until a card in each box is due again. */
    private static final long[] INTERVAL_MS = {
            2 * 60_000L, 24 * 3600_000L, 3 * 24 * 3600_000L, 8 * 24 * 3600_000L, 21 * 24 * 3600_000L, 60 * 24 * 3600_000L};

    private static List<JSONObject> deck;
    private static final Random RNG = new Random();
    private static String lastQuestion;

    static synchronized int size(Context c) {
        load(c);
        return deck.size();
    }

    private static SharedPreferences srs(Context c) {
        return c.getSharedPreferences("srs", Context.MODE_PRIVATE);
    }

    static Card next(Context c) {
        return next(c, null);
    }

    /** A photo card (front "img:path", back "img:path" or "img:" for none): shown as photos, self-marked. */
    static boolean isPhoto(Card k) {
        return k.question().startsWith("img:");
    }

    /** A card the home-screen widget can show (it has no room for photos). */
    static Card nextText(Context c) {
        for (int i = 0; i < 25; i++) {
            Card k = next(c);
            if (k == null || !isPhoto(k)) return k;
        }
        return null;
    }

    /** All topics in deck order, for the practice filter. */
    static synchronized List<String> topics(Context c) {
        load(c);
        List<String> out = new ArrayList<>();
        for (JSONObject o : deck) if (!out.contains(o.optString("t"))) out.add(o.optString("t"));
        return out;
    }

    /** How long until this card is due again (after recording), or -1 if it isn't a deck card. */
    static synchronized long dueIn(Context c, Card card) {
        String st = srs(c).getString(card.question(), null);
        return st == null ? -1 : Math.max(0, Long.parseLong(st.split(",")[1]) - System.currentTimeMillis());
    }

    /** The next card by spaced repetition, options shuffled; never the same card twice in a row. */
    static synchronized Card next(Context c, String topic) {
        Card k = pick(c, topic == null ? null : o -> topic.equals(o.optString("t")));
        return k == null && topic != null ? pick(c, null) : k; // topic had nothing left
    }

    /** Every card's place in the picker. */
    static synchronized List<String> keys(Context c) {
        load(c);
        List<String> out = new ArrayList<>();
        for (JSONObject o : deck) out.add(Picks.deckKey(o.optString("t")));
        return out;
    }

    /** The next card from the picked topics, or null if they have none (or only the one just asked). */
    static synchronized Card nextPicked(Context c, java.util.Set<String> picks) {
        return pick(c, o -> Picks.has(picks, Picks.deckKey(o.optString("t"))));
    }

    /**
     * The next card linked to a note (a reading check), from the given sections only when
     * there are at least min of them there; null if the note has fewer than min linked cards.
     */
    static synchronized Card nextIn(Context c, String note, java.util.Set<String> sections, int min) {
        load(c);
        java.util.function.Predicate<JSONObject> inNote = o -> note.equals(noteOf(o));
        java.util.function.Predicate<JSONObject> inRead = o -> inNote.test(o) && sections != null && sections.contains(sectionOf(o));
        int all = 0, read = 0;
        for (JSONObject o : deck) {
            if (inNote.test(o)) all++;
            if (inRead.test(o)) read++;
        }
        if (all < min) return null;
        return pick(c, read >= min ? inRead : inNote);
    }

    /** Where a card is taught: "builtin:data-structures.md#Heaps", or null. */
    static synchronized String link(Context c, Card card) {
        load(c);
        for (JSONObject o : deck) {
            if (!card.question().equals(o.optString("q"))) continue;
            String n = noteOf(o);
            return n == null ? null : n + "#" + sectionOf(o);
        }
        return null;
    }

    /** "n" is "file#Heading" for a built-in note, or "sourceId:path#Heading". */
    private static String noteOf(JSONObject o) {
        String n = o.optString("n");
        if (n.isEmpty()) return null;
        int hash = n.indexOf('#');
        String note = hash < 0 ? n : n.substring(0, hash);
        return note.contains(":") ? note : Notes.BUILTIN + ":" + note;
    }

    private static String sectionOf(JSONObject o) {
        String n = o.optString("n");
        int hash = n.indexOf('#');
        return hash < 0 ? "" : n.substring(hash + 1);
    }

    private static Card pick(Context c, java.util.function.Predicate<JSONObject> only) {
        load(c);
        if (deck.isEmpty()) return null;
        SharedPreferences s = srs(c);
        long now = System.currentTimeMillis();
        List<JSONObject> due = new ArrayList<>(), fresh = new ArrayList<>();
        int dueBox = Integer.MAX_VALUE;
        JSONObject soonest = null;
        long soonestAt = Long.MAX_VALUE;
        for (JSONObject o : deck) {
            if (only != null && !only.test(o)) continue;
            String q = o.optString("q");
            if (q.equals(lastQuestion) && deck.size() > 1) continue;
            String st = s.getString(q, null);
            if (st == null) { fresh.add(o); continue; }
            String[] p = st.split(",");
            int box = Integer.parseInt(p[0]);
            long at = Long.parseLong(p[1]);
            if (at <= now) {
                if (box < dueBox) { due.clear(); dueBox = box; }
                if (box == dueBox) due.add(o);
            } else if (at < soonestAt) {
                soonestAt = at;
                soonest = o;
            }
        }
        JSONObject o = !due.isEmpty() ? due.get(RNG.nextInt(due.size()))
                : !fresh.isEmpty() ? fresh.get(RNG.nextInt(fresh.size()))
                : soonest != null ? soonest : deck.get(RNG.nextInt(deck.size()));
        if (only != null && !only.test(o)) return null;
        try {
            lastQuestion = o.getString("q");
            List<String> opts = new ArrayList<>();
            opts.add(o.getString("a"));
            JSONArray w = o.optJSONArray("w");
            if (w == null) w = new JSONArray();
            for (int i = 0; i < w.length(); i++) opts.add(w.getString(i));
            Collections.shuffle(opts, RNG);
            return new Card(o.optString("t"), o.getString("q"), o.getString("a"), opts, o.optString("x", ""));
        } catch (Exception e) {
            return null;
        }
    }

    /** Record an answer to a deck card (page questions aren't in the deck and are ignored). */
    static synchronized void record(Context c, Card card, boolean right) {
        SharedPreferences s = srs(c);
        String st = s.getString(card.question(), null);
        boolean inDeck = st != null;
        if (!inDeck) {
            for (JSONObject o : deck) if (card.question().equals(o.optString("q"))) { inDeck = true; break; }
        }
        if (!inDeck) return;
        int box = st == null ? 0 : Integer.parseInt(st.split(",")[0]);
        box = right ? Math.min(box + 1, INTERVAL_MS.length - 1) : 0;
        long now = System.currentTimeMillis();
        s.edit().putString(card.question(), box + "," + (now + INTERVAL_MS[box]) + "," + now).apply();
        CardSync.soon(c);
    }

    /*
     * Sync with helm (see CardSync). A card's state is "box,due,at": at is when it was last
     * answered (epoch ms), so the later answer wins wherever it was given. Older entries have
     * no at and lose to any answer that has one.
     */

    /** Every answered card as {question: {box, due, at}}. */
    static synchronized JSONObject export(Context c) throws org.json.JSONException {
        JSONObject out = new JSONObject();
        for (java.util.Map.Entry<String, ?> e : srs(c).getAll().entrySet()) {
            String[] p = e.getValue().toString().split(",");
            out.put(e.getKey(), new JSONObject().put("box", Integer.parseInt(p[0])).put("due", Long.parseLong(p[1]))
                    .put("at", p.length > 2 ? Long.parseLong(p[2]) : 0));
        }
        return out;
    }

    /** Take every card from merged that was answered later than here; true if anything changed. */
    static synchronized boolean adopt(Context c, JSONObject merged) {
        SharedPreferences s = srs(c);
        SharedPreferences.Editor e = s.edit();
        boolean changed = false;
        for (java.util.Iterator<String> it = merged.keys(); it.hasNext(); ) {
            String q = it.next();
            JSONObject o = merged.optJSONObject(q);
            if (o == null) continue;
            String v = newer(s.getString(q, null), o.optInt("box"), o.optLong("due"), o.optLong("at"));
            if (v != null) { e.putString(q, v); changed = true; }
        }
        if (changed) e.apply();
        return changed;
    }

    /** The state to keep for a card given what's stored here (null: none) and another copy; null keeps local. */
    static String newer(String local, int box, long due, long at) {
        if (local != null) {
            String[] p = local.split(",");
            long localAt = p.length > 2 ? Long.parseLong(p[2]) : 0;
            if (at <= localAt) return null;
        }
        return Math.max(0, Math.min(box, INTERVAL_MS.length - 1)) + "," + due + "," + at;
    }

    /** A card's spaced-repetition state ("box,due"), "" if never answered: changes whenever it's answered anywhere. */
    static synchronized String stamp(Context c, String question) {
        return srs(c).getString(question, "");
    }

    /** Whether a question is in a switched-on deck. */
    static synchronized boolean inDeck(Context c, String question) {
        load(c);
        for (JSONObject o : deck) if (question.equals(o.optString("q"))) return true;
        return false;
    }

    /** Seen cards that are due now. */
    static synchronized int dueCount(Context c) {
        load(c);
        long now = System.currentTimeMillis();
        int n = 0;
        for (Object v : srs(c).getAll().values()) if (Long.parseLong(v.toString().split(",")[1]) <= now) n++;
        return n;
    }

    /** {seen, mastered (box >= 3)} for the learn screen. */
    static synchronized int[] progress(Context c) {
        load(c);
        int seen = 0, mastered = 0;
        for (Object v : srs(c).getAll().values()) {
            seen++;
            if (Integer.parseInt(v.toString().split(",")[0]) >= 3) mastered++;
        }
        return new int[]{seen, mastered};
    }

    /** Every switched-on deck, merged (see {@link Decks}). Reloaded when decks change. */
    private static void load(Context c) {
        if (deck != null) return;
        deck = new ArrayList<>();
        for (String id : Decks.enabled(c)) {
            JSONArray a = Decks.read(c, id);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) deck.add(o);
            }
        }
    }

    static synchronized void invalidate() {
        deck = null;
    }

    private Cards() {}
}
