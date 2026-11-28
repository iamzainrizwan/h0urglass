package dev.zain.hourglass;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** The CS trivia deck in assets/cards.json: {t topic, q question, a answer, w [3 wrong], x why}. */
final class Cards {
    record Card(String topic, String question, String answer, List<String> options, String why) {}

    private static List<JSONObject> deck;
    private static final Random RNG = new Random();

    static synchronized int size(Context c) {
        load(c);
        return deck.size();
    }

    /** A random card with its four options shuffled. */
    static synchronized Card next(Context c) {
        load(c);
        if (deck.isEmpty()) return null;
        try {
            JSONObject o = deck.get(RNG.nextInt(deck.size()));
            List<String> opts = new ArrayList<>();
            opts.add(o.getString("a"));
            JSONArray w = o.getJSONArray("w");
            for (int i = 0; i < w.length(); i++) opts.add(w.getString(i));
            Collections.shuffle(opts, RNG);
            return new Card(o.optString("t"), o.getString("q"), o.getString("a"), opts, o.optString("x", ""));
        } catch (Exception e) {
            return null;
        }
    }

    private static void load(Context c) {
        if (deck != null) return;
        deck = new ArrayList<>();
        try (InputStream in = c.getAssets().open("cards.json")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            in.transferTo(out);
            JSONArray a = new JSONArray(out.toString("UTF-8"));
            for (int i = 0; i < a.length(); i++) deck.add(a.getJSONObject(i));
        } catch (Exception ignored) {
        }
    }

    private Cards() {}
}
