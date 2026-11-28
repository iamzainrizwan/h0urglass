package dev.zain.hourglass;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Everything worth keeping (settings, limits, card progress, links seen, reading positions,
 * saved days, the history log) as one JSON file in Downloads/h0urglass-backup.json. Downloads
 * survives an uninstall, so a reinstall can import it. Written nightly by the service.
 */
final class Backup {
    static final String NAME = "h0urglass-backup.json";
    private static final String[] PREFS = {"config", "srs", "links", "reader_pos"};
    private static final String[] FILES = {"days.tsv", "history.tsv"};

    static JSONObject snapshot(Context c) throws Exception {
        JSONObject root = new JSONObject().put("version", 1).put("at", System.currentTimeMillis());
        JSONObject prefs = new JSONObject();
        for (String name : PREFS) {
            JSONObject p = new JSONObject();
            for (Map.Entry<String, ?> e : c.getSharedPreferences(name, Context.MODE_PRIVATE).getAll().entrySet()) {
                Object v = e.getValue();
                String type = v instanceof Boolean ? "b" : v instanceof Integer ? "i" : v instanceof Long ? "l"
                        : v instanceof Float ? "f" : v instanceof Set ? "s" : "t";
                Object val = v instanceof Set<?> set ? new JSONArray(set) : v;
                p.put(e.getKey(), new JSONArray().put(type).put(val));
            }
            prefs.put(name, p);
        }
        root.put("prefs", prefs);
        JSONObject files = new JSONObject();
        for (String f : FILES) {
            File file = new File(c.getFilesDir(), f);
            if (file.exists()) files.put(f, new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        }
        // imported decks and pasted notes (text only; photo cards' images are too big for this file)
        for (String d : new String[]{"decks", "pasted"}) addTree(new File(c.getFilesDir(), d), d, files);
        return root.put("files", files);
    }

    private static void addTree(File dir, String rel, JSONObject files) throws Exception {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            String r = rel + "/" + f.getName();
            if (f.isDirectory()) { if (!f.getName().endsWith("-img")) addTree(f, r, files); }
            else if (f.getName().endsWith(".json") || f.getName().endsWith(".name") || f.getName().endsWith(".md")) {
                files.put(r, new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            }
        }
    }

    /** Writes (or overwrites) Downloads/h0urglass-backup.json. Returns false if it couldn't. */
    static boolean export(Context c) {
        if (Build.VERSION.SDK_INT < 29) return false;
        try {
            byte[] data = snapshot(c).toString().getBytes(StandardCharsets.UTF_8);
            ContentResolver r = c.getContentResolver();
            Uri coll = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            Uri target = null;
            try (Cursor cur = r.query(coll, new String[]{MediaStore.Downloads._ID},
                    MediaStore.Downloads.DISPLAY_NAME + "=?", new String[]{NAME}, null)) {
                if (cur != null && cur.moveToFirst()) target = Uri.withAppendedPath(coll, Long.toString(cur.getLong(0)));
            }
            if (target == null) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, NAME);
                v.put(MediaStore.Downloads.MIME_TYPE, "application/json");
                v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                target = r.insert(coll, v);
            }
            if (target == null) return false;
            try (OutputStream out = r.openOutputStream(target, "wt")) {
                out.write(data);
            }
            c.getSharedPreferences("config", Context.MODE_PRIVATE).edit()
                    .putString("backup_day", Usage.iso(System.currentTimeMillis())).apply();
            return true;
        } catch (Exception e) {
            Crash.note("backup export", e);
            return false;
        }
    }

    /** Once a day, from the service. */
    static void daily(Context c) {
        String today = Usage.iso(System.currentTimeMillis());
        if (!today.equals(c.getSharedPreferences("config", Context.MODE_PRIVATE).getString("backup_day", ""))) export(c);
    }

    /** Restores a backup picked by the user; replaces current data. */
    static void restore(Context c, Uri uri) throws Exception {
        String json;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Ui.copy(in, out);
            json = out.toString("UTF-8");
        }
        JSONObject root = new JSONObject(json);
        JSONObject prefs = root.getJSONObject("prefs");
        for (String name : PREFS) {
            if (!prefs.has(name)) continue;
            JSONObject p = prefs.getJSONObject(name);
            SharedPreferences.Editor e = c.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear();
            for (var it = p.keys(); it.hasNext(); ) {
                String k = it.next();
                JSONArray tv = p.getJSONArray(k);
                switch (tv.getString(0)) {
                    case "b" -> e.putBoolean(k, tv.getBoolean(1));
                    case "i" -> e.putInt(k, tv.getInt(1));
                    case "l" -> e.putLong(k, tv.getLong(1));
                    case "f" -> e.putFloat(k, (float) tv.getDouble(1));
                    case "s" -> {
                        Set<String> s = new HashSet<>();
                        JSONArray a = tv.getJSONArray(1);
                        for (int i = 0; i < a.length(); i++) s.add(a.getString(i));
                        e.putStringSet(k, s);
                    }
                    default -> e.putString(k, tv.getString(1));
                }
            }
            e.apply();
        }
        JSONObject files = root.optJSONObject("files");
        if (files != null) {
            for (var it = files.keys(); it.hasNext(); ) {
                String f = it.next();
                if (f.contains("..")) continue;
                File out = new File(c.getFilesDir(), f);
                if (out.getParentFile() != null) out.getParentFile().mkdirs();
                try (FileWriter w = new FileWriter(out, false)) {
                    w.write(files.getString(f));
                }
            }
        }
        Cards.invalidate();
        History.add(c, "backup", "restored backup from " + Usage.iso(root.optLong("at")));
    }

    private Backup() {}
}
