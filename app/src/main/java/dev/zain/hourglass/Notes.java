package dev.zain.hourglass;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Reading material: the vault's interview-prep notes. Live from helm's file API when
 * alexandria is reachable (and cached on the phone), else the last cached copy, else
 * the snapshot bundled at build time (tools/snapshot-notes.sh).
 */
final class Notes {
    static final String ROOT = "interview-prep/";
    private static final String[] BASES = {"http://alexandria.local/helm/api", "http://alexandria/helm/api"};

    record Note(String path, String title) {}

    /** Blocking. */
    static List<Note> list(Context c) {
        List<String> paths = null;
        for (String base : BASES) {
            try {
                List<String> found = new ArrayList<>();
                walk(new JSONObject(get(base + "/files/tree")), found);
                if (!found.isEmpty()) { paths = found; break; }
            } catch (Exception ignored) {
            }
        }
        File idx = new File(cacheDir(c), "index.txt");
        if (paths != null) {
            write(idx, String.join("\n", paths));
        } else {
            String s = read(idx);
            if (s == null) s = asset(c, "notes/index.txt");
            paths = new ArrayList<>();
            if (s != null) for (String l : s.split("\n")) if (!l.isBlank()) paths.add(l.trim());
        }
        Collections.sort(paths, (a, b) -> {
            // top-level notes first, then patterns/
            int da = a.split("/").length, db = b.split("/").length;
            return da != db ? Integer.compare(da, db) : a.compareTo(b);
        });
        List<Note> out = new ArrayList<>();
        for (String p : paths) {
            if (p.endsWith("README.md")) continue;
            out.add(new Note(p, title(p)));
        }
        return out;
    }

    private static void walk(JSONObject node, List<String> out) throws Exception {
        String path = node.optString("path");
        if ("file".equals(node.optString("type"))) {
            if (path.startsWith(ROOT) && path.endsWith(".md")) out.add(path);
            return;
        }
        // only walk down into interview-prep/
        if (!path.isEmpty() && !path.equals(ROOT.substring(0, ROOT.length() - 1)) && !path.startsWith(ROOT)) return;
        JSONArray kids = node.optJSONArray("children");
        if (kids != null) for (int i = 0; i < kids.length(); i++) walk(kids.getJSONObject(i), out);
    }

    /** Blocking. Never null. */
    static String read(Context c, String path) {
        File cached = new File(cacheDir(c), path.replace('/', '_'));
        for (String base : BASES) {
            try {
                String s = get(base + "/files/raw?path=" + URLEncoder.encode(path, "UTF-8"));
                write(cached, s);
                return s;
            } catch (Exception ignored) {
            }
        }
        String s = read(cached);
        if (s == null) s = asset(c, "notes/" + path);
        return s == null ? "# offline\n\nthis note isn't cached yet: open it once on home wi-fi or tailscale." : s;
    }

    /** "patterns/sliding-window.md" -> "sliding window", with its folder as a prefix. */
    static String title(String path) {
        String rel = path.startsWith(ROOT) ? path.substring(ROOT.length()) : path;
        String name = rel.substring(rel.lastIndexOf('/') + 1).replace(".md", "").replace('-', ' ');
        return rel.contains("/") ? rel.substring(0, rel.indexOf('/')) + " · " + name : name;
    }

    private static File cacheDir(Context c) {
        File d = new File(c.getFilesDir(), "notes");
        d.mkdirs();
        return d;
    }

    private static String get(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(2500);
        h.setReadTimeout(5000);
        try (InputStream in = h.getInputStream()) {
            if (h.getResponseCode() != 200) throw new Exception("http " + h.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            in.transferTo(out);
            return out.toString("UTF-8");
        } finally {
            h.disconnect();
        }
    }

    private static String read(File f) {
        try {
            return f.exists() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static void write(File f, String s) {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(s.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    private static String asset(Context c, String path) {
        try (InputStream in = c.getAssets().open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            in.transferTo(out);
            return out.toString("UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    private Notes() {}
}
