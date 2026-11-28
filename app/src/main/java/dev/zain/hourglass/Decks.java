package dev.zain.hourglass;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.text.Html;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Flashcard decks: built-in packs (assets/decks/*.json) and imported ones (files/decks/*.json),
 * each switched on or off in setup. Imports read JSON, CSV or Anki .apkg; cards without wrong
 * options get three from other answers in the same deck, so everything plays as multiple choice.
 * The stored format is the built-in one: [{t topic, q, a, w [3 wrong], x why}].
 */
final class Decks {
    record Deck(String id, String name, int size, boolean builtIn) {}

    /** Optional packs shipped with the app; nothing is switched on until someone picks it. */
    private static final String[][] BUILT_IN = {{"cs-interview", "computer science interview trivia"}};

    static List<Deck> all(Context c) {
        List<Deck> out = new ArrayList<>();
        for (String[] b : BUILT_IN) out.add(new Deck(b[0], b[1], read(c, b[0]).length(), true));
        File[] files = dir(c).listFiles((d, n) -> n.endsWith(".json"));
        if (files != null) {
            java.util.Arrays.sort(files);
            for (File f : files) {
                String id = f.getName().replace(".json", "");
                out.add(new Deck(id, name(c, id), read(c, id).length(), false));
            }
        }
        return out;
    }

    /** Switched-on deck ids (possibly none: then quizzes ask to add flashcards). */
    static Set<String> enabled(Context c) {
        Set<String> on = new HashSet<>(c.getSharedPreferences("config", Context.MODE_PRIVATE).getStringSet("decks_on", Set.of()));
        on.removeIf(id -> read(c, id).length() == 0);
        return on;
    }

    static void setEnabled(Context c, String id, boolean on) {
        Set<String> s = new HashSet<>(c.getSharedPreferences("config", Context.MODE_PRIVATE).getStringSet("decks_on", Set.of()));
        if (on) s.add(id); else s.remove(id);
        c.getSharedPreferences("config", Context.MODE_PRIVATE).edit().putStringSet("decks_on", s).apply();
        Cards.invalidate();
    }

    static void delete(Context c, String id) {
        File imgs = new File(dir(c), id + "-img");
        File[] fs = imgs.listFiles();
        if (fs != null) for (File f : fs) f.delete();
        imgs.delete();
        new File(dir(c), id + ".json").delete();
        new File(dir(c), id + ".name").delete();
        setEnabled(c, id, false);
    }

    /** A deck's cards (empty array if missing or unreadable). */
    static JSONArray read(Context c, String id) {
        try {
            for (String[] b : BUILT_IN) {
                if (b[0].equals(id)) {
                    try (InputStream in = c.getAssets().open("decks/" + id + ".json")) {
                        return new JSONArray(text(in));
                    }
                }
            }
            File f = new File(dir(c), id + ".json");
            return f.exists() ? new JSONArray(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)) : new JSONArray();
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private static String name(Context c, String id) {
        try {
            return new String(Files.readAllBytes(new File(dir(c), id + ".name").toPath()), StandardCharsets.UTF_8).trim();
        } catch (Exception e) {
            return id;
        }
    }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "decks");
        d.mkdirs();
        return d;
    }

    // ── import

    /**
     * Imports pasted text as a deck: json, csv, tab-separated (a Quizlet copy), or one card per
     * line as "question :: answer" or "question | answer".
     */
    static String importText(Context c, String name, String body) throws Exception {
        String t = body.trim();
        List<JSONObject> cards;
        String deckName = name.isBlank() ? "pasted deck" : name.trim();
        if (t.startsWith("[") || t.startsWith("{")) cards = fromJson(t, deckName);
        else if (t.contains(" :: ") || (t.contains(" | ") && !t.contains("\t"))) {
            cards = new ArrayList<>();
            for (String line : t.split("\n")) {
                String[] p = line.contains(" :: ") ? line.split(" :: ", 2) : line.split(" \\| ", 2);
                if (p.length == 2) cards.add(card(p[0], p[1], "", "", deckName));
            }
        } else cards = fromCsv(t, deckName);
        return save(c, deckName, cards);
    }

    /**
     * Photos of physical flashcards. paired: the photos alternate front, back, front, back;
     * otherwise each photo is one card and you check the real card. Stored as "img:" cards,
     * which the quiz shows as photos and you mark yourself.
     */
    static String importPhotos(Context c, String name, List<Uri> photos, boolean paired) throws Exception {
        if (photos.isEmpty()) throw new Exception("no photos picked");
        if (paired && photos.size() % 2 != 0) throw new Exception("paired needs an even number of photos (front, back, …); got " + photos.size());
        String deckName = name.isBlank() ? "photo cards" : name.trim();
        String id = deckName.toLowerCase(Locale.UK).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        if (id.isEmpty()) id = "photos";
        File imgs = new File(dir(c), id + "-img");
        imgs.mkdirs();
        JSONArray arr = new JSONArray();
        int step = paired ? 2 : 1;
        for (int i = 0; i < photos.size(); i += step) {
            String front = savePhoto(c, photos.get(i), new File(imgs, i + ".jpg"));
            String back = paired ? savePhoto(c, photos.get(i + 1), new File(imgs, (i + 1) + ".jpg")) : "";
            arr.put(new JSONObject().put("t", deckName.toLowerCase(Locale.UK)).put("q", "img:" + front)
                    .put("a", back.isEmpty() ? "img:" : "img:" + back).put("w", new JSONArray()).put("x", ""));
        }
        try (FileOutputStream out = new FileOutputStream(new File(dir(c), id + ".json"))) {
            out.write(arr.toString().getBytes(StandardCharsets.UTF_8));
        }
        try (FileOutputStream out = new FileOutputStream(new File(dir(c), id + ".name"))) {
            out.write(deckName.getBytes(StandardCharsets.UTF_8));
        }
        setEnabled(c, id, true);
        History.add(c, "deck", "added " + deckName + " · " + arr.length() + " photo cards");
        return deckName + ": " + arr.length() + " photo cards";
    }

    /** Copies a photo in, scaled to at most 1600px and re-encoded as jpeg. Returns its absolute path. */
    private static String savePhoto(Context c, Uri uri, File to) throws Exception {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            android.graphics.BitmapFactory.decodeStream(in, null, o);
        }
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / sample > 1600) sample *= 2;
        o = new android.graphics.BitmapFactory.Options();
        o.inSampleSize = sample;
        android.graphics.Bitmap b;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            b = android.graphics.BitmapFactory.decodeStream(in, null, o);
        }
        if (b == null) throw new Exception("couldn't read a photo");
        try (FileOutputStream out = new FileOutputStream(to)) {
            b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out);
        }
        return to.getAbsolutePath();
    }

    /** Imports a picked file, switches the deck on, and returns a one-line summary. Throws with a readable message. */
    static String importFrom(Context c, Uri uri) throws Exception {
        String file = displayName(c, uri);
        String lower = file.toLowerCase(Locale.UK);
        String deckName = file.replaceAll("\\.[A-Za-z0-9]+$", "");
        List<JSONObject> cards;
        if (lower.endsWith(".apkg") || lower.endsWith(".colpkg")) cards = fromAnki(c, uri, deckName);
        else {
            String body;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                body = text(in);
            }
            String t = body.trim();
            if (t.startsWith("[") || t.startsWith("{")) cards = fromJson(t, deckName);
            else cards = fromCsv(body, deckName);
        }
        return save(c, deckName, cards);
    }

    private static String save(Context c, String deckName, List<JSONObject> cards) throws Exception {
        cards.removeIf(o -> o.optString("q").isBlank() || o.optString("a").isBlank());
        if (cards.size() < 4) throw new Exception("found " + cards.size() + " usable cards; a deck needs at least 4");
        fillWrong(cards);

        String id = deckName.toLowerCase(Locale.UK).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        if (id.isEmpty()) id = "deck";
        if (id.equals(BUILT_IN[0][0])) id += "-imported";
        JSONArray arr = new JSONArray();
        for (JSONObject o : cards) arr.put(o);
        try (FileOutputStream out = new FileOutputStream(new File(dir(c), id + ".json"))) {
            out.write(arr.toString().getBytes(StandardCharsets.UTF_8));
        }
        try (FileOutputStream out = new FileOutputStream(new File(dir(c), id + ".name"))) {
            out.write(deckName.getBytes(StandardCharsets.UTF_8));
        }
        setEnabled(c, id, true);
        History.add(c, "deck", "imported " + deckName + " · " + cards.size() + " cards");
        return deckName + ": " + cards.size() + " cards";
    }

    /** [{q, a, w?, x?, t?}] or {"name": ..., "cards": [...]}; also accepts question/answer/wrong/explanation/topic keys. */
    private static List<JSONObject> fromJson(String body, String deckName) throws Exception {
        JSONArray arr;
        if (body.startsWith("{")) {
            JSONObject o = new JSONObject(body);
            arr = o.getJSONArray("cards");
        } else {
            arr = new JSONArray(body);
        }
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject in = arr.getJSONObject(i);
            JSONObject o = card(first(in, "q", "question", "front"), first(in, "a", "answer", "back"),
                    first(in, "x", "explanation", "why"), first(in, "t", "topic", "deck"), deckName);
            JSONArray w = in.optJSONArray("w");
            if (w == null) w = in.optJSONArray("wrong");
            if (w != null) o.put("w", w);
            out.add(o);
        }
        return out;
    }

    /** question,answer[,wrong1,wrong2,wrong3][,explanation][,topic]; a header row is skipped. */
    private static List<JSONObject> fromCsv(String body, String deckName) {
        List<JSONObject> out = new ArrayList<>();
        List<List<String>> rows = csv(body);
        for (int r = 0; r < rows.size(); r++) {
            List<String> f = rows.get(r);
            if (f.size() < 2) continue;
            if (r == 0 && f.get(0).trim().equalsIgnoreCase("question")) continue;
            try {
                JSONObject o = card(f.get(0), f.get(1), f.size() > 5 ? f.get(5) : "", f.size() > 6 ? f.get(6) : "", deckName);
                if (f.size() >= 5 && !f.get(2).isBlank() && !f.get(3).isBlank() && !f.get(4).isBlank()) {
                    o.put("w", new JSONArray().put(f.get(2).trim()).put(f.get(3).trim()).put(f.get(4).trim()));
                }
                out.add(o);
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private static List<List<String>> csv(String s) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        String firstLine = s.contains("\n") ? s.substring(0, s.indexOf('\n')) : s;
        char sep = firstLine.indexOf('\t') >= 0 ? '\t' : ','; // a Quizlet export is term<tab>definition
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (quoted) {
                if (ch == '"' && i + 1 < s.length() && s.charAt(i + 1) == '"') { cell.append('"'); i++; }
                else if (ch == '"') quoted = false;
                else cell.append(ch);
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == sep) {
                row.add(cell.toString()); cell.setLength(0);
            } else if (ch == '\n') {
                row.add(cell.toString()); cell.setLength(0);
                rows.add(row); row = new ArrayList<>();
            } else if (ch != '\r') {
                cell.append(ch);
            }
        }
        if (cell.length() > 0 || !row.isEmpty()) { row.add(cell.toString()); rows.add(row); }
        return rows;
    }

    private static final Pattern CLOZE = Pattern.compile("\\{\\{c\\d+::(.+?)(?:::[^\\}]*)?\\}\\}"); // braces escaped: android's icu regex is strict

    /**
     * Anki .apkg: a zip holding a SQLite collection. Each note's first field is the front and its
     * second the back; cloze notes become fill-the-gap cards. Newer exports keep only a
     * compressed collection we can't read, so those ask for the "support older Anki versions" export.
     */
    private static List<JSONObject> fromAnki(Context c, Uri uri, String deckName) throws Exception {
        File db = null;
        boolean onlyNew = false;
        try (ZipInputStream zip = new ZipInputStream(c.getContentResolver().openInputStream(uri))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                String n = e.getName();
                if (n.equals("collection.anki21") || (n.equals("collection.anki2") && db == null)) {
                    File f = new File(c.getCacheDir(), "import-" + n);
                    try (FileOutputStream out = new FileOutputStream(f)) {
                        Ui.copy(zip, out);
                    }
                    db = f;
                } else if (n.equals("collection.anki21b")) {
                    onlyNew = true;
                }
            }
        }
        if (db == null) {
            throw new Exception(onlyNew ? "this .apkg uses Anki's newest format: re-export it with \"support older Anki versions\" ticked"
                    : "no Anki collection inside this file");
        }
        List<JSONObject> out = new ArrayList<>();
        try (SQLiteDatabase sql = SQLiteDatabase.openDatabase(db.getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor cur = sql.rawQuery("SELECT flds, tags FROM notes", null)) {
            while (cur.moveToNext()) {
                String[] f = cur.getString(0).split("\u001f", -1);
                String topic = cur.getString(1).trim().split("\\s+")[0].replace('_', ' ');
                String front = plain(f[0]);
                Matcher m = CLOZE.matcher(f[0]);
                if (m.find()) {
                    String answer = plain(m.group(1));
                    // blank the first cloze, reveal the rest (a plain loop: replaceAll(Function) needs a newer Android)
                    StringBuilder qb = new StringBuilder();
                    Matcher all = CLOZE.matcher(f[0]);
                    int last = 0;
                    boolean first = true;
                    while (all.find()) {
                        qb.append(f[0], last, all.start()).append(first ? "_____" : all.group(1));
                        first = false;
                        last = all.end();
                    }
                    qb.append(f[0].substring(last));
                    String q = plain(qb.toString());
                    out.add(card(q, answer, f.length > 1 ? plain(f[1]) : "", topic, deckName));
                } else if (f.length > 1) {
                    out.add(card(front, plain(f[1]), "", topic, deckName));
                }
            }
        } finally {
            db.delete();
        }
        return out;
    }

    /** Fills in three wrong options from other answers in the deck, closest in length first. */
    private static void fillWrong(List<JSONObject> cards) throws Exception {
        Random rng = new Random(42);
        List<String> answers = new ArrayList<>();
        for (JSONObject o : cards) answers.add(o.getString("a"));
        for (JSONObject o : cards) {
            JSONArray w = o.optJSONArray("w");
            if (w != null && w.length() >= 3) continue;
            String a = o.getString("a");
            List<String> pool = new ArrayList<>(new HashSet<>(answers));
            pool.removeIf(x -> x.equalsIgnoreCase(a));
            Collections.shuffle(pool, rng);
            pool.sort((x, y) -> Integer.compare(Math.abs(x.length() - a.length()), Math.abs(y.length() - a.length())));
            List<String> pick = new ArrayList<>(pool.subList(0, Math.min(8, pool.size())));
            Collections.shuffle(pick, rng);
            JSONArray out = new JSONArray();
            for (int i = 0; i < 3 && i < pick.size(); i++) out.put(pick.get(i));
            o.put("w", out);
        }
    }

    private static JSONObject card(String q, String a, String x, String t, String deckName) throws Exception {
        return new JSONObject().put("q", q.trim()).put("a", a.trim()).put("x", x == null ? "" : x.trim())
                .put("t", t == null || t.isBlank() ? deckName.toLowerCase(Locale.UK) : t.trim());
    }

    private static String first(JSONObject o, String... keys) {
        for (String k : keys) if (o.has(k)) return o.optString(k);
        return "";
    }

    /** Anki fields are HTML: strip tags and entities, keep line breaks as spaces. */
    private static String plain(String html) {
        String s = html.replaceAll("(?i)<br\\s*/?>", " ").replaceAll("(?i)</?(div|p)[^>]*>", " ");
        return Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString().replaceAll("\\s+", " ").trim();
    }

    private static String displayName(Context c, Uri uri) {
        try (Cursor cur = c.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) return cur.getString(0);
        } catch (Exception ignored) {
        }
        String p = uri.getLastPathSegment();
        return p == null ? "deck" : p;
    }

    private static String text(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Ui.copy(in, out);
        return out.toString("UTF-8");
    }

    private Decks() {}
}
