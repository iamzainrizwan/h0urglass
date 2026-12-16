package dev.zain.hourglass;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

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
import java.util.Locale;
import java.util.UUID;

/**
 * Reading material from wherever someone keeps it. A source is a folder on the phone (an
 * Obsidian vault, a Drive or Dropbox sync folder, exports), a GitHub repo, or a helm server.
 * Notes can be .md, .txt, .docx (turned into markdown) or .pdf (shown as pages). Every listing
 * and every note of a network source is saved in the background once listed, so reading works offline.
 * Text pasted into setup lives in a "local" source in the app's own storage.
 * A note's id is "sourceId:path".
 */
final class Notes {
    record Source(String id, String type, String name, String where, String sub) {}

    record Note(String path, String title) {}

    /** A note's contents: markdown text, or a pdf file to render. */
    record Doc(String kind, String text, File file) {}

    static final String[] EXTS = {".md", ".txt", ".markdown", ".docx", ".pdf"};

    // ── sources

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("config", Context.MODE_PRIVATE);
    }

    static List<Source> sources(Context c) {
        List<Source> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("note_sources", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Source(o.getString("id"), o.getString("type"), o.optString("name"), o.optString("where"), o.optString("sub")));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void save(Context c, List<Source> list) {
        JSONArray a = new JSONArray();
        try {
            for (Source s : list) a.put(new JSONObject().put("id", s.id()).put("type", s.type()).put("name", s.name()).put("where", s.where()).put("sub", s.sub()));
        } catch (Exception ignored) {
        }
        prefs(c).edit().putString("note_sources", a.toString()).apply();
    }

    static void add(Context c, String type, String name, String where, String sub) {
        List<Source> list = sources(c);
        list.add(new Source(UUID.randomUUID().toString().substring(0, 8), type, name, where, sub == null ? "" : sub));
        save(c, list);
    }

    static void remove(Context c, String id) {
        deleteDir(new File(c.getFilesDir(), "pasted/" + id));
        List<Source> list = sources(c);
        list.removeIf(s -> s.id().equals(id));
        save(c, list);
        deleteDir(new File(cacheDir(c), id));
    }

    static boolean any(Context c) {
        return builtInOn(c) || !sources(c).isEmpty();
    }

    // ── built-in notes: one per topic of the built-in deck (assets/notes), there while the deck is on

    static final String BUILTIN = "builtin";
    /** File, title: in reading order. Deck cards link to a section of these ("n": "file#Heading"). */
    private static final String[][] BUILT_IN = {
            {"data-structures.md", "data structures"}, {"algorithms.md", "algorithms"}, {"complexity.md", "complexity"},
            {"python.md", "python"}, {"java.md", "java"}, {"cpp.md", "c++"}, {"systems.md", "systems"}};

    static boolean builtInOn(Context c) {
        return Decks.enabled(c).contains("cs-interview");
    }

    private static List<Note> builtIn(Context c) {
        List<Note> out = new ArrayList<>();
        if (!builtInOn(c)) return out;
        java.util.Set<String> have = new java.util.HashSet<>();
        try {
            String[] files = c.getAssets().list("notes");
            if (files != null) Collections.addAll(have, files);
        } catch (Exception ignored) {
        }
        for (String[] b : BUILT_IN) if (have.contains(b[0])) out.add(new Note(BUILTIN + ":" + b[0], "built-in · " + b[1]));
        return out;
    }

    /** The built-in note for a deck topic ("data structures" -> builtin:data-structures.md), or null. */
    static String forTopic(String topic) {
        for (String[] b : BUILT_IN) if (b[1].equals(topic)) return BUILTIN + ":" + b[0];
        return null;
    }

    static boolean isBuiltIn(String id) {
        return id != null && id.startsWith(BUILTIN + ":");
    }

    /**
     * A picture a note points at ({@code ![caption](img/x.png)}), relative to the note, or null
     * when it can't be had (only built-in notes carry pictures for now).
     */
    static android.graphics.Bitmap image(Context c, String id, String rel) {
        if (!isBuiltIn(id) || rel.contains("..")) return null;
        try (InputStream in = c.getAssets().open("notes/" + rel)) {
            return android.graphics.BitmapFactory.decodeStream(in);
        } catch (Exception e) {
            return null;
        }
    }

    // ── listing

    /** Every note in every source. Blocking (network for repos and helm); falls back to each source's cached listing. */
    static List<Note> list(Context c) {
        List<Source> srcs = sources(c);
        List<Note> out = builtIn(c);
        for (Source s : srcs) {
            List<String> paths;
            File idx = new File(dir(c, s.id()), "index.txt");
            try {
                paths = switch (s.type()) {
                    case "folder" -> listFolder(c, s);
                    case "local" -> listLocal(c, s);
                    case "github" -> listGithub(s);
                    default -> listHelm(c, s);
                };
                write(idx, String.join("\n", paths));
                prune(c, s, paths);
                prefetch(c, s, paths);
            } catch (Exception e) {
                paths = new ArrayList<>();
                String cached = readText(idx);
                if (cached != null) for (String l : cached.split("\n")) if (!l.isBlank()) paths.add(l.trim());
            }
            paths.sort((a, b) -> {
                int da = a.split("/").length, db = b.split("/").length; // top-level first
                return da != db ? Integer.compare(da, db) : a.compareToIgnoreCase(b);
            });
            for (String p : paths) {
                String file = p.contains("\t") ? p.substring(0, p.indexOf('\t')) : p;
                if (file.toLowerCase(Locale.UK).endsWith("readme.md")) continue;
                out.add(new Note(s.id() + ":" + p, (srcs.size() > 1 ? s.name() + " · " : "") + title(file, s.sub())));
            }
        }
        return out;
    }

    /** Folder on the phone (a picked tree): recursive, skipping dot-folders like .obsidian. Lines are "relpath\tdocId". */
    private static List<String> listFolder(Context c, Source s) {
        Uri tree = Uri.parse(s.where());
        List<String> out = new ArrayList<>();
        walkFolder(c, tree, DocumentsContract.getTreeDocumentId(tree), "", out, 0);
        return out;
    }

    private static void walkFolder(Context c, Uri tree, String docId, String prefix, List<String> out, int depth) {
        if (depth > 6 || out.size() > 800) return;
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
        try (Cursor cur = c.getContentResolver().query(kids, new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null)) {
            while (cur != null && cur.moveToNext()) {
                String id = cur.getString(0), name = cur.getString(1), mime = cur.getString(2);
                if (name == null || name.startsWith(".")) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) walkFolder(c, tree, id, prefix + name + "/", out, depth + 1);
                else if (supported(name)) out.add(prefix + name + "\t" + id);
            }
        }
    }

    /** A GitHub repo ("owner/name"), optionally one folder of it, via the public API. */
    private static List<String> listGithub(Source s) throws Exception {
        JSONObject tree = new JSONObject(get("https://api.github.com/repos/" + s.where() + "/git/trees/HEAD?recursive=1"));
        JSONArray items = tree.getJSONArray("tree");
        String sub = folder(s.sub());
        List<String> out = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            String p = it.optString("path");
            if (!"blob".equals(it.optString("type")) || !p.startsWith(sub) || !supported(p)) continue;
            if (p.contains("/.")) continue;
            out.add(p);
        }
        return out;
    }

    /**
     * helm's file API: notes under the source's folder and nothing else. A source with no
     * folder lists nothing: helm serves the whole server (applications, plans, everything),
     * so reading all of it is never what a source means.
     */
    private static List<String> listHelm(Context c, Source s) throws Exception {
        String root = folder(s.sub());
        if (root.isEmpty()) return new ArrayList<>();
        for (String base : Config.helmBases(c)) {
            try {
                List<String> found = new ArrayList<>();
                walkHelm(new JSONObject(get(base + "/files/tree")), found, root);
                return found;
            } catch (Exception ignored) {
            }
        }
        throw new Exception("helm unreachable");
    }

    /** root is a folder ending in "/": only files inside it, and only folders on the way to or inside it are walked. */
    static void walkHelm(JSONObject node, List<String> out, String root) throws Exception {
        String path = node.optString("path").replaceFirst("^/+", "");
        if ("file".equals(node.optString("type"))) {
            if (path.startsWith(root) && supported(path) && !path.endsWith(".pdf") && !path.endsWith(".docx")) out.add(path);
            return;
        }
        String dir = path.isEmpty() ? "" : path.replaceAll("/?$", "/");
        if (!dir.startsWith(root) && !root.startsWith(dir)) return;
        JSONArray kids = node.optJSONArray("children");
        if (kids != null) for (int i = 0; i < kids.length(); i++) walkHelm(kids.getJSONObject(i), out, root);
    }

    /** "notes", "/notes/", "./notes" -> "notes/"; blank -> "" (the whole source). */
    static String folder(String sub) {
        String f = sub == null ? "" : sub.trim().replaceFirst("^(\\./|/)+", "").replaceAll("/+$", "");
        return f.isEmpty() ? "" : f + "/";
    }

    /** Drops saved copies of notes no longer in a source's listing (a narrowed folder, deleted notes). */
    private static void prune(Context c, Source s, List<String> paths) {
        java.util.Set<String> keep = new java.util.HashSet<>();
        keep.add("index.txt");
        for (String rest : paths) {
            String path = rest.contains("\t") ? rest.substring(0, rest.indexOf('\t')) : rest;
            keep.add(cached(c, s, path).getName());
        }
        File[] fs = dir(c, s.id()).listFiles();
        if (fs != null) for (File f : fs) if (!keep.contains(f.getName()) && !f.getName().endsWith(".part")) f.delete();
    }

    // ── pasted notes: a "local" source in the app's own storage

    private static File pastedDir(Context c, String sourceId) {
        File d = new File(c.getFilesDir(), "pasted/" + sourceId);
        d.mkdirs();
        return d;
    }

    private static List<String> listLocal(Context c, Source s) {
        List<String> out = new ArrayList<>();
        File[] fs = pastedDir(c, s.id()).listFiles();
        if (fs != null) for (File f : fs) if (supported(f.getName())) out.add(f.getName());
        return out;
    }

    /** Saves pasted text as a note (creating the "pasted notes" source the first time). */
    static void addPasted(Context c, String title, String text) throws Exception {
        Source local = null;
        for (Source s : sources(c)) if ("local".equals(s.type())) local = s;
        if (local == null) {
            add(c, "local", "pasted notes", "", "");
            for (Source s : sources(c)) if ("local".equals(s.type())) local = s;
        }
        String name = title.trim().toLowerCase(Locale.UK).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        if (name.isEmpty()) name = "note-" + System.currentTimeMillis();
        String body = text.trim().startsWith("#") ? text : "# " + title.trim() + "\n\n" + text;
        try (FileOutputStream out = new FileOutputStream(new File(pastedDir(c, local.id()), name + ".md"))) {
            out.write(body.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static boolean supported(String name) {
        String n = name.toLowerCase(Locale.UK);
        for (String e : EXTS) if (n.endsWith(e)) return true;
        return false;
    }

    // ── reading

    private static final java.util.concurrent.ExecutorService FETCH = java.util.concurrent.Executors.newSingleThreadExecutor();
    /** A saved copy younger than this is used as is; older ones are refreshed in the background. */
    private static final long FRESH_MS = 10 * 60_000L;
    /** Prefetch re-downloads saved copies older than this. */
    private static final long REFETCH_MS = 24 * 3600_000L;

    /**
     * Download every note of a network source (github, helm) that has no saved copy, or an old
     * one, in the background, so the whole set reads offline. Phone folders and pasted notes
     * are on the phone already.
     */
    private static void prefetch(Context c, Source s, List<String> paths) {
        if (!s.type().equals("github") && !s.type().equals("helm")) return;
        List<String> todo = new ArrayList<>(paths);
        FETCH.execute(() -> {
            long now = System.currentTimeMillis();
            for (String rest : todo) {
                String path = rest.contains("\t") ? rest.substring(0, rest.indexOf('\t')) : rest;
                File f = cached(c, s, path);
                if (f.exists() && now - f.lastModified() < REFETCH_MS) continue;
                try {
                    fetch(c, s, rest, path, f);
                } catch (Exception e) {
                    return; // offline or the source is down: try again on the next listing
                }
            }
        });
    }

    private static File cached(Context c, Source s, String path) {
        return new File(s == null ? cacheDir(c) : dir(c, s.id()), path.replaceAll("[^A-Za-z0-9._-]", "_"));
    }

    /** Download one note into its saved copy. */
    private static void fetch(Context c, Source s, String rest, String path, File to) throws Exception {
        byte[] data = switch (s.type()) {
            case "folder" -> bytes(c.getContentResolver().openInputStream(
                    DocumentsContract.buildDocumentUriUsingTree(Uri.parse(s.where()), rest.substring(rest.indexOf('\t') + 1))));
            case "github" -> bytes(new URL("https://raw.githubusercontent.com/" + s.where() + "/HEAD/" + encodePath(path)).openStream());
            case "local" -> Files.readAllBytes(new File(pastedDir(c, s.id()), path).toPath());
            default -> helmRaw(c, path);
        };
        File tmp = new File(to.getPath() + ".part"); // never leave a half-written copy behind
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
        }
        if (!tmp.renameTo(to)) throw new Exception("couldn't save " + to);
    }

    /**
     * Blocking only when there's no saved copy. Otherwise the saved copy comes back at once and,
     * if it's older than a few minutes, is refreshed in the background for next time. Never
     * null: an offline, never-fetched note says so.
     */
    static Doc read(Context c, String id) {
        if (isBuiltIn(id)) {
            try (InputStream in = c.getAssets().open("notes/" + id.substring(BUILTIN.length() + 1))) {
                return new Doc("md", new String(bytes(in), StandardCharsets.UTF_8), null);
            } catch (Exception e) {
                return new Doc("md", "# missing\n\nthis built-in note isn't in this version of h0urglass.", null);
            }
        }
        int colon = id.indexOf(':');
        Source s = null;
        for (Source x : sources(c)) if (colon > 0 && x.id().equals(id.substring(0, colon))) s = x;
        String rest = colon > 0 ? id.substring(colon + 1) : id;
        String path = rest.contains("\t") ? rest.substring(0, rest.indexOf('\t')) : rest;
        String lower = path.toLowerCase(Locale.UK);
        String kind = lower.endsWith(".pdf") ? "pdf" : lower.endsWith(".docx") ? "docx" : lower.endsWith(".txt") ? "txt" : "md";
        File cached = cached(c, s, path);
        if (s != null && cached.exists()) {
            if (System.currentTimeMillis() - cached.lastModified() > FRESH_MS) {
                Source src = s;
                FETCH.execute(() -> {
                    try { fetch(c, src, rest, path, cached); } catch (Exception ignored) {}
                });
            }
        } else {
            try {
                if (s == null) throw new Exception("source removed");
                fetch(c, s, rest, path, cached);
            } catch (Exception e) {
                if (!cached.exists()) {
                    return new Doc("md", "# offline\n\nthis note hasn't been saved yet. h0urglass saves every note the next time it can reach the source.", null);
                }
            }
        }
        return switch (kind) {
            case "pdf" -> new Doc("pdf", null, cached);
            case "docx" -> new Doc("md", Docx.toMarkdown(cached), null);
            default -> new Doc(kind, readText(cached), null);
        };
    }

    private static byte[] helmRaw(Context c, String path) throws Exception {
        for (String base : Config.helmBases(c)) {
            try {
                return get(base + "/files/raw?path=" + URLEncoder.encode(path, "UTF-8")).getBytes(StandardCharsets.UTF_8);
            } catch (Exception ignored) {
            }
        }
        throw new Exception("helm unreachable");
    }

    /** Where a note comes from, as a heading: "built-in", or its source's name. */
    static String origin(List<Source> sources, String id) {
        if (isBuiltIn(id)) return "built-in";
        String src = id.substring(0, Math.max(0, id.indexOf(':')));
        for (Source s : sources) if (s.id().equals(src)) return s.name();
        return "notes";
    }

    /** "sub/patterns/sliding-window.md" -> "patterns · sliding window". */
    static String title(String path, String sub) {
        String rel = !sub.isEmpty() && path.startsWith(sub) ? path.substring(sub.length()) : path;
        String name = rel.substring(rel.lastIndexOf('/') + 1).replaceAll("\\.[A-Za-z]+$", "").replace('-', ' ').replace('_', ' ');
        int slash = rel.lastIndexOf('/');
        return slash > 0 ? rel.substring(0, slash).replace("/", " · ") + " · " + name : name;
    }

    /** A note's title from its id alone (for history and the reader header). */
    static String title(String id) {
        if (RemCards.isPage(id)) return RemCards.pageTitle(id);
        if (isBuiltIn(id)) {
            String file = id.substring(BUILTIN.length() + 1);
            for (String[] b : BUILT_IN) if (b[0].equals(file)) return b[1];
        }
        int colon = id.indexOf(':');
        String rest = colon > 0 ? id.substring(colon + 1) : id;
        String path = rest.contains("\t") ? rest.substring(0, rest.indexOf('\t')) : rest;
        return title(path, "");
    }

    static boolean isPdf(String id) {
        String rest = id.contains("\t") ? id.substring(0, id.indexOf('\t')) : id;
        return rest.toLowerCase(Locale.UK).endsWith(".pdf");
    }

    // ── plumbing

    private static String encodePath(String p) throws Exception {
        StringBuilder b = new StringBuilder();
        for (String seg : p.split("/")) {
            if (b.length() > 0) b.append('/');
            b.append(URLEncoder.encode(seg, "UTF-8").replace("+", "%20"));
        }
        return b.toString();
    }

    private static File cacheDir(Context c) {
        File d = new File(c.getFilesDir(), "notes");
        d.mkdirs();
        return d;
    }

    private static File dir(Context c, String sourceId) {
        File d = new File(cacheDir(c), sourceId);
        d.mkdirs();
        return d;
    }

    private static void deleteDir(File d) {
        File[] kids = d.listFiles();
        if (kids != null) for (File k : kids) k.delete();
        d.delete();
    }

    private static String get(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(3000);
        h.setReadTimeout(8000);
        h.setRequestProperty("User-Agent", "h0urglass");
        try (InputStream in = h.getInputStream()) {
            if (h.getResponseCode() != 200) throw new Exception("http " + h.getResponseCode());
            return new String(bytes(in), StandardCharsets.UTF_8);
        } finally {
            h.disconnect();
        }
    }

    private static byte[] bytes(InputStream in) throws Exception {
        try (InputStream i = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Ui.copy(i, out);
            return out.toByteArray();
        }
    }

    static String readText(File f) {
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


    private Notes() {}
}
