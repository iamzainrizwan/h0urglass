package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * What the learn tab shows, and what the block screen shows under its ways back in: cards due
 * and practice, topic chips, "earn back" for every bank with a refresh due, notes to read
 * (with how far through each is), and the week's cards. Notes load off the main thread.
 */
final class LearnContent {
    private final Activity a;
    private final Ui ui;
    private static volatile List<Notes.Note> notesCache;
    /** Note rows are built a page at a time as the list scrolls into view (there can be thousands). */
    private static final int PAGE = 40;
    private int notesShown = PAGE;

    LearnContent(Activity a, Ui ui) {
        this.a = a;
        this.ui = ui;
    }

    /** Back to one page of notes (the screen is coming back into view at the top). */
    void resetNotes() {
        notesShown = PAGE;
    }

    static List<Notes.Note> cachedNotes() {
        return notesCache;
    }

    /** Blocking: refresh the notes list (network for github and helm sources). */
    static List<Notes.Note> loadNotes(Activity a) {
        List<Notes.Note> n = Notes.list(a);
        notesCache = n;
        return n;
    }

    /**
     * @param readFor the budget reading earns a refresh for (block screen), or null
     * @param dueBanks banks with this window's refresh still to earn
     * @param redraw   rebuilds the screen (a chip was tapped)
     */
    void build(LinearLayout col, String readFor, List<Bank> dueBanks, Runnable redraw) {
        due(col);
        chips(col, redraw);
        picks(col);
        if (dueBanks != null && !dueBanks.isEmpty()) earnBack(col, dueBanks);
        reading(col, readFor);
        week(col);
    }

