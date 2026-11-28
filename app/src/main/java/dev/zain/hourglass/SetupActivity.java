package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * First-run setup (and "run setup" from settings): permissions, which apps to limit and how,
 * flashcard decks, an optional helm server, the morning gate and downtime, then the per-app
 * "open by default" steps that links-only apps need. Every choice is also editable later.
 */
public class SetupActivity extends Activity {
    private static final String[] STEPS = {"welcome", "permissions", "apps", "decks", "notes", "plan", "habits", "links", "done"};
    private static final int IMPORT = 51, FOLDER = 52, PHOTOS = 53;

    private Ui ui;
    private LinearLayout col, segs;
    private ScrollView scroll;
    private TextView back, next;
    private int step;
    private String filter = "";
    private final ExecutorService bg = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        Config.seedDefaults(this);
        col = ui.column();
        scroll = ui.page(col);
        LinearLayout root = ui.column();
        root.setBackgroundColor(Ui.BG);

        segs = ui.row();
        segs.setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(4));
        root.addView(segs);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout nav = ui.row();
        back = ui.button("‹ back", Ui.FG_MID);
        back.setOnClickListener(v -> go(step - 1));
        next = ui.button("next  ›", Ui.BLUE_BRIGHT);
        next.setOnClickListener(v -> go(step + 1));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, -2, 1);
        bp.rightMargin = ui.dp(6);
        nav.addView(back, bp);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 2);
        np.leftMargin = ui.dp(6);
        nav.addView(next, np);
        root.addView(nav);

        scroll.setOnApplyWindowInsetsListener(null);
        scroll.setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(16));
        nav.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), ui.dp(16));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            int[] bars = Ui.bars(in, true);
            v.setPadding(bars[0], bars[1], bars[2], 0);
            scroll.setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(16));
            nav.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), ui.dp(16) + bars[3]);
            return Ui.consumed(in);
        });
        setContentView(root);
        String at = getIntent().getStringExtra("step");
        go(at == null ? 0 : java.util.Arrays.asList(STEPS).indexOf(at));
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw(); // permission states may have changed in settings
    }

    private void go(int to) {
        if (to < 0) return;
        if (to >= STEPS.length) { finishSetup(); return; }
        // the links step only matters when some app is links-only
        if (STEPS[to].equals("links") && Config.linksOnlyApps(this).isEmpty()) to += to > step ? 1 : -1;
        step = Math.max(0, Math.min(STEPS.length - 1, to));
        draw();
        scroll.scrollTo(0, 0);
        Ui.stagger(col, ui.dp(8), 25);
    }

    private void finishSetup() {
        Config.setSetupDone(this, true);
        Cards.invalidate();
        Widgets.updateAll(this);
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }

    private void draw() {
        segs.removeAllViews();
        for (int i = 0; i < STEPS.length; i++) {
            View s = new View(this);
            s.setBackgroundColor(i <= step ? Ui.PURPLE_BRIGHT : Ui.SELECTION);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ui.dp(3), 1);
            if (i > 0) p.leftMargin = ui.dp(4);
            segs.addView(s, p);
        }
        back.setVisibility(step == 0 ? View.INVISIBLE : View.VISIBLE);
        next.setText(step == STEPS.length - 1 ? "finish  ›" : step == 0 ? "start  ›" : "next  ›");
        col.removeAllViews();
        switch (STEPS[step]) {
            case "welcome" -> welcome();
            case "permissions" -> permissions();
            case "apps" -> apps();
            case "decks" -> decks();
            case "notes" -> notes();
            case "plan" -> plan();
            case "habits" -> habits();
            case "links" -> links();
            default -> done();
        }
    }

    // ── steps

    private void title(String word, String sub) {
        col.addView(ui.prompt(word, 24));
        TextView s = ui.text(sub, 13, Ui.FG_MID, false);
        s.setLineSpacing(0, 1.3f);
        s.setPadding(0, ui.dp(10), 0, ui.dp(6));
        col.addView(s);
    }

    private void para(String s) {
        TextView t = ui.text(s, 12, Ui.FG_DIM, false);
        t.setLineSpacing(0, 1.3f);
        t.setPadding(0, ui.dp(8), 0, ui.dp(4));
        col.addView(t);
    }

    private void welcome() {
        title("h0urglass", "screen time that makes you earn it");
        para("limits reset every 6 hours. the midnight window is free; the others are earned by answering flashcards or reading.");
        para("blocked apps send you to a learn screen with your own flashcards and notes: anki, quizlet, word, pdf, an obsidian vault, or anything you paste in. links from friends can still open an app for 10 minutes.");
        para("it takes about two minutes to set up, and everything can be changed later from the main screen.");
    }

    private void permissions() {
        title("permissions", "two switches in android settings");
        boolean acc = GateService.instance != null, usage = Usage.hasAccess(this);
        // the restricted-settings hint only applies on android 13+, and only until it's on
        String restricted = !acc && android.os.Build.VERSION.SDK_INT >= 33 ? " if the switch is greyed out: app info → ⋮ → allow restricted settings first." : "";
        perm("accessibility", "sees which app is open, to enforce limits." + restricted,
                acc, () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        perm("usage access", "reads how long each app has been open today (android's own screen-time records).",
                usage, () -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        if (!acc || !usage) para("you can carry on and come back to this step; nothing is enforced until both are on.");
    }

    private void perm(String name, String why, boolean on, Runnable open) {
        LinearLayout r = ui.row();
        r.setPadding(0, ui.dp(16), 0, ui.dp(4));
        r.addView(ui.text(on ? "✓" : "✗", 16, on ? Ui.BLUE_BRIGHT : Ui.RED_BRIGHT, true), new LinearLayout.LayoutParams(ui.dp(26), -2));
        r.addView(ui.text(name, 15, Ui.FG_BRIGHT, true));
        col.addView(r);
        para(why);
        if (!on) {
            TextView b = ui.button("open settings  ›", Ui.RED_BRIGHT);
            b.setOnClickListener(v -> open.run());
            ui.addButton(col, b);
        }
    }

    private void apps() {
        title("apps", "tap an app to set its rules");
        para("limit = minutes per 6h window · links = a link from a chat opens it for 10m past the limit · steep = earning time takes 10 cards, misses add 2 · sections = block just reels or shorts");
        EditText search = new EditText(this);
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
                String label = Usage.label(this, p);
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
        for (ResolveInfo r : getPackageManager().queryIntentActivities(main, 0)) {
            String p = r.activityInfo.packageName;
            if (!p.equals(getPackageName()) && !out.contains(p)) out.add(p);
        }
        Usage.Day today = Usage.hasAccess(this) ? Usage.today(this) : null;
        out.sort((a, b) -> {
            int ra = rules(a).isEmpty() ? 1 : 0, rb = rules(b).isEmpty() ? 1 : 0;
            if (ra != rb) return Integer.compare(ra, rb);
            long ua = today == null ? 0 : today.of(a), ub = today == null ? 0 : today.of(b);
            if (ua != ub) return Long.compare(ub, ua);
            return Usage.label(this, a).compareTo(Usage.label(this, b));
        });
        return out;
    }

    private String rules(String p) {
        List<String> r = new ArrayList<>();
        int lim = Config.limit(this, p);
        if (lim > 0) r.add(lim + "m/6h");
        if (Config.linksOnly(this, p)) r.add("links");
        if (Config.steep(this, p)) r.add("steep");
        if (Config.distracting(this).contains(p)) r.add("downtime");
        for (Sections.Section s : Sections.forApp(p)) if (Config.sectionOn(this, s.id())) r.add(s.label().replace(" tab", ""));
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

    /** One app's rules as a pick list; each pick toggles or opens the limit picker, then reopens. */
    private void appMenu(String p) {
        List<String> items = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        int lim = Config.limit(this, p);
        items.add("limit: " + (lim == 0 ? "none" : lim + "m per 6h"));
        acts.add(() -> limitPicker(p));
        if (Known.linkable(p)) {
            boolean on = Config.linksOnly(this, p);
            items.add("links give 10m past the limit: " + (on ? "on" : "off"));
            acts.add(() -> { Config.setLinksOnly(this, p, !on); appMenu(p); });
        }
        boolean steep = Config.steep(this, p);
        items.add("steep quizzes: " + (steep ? "on" : "off"));
        acts.add(() -> { Config.setSteep(this, p, !steep); appMenu(p); });
        boolean dt = Config.distracting(this).contains(p);
        items.add("blocked in downtime: " + (dt ? "yes" : "no"));
        acts.add(() -> { Config.setDistracting(this, p, !dt); appMenu(p); });
        for (Sections.Section s : Sections.forApp(p)) {
            boolean on = Config.sectionOn(this, s.id());
            items.add("block the " + s.label() + ": " + (on ? "on" : "off"));
            acts.add(() -> { Config.setSection(this, s.id(), !on); appMenu(p); });
        }
        items.add("done");
        acts.add(this::draw);
        ui.menu(Usage.label(this, p), items.toArray(new String[0]), -1, i -> acts.get(i).run());
    }

    private void limitPicker(String p) {
        String[] labels = new String[Config.LIMIT_CHOICES.length];
        int at = 0;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = Config.LIMIT_CHOICES[i] == 0 ? "no limit" : Config.LIMIT_CHOICES[i] + " min per 6h";
            if (Config.LIMIT_CHOICES[i] == Config.limit(this, p)) at = i;
        }
        ui.menu(Usage.label(this, p) + " limit", labels, at, i -> { Config.setLimit(this, p, Config.LIMIT_CHOICES[i]); appMenu(p); });
    }

    private void decks() {
        title("flashcards", "what the quizzes ask you");
        var on = Decks.enabled(this);
        for (Decks.Deck d : Decks.all(this)) {
            LinearLayout r = ui.row();
            r.setPadding(0, ui.dp(12), 0, ui.dp(12));
            boolean enabled = on.contains(d.id());
            r.addView(ui.text(enabled ? "●" : "○", 14, enabled ? Ui.PURPLE_BRIGHT : Ui.FG_DIM, false), new LinearLayout.LayoutParams(ui.dp(24), -2));
            LinearLayout txt = ui.column();
            txt.addView(ui.text(d.name(), 14, Ui.FG, false));
            txt.addView(ui.text(d.size() + " cards" + (d.builtIn() ? " · built in" : " · imported"), 11, Ui.FG_DIM, false));
            r.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
            r.setOnClickListener(v -> { Decks.setEnabled(this, d.id(), !enabled); draw(); });
            if (!d.builtIn()) {
                TextView del = ui.text("remove", 11, Ui.FG_DIM, false);
                del.setPadding(ui.dp(12), ui.dp(6), 0, ui.dp(6));
                del.setOnClickListener(v -> { Decks.delete(this, d.id()); draw(); });
                r.addView(del);
            }
            col.addView(r);
        }
        TextView imp = ui.button("import a deck  ›", Ui.BLUE_BRIGHT);
        imp.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORT));
        ui.addButton(col, imp);
        para("files: anki .apkg (export with \"support older anki versions\"), quizlet export (tab between term and definition), csv (question,answer,wrong1,wrong2,wrong3,explanation,topic) or json. cards without wrong answers get them from other cards in the deck.");
        TextView paste = ui.button("paste cards  ›", Ui.FG_MID);
        paste.setOnClickListener(v -> pasteBox("paste cards", "deck name", "one card per line: question :: answer\n(or paste a quizlet copy, csv or json)", (name, body) -> {
            String msg;
            try { msg = "added " + Decks.importText(this, name, body); } catch (Exception e) { return e.getMessage(); }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            draw();
            return null;
        }));
        ui.addButton(col, paste);
        TextView photos = ui.button("add photo cards  ›", Ui.FG_MID);
        photos.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), PHOTOS));
        ui.addButton(col, photos);
        para("photos of paper flashcards: you see the front, tap to see the back (or flip the real card), and mark yourself.");
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;
        if (req == PHOTOS) {
            List<Uri> picked = new ArrayList<>();
            if (data.getClipData() != null) for (int i = 0; i < data.getClipData().getItemCount(); i++) picked.add(data.getClipData().getItemAt(i).getUri());
            else if (data.getData() != null) picked.add(data.getData());
            ui.menu(picked.size() + " photos", new String[]{"each photo is one card (I'll flip the real card)", "they go front, back, front, back…"}, -1,
                    mode -> pasteBox("photo cards", "deck name", null, (name, unused) -> {
                        bg.execute(() -> {
                            String msg;
                            try { msg = "added " + Decks.importPhotos(this, name, picked, mode == 1); }
                            catch (Exception e) { Crash.note("photo deck", e); msg = e.getMessage() == null ? "couldn't add those photos" : e.getMessage(); }
                            String m = msg;
                            runOnUiThread(() -> { Toast.makeText(this, m, Toast.LENGTH_LONG).show(); draw(); });
                        });
                        return null;
                    }));
            return;
        }
        if (data.getData() == null) return;
        Uri uri = data.getData();
        if (req == FOLDER) {
            // keep access across restarts, then name the source after the folder
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            String name = uri.getLastPathSegment() == null ? "folder" : uri.getLastPathSegment();
            name = name.substring(name.lastIndexOf(':') + 1);
            name = name.substring(name.lastIndexOf('/') + 1);
            Notes.add(this, "folder", name.isEmpty() ? "phone folder" : name, uri.toString(), "");
            Toast.makeText(this, "added " + name, Toast.LENGTH_SHORT).show();
            draw();
            return;
        }
        if (req != IMPORT) return;
        bg.execute(() -> {
            String msg;
            try {
                msg = "imported " + Decks.importFrom(this, uri);
            } catch (Exception e) {
                Crash.note("deck import", e);
                msg = e.getMessage() == null ? "couldn't read that file" : e.getMessage();
            }
            String m = msg;
            runOnUiThread(() -> { Toast.makeText(this, m, Toast.LENGTH_LONG).show(); draw(); });
        });
    }

    private void notes() {
        title("notes", "what you read to earn time");
        para("reading a note for 5 minutes, then answering 3 fill-the-gap questions about it, earns an app's window. questions come from your bold terms, dates and names.");
        for (Notes.Source s : Notes.sources(this)) {
            LinearLayout r = ui.row();
            r.setPadding(0, ui.dp(12), 0, ui.dp(12));
            LinearLayout txt = ui.column();
            txt.addView(ui.text(s.name(), 14, Ui.FG, false));
            String kind = switch (s.type()) { case "folder" -> "folder on this phone"; case "github" -> "github · " + s.where(); case "local" -> "pasted"; default -> "helm · " + s.sub(); };
            txt.addView(ui.text(kind, 11, Ui.FG_DIM, false));
            r.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
            TextView del = ui.text("remove", 11, Ui.FG_DIM, false);
            del.setPadding(ui.dp(12), ui.dp(6), 0, ui.dp(6));
            del.setOnClickListener(v -> { Notes.remove(this, s.id()); draw(); });
            r.addView(del);
            col.addView(r);
        }
        TextView folder = ui.button("add a folder on this phone  ›", Ui.BLUE_BRIGHT);
        folder.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), FOLDER));
        ui.addButton(col, folder);
        para("an obsidian vault, a google drive or dropbox folder synced to the phone, or a folder of exports. reads .md, .txt, word .docx and .pdf.");
        TextView gh = ui.button("add a github repo  ›", Ui.FG_MID);
        gh.setOnClickListener(v -> pasteBox("github repo", "owner/name (optionally /folder)", null, (repo, unused) -> {
            String r = repo.trim().replaceFirst("^https?://github.com/", "").replaceAll("/$", "");
            String[] parts = r.split("/", 3);
            if (parts.length < 2) return "use owner/name";
            Notes.add(this, "github", parts[1], parts[0] + "/" + parts[1], parts.length > 2 ? parts[2] : "");
            draw();
            return null;
        }));
        ui.addButton(col, gh);
        TextView paste = ui.button("paste a note  ›", Ui.FG_MID);
        paste.setOnClickListener(v -> pasteBox("paste a note", "title", "paste the text (markdown works: **bold** terms become questions)", (title, body) -> {
            try { Notes.addPasted(this, title, body); Toast.makeText(this, "saved", Toast.LENGTH_SHORT).show(); }
            catch (Exception e) { return "couldn't save that"; }
            draw();
            return null;
        }));
        ui.addButton(col, paste);
        TextView photos = ui.button("add photo cards  ›", Ui.FG_MID);
        photos.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), PHOTOS));
        ui.addButton(col, photos);
        para("photos of paper flashcards: you see the front, tap to see the back (or flip the real card), and mark yourself.");
    }

    private void plan() {
        title("plan server", "advanced, optional: skip this if you don't run one");
        para("helm is a self-hosted planner. with its address, h0urglass shows what you're meant to be on, blocks limited apps during focus blocks, pays a window when you tick one, and can read notes from it.");
        EditText url = field("api address(es), comma-separated", String.join(", ", Config.helmBases(this)));
        url.addTextChangedListener(watcher(s -> Config.setHelmUrl(this, s)));
        TextView test = ui.button("test connection", Ui.FG_MID);
        TextView result = ui.text("", 12, Ui.FG_DIM, false);
        result.setPadding(0, ui.dp(10), 0, 0);
        test.setOnClickListener(v -> {
            result.setText("checking…");
            bg.execute(() -> {
                Helm.Status h = Helm.fetch(this);
                // android only resolves .local names from 12 on
                boolean mdns = android.os.Build.VERSION.SDK_INT < 31 && String.join(",", Config.helmBases(this)).contains(".local");
                String r = Config.helmBases(this).length == 0 ? "no address set"
                        : h != null ? "✓ plan ok"
                        : mdns ? "✗ couldn't reach it: this phone can't look up .local names (android 12+ only), so use the server's ip"
                        : "✗ couldn't reach it (or it's before 5am)";
                runOnUiThread(() -> { result.setText(r); result.setTextColor(r.startsWith("✓") ? Ui.BLUE_BRIGHT : Ui.RED_BRIGHT); });
            });
        });
        ui.addButton(col, test);
        col.addView(result);
        if (Config.helmBases(this).length > 0) {
            TextView notes = ui.button("read notes from it  ›", Ui.FG_MID);
            notes.setOnClickListener(v -> pasteBox("helm notes", "folder on the server (e.g. notes)", null, (folder, unused) -> {
                String sub = folder.trim().isEmpty() ? "" : folder.trim().replaceAll("/?$", "/");
                Notes.add(this, "helm", "helm notes", "", sub);
                Toast.makeText(this, "added", Toast.LENGTH_SHORT).show();
                return null;
            }));
            ui.addButton(col, notes);
        }
    }

    /** Returns an error to show in the box (which then stays open with the text kept), or null when done. */
    private interface Pasted { String take(String name, String body); }

    /** A small rice-styled form: a one-line name and, if bodyHint isn't null, a big text box. */
    private void pasteBox(String title, String nameHint, String bodyHint, Pasted done) {
        android.app.Dialog d = new android.app.Dialog(this);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout card = ui.column();
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Ui.BG);
        bg.setStroke(ui.dp(1), Ui.GREY0);
        bg.setCornerRadius(ui.dp(18));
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
            d.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - ui.dp(32), ui.dp(420)), android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        d.show();
    }

    private EditText input(String hint, boolean single) {
        EditText e = new EditText(this);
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
        EditText e = new EditText(this);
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

    private void habits() {
        title("habits", "the gentler rules");
        toggle("morning gate", "the first unlock after 5+ hours asleep (between 04:00 and 14:00) opens learn; limited apps wait for 5 cards or 45 minutes.",
                Config.morningOn(this), on -> Config.setMorningOn(this, on));
        toggle("downtime " + Ui.hhmm(Config.downtimeStart(this)) + "–" + Ui.hhmm(Config.downtimeEnd(this)),
                "apps marked \"blocked in downtime\" stay shut overnight. the times are editable on the main screen.",
                Config.downtimeOn(this), on -> Config.setDowntimeOn(this, on));
        toggle("carry time past midnight", "unused time always rolls into the next window through the day (not for steep apps). on: it also rolls past midnight instead of starting clean.",
                Config.carryOvernight(this), on -> Config.setCarryOvernight(this, on));
        if (!Config.linksOnlyApps(this).isEmpty()) toggle("notification taps count as links", "tapping a links-only app's notification opens it for 10 minutes, like a link.",
                Config.allowNotifications(this), on -> Config.setAllowNotifications(this, on));
    }

    private interface Toggle { void set(boolean on); }

    private void toggle(String name, String why, boolean value, Toggle t) {
        LinearLayout r = ui.row();
        r.setPadding(0, ui.dp(16), 0, 0);
        r.addView(ui.text(value ? "●" : "○", 14, value ? Ui.PURPLE_BRIGHT : Ui.FG_DIM, false), new LinearLayout.LayoutParams(ui.dp(24), -2));
        r.addView(ui.text(name, 14, Ui.FG, false));
        r.setOnClickListener(v -> { t.set(!value); draw(); });
        col.addView(r);
        TextView w = ui.text(why, 11, Ui.FG_DIM, false);
        w.setLineSpacing(0, 1.3f);
        w.setPadding(ui.dp(24), ui.dp(4), 0, 0);
        col.addView(w);
    }

    private void links() {
        title("links", "let h0urglass catch links for links-only apps");
        para("1. in each app's \"open by default\", turn off \"open supported links\" (or pick \"in the browser\").\n2. in h0urglass's \"open by default\", turn it on and tick that app's links.");
        for (String p : Config.linksOnlyApps(this)) {
            if (getPackageManager().getLaunchIntentForPackage(p) == null) continue;
            TextView b = ui.button(Usage.label(this, p) + " · open by default  ›", Ui.FG_MID);
            b.setOnClickListener(v -> openByDefault(p));
            ui.addButton(col, b);
        }
        TextView mine = ui.button("h0urglass · open by default  ›", Ui.BLUE_BRIGHT);
        mine.setOnClickListener(v -> openByDefault(getPackageName()));
        ui.addButton(col, mine);
    }

    private void openByDefault(String pkg) {
        Uri u = Uri.parse("package:" + pkg);
        Intent i = Build.VERSION.SDK_INT >= 31 ? new Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, u)
                : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, u);
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, u));
        }
    }

    private void done() {
        title("done", "you can change any of this from the main screen");
        int limited = 0;
        for (String p : Config.limitedApps(this)) if (getPackageManager().getLaunchIntentForPackage(p) != null) limited++;
        para(limited + " limited app" + (limited == 1 ? "" : "s") + " · " + Decks.enabled(this).size() + " deck" + (Decks.enabled(this).size() == 1 ? "" : "s")
                + " · " + Notes.sources(this).size() + " notes source" + (Notes.sources(this).size() == 1 ? "" : "s")
                + " · plan server " + (Config.helmBases(this).length == 0 ? "off" : "on") + " · morning gate " + (Config.morningOn(this) ? "on" : "off"));
        para("add the widgets from your home screen: long-press → widgets → h0urglass. the learn icon is a good thing to put where your most-scrolled app used to be.");
    }
}
