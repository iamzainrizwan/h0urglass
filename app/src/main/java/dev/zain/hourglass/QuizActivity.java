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
 * Get QUIZ_CARDS trivia cards right (wrong ones don't count) to earn time on one app,
 * or, started without a package, endless practice from the learn screen. After every
 * answer the card's explanation shows and you tap next, so a guess still teaches something.
 */
public class QuizActivity extends Activity {
    private Ui ui;
    private LinearLayout col;
    private String pkg;
    private int right, asked, streak;
    private TextView scoreView;
    private LinearLayout segView;
    private boolean answered, justScored, refresh, steep;
    /** Page mode: questions made from this note after reading it (Config.PAGE_QUESTIONS right pays the window). */
    private String page;
    /** Practice only: limit cards to one topic (null = all). */
    private String topic;
    private TextView nextBar, idkView;
    /** Morning gate: 5 right opens the day, nothing to launch after. */
    private boolean morning;
    private PageQuiz pageQuiz;
    private int misses;
    /** Where this earning quiz's progress is saved (null for practice), and when that save lapses. */
    private String saveKey;
    private long saveUntil;

    /** Cards needed: 5 normally; TikTok's is 10, plus 2 per miss. */
    private int target() {
        if (page != null) return Config.PAGE_QUESTIONS;
        return steep ? Config.STEEP_CARDS + misses * Config.STEEP_MISS_COST : Config.QUIZ_CARDS;
    }
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        getWindow().setWindowAnimations(android.R.style.Animation_Toast);
        pkg = getIntent().getStringExtra("pkg");
        refresh = getIntent().getBooleanExtra("refresh", false);
        morning = getIntent().getBooleanExtra("morning", false);
        page = getIntent().getStringExtra("page");
        steep = page == null && pkg != null && Config.steep(this, pkg); // steep apps' quizzes are always the hard kind
        col = ui.column();
        // "next" lives in a bar pinned under the scroll, always in the same spot under your thumb
        ScrollView scroll = ui.page(col);
        nextBar = ui.button("next  ›", Ui.FG_MID);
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
        restore();
        if (page == null) { next(); return; }
        java.util.concurrent.Executors.newSingleThreadExecutor().execute(() -> {
            Notes.Doc d = Notes.read(this, page);
            PageQuiz q = new PageQuiz(d.text() == null ? "" : d.text()); // a pdf has no text to ask about: trivia instead
            runOnUiThread(() -> { pageQuiz = q.usable() ? q : null; next(); });
        });
    }

    private void next() {
        Cards.Card fromPage = pageQuiz != null ? pageQuiz.next() : null;
        Cards.Card card = fromPage != null ? fromPage : Cards.next(this, topic); // trivia if the page has too little to ask about
        nextBar.setVisibility(View.GONE);
        if (card == null) { empty(); return; }
        answered = false;
        asked++;
        col.removeAllViews();
        ((ScrollView) col.getParent()).scrollTo(0, 0);

        boolean practice = pkg == null && !morning;
        LinearLayout head = ui.row();
        String title = morning ? "good morning · " + Config.QUIZ_CARDS + " cards to start the day"
                : page != null ? "check · " + Notes.title(page)
                : practice ? "practice · " + Config.practiceToday(this)[0] + " cards today"
                : steep && refresh ? Usage.label(this, pkg) + "'s " + Config.windowLabel() + " refresh · misses add " + Config.STEEP_MISS_COST
                : steep ? Ui.mins(Config.STEEP_EXTRA_MS) + " more of " + Usage.label(this, pkg) + " · misses add " + Config.STEEP_MISS_COST
                : refresh ? "earn the " + Config.windowLabel() + " refresh"
                : "earn " + Ui.mins(Config.GRANT_MS) + " of " + Usage.label(this, pkg);
        head.addView(ui.text(title, 12, Ui.FG_DIM, false), new LinearLayout.LayoutParams(0, -2, 1));
        TextView score = ui.text(practice ? (streak > 0 ? streak + " in a row" : "") : right + " / " + target(),
                14, Ui.PURPLE_BRIGHT, true);
        head.addView(score);
        col.addView(head);
        scoreView = score;
        segView = practice ? null : segments();
        if (segView != null) col.addView(segView);

        LinearLayout body = ui.column();
        TextView topic = ui.text(card.topic(), 11, Ui.RED_BRIGHT, false);
        topic.setPadding(0, ui.dp(32), 0, ui.dp(10));
        body.addView(topic);
        if (Cards.isPhoto(card)) { photo(card, body); col.addView(body); Ui.stagger(body, ui.dp(10), 45); return; }
        TextView q = ui.text("", 19, Ui.FG_BRIGHT, false);
        q.setText(Markup.inline(card.question()));
        q.setLineSpacing(0, 1.3f);
        q.setPadding(0, 0, 0, ui.dp(20));
        body.addView(q);

        List<TextView> buttons = new ArrayList<>();
        for (String opt : card.options()) {
            TextView o = option(opt);
            o.setOnClickListener(v -> answer(card, (TextView) v, buttons, body));
            buttons.add(o);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = ui.dp(10);
            body.addView(o, p);
        }
        // honest "don't know": shows the answer, costs nothing but the card coming back soon
        TextView idk = ui.text("idk · show me", 12, Ui.FG_DIM, false);
        idkView = idk;
        idk.setGravity(android.view.Gravity.CENTER);
        idk.setPadding(0, ui.dp(16), 0, ui.dp(4));
        idk.setOnClickListener(v -> { answer(card, null, buttons, body); v.setVisibility(View.GONE); });
        body.addView(idk, new LinearLayout.LayoutParams(-1, -2));
        col.addView(body);

        Ui.stagger(body, ui.dp(10), 45);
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

    /** One bar per card needed; the one just earned fills in. */
    private LinearLayout segments() {
        LinearLayout dots = ui.row();
        dots.setPadding(0, ui.dp(12), 0, 0);
        for (int i = 0; i < target(); i++) {
            FrameLayout track = new FrameLayout(this);
            track.setBackgroundColor(Ui.SELECTION);
            View fill = new View(this);
            fill.setBackgroundColor(Ui.PURPLE_BRIGHT);
            fill.setPivotX(0);
            boolean earned = i < right, fresh = justScored && i == right - 1;
            fill.setScaleX(earned && !fresh ? 1 : 0);
            if (fresh) fill.animate().scaleX(1).setDuration(450).setInterpolator(new DecelerateInterpolator(2)).start();
            track.addView(fill, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ui.dp(4), 1);
            if (i > 0) p.leftMargin = ui.dp(4);
            dots.addView(track, p);
        }
        return dots;
    }

    private TextView option(String s) {
        TextView o = ui.text("", 14, Ui.FG, false);
        o.setText(Markup.inline(s));
        o.setTag(s);
        box(o, 1, Ui.GREY0);
        o.setLineSpacing(0, 1.25f);
        o.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
        return o;
    }

    private void box(TextView o, int strokeDp, int stroke) {
        GradientDrawable box = new GradientDrawable();
        box.setStroke(ui.dp(strokeDp), stroke);
        box.setColor(Ui.SURFACE);
        o.setBackground(box);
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
            if (t.equals(card.answer())) { box(b, 2, Ui.BLUE_BRIGHT); b.setTextColor(Ui.FG_BRIGHT); }
            else if (t.equals(picked)) { box(b, 2, Ui.RED_BRIGHT); b.setTextColor(Ui.RED_BRIGHT); }
            else b.animate().alpha(.35f).setDuration(200).start();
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
            Ui.shake(chosen, ui.dp(8));
            misses++; // a guess that missed; idk never costs a steep quiz extra cards
        }
        justScored = ok;
        Cards.record(this, card, ok);
        if (pkg == null && !morning && !idk) {
            streak = ok ? streak + 1 : 0;
            Config.countPractice(this, ok);
        }
        // the score and bar move as soon as the answer lands, not on the next card
        if (scoreView != null) scoreView.setText(segView == null ? (streak > 0 ? streak + " in a row" : "") : right + " / " + target());
        if (segView != null) {
            int at = col.indexOfChild(segView);
            if (at >= 0) { col.removeViewAt(at); segView = segments(); col.addView(segView, at); }
        }
        if (ok && scoreView != null) {
            scoreView.setScaleX(1.4f);
            scoreView.setScaleY(1.4f);
            scoreView.animate().scaleX(1).scaleY(1).setDuration(350).setInterpolator(new OvershootInterpolator(2)).start();
        }
        justScored = false;
        if ((pkg != null || morning) && right >= target()) {
            clearSave();
            if (morning) {
                Config.morningDone(this, right + "/" + asked + " cards");
            } else if (page != null) {
                Config.payWindow(this, pkg, "read " + Ui.mins(Config.readThisWindow(this, pkg)) + " + " + right + "/" + asked + " on " + Notes.title(page));
            } else if (refresh) {
                Config.payWindow(this, pkg, right + "/" + asked + " cards");
            } else if (steep) {
                Config.buyExtra(this, pkg);
                Config.grant(this, pkg, Config.STEEP_EXTRA_MS);
                History.add(this, "quiz", Usage.label(this, pkg) + " · " + right + "/" + asked + " right, +" + Ui.mins(Config.STEEP_EXTRA_MS));
            } else {
                Config.countQuiz(this, pkg);
                Config.grant(this, pkg);
                History.add(this, "quiz", Usage.label(this, pkg) + " · " + right + "/" + asked + " right, +" + Ui.mins(Config.GRANT_MS));
            }
            explain(card, ok, body, null);
            handler.postDelayed(this::won, 2200);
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
        if (pkg == null && !morning) return; // practice has nothing to earn
        String mode = morning ? "morning" : page != null ? "page:" + page : refresh ? "refresh" : steep ? "extra" : "grant";
        saveKey = (pkg == null ? "-" : pkg) + "|" + mode;
        long now = System.currentTimeMillis();
        String[] v = saves().getString(saveKey, "").split(",");
        if (v.length == 4) {
            try {
                long until = Long.parseLong(v[3]);
                if (now < until) {
                    right = Integer.parseInt(v[0]);
                    misses = Integer.parseInt(v[1]);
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
        box.setBackgroundColor(Ui.SURFACE);
        View edge = new View(this);
        edge.setBackgroundColor(ok ? Ui.BLUE_BRIGHT : Ui.RED_BRIGHT);
        box.addView(edge, new LinearLayout.LayoutParams(ui.dp(2), -1));
        LinearLayout text = ui.column();
        text.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(14));
        TextView verdict = ui.text("", 12, ok ? Ui.BLUE_BRIGHT : Ui.RED_BRIGHT, true);
        verdict.setText(Cards.isPhoto(card) ? (ok ? "got it" : "not yet: it'll come back soon")
                : ok ? "right" : android.text.TextUtils.concat("the answer: ", Markup.inline(card.answer())));
        text.addView(verdict);
        if (!card.why().isEmpty()) {
            TextView why = ui.text("", 14, Ui.FG, false);
            why.setText(Markup.inline(card.why()));
            why.setLineSpacing(0, 1.35f);
            why.setPadding(0, ui.dp(8), 0, 0);
            text.addView(why);
        }
        long back = Cards.dueIn(this, card);
        if (back >= 0) {
            TextView when = ui.text("back in " + Ui.span(back), 11, Ui.FG_DIM, false);
            when.setPadding(0, ui.dp(10), 0, 0);
            text.addView(when);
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

    /** Full-screen "+30m", then the app opens. */
    private void won() {
        col.removeAllViews();
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView icon = ui.text(Ui.HOURGLASS_START, 48, Ui.PURPLE_BRIGHT, false);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-2, -2);
        ip.topMargin = ui.dp(160);
        col.addView(icon, ip);
        TextView plus = ui.text(morning ? "up" : refresh || page != null ? Config.windowLabel() : "+" + Ui.mins(steep ? Config.STEEP_EXTRA_MS : Config.GRANT_MS), 56, Ui.FG_BRIGHT, true);
        plus.setPadding(0, ui.dp(24), 0, ui.dp(8));
        col.addView(plus);
        col.addView(ui.text((morning ? "morning gate open" : refresh || page != null ? "refresh earned" : Usage.label(this, pkg) + " unlocked") + " · " + right + "/" + asked + " right", 12, Ui.FG_MID, false));
        Ui.flip(icon, 0);
        handler.postDelayed(() -> {
            if (morning || pkg == null) { finish(); return; }
            if (!refresh && page == null) GateService.pill(Ui.UNLOCK, Usage.label(this, pkg) + " · +" + Ui.mins(steep ? Config.STEEP_EXTRA_MS : Config.GRANT_MS), Ui.BLUE_BRIGHT);
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
        }, 1300);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