    private void due(LinearLayout col) {
        int[] week = weekRight();
        Ui.Pane p = ui.pane(col, "due today", week[0] == 0 ? null : Math.round(100f * week[1] / week[0]) + "% right this week");
        int due = Cards.dueCount(a) + RemCards.dueCount(a), size = Cards.size(a), seen = Cards.progress(a)[0];
        LinearLayout r = ui.row();
        r.setGravity(Gravity.BOTTOM);
        r.addView(new DotView(a, String.valueOf(due), 7, Ui.PURPLE_BRIGHT));
        TextView cards = ui.text("cards", 12, Ui.FG_MID, false);
        cards.setPadding(ui.dp(12), 0, 0, ui.dp(1));
        r.addView(cards);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = ui.dp(4);
        p.body().addView(r, rp);
        LinearLayout split = ui.row();
        split.setPadding(0, ui.dp(12), 0, 0);
        split.addView(count(Math.max(0, size - seen), " new"));
        View gap = new View(a);
        split.addView(gap, new LinearLayout.LayoutParams(ui.dp(16), 1));
        split.addView(count(Cards.progress(a)[1], " mastered"));
        p.body().addView(split);
        LinearLayout go = ui.bigButton("practice", Ui.BLUE_BRIGHT);
        go.setOnClickListener(v -> a.startActivity(new Intent(a, QuizActivity.class).putExtra("topic", Config.practiceTopic(a))));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, -2);
        gp.topMargin = ui.dp(16);
        p.body().addView(go, gp);
        String topic = Config.practiceTopic(a), note = topic == null ? null : Notes.forTopic(topic);
        if (note != null && Notes.builtInOn(a)) {
            TextView read = ui.text("read the " + topic + " notes first  ›", 12, Ui.PURPLE_BRIGHT, false);
            read.setTextColor(Ui.pressText(Ui.PURPLE_BRIGHT));
            read.setPadding(0, ui.dp(14), 0, ui.dp(2));
            read.setOnClickListener(v -> a.startActivity(new Intent(a, ReaderActivity.class).putExtra("path", note)));
            p.body().addView(read);
        }
    }

    private TextView count(int n, String what) {
        SpannableStringBuilder b = new SpannableStringBuilder(String.valueOf(n));
        b.setSpan(new ForegroundColorSpan(Ui.PURPLE_BRIGHT), 0, b.length(), 0);
        b.append(what);
        TextView t = ui.text("", 11, Ui.FG_MID, false);
        t.setText(b);
        return t;
    }

    /** {answered, right} over the last 7 days. */
    private int[] weekRight() {
        android.content.SharedPreferences p = a.getSharedPreferences("config", Activity.MODE_PRIVATE);
        int n = 0, ok = 0;
        for (int i = 0; i < 7; i++) {
            String d = Usage.iso(Usage.dayStart(i));
            n += p.getInt("practice_n_" + d, 0);
            ok += p.getInt("practice_ok_" + d, 0);
        }
        return new int[]{n, ok};
    }

    private void chips(LinearLayout col, Runnable redraw) {
        List<String> topics = Cards.topics(a);
        for (String m : RemCards.modules(a)) if (!topics.contains(m)) topics.add(m); // RemNote modules being studied
        if (topics.isEmpty()) return;
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = ui.row();
        String sel = Config.practiceTopic(a);
        TextView all = ui.chip("all", sel == null, Ui.PURPLE_BRIGHT);
        all.setOnClickListener(v -> { Config.setPracticeTopic(a, null); redraw.run(); });
        row.addView(all);
        for (String t : topics) {
            boolean on = t.equals(sel);
            TextView chip = ui.chip(t, on, Ui.PURPLE_BRIGHT);
            chip.setOnClickListener(v -> { Config.setPracticeTopic(a, on ? null : t); redraw.run(); });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.leftMargin = ui.dp(6);
            row.addView(chip, cp);
        }
        hs.addView(row);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.topMargin = ui.dp(14);
        col.addView(hs, hp);
    }

    /** Which cards refreshes ask, opening the picker. */
    private void picks(LinearLayout col) {
        List<String> all = PickActivity.leaves(a);
        if (all.isEmpty()) return;
        int n = PickActivity.count(Config.picks(a), all);
        LinearLayout r = ui.row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, ui.dp(14), 0, ui.dp(6));
        r.addView(ui.text("cards for refreshes", 12, Ui.FG_MID, false), new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(ui.text(n == 0 ? "everything  ›" : n + " picked  ›", 12, Ui.PURPLE_BRIGHT, false));
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed}, new android.graphics.drawable.ColorDrawable(Ui.SURFACE));
        r.setBackground(bg);
        r.setOnClickListener(v -> a.startActivity(new Intent(a, PickActivity.class)));
        col.addView(r);
    }

    private void earnBack(LinearLayout col, List<Bank> due) {
        TextView right = ui.section(col, "earn back");
        right.setText(Config.windowLabel() + " window");
        for (Bank b : due) {
            LinearLayout r = ui.row();
            r.setPadding(ui.dp(10), ui.dp(12), ui.dp(10), ui.dp(12));
            r.addView(ui.text(">", 13, Ui.BLUE_BRIGHT, false));
            SpannableStringBuilder name = new SpannableStringBuilder(b.label());
            int at = name.length();
            int miss = Config.missCost(a, b.id());
            name.append("  ").append(String.valueOf(Config.cards(a, b.id()))).append(" cards").append(miss > 0 ? " · miss +" + miss : "");
            name.setSpan(new ForegroundColorSpan(Ui.FG_DIM), at, name.length(), 0);
            name.setSpan(new android.text.style.RelativeSizeSpan(0.77f), at, name.length(), 0);
            TextView n = ui.text("", 13, Ui.FG, false);
            n.setText(name);
            n.setPadding(ui.dp(10), 0, 0, 0);
            r.addView(n, new LinearLayout.LayoutParams(0, -2, 1));
            r.addView(ui.text("+" + b.allow() + "m", 13, Ui.BLUE_BRIGHT, true));
            r.setBackground(ui.invert(Ui.GREY0, Ui.BLUE_BRIGHT, false));
            r.setClickable(true);
            Ui.invertText(r);
            r.setOnClickListener(v -> a.startActivity(new Intent(a, QuizActivity.class).putExtra("pkg", b.id()).putExtra("mode", "refresh")));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = ui.dp(6);
            col.addView(r, lp);
        }
    }

    private void reading(LinearLayout col, String readFor) {
        if (!Notes.any(a) && RemCards.modules(a).isEmpty()) return;
        TextView right = ui.section(col, "read");
        if (readFor != null || Config.readThisWindow(a) > 0) {
            right.setText(Config.readEnough(a) ? "open a note for its check"
                    : ReadTimer.clock(Config.readThisWindow(a)) + " / " + ReadTimer.clock(Config.READ_TO_EARN_MS) + " to earn");
            right.setTextColor(Ui.BLUE_BRIGHT);
        } else {
            right.setText(Ui.mins(Config.READ_TO_EARN_MS) + " earns a refresh");
        }
        remnote(col, readFor);
        if (!Notes.any(a)) return;
        List<Notes.Note> notes = notesCache;
        if (notes == null) {
            col.addView(ui.text("loading…", 12, Ui.FG_DIM, false));
            return;
        }
        if (notes.isEmpty()) col.addView(ui.text("no notes found in your sources", 12, Ui.FG_DIM, false));
        LinearLayout list = ui.column();
        col.addView(list);
        // grouped by where they come from (notes arrive source by source), a heading per source
        java.util.Map<String, Integer> counts = new java.util.HashMap<>();
        String[] origins = new String[notes.size()];
        List<Notes.Source> sources = Notes.sources(a);
        for (int i = 0; i < notes.size(); i++) {
            origins[i] = Notes.origin(sources, notes.get(i).path());
            counts.merge(origins[i], 1, Integer::sum);
        }
        int[] built = {0};
        Runnable more = () -> {
            int to = Math.min(notes.size(), Math.max(notesShown, built[0] + PAGE));
            if (built[0] > 0) notesShown = to;
            for (int i = built[0]; i < to; i++) {
                if (i == 0 || !origins[i].equals(origins[i - 1])) originHead(list, origins[i], counts.get(origins[i]));
                noteRow(list, notes.get(i), origins[i], readFor);
            }
            built[0] = to;
        };
        more.run();
        if (built[0] >= notes.size()) return;
        // build the next page once the end of what's built comes within a screen of view
        android.view.ViewTreeObserver.OnScrollChangedListener near = () -> {
            if (built[0] >= notes.size() || !list.isAttachedToWindow()) return;
            int[] at = new int[2];
            list.getLocationOnScreen(at);
            int screen = a.getResources().getDisplayMetrics().heightPixels;
            if (at[1] + list.getHeight() < 2 * screen) more.run();
        };
        list.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { v.getViewTreeObserver().addOnScrollChangedListener(near); }
            @Override public void onViewDetachedFromWindow(View v) { v.getViewTreeObserver().removeOnScrollChangedListener(near); }
        });
        if (list.isAttachedToWindow()) list.getViewTreeObserver().addOnScrollChangedListener(near); // a re-render: already on screen
    }

    /** A source's heading in the notes list. */
    private void originHead(LinearLayout list, String name, int n) {
        LinearLayout r = ui.row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, ui.dp(list.getChildCount() == 0 ? 4 : 22), 0, ui.dp(4));
        r.addView(ui.text(name.toLowerCase(java.util.Locale.UK), 11, Ui.PURPLE_BRIGHT, true), new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(ui.text(n + (n == 1 ? " note" : " notes"), 10, Ui.FG_DIM, false));
        list.addView(r);
    }

    /** The RemNote modules being studied, under their own heading, each opening its cards to read through. */
    private void remnote(LinearLayout col, String readFor) {
        List<String> mods = RemCards.modules(a);
        if (mods.isEmpty()) return;
        LinearLayout list = ui.column();
        col.addView(list);
        originHead(list, "remnote", mods.size());
        ((TextView) ((LinearLayout) list.getChildAt(0)).getChildAt(1)).setText(mods.size() + (mods.size() == 1 ? " module" : " modules"));
        for (String m : mods) {
            LinearLayout r = ui.row();
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, ui.dp(12), 0, ui.dp(12));
            r.addView(ui.text(m, 13, Ui.FG, false), new LinearLayout.LayoutParams(0, -2, 1));
            TextView n = ui.text(RemCards.browse(a, m).size() + " cards  ›", 11, Ui.PURPLE_BRIGHT, false);
            r.addView(n);
            android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
            bg.addState(new int[]{android.R.attr.state_pressed}, new android.graphics.drawable.ColorDrawable(Ui.SURFACE));
            r.setBackground(bg);
            r.setOnClickListener(v -> a.startActivity(new Intent(a, RemBrowseActivity.class).putExtra("module", m).putExtra("pkg", readFor)));
            list.addView(r);
        }
    }

    private void noteRow(LinearLayout list, Notes.Note note, String origin, String readFor) {
        // the source is the heading above: drop it from the title ("helm notes · patterns · x")
        String full = note.title().startsWith(origin + " · ") ? note.title().substring(origin.length() + 3) : note.title();
        Notes.Note n = new Notes.Note(note.path(), full);
        LinearLayout r = ui.row();
        r.setPadding(0, ui.dp(12), 0, ui.dp(12));
        LinearLayout t = ui.column();
        int cut = n.title().lastIndexOf(" · ");
        TextView title = ui.text(cut < 0 ? n.title() : n.title().substring(cut + 3), 13, Ui.FG, false);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.addView(title);
        if (cut > 0) {
            TextView w = ui.text(n.title().substring(0, cut), 10, Ui.FG_DIM, false);
            w.setSingleLine(true);
            w.setEllipsize(android.text.TextUtils.TruncateAt.START);
            w.setPadding(0, ui.dp(4), 0, 0);
            t.addView(w);
        }
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        float at = Math.max(0, Math.min(1, Config.readerPos(a, n.path())));
        DotCells prog = DotCells.bar(a, 5, Math.round(5 * at), Ui.BLUE_BRIGHT).stretch(false).size(5, 3);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-2, -2);
        pp.leftMargin = ui.dp(12);
        r.addView(prog, pp);
        TextView pc = ui.text(Math.round(at * 100) + "%", 10, at >= 0.99f ? Ui.BLUE_BRIGHT : 0xff3a6ea5, false);
        pc.setGravity(Gravity.END);
        r.addView(pc, new LinearLayout.LayoutParams(ui.dp(38), -2));
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed}, new android.graphics.drawable.ColorDrawable(Ui.SURFACE));
        r.setBackground(bg);
        r.setOnClickListener(v -> a.startActivity(new Intent(a, ReaderActivity.class).putExtra("path", n.path()).putExtra("pkg", readFor)));
        list.addView(r);
    }

    /** Cards answered each day this week (Monday first), as dot columns. */
    private void week(LinearLayout col) {
        Calendar cal = Calendar.getInstance();
        int dow = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7; // mon=0
        int[] n = new int[7];
        int total = 0, max = 1;
        for (int d = 0; d <= dow; d++) {
            n[d] = Config.practiceOn(a, Usage.iso(Usage.dayStart(dow - d)));
            total += n[d];
            max = Math.max(max, n[d]);
        }
        Ui.Pane p = ui.pane(col, "this week", total + " cards");
        LinearLayout r = ui.row();
        r.setGravity(Gravity.BOTTOM);
        for (int d = 0; d < 7; d++) {
            LinearLayout c = ui.column();
            c.setGravity(Gravity.CENTER_HORIZONTAL);
            int dots = n[d] == 0 ? 0 : Math.max(1, Math.round(9f * n[d] / max));
            DotCells g = DotCells.grid(a, 1, 9, 7, 3);
            for (int k = 0; k < dots; k++) g.set(0, 8 - k, d == dow ? Ui.PURPLE_BRIGHT : 0xff5b44a0);
            c.addView(g);
            String letter = new SimpleDateFormat("EEEEE", Locale.UK).format(new Date(Usage.dayStart(dow - d))).toLowerCase(Locale.UK);
            TextView l = ui.text(letter, 8.5f, d == dow ? Ui.FG_MID : Ui.COMMENT, false);
            l.setPadding(0, ui.dp(4), 0, 0);
            c.addView(l);
            r.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        }
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = ui.dp(6);
        p.body().addView(r, rp);
    }

    /**
     * Days in a row with a refresh, a boost or 10+ practice cards, up to today (today counts
     * once it's earned; until then the run from yesterday stands).
     */
    static int streak(Activity a) {
        java.util.Set<String> days = new java.util.HashSet<>();
        for (History.Event e : History.all(a)) {
            if (e.type().equals("refresh") || (e.type().equals("quiz") && e.detail().contains("boost"))) days.add(Usage.iso(e.at()));
        }
        int n = 0;
        for (int i = 0; i < 400; i++) {
            String d = Usage.iso(Usage.dayStart(i));
            boolean hit = days.contains(d) || Config.practiceOn(a, d) >= 10;
            if (hit) n++;
            else if (i > 0) break;
        }
        return n;
    }
}
