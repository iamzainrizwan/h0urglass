package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Earns time for a budget (extra "pkg": an app or short form): mode "refresh" is this window's
 * refresh (the budget's card count, or with "page", questions on a note just read), "boost" the
 * bigger once-or-twice-a-day top-up. Steep budgets add cards for every wrong guess; idk is
 * free. Started without a budget, it's endless practice. After every answer the card's
 * explanation shows and you tap next, so a guess still teaches something.
 */
public class QuizActivity extends Activity {
    private Ui ui;
    private LinearLayout col;
    private String pkg;
    private int right, asked, streak;
    private TextView scoreView;
    private DotCells dots;
    private LinearLayout card;
    private boolean answered, justScored;
    /** "refresh" or "boost" (null: practice); app: what to open after winning. */
    private String mode, app;
    /** Page mode: questions made from this note after reading it (Config.PAGE_QUESTIONS right pays the window). */
    private String page;
    /** Practice only: limit cards to one topic (null = all). */
    private String topic;
    /** The weeks and topics quizzes ask (empty: every card); a practice topic or a page check overrides it. */
    private java.util.Set<String> picks;
    private TextView nextBar, idkView;
    /** Page mode: what the check asks about. One page, or for a steep budget everything read this window. */
    private final List<Source> sources = new ArrayList<>();

    /**
     * Where one page's questions come from: a RemNote week's cards (rem), the deck cards linked to
     * a note (linked, from sections read), or questions made from its text (quiz; null: too little
     * to ask about, so trivia).
     */
    private static final class Source {
        final String path;
        java.util.Set<String> rem;
        boolean linked;
        PageQuiz quiz;

        Source(String path) { this.path = path; }
    }
    private int misses;
    /** Where this earning quiz's progress is saved (null for practice), and when that save lapses. */
    private String saveKey;
    private long saveUntil;
    /** The RemNote card showing (null: a deck card), and how it was graded. */
    private RemCards.Card rem;
    private int remGrade;
    private String remLines;
    private static final java.util.Random RNG = new java.util.Random();

    /** Right answers needed: the budget's cards (or the boost's), plus its miss cost per wrong guess. */
    private int target() {
        if (page != null) return Config.steep(this, pkg) ? Config.steepReadQuestions(sources.size()) : Config.PAGE_QUESTIONS;
        int base = "boost".equals(mode) ? Config.boostCards(this) : Config.cards(this, pkg);
        return base + misses * Config.missCost(this, pkg);
    }
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        getWindow().setWindowAnimations(android.R.style.Animation_Toast);
        pkg = getIntent().getStringExtra("pkg");
        page = getIntent().getStringExtra("page");
        mode = pkg == null ? null : page != null ? "refresh" : getIntent().getStringExtra("mode");
        if (pkg != null && mode == null) mode = "refresh";
        app = getIntent().getStringExtra("app");
        col = ui.column();
        // "next" lives in a bar pinned under the scroll, always in the same spot under your thumb
        ScrollView scroll = ui.page(col);
        nextBar = ui.button("next ›", Ui.FG_MID);
        nextBar.setVisibility(View.GONE);
        LinearLayout root = ui.column();
        root.setBackgroundColor(Ui.BG);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, -2);
        root.addView(nextBar, np);
        scroll.setOnApplyWindowInsetsListener(null);
        scroll.setPadding(ui.dp(20), ui.dp(24), ui.dp(20), ui.dp(16));
        np.setMargins(ui.dp(20), 0, ui.dp(20), ui.dp(16));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            int[] bars = Ui.bars(in, false);
            v.setPadding(bars[0], bars[1], bars[2], 0);
            scroll.setPadding(ui.dp(20), ui.dp(24), ui.dp(20), ui.dp(16));
            np.setMargins(ui.dp(20), 0, ui.dp(20), ui.dp(16) + bars[3]);
            nextBar.setLayoutParams(np);
            return Ui.consumed(in);
        });
        setContentView(root);
        topic = getIntent().getStringExtra("topic");
        picks = page == null && topic == null ? Config.picks(this) : java.util.Set.of();
        if (page != null) {
            List<String> read = Config.steep(this, pkg) ? Config.readThings(this) : List.of();
            for (String p : read.isEmpty() ? List.of(page) : read) sources.add(new Source(p));
        }
        restore();
        boolean text = false;
        for (Source s : sources) {
            if (RemCards.isPage(s.path)) s.rem = RemCards.pagePicks(this, s.path);
            else if (Cards.nextIn(this, s.path, null, Config.PAGE_QUESTIONS) != null) s.linked = true;
            else text = true;
        }
        if (!text) { next(); return; }
        java.util.concurrent.Executors.newSingleThreadExecutor().execute(() -> {
            for (Source s : sources) {
                if (s.rem != null || s.linked) continue;
                Notes.Doc d = Notes.read(this, s.path);
                PageQuiz q = new PageQuiz(d.text() == null ? "" : d.text()); // a pdf has no text to ask about: trivia instead
                s.quiz = q.usable() ? q : null;
            }
            runOnUiThread(this::next);
        });
    }

    /** What a reading check is on, for its title and history. */
    private String checked() {
        return sources.size() == 1 ? Notes.title(sources.get(0).path) : sources.size() + " things read";
    }

    private void next() {
        RemCards.Card rc = null;
        Cards.Card dc = null;
        if (!sources.isEmpty()) { // each right answer moves on to the next thing read
            Source s = sources.get(right % sources.size());
            if (s.rem != null) rc = RemCards.nextPicked(this, s.rem, true);
            else if (s.linked) dc = Cards.nextIn(this, s.path, Config.readSections(this, s.path), Config.PAGE_QUESTIONS);
            else if (s.quiz != null) dc = s.quiz.next();
        }
        if (!picks.isEmpty()) {
            if (RNG.nextBoolean()) rc = RemCards.nextPicked(this, picks, false);
            if (rc == null) dc = Cards.nextPicked(this, picks);
            if (rc == null && dc == null) rc = RemCards.nextPicked(this, picks, true);
        }
        // nothing picked, or the pick has no other card to give: any card
        if (rc == null && dc == null && page == null) rc = pickRem();
        if (rc == null && dc == null) dc = Cards.next(this, topic); // on a page check: trivia, the page has too little to ask about
        if (rc == null && dc == null && page == null) rc = RemCards.next(this, null, true); // no decks on: RemNote alone
        Cards.Card card = dc;
        nextBar.setVisibility(View.GONE);
        if (card == null && rc == null) { empty(); return; }
        rem = rc;
        answered = false;
        asked++;
        col.removeAllViews();
        ((ScrollView) col.getParent()).scrollTo(0, 0);

        boolean practice = pkg == null;
        LinearLayout head = ui.row();
        TextView close = ui.text("[x]", 12, Ui.FG_MID, false);
        close.setTextColor(Ui.pressText(Ui.FG_MID));
        close.setBackground(ui.invert(0, Ui.FG, false));
        close.setPadding(ui.dp(4), ui.dp(2), ui.dp(4), ui.dp(2));
        close.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams xp = new LinearLayout.LayoutParams(-2, -2);
        xp.leftMargin = -ui.dp(4); // the bracket, not its press padding, lines up with the content
        head.addView(close, xp);
        int cost = practice || page != null ? 0 : Config.missCost(this, pkg);
        String title = page != null ? "check · " + checked()
                : practice ? "practice · " + Config.practiceToday(this)[0] + " today"
                : ("boost".equals(mode) ? "boost · " : "refresh · ") + Config.label(this, pkg);
        TextView t = ui.text(title, 12, Ui.FG_DIM, false);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(ui.dp(10), 0, ui.dp(10), 0);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView score = ui.text(practice ? (streak > 0 ? streak + " in a row" : "") : right + "/" + target(),
                14, Ui.BLUE_BRIGHT, true);
        head.addView(score);
        col.addView(head);
        scoreView = score;
        dots = practice ? null : DotCells.bar(this, target(), right, Ui.BLUE_BRIGHT).glow(true);
        if (dots != null) {
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, -2);
            dp.topMargin = ui.dp(14);
            col.addView(dots, dp);
        }

        LinearLayout body = ui.column();
        this.card = body;
        android.text.SpannableStringBuilder tb = new android.text.SpannableStringBuilder("[" + (rc != null ? rc.module() : card.topic()) + "]");
        tb.setSpan(new android.text.style.ForegroundColorSpan(Ui.COMMENT), 0, 1, 0);
        tb.setSpan(new android.text.style.ForegroundColorSpan(Ui.COMMENT), tb.length() - 1, tb.length(), 0);
        TextView topic = ui.text("", 11, Ui.RED_BRIGHT, false);
        topic.setText(tb);
        topic.setPadding(0, ui.dp(28), 0, ui.dp(10));
        body.addView(topic);
        if (rc != null) { remCard(rc, body); col.addView(body); Ui.stagger(body, ui.dp(10), 45); return; }
        if (Cards.isPhoto(card)) { photo(card, body); col.addView(body); Ui.stagger(body, ui.dp(10), 45); return; }
        TextView q = ui.text("", 18, Ui.FG_BRIGHT, false);
        q.setText(Markup.inline(card.question()));
        q.setLineSpacing(0, 1.3f);
        q.setPadding(0, 0, 0, ui.dp(20));
        body.addView(q);

        List<TextView> buttons = new ArrayList<>();
        for (String opt : card.options()) {
            TextView o = option(opt, buttons.size());
            o.setOnClickListener(v -> answer(card, (TextView) v, buttons, body));
            buttons.add(o);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = ui.dp(7);
            body.addView(o, p);
        }
        // honest "don't know": shows the answer, costs nothing but the card coming back soon
        LinearLayout foot = ui.row();
        foot.setPadding(0, ui.dp(16), 0, ui.dp(4));
        TextView idk = ui.text("idk · show me", 11, Ui.FG_DIM, false);
        idk.setTextColor(Ui.pressText(Ui.FG_DIM));
        idk.setPadding(0, ui.dp(4), ui.dp(12), ui.dp(4));
        idkView = idk;
        idk.setOnClickListener(v -> { answer(card, null, buttons, body); v.setVisibility(View.GONE); });
        foot.addView(idk, new LinearLayout.LayoutParams(0, -2, 1));
        foot.addView(ui.text(cost > 0 ? "each miss adds " + cost : "idk is free", 11, Ui.FG_DIM, false));
        body.addView(foot, new LinearLayout.LayoutParams(-1, -2));
        col.addView(body);

        Ui.stagger(body, ui.dp(10), 45);
    }

    /**
     * A RemNote card for this quiz, or null for a deck card: only that module's cards when practice
     * is on a RemNote module, none on a deck topic, otherwise half the time when one is due.
     */
    private RemCards.Card pickRem() {
        if (topic != null) return RemCards.isModule(this, topic) ? RemCards.next(this, topic, true) : null;
        return RNG.nextBoolean() ? RemCards.next(this, null, false) : null;
    }

    /**
     * A RemNote card, self-graded. Basic and cloze: show the answer, then again / hard / good / easy.
     * List: each line shows in turn and gets a tick or a cross (all ticked = good, one cross =
     * hard, more = again); a line missed last time carries a red dot.
     */
    private void remCard(RemCards.Card rc, LinearLayout body) {
        remLines = null;
        if (!rc.path().isEmpty()) {
            TextView where = ui.text(rc.path().toLowerCase(java.util.Locale.UK), 11, Ui.FG_DIM, false);
            where.setPadding(0, 0, 0, ui.dp(12));
            body.addView(where);
        }
        for (int i = 0; i < rc.q().length(); i++) body.addView(RemView.line(ui, rc.q().optJSONArray(i), 18, Ui.FG_BRIGHT));
        View rule = new View(this);
        rule.setBackgroundColor(Ui.GREY0);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, ui.dp(1));
        rp.topMargin = ui.dp(18);
        rp.bottomMargin = ui.dp(14);
        LinearLayout answer = ui.column();
        TextView show = ui.button(rc.list() ? "show the first line" : "show answer", Ui.FG_MID);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = ui.dp(20);
        if (rc.list()) {
            java.util.Set<Integer> before = RemCards.missedLines(this, rc);
            int n = rc.a().length();
            View[] hidden = new View[n];
            LinearLayout[] rows = new LinearLayout[n];
            java.util.Set<Integer> crosses = new java.util.TreeSet<>();
            for (int i = 0; i < n; i++) {
                LinearLayout row = ui.row();
                row.setGravity(Gravity.TOP);
                row.setPadding(0, ui.dp(6), 0, ui.dp(6));
                TextView num = ui.text(rc.ordered() ? (i + 1) + "." : "•", 15, before.contains(i) ? Ui.RED_BRIGHT : Ui.COMMENT, false);
                if (before.contains(i)) num.setText((rc.ordered() ? (i + 1) + "." : "•") + "●");
                num.setMinWidth(ui.dp(30));
                row.addView(num);
                TextView dots = ui.text("· · ·", 15, Ui.COMMENT, false);
                hidden[i] = dots;
                row.addView(dots, new LinearLayout.LayoutParams(0, -2, 1));
                rows[i] = row;
                answer.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            int[] at = {0};
            Runnable[] reveal = new Runnable[1];
            reveal[0] = () -> {
                int i = at[0];
                LinearLayout row = rows[i];
                row.removeView(hidden[i]);
                row.addView(RemView.line(ui, rc.a().optJSONArray(i), 15, Ui.FG_BRIGHT), 1, new LinearLayout.LayoutParams(0, -2, 1));
                LinearLayout marks = ui.row();
                TextView no = ui.text(" ✗ ", 16, Ui.RED_BRIGHT, true), yes = ui.text(" ✓ ", 16, Ui.BLUE_BRIGHT, true);
                for (TextView m : new TextView[]{no, yes}) {
                    m.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4));
                    m.setBackground(ui.invert(Ui.GREY0, Ui.FG, false));
                }
                LinearLayout.LayoutParams yp = new LinearLayout.LayoutParams(-2, -2);
                yp.leftMargin = ui.dp(8);
                marks.addView(no);
                marks.addView(yes, yp);
                row.addView(marks);
                View.OnClickListener mark = v -> {
                    if (answered) return;
                    boolean miss = v == no;
                    row.removeView(marks);
                    TextView done = ui.text(miss ? "✗" : "✓", 15, miss ? Ui.RED_BRIGHT : Ui.BLUE_BRIGHT, true);
                    done.setPadding(ui.dp(10), 0, 0, 0);
                    row.addView(done);
                    if (miss) crosses.add(i);
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    if (++at[0] < n) { reveal[0].run(); return; }
                    answered = true;
                    remLines = (n - crosses.size()) + "/" + n + " lines";
                    remSettle(rc, RemCards.gradeForLines(n, crosses.size()), crosses, v, body);
                };
                no.setOnClickListener(mark);
                yes.setOnClickListener(mark);
                handler.post(() -> ((ScrollView) col.getParent()).smoothScrollTo(0, body.getBottom()));
            };
            show.setOnClickListener(v -> { show.setVisibility(View.GONE); if (n > 0) reveal[0].run(); else remSettle(rc, 2, crosses, v, body); });
            body.addView(rule, rp);
            body.addView(answer);
            body.addView(show, sp);
            return;
        }
        show.setOnClickListener(v -> {
            show.setVisibility(View.GONE);
            body.addView(rule, body.indexOfChild(show), rp);
            for (int i = 0; i < rc.a().length(); i++) answer.addView(RemView.line(ui, rc.a().optJSONArray(i), 16, Ui.FG_BRIGHT));
            body.addView(answer, body.indexOfChild(show));
            LinearLayout grades = ui.row();
            for (int g = 0; g < 4; g++) {
                int grade = g;
                TextView b = ui.button(RemCards.GRADES[g], g == 0 ? Ui.RED_BRIGHT : g == 2 ? Ui.BLUE_BRIGHT : Ui.FG_MID);
                b.setOnClickListener(x -> { if (answered) return; answered = true; grades.setVisibility(View.GONE); remSettle(rc, grade, null, x, body); });
                LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(0, -2, 1);
                if (g > 0) gp.leftMargin = ui.dp(6);
                grades.addView(b, gp);
            }
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, -2);
            gp.topMargin = ui.dp(20);
            body.addView(grades, gp);
            handler.post(() -> ((ScrollView) col.getParent()).smoothScrollTo(0, body.getBottom()));
        });
        body.addView(show, sp);
    }

    /** Again is honest, like idk: it costs no extra cards, but it counts as wrong on the heatmap. */
    private void remSettle(RemCards.Card rc, int grade, java.util.Set<Integer> missedLines, View chosen, LinearLayout body) {
        RemCards.grade(this, rc, grade, missedLines);
        remGrade = grade;
        settle(null, grade > 0, false, grade > 0 ? chosen : null, body);
    }

    /** A photo card: the front, then "show answer" reveals the back, then you mark it yourself. */
    private void photo(Cards.Card card, LinearLayout body) {
        body.addView(image(card.question().substring(4)));
        TextView show = ui.button("show answer", Ui.FG_MID);
        show.setOnClickListener(v -> {
            show.setVisibility(View.GONE);
            String back = card.answer().substring(4);
            if (back.isEmpty()) {
                TextView t = ui.text("check the back of your card", 13, Ui.FG_MID, false);
                t.setPadding(0, ui.dp(16), 0, 0);
                body.addView(t);
            } else {
                View img = image(back);
                ((LinearLayout.LayoutParams) img.getLayoutParams()).topMargin = ui.dp(14);
                body.addView(img);
            }
            LinearLayout marks = ui.row();
            TextView no = ui.button("not yet", Ui.FG_MID), yes = ui.button("got it", Ui.BLUE_BRIGHT);
            // "not yet" is honest, so it costs nothing but the card coming back soon (like idk)
            no.setOnClickListener(x -> { if (answered) return; answered = true; marks.setVisibility(View.GONE); settle(card, false, true, null, body); });
            yes.setOnClickListener(x -> { if (answered) return; answered = true; marks.setVisibility(View.GONE); settle(card, true, false, x, body); });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1);
            l.rightMargin = ui.dp(6);
            marks.addView(no, l);
            LinearLayout.LayoutParams r = new LinearLayout.LayoutParams(0, -2, 1);
            r.leftMargin = ui.dp(6);
            marks.addView(yes, r);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
            mp.topMargin = ui.dp(16);
            body.addView(marks, mp);
            handler.post(() -> ((ScrollView) col.getParent()).smoothScrollTo(0, body.getBottom()));
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = ui.dp(16);
        body.addView(show, sp);
    }

    /** A photo from storage, scaled to the screen width, with rounded dark padding around it. */
    private View image(String path) {
        android.widget.ImageView iv = new android.widget.ImageView(this);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inSampleSize = 2;
        android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(path, o);
        if (b != null) iv.setImageBitmap(b);
        iv.setMaxHeight((int) (getResources().getDisplayMetrics().heightPixels * 0.42f));
        iv.setBackgroundColor(Ui.SURFACE);
        iv.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        iv.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        return iv;
    }

    /** No decks switched on: say so, and point at setup. */
    private void empty() {
        col.removeAllViews();
        col.addView(ui.prompt("no flashcards", 22));
        TextView t = ui.text("add a deck (import anki, quizlet, csv, or paste your own) or switch one on in setup.", 13, Ui.FG_MID, false);
        t.setLineSpacing(0, 1.3f);
        t.setPadding(0, ui.dp(12), 0, 0);
        col.addView(t);
        TextView go = ui.button("open setup  ›", Ui.BLUE_BRIGHT);
        go.setOnClickListener(v -> { startActivity(new Intent(this, SetupActivity.class).putExtra("step", "decks")); finish(); });
        ui.addButton(col, go);
    }

    private TextView option(String s, int i) {
        TextView o = ui.text("", 14, Ui.FG, false);
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder("abcdefgh".charAt(Math.min(i, 7)) + "   ");
        b.setSpan(new android.text.style.ForegroundColorSpan(Ui.COMMENT), 0, 1, 0);
        b.append(Markup.inline(s));
        o.setText(b);
        o.setTag(s);
        o.setBackground(ui.invert(Ui.GREY0, Ui.FG, false));
        o.setTextColor(Ui.pressText(Ui.FG));
        o.setLineSpacing(0, 1.25f);
        o.setPadding(ui.dp(14), ui.dp(13), ui.dp(14), ui.dp(13));
        return o;
    }

    /** Settled look for an option: right fills blue (black text), a wrong pick is struck through in red. */
    private void mark(TextView o, boolean rightOne, boolean picked) {
        o.setClickable(false);
        if (rightOne) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(Ui.BLUE_BRIGHT);
            o.setBackground(g);
            android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(o.getText());
            for (Object span : b.getSpans(0, b.length(), android.text.style.ForegroundColorSpan.class)) b.removeSpan(span);
            o.setText(b);
            o.setTextColor(Ui.BG);
        } else if (picked) {
            GradientDrawable g = new GradientDrawable();
            g.setStroke(ui.dp(1), Ui.RED_BRIGHT);
            o.setBackground(g);
            o.setTextColor(Ui.RED_BRIGHT);
            o.setPaintFlags(o.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
        } else {
            o.animate().alpha(.3f).setDuration(300).start();
        }
    }

    /** chosen == null means "idk": the answer shows, nothing is lost but the card's spacing. */
    private void answer(Cards.Card card, TextView chosen, List<TextView> buttons, LinearLayout body) {
        if (answered) return;
        answered = true;
        boolean idk = chosen == null;
        String picked = idk ? null : (String) chosen.getTag();
        boolean ok = !idk && picked.equals(card.answer());
        for (TextView b : buttons) {
            String t = (String) b.getTag();
            mark(b, t.equals(card.answer()), t.equals(picked));
        }
        settle(card, ok, idk, chosen, body);
    }

    /** Scores an answer (picked or self-marked): progress, spaced repetition, the win, the explanation. */
    private void settle(Cards.Card card, boolean ok, boolean idk, View chosen, LinearLayout body) {
        if (idkView != null) idkView.setVisibility(View.GONE); // answered: nothing left to skip
        // a tick for right, a double buzz for wrong; nothing for idk
        if (!idk && chosen != null) chosen.performHapticFeedback(ok ? android.view.HapticFeedbackConstants.CONFIRM : android.view.HapticFeedbackConstants.REJECT);
        if (ok) {
            right++;
        } else if (!idk && chosen != null) {
            misses++; // a guess that missed; idk never costs a steep quiz extra cards
            if (this.card != null) Tear.play(this.card, ui.dp(1));
        }
        justScored = ok;
        if (rem == null) Cards.record(this, card, ok); // a RemNote card is recorded with its grade
        if (!idk) Config.countPractice(this, ok); // every answer counts on the heatmap, earning ones too
        if (pkg == null && !idk) streak = ok ? streak + 1 : 0;
        // the score and bar move as soon as the answer lands, not on the next card
        if (scoreView != null) scoreView.setText(dots == null ? (streak > 0 ? streak + " in a row" : "") : right + "/" + target());
        if (dots != null) {
            int had = dots.count();
            dots.setCount(target());
            for (int i = had; i < target(); i++) { // the extra cards a miss costs flash red, then join the bar
                int k = i;
                dots.override(k, Ui.RED_BRIGHT);
                dots.postDelayed(() -> dots.override(k, 0), 700);
            }
            dots.setLit(right);
        }
        if (ok && scoreView != null) {
            scoreView.setScaleX(1.4f);
            scoreView.setScaleY(1.4f);
            scoreView.animate().scaleX(1).scaleY(1).setDuration(350).setInterpolator(new OvershootInterpolator(2)).start();
        }
        justScored = false;
        if (pkg != null && right >= target()) {
            clearSave();
            if (page != null) {
                Config.refresh(this, pkg, "read " + Ui.mins(Config.readThisWindow(this)) + " + " + right + "/" + asked + " on " + checked());
                Config.spendRead(this);
            } else if ("boost".equals(mode)) {
                Config.boost(this, pkg, right + "/" + asked + " cards");
            } else {
                Config.refresh(this, pkg, right + "/" + asked + " cards");
            }
            explain(card, ok, body, null);
            handler.postDelayed(this::won, 1400);
            return;
        }
        save();
        explain(card, ok, body, v -> next());
    }

    // ── saved progress: leaving an earning quiz keeps its score and misses (so leaving can't reset
    // a steep quiz's extra cards) until the clock hour ends, or 10 minutes into the next hour if
    // the quiz was started in the hour's last 5 minutes

    private android.content.SharedPreferences saves() {
        return getSharedPreferences("quiz_progress", MODE_PRIVATE);
    }

    static long saveExpiry(long startedAt) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(startedAt);
        boolean late = c.get(java.util.Calendar.MINUTE) >= 55;
        c.set(java.util.Calendar.MINUTE, 0);
        c.set(java.util.Calendar.SECOND, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        return c.getTimeInMillis() + 3600_000L + (late ? 10 * 60_000L : 0);
    }

    private void restore() {
        if (pkg == null) return; // practice has nothing to earn
        saveKey = pkg + "|" + (page == null ? mode : Config.steep(this, pkg) ? "read" : "page:" + page);
        long now = System.currentTimeMillis();
        String[] v = saves().getString(saveKey, "").split(",");
        if (v.length == 4) {
            try {
                long until = Long.parseLong(v[3]);
                if (now < until) {
                    misses = Integer.parseInt(v[1]);
                    right = Math.min(Integer.parseInt(v[0]), target() - 1);
                    asked = Integer.parseInt(v[2]);
                    saveUntil = until;
                    return;
                }
            } catch (NumberFormatException ignored) {}
        }
        saves().edit().remove(saveKey).apply();
        saveUntil = saveExpiry(now);
    }

    private void save() {
        if (saveKey == null) return;
        saves().edit().putString(saveKey, right + "," + misses + "," + asked + "," + saveUntil).apply();
    }

    private void clearSave() {
        if (saveKey != null) saves().edit().remove(saveKey).apply();
        saveKey = null;
    }

    /** The why, in a red- or blue-edged box, then a next button (nothing auto-advances). */
    private void explain(Cards.Card card, boolean ok, LinearLayout body, View.OnClickListener onNext) {
        LinearLayout box = ui.row();
        box.setGravity(Gravity.TOP);
        box.setBackgroundColor(ok ? 0xff05080a : 0xff0a0505);
        View edge = new View(this);
        edge.setBackgroundColor(ok ? Ui.BLUE_BRIGHT : Ui.RED_BRIGHT);
        box.addView(edge, new LinearLayout.LayoutParams(ui.dp(2), -1));
        LinearLayout text = ui.column();
        text.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(14));
        TextView verdict = ui.text("", 12, ok ? Ui.BLUE_BRIGHT : Ui.RED_BRIGHT, true);
        verdict.setText(rem != null ? (remLines == null ? "" : remLines + " · ") + RemCards.GRADES[remGrade] + (ok ? "" : ": it'll come back soon")
                : Cards.isPhoto(card) ? (ok ? "got it" : "not yet: it'll come back soon")
                : ok ? "right" : android.text.TextUtils.concat("the answer: ", Markup.inline(card.answer())));
        text.addView(verdict);
        if (rem == null && !card.why().isEmpty()) {
            TextView why = ui.text("", 14, Ui.FG, false);
            why.setText(Markup.inline(card.why()));
            why.setLineSpacing(0, 1.35f);
            why.setPadding(0, ui.dp(8), 0, 0);
            text.addView(why);
        }
        long back = rem != null ? RemCards.dueIn(this, rem) : Cards.dueIn(this, card);
        if (back >= 0) {
            TextView when = ui.text("back in " + Ui.span(back), 11, Ui.FG_DIM, false);
            when.setPadding(0, ui.dp(10), 0, 0);
            text.addView(when);
        }
        String link = page == null && rem == null ? Cards.link(this, card) : null; // mid-check you've just read it
        if (link != null) {
            String note = link.substring(0, link.indexOf('#')), section = link.substring(link.indexOf('#') + 1);
            TextView read = ui.text("read: " + Notes.title(note) + " › " + section.toLowerCase(java.util.Locale.UK) + "  ›", 12, Ui.PURPLE_BRIGHT, false);
            read.setTextColor(Ui.pressText(Ui.PURPLE_BRIGHT));
            read.setPadding(0, ui.dp(12), 0, ui.dp(2));
            read.setOnClickListener(v -> startActivity(new Intent(this, ReaderActivity.class).putExtra("path", note).putExtra("at", section)));
            text.addView(read);
        }
        box.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = ui.dp(20);
        body.addView(box, bp);
        if (onNext != null) {
            nextBar.setOnClickListener(onNext);
            nextBar.setVisibility(View.VISIBLE);
        }
        box.setAlpha(0);
        box.animate().alpha(1).setDuration(200).start();
        // bring the explanation into view on small screens
        handler.post(() -> ((ScrollView) col.getParent()).smoothScrollTo(0, body.getBottom()));
    }

    /** The unlock: the glass flips blue, the gain scrambles in, the bank fills, then the app opens. */
    private void won() {
        boolean boost = "boost".equals(mode);
        int gained = boost ? Config.boostMinutes(this) : Config.allowance(this, pkg);
        String caption = (boost ? "boost" : Config.windowLabel() + " refresh") + (page != null ? " · reading" : "") + " · " + right + "/" + asked + " right";
        String open = app != null ? app : Config.SHORT.equals(pkg) ? null : pkg;
        FrameLayout root = getWindow().getDecorView().findViewById(android.R.id.content);
        Unlock u = Unlock.play(this, ui, root, Config.label(this, pkg), gained, caption, open);
        String id = pkg;
        java.util.concurrent.Executors.newSingleThreadExecutor().execute(() -> {
            int now = (int) Math.round(Math.max(0, Budget.left(this, id)) / 60_000.0);
            runOnUiThread(() -> u.setFrom(now - gained));
        });
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (asked > 0) Widgets.updateAll(this); // the learn widget swaps a card just answered here
        super.onDestroy();
    }
}
