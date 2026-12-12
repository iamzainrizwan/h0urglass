package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Setup's editable steps (apps, decks, notes, helm, links): built into any column, so the
 * first-run wizard and the settings tab's pages share them. The host activity forwards its
 * activity results to onResult; redraw rebuilds whatever is showing them.
 */
final class Steps {
    static final int IMPORT = 51, FOLDER = 52, PHOTOS = 53;
    private final Activity a;
    private final Ui ui;
    private final Runnable redraw;
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private LinearLayout col;
    private String filter = "";
    /** What tapping an app in the apps step does (the wizard: a rules menu; the shell: its page). */
    Consumer<String> openApp;

    Steps(Activity a, Ui ui, Runnable redraw) {
        this.a = a;
        this.ui = ui;
        this.redraw = redraw;
        openApp = id -> AppRules.menu(a, ui, id, redraw);
    }

    private void para(String s) {
        TextView t = ui.text(s, 12, Ui.FG_DIM, false);
        t.setLineSpacing(0, 1.3f);
        t.setPadding(0, ui.dp(8), 0, ui.dp(4));
        col.addView(t);
    }

    void apps(LinearLayout col) {
        this.col = col;
        para("each limited app gets a bank that empties at midnight. every 6h one refresh adds its minutes (midnight's is free) · steep = more cards, misses add more, and the bank empties every window · links = a link from a chat opens it for 10m free");
        // short form: tiktok, instagram reels and youtube shorts share one budget
        String sr = rules(Config.SHORT);
        LinearLayout sf = ui.row();
        sf.setPadding(0, ui.dp(12), 0, ui.dp(4));
        sf.addView(ui.text("short form · tiktok, reels, shorts", 14, Ui.FG_BRIGHT, false), new LinearLayout.LayoutParams(0, -2, 1));
        sf.addView(ui.text(sr.isEmpty() ? "›" : sr, 11, sr.isEmpty() ? Ui.FG_DIM : Ui.RED_BRIGHT, false));
        sf.setOnClickListener(v -> openApp.accept(Config.SHORT));
        col.addView(sf);
        EditText search = new EditText(a);
        search.setHint("search apps");
        search.setText(filter);
        search.setTextColor(Ui.FG);
        search.setHintTextColor(Ui.FG_DIM);
        search.setTypeface(ui.mono());
        search.setTextSize(13);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setBackground(null);
        search.setPadding(0, ui.dp(12), 0, ui.dp(12));
        col.addView(search, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout list = ui.column();
        col.addView(list);
        Runnable fill = () -> {
            list.removeAllViews();
            for (String p : launchable()) {
                String label = Usage.label(a, p);
                if (!filter.isEmpty() && !label.contains(filter.toLowerCase(Locale.UK))) continue;
                list.addView(appRow(p, label));
            }
        };
        fill.run();
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) { filter = e.toString().trim(); fill.run(); }
        });
    }

    /** Launcher apps: ones with rules first, then most used today, then by name. */
    private List<String> launchable() {
        List<String> out = new ArrayList<>();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo r : a.getPackageManager().queryIntentActivities(main, 0)) {
            String p = r.activityInfo.packageName;
            if (!p.equals(a.getPackageName()) && !out.contains(p)) out.add(p);
        }
        Usage.Day today = Usage.hasAccess(a) ? Usage.today(a) : null;
        out.sort((x, y) -> {
            int rx = rules(x).isEmpty() ? 1 : 0, ry = rules(y).isEmpty() ? 1 : 0;
            if (rx != ry) return Integer.compare(rx, ry);
            long ux = today == null ? 0 : today.of(x), uy = today == null ? 0 : today.of(y);
            if (ux != uy) return Long.compare(uy, ux);
            return Usage.label(a, x).compareTo(Usage.label(a, y));
        });
        return out;
    }

    /** A budget's rules in a few words, empty when it has none. */
    private String rules(String p) {
        List<String> r = new ArrayList<>();
        String id = p.equals(Config.SHORT) ? p : Config.budgetOf(a, p);
        if (!id.equals(p)) return "short form";
        int lim = Config.allowance(a, id);
        if (lim > 0) r.add(lim + "m/refresh");
        if (lim > 0 && Config.steep(a, id)) r.add("steep");
        if (Config.linksOnly(a, p)) r.add("links");
        return String.join(" · ", r);
    }

    private View appRow(String p, String label) {
        LinearLayout r = ui.row();
        r.setPadding(0, ui.dp(12), 0, ui.dp(12));
        r.addView(ui.text(label, 14, Ui.FG, false), new LinearLayout.LayoutParams(0, -2, 1));
        String rs = rules(p);
        TextView tag = ui.text(rs.isEmpty() ? "›" : rs, 11, rs.isEmpty() ? Ui.FG_DIM : Ui.RED_BRIGHT, false);
        r.addView(tag);
        r.setOnClickListener(v -> appMenu(p));
        return r;
    }

    private void appMenu(String p) {
        openApp.accept(Config.budgetOf(a, p));
    }

    void decks(LinearLayout col) {
        this.col = col;
        var on = Decks.enabled(a);
        for (Decks.Deck d : Decks.all(a)) {
            LinearLayout r = ui.row();
            r.setPadding(0, ui.dp(12), 0, ui.dp(12));
            boolean enabled = on.contains(d.id());
            r.addView(ui.text(enabled ? "●" : "○", 14, enabled ? Ui.PURPLE_BRIGHT : Ui.FG_DIM, false), new LinearLayout.LayoutParams(ui.dp(24), -2));
            LinearLayout txt = ui.column();
            txt.addView(ui.text(d.name(), 14, Ui.FG, false));
            txt.addView(ui.text(d.size() + " cards" + (d.builtIn() ? " · built in" : " · imported"), 11, Ui.FG_DIM, false));
            r.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
            r.setOnClickListener(v -> { Decks.setEnabled(a, d.id(), !enabled); redraw.run(); });
            if (!d.builtIn()) {
                TextView del = ui.text("remove", 11, Ui.FG_DIM, false);
                del.setPadding(ui.dp(12), ui.dp(6), 0, ui.dp(6));
                del.setOnClickListener(v -> { Decks.delete(a, d.id()); redraw.run(); });
                r.addView(del);
            }
            col.addView(r);
        }
        TextView imp = ui.button("import a deck  ›", Ui.BLUE_BRIGHT);
        imp.setOnClickListener(v -> a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORT));
        ui.addButton(col, imp);
        para("files: anki .apkg (export with \"support older anki versions\"), quizlet export (tab between term and definition), csv (question,answer,wrong1,wrong2,wrong3,explanation,topic) or json. cards without wrong answers get them from other cards in the deck.");
        TextView paste = ui.button("paste cards  ›", Ui.FG_MID);
        paste.setOnClickListener(v -> pasteBox("paste cards", "deck name", "one card per line: question :: answer\n(or paste a quizlet copy, csv or json)", (name, body) -> {
            String msg;
            try { msg = "added " + Decks.importText(a, name, body); } catch (Exception e) { return e.getMessage(); }
            Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
            redraw.run();
            return null;
        }));
        ui.addButton(col, paste);
        TextView photos = ui.button("add photo cards  ›", Ui.FG_MID);
        photos.setOnClickListener(v -> a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), PHOTOS));
        ui.addButton(col, photos);
        para("photos of paper flashcards: you see the front, tap to see the back (or flip the real card), and mark yourself.");
    }

    /** The host activity's onActivityResult, forwarded. */
    void onResult(int req, int res, Intent data) {
        if (res != Activity.RESULT_OK || data == null) return;
        if (req == PHOTOS) {
            List<Uri> picked = new ArrayList<>();
            if (data.getClipData() != null) for (int i = 0; i < data.getClipData().getItemCount(); i++) picked.add(data.getClipData().getItemAt(i).getUri());
            else if (data.getData() != null) picked.add(data.getData());
            ui.menu(picked.size() + " photos", new String[]{"each photo is one card (I'll flip the real card)", "they go front, back, front, back…"}, -1,
                    mode -> pasteBox("photo cards", "deck name", null, (name, unused) -> {
                        bg.execute(() -> {
                            String msg;
                            try { msg = "added " + Decks.importPhotos(a, name, picked, mode == 1); }
                            catch (Exception e) { Crash.note("photo deck", e); msg = e.getMessage() == null ? "couldn't add those photos" : e.getMessage(); }
                            String m = msg;
                            a.runOnUiThread(() -> { Toast.makeText(a, m, Toast.LENGTH_LONG).show(); redraw.run(); });
                        });
                        return null;
                    }));
            return;
        }
        if (data.getData() == null) return;
        Uri uri = data.getData();
        if (req == FOLDER) {
            // keep access across restarts, then name the source after the folder
            a.getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            String name = uri.getLastPathSegment() == null ? "folder" : uri.getLastPathSegment();
            name = name.substring(name.lastIndexOf(':') + 1);
            name = name.substring(name.lastIndexOf('/') + 1);
            Notes.add(a, "folder", name.isEmpty() ? "phone folder" : name, uri.toString(), "");
            Toast.makeText(a, "added " + name, Toast.LENGTH_SHORT).show();
            redraw.run();
            return;
        }
        if (req != IMPORT) return;
        bg.execute(() -> {
            String msg;
            try {
                msg = "imported " + Decks.importFrom(a, uri);
            } catch (Exception e) {
                Crash.note("deck import", e);
                msg = e.getMessage() == null ? "couldn't read that file" : e.getMessage();
            }
            String m = msg;
            a.runOnUiThread(() -> { Toast.makeText(a, m, Toast.LENGTH_LONG).show(); redraw.run(); });
        });
    }

    void notes(LinearLayout col) {
        this.col = col;
        para("reading a note for 5 minutes, then answering 3 fill-the-gap questions about it, earns an app's window. questions come from your bold terms, dates and names.");
        for (Notes.Source s : Notes.sources(a)) {
            LinearLayout r = ui.row();
            r.setPadding(0, ui.dp(12), 0, ui.dp(12));
            LinearLayout txt = ui.column();
            txt.addView(ui.text(s.name(), 14, Ui.FG, false));
            String kind = switch (s.type()) { case "folder" -> "folder on this phone"; case "github" -> "github · " + s.where(); case "local" -> "pasted"; default -> s.sub().isEmpty() ? "helm · no folder: reads nothing, remove it" : "helm · " + s.sub(); };
            txt.addView(ui.text(kind, 11, Ui.FG_DIM, false));
            r.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
            TextView del = ui.text("remove", 11, Ui.FG_DIM, false);
            del.setPadding(ui.dp(12), ui.dp(6), 0, ui.dp(6));
            del.setOnClickListener(v -> { Notes.remove(a, s.id()); redraw.run(); });
            r.addView(del);
            col.addView(r);
        }
        TextView folder = ui.button("add a folder on this phone  ›", Ui.BLUE_BRIGHT);
        folder.setOnClickListener(v -> a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), FOLDER));
        ui.addButton(col, folder);
        para("an obsidian vault, a google drive or dropbox folder synced to the phone, or a folder of exports. reads .md, .txt, word .docx and .pdf.");
        TextView gh = ui.button("add a github repo  ›", Ui.FG_MID);
        gh.setOnClickListener(v -> pasteBox("github repo", "owner/name (optionally /folder)", null, (repo, unused) -> {
            String r = repo.trim().replaceFirst("^https?://github.com/", "").replaceAll("/$", "");
            String[] parts = r.split("/", 3);
            if (parts.length < 2) return "use owner/name";
            Notes.add(a, "github", parts[1], parts[0] + "/" + parts[1], parts.length > 2 ? parts[2] : "");
            redraw.run();
            return null;
        }));
        ui.addButton(col, gh);
        TextView paste = ui.button("paste a note  ›", Ui.FG_MID);
        paste.setOnClickListener(v -> pasteBox("paste a note", "title", "paste the text (markdown works: **bold** terms become questions)", (title, body) -> {
            try { Notes.addPasted(a, title, body); Toast.makeText(a, "saved", Toast.LENGTH_SHORT).show(); }
            catch (Exception e) { return "couldn't save that"; }
            redraw.run();
            return null;
        }));
        ui.addButton(col, paste);
        TextView photos = ui.button("add photo cards  ›", Ui.FG_MID);
        photos.setOnClickListener(v -> a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), PHOTOS));
        ui.addButton(col, photos);
        para("photos of paper flashcards: you see the front, tap to see the back (or flip the real card), and mark yourself.");
    }

    void plan(LinearLayout col) {
        this.col = col;
        para("helm is a self-hosted planner. with its address, h0urglass shows what you're meant to be on, blocks limited apps during focus blocks, pays a window when you tick one, and can read notes from it.");
        EditText url = field("api address(es), comma-separated", String.join(", ", Config.helmBases(a)));
        url.addTextChangedListener(watcher(s -> Config.setHelmUrl(a, s)));
        TextView test = ui.button("test connection", Ui.FG_MID);
        TextView result = ui.text("", 12, Ui.FG_DIM, false);
        result.setPadding(0, ui.dp(10), 0, 0);
        test.setOnClickListener(v -> {
            result.setText("checking…");
            bg.execute(() -> {
                String ok = Helm.reachable(a);
                // android only resolves .local names from 12 on
                boolean mdns = android.os.Build.VERSION.SDK_INT < 31 && String.join(",", Config.helmBases(a)).contains(".local");
                String r = Config.helmBases(a).length == 0 ? "no address set"
                        : ok != null ? "✓ plan ok · " + ok
                        : mdns ? "✗ couldn't reach it: this phone can't look up .local names (android 12+ only), so use the server's ip"
                        : "✗ couldn't reach it";
                a.runOnUiThread(() -> { result.setText(r); result.setTextColor(r.startsWith("✓") ? Ui.BLUE_BRIGHT : Ui.RED_BRIGHT); });
            });
        });
        ui.addButton(col, test);
        col.addView(result);
        if (Config.helmBases(a).length > 0) {
            TextView notes = ui.button("read notes from it  ›", Ui.FG_MID);
            notes.setOnClickListener(v -> pasteBox("helm notes", "folder on the server (e.g. notes)", null, (folder, unused) -> {
                String sub = Notes.folder(folder);
                if (sub.isEmpty()) return "name a folder: only notes inside it are read";
                Notes.add(a, "helm", "helm · " + sub.replaceAll("/$", ""), "", sub);
                Toast.makeText(a, "added", Toast.LENGTH_SHORT).show();
                return null;
            }));
            ui.addButton(col, notes);
        }
    }

    /** Returns an error to show in the box (which then stays open with the text kept), or null when done. */
    private interface Pasted { String take(String name, String body); }

    /** A small rice-styled form: a one-line name and, if bodyHint isn't null, a big text box. */
    private void pasteBox(String title, String nameHint, String bodyHint, Pasted done) {
        android.app.Dialog d = new android.app.Dialog(a);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout card = ui.column();
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Ui.BG);
        bg.setStroke(ui.dp(1), Ui.GREY0);
        card.setBackground(bg);
        card.setPadding(ui.dp(20), ui.dp(18), ui.dp(20), ui.dp(14));
        card.addView(ui.text(title, 12, Ui.FG_DIM, false));
        EditText name = input(nameHint, true);
        card.addView(name, new LinearLayout.LayoutParams(-1, -2));
        EditText body = null;
        if (bodyHint != null) {
            body = input(bodyHint, false);
            body.setMinLines(6);
            body.setMaxLines(12);
            body.setGravity(android.view.Gravity.TOP);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
            bp.topMargin = ui.dp(8);
            card.addView(body, bp);
        }
        TextView err = ui.text("", 12, Ui.RED_BRIGHT, false);
        err.setVisibility(View.GONE);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, -2);
        ep.topMargin = ui.dp(8);
        card.addView(err, ep);
        TextView ok = ui.button("add", Ui.BLUE_BRIGHT);
        EditText b = body;
        ok.setOnClickListener(v -> {
            String problem = done.take(name.getText().toString(), b == null ? "" : b.getText().toString());
            if (problem == null) { d.dismiss(); return; }
            err.setText(problem);
            err.setVisibility(View.VISIBLE);
        });
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, -2);
        op.topMargin = ui.dp(12);
        card.addView(ok, op);
        d.setContentView(card);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            d.getWindow().setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels - ui.dp(32), ui.dp(420)), android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        d.show();
    }

    private EditText input(String hint, boolean single) {
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setTextColor(Ui.FG);
        e.setHintTextColor(Ui.FG_DIM);
        e.setTypeface(ui.mono());
        e.setTextSize(13);
        e.setSingleLine(single);
        if (!single) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.GREY0));
        return e;
    }

    private EditText field(String hint, String value) {
        TextView l = ui.text(hint, 11, Ui.FG_DIM, false);
        l.setPadding(0, ui.dp(16), 0, 0);
        col.addView(l);
        EditText e = new EditText(a);
        e.setText(value);
        e.setTextColor(Ui.FG);
        e.setTypeface(ui.mono());
        e.setTextSize(13);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.GREY0));
        col.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    private interface Text { void set(String s); }

    private TextWatcher watcher(Text t) {
        return new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) { t.set(e.toString()); }
        };
    }

    void links(LinearLayout col) {
        this.col = col;
        para("1. in each app's \"open by default\", turn off \"open supported links\" (or pick \"in the browser\").\n2. in h0urglass's \"open by default\", turn it on and tick that app's links.");
        for (String p : Config.linksOnlyApps(a)) {
            if (a.getPackageManager().getLaunchIntentForPackage(p) == null) continue;
            TextView b = ui.button(Usage.label(a, p) + " · open by default  ›", Ui.FG_MID);
            b.setOnClickListener(v -> openByDefault(p));
            ui.addButton(col, b);
        }
        TextView mine = ui.button("h0urglass · open by default  ›", Ui.BLUE_BRIGHT);
        mine.setOnClickListener(v -> openByDefault(a.getPackageName()));
        ui.addButton(col, mine);
    }

    void openByDefault(String pkg) {
        Uri u = Uri.parse("package:" + pkg);
        Intent i = Build.VERSION.SDK_INT >= 31 ? new Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, u)
                : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, u);
        try {
            a.startActivity(i);
        } catch (RuntimeException e) {
            a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, u));
        }
    }
}
