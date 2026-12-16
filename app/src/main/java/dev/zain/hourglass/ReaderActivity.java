package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;

/**
 * A small markdown reader: headings, paragraphs, lists, code blocks (side-scrolling), plus
 * Markup inline. A fixed bar on top holds the reading timer (one purple segment per minute,
 * like the quiz) and a contents jump list. Every minute goes into this window's pot, so it
 * survives rotating, leaving and switching notes; a full pot unlocks a short check on this page,
 * and passing that, not the minutes alone, earns a refresh (for the app it was opened from, or
 * one you choose).
 */
public class ReaderActivity extends Activity {
    private static final int SEGMENTS = (int) (Config.READ_TO_EARN_MS / 60_000);

    private Ui ui;
    private LinearLayout col;
    private ScrollView scroll;
    private String path, pkg;
    /** Apps whose refresh reading can earn in this window (worked out again when it changes). */
    private List<String> earns = new ArrayList<>();
    private String earnsIn;
    /** When this stretch on screen began, and this note's time before it. */
    private long resumedAt, readMs;
    /** The note is laid out and scrolled to its place: from here on, where it's scrolled is worth saving. */
    private boolean placed;
    private TextView timerLabel, timerCount, check;
    private final View[] fills = new View[SEGMENTS];
    private final List<TextView> headings = new ArrayList<>();
    /** ## sections that have come on screen (reading checks on linked cards ask about these). */
    private final java.util.Set<String> seen = new java.util.HashSet<>();
    /** A section to open at (from a card's "read" link) instead of where you left off. */
    private String at;
    private final Handler tick = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            updateTimer();
            tick.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        path = getIntent().getStringExtra("path");
        at = getIntent().getStringExtra("at");
        pkg = getIntent().getStringExtra("pkg");
        if (b != null) { // rotated: same read, and back to your place rather than the linked section
            readMs = b.getLong("readMs");
            if (b.getBoolean("placed")) at = null;
        }
        Config.setReadPath(this, path);

        col = ui.column();
        scroll = ui.page(col);
        LinearLayout root = ui.column();
        root.setBackgroundColor(Ui.BG);
        root.addView(topBar());
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        // the bar stays put while the note scrolls, so the root takes the system-bar insets
        scroll.setOnApplyWindowInsetsListener(null);
        scroll.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), ui.dp(32));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            int[] bars = Ui.bars(in, false);
            v.setPadding(bars[0], bars[1], bars[2], 0);
            scroll.setPadding(ui.dp(20), ui.dp(4), ui.dp(20), ui.dp(32) + bars[3]);
            return Ui.consumed(in);
        });
        setContentView(root);

        scale = Config.readerScale(this);
        Executors.newSingleThreadExecutor().execute(() -> {
            Notes.Doc doc = Notes.read(this, path);
            runOnUiThread(() -> {
                if ("pdf".equals(doc.kind())) { pdf(doc.file()); return; }
                this.md = doc.text();
                draw();
                Ui.stagger(col, ui.dp(8), 12);
                TextView target = heading(at);
                if (target != null) {
                    scroll.post(() -> { scroll.scrollTo(0, Math.max(0, target.getTop() - ui.dp(8))); placed = true; });
                } else {
                    // reopen where you left off
                    float pos = Config.readerPos(this, path);
                    scroll.post(() -> { scroll.scrollTo(0, (int) (pos * col.getHeight())); placed = true; });
                }
            });
        });
    }

    private LinearLayout topBar() {
        LinearLayout bar = ui.column();
        bar.setPadding(ui.dp(20), ui.dp(14), ui.dp(20), ui.dp(12));
        bar.setBackgroundColor(Ui.BG);
        LinearLayout head = ui.row();
        timerLabel = ui.text("", 12, Ui.FG_DIM, false);
        timerLabel.setSingleLine(true);
        timerLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(timerLabel, new LinearLayout.LayoutParams(0, -2, 1));
        timerCount = ui.text("", 14, Ui.PURPLE_BRIGHT, true);
        timerCount.setPadding(ui.dp(10), 0, 0, 0);
        head.addView(timerCount);
        bar.addView(head);

        LinearLayout segs = ui.row();
        segs.setPadding(0, ui.dp(12), 0, 0);
        for (int i = 0; i < SEGMENTS; i++) {
            FrameLayout track = new FrameLayout(this);
            track.setBackgroundColor(Ui.SELECTION);
            View fill = new View(this);
            fill.setBackgroundColor(Ui.PURPLE_BRIGHT);
            fill.setPivotX(0);
            fill.setScaleX(0);
            track.addView(fill, new FrameLayout.LayoutParams(-1, -1));
            fills[i] = fill;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ui.dp(4), 1);
            if (i > 0) p.leftMargin = ui.dp(4);
            segs.addView(track, p);
        }
        bar.addView(segs);

        LinearLayout actions = ui.row();
        actions.setPadding(0, ui.dp(10), 0, 0);
        TextView toc = ui.text("≡ contents", 12, Ui.FG_MID, false);
        toc.setPadding(0, ui.dp(4), ui.dp(16), ui.dp(4));
        toc.setOnClickListener(v -> contents());
        actions.addView(toc, new LinearLayout.LayoutParams(0, -2, 1));
        TextView top = ui.text("↑ top", 12, Ui.FG_MID, false);
        top.setPadding(ui.dp(16), ui.dp(4), 0, ui.dp(4));
        top.setOnClickListener(v -> scroll.smoothScrollTo(0, 0));
        for (String[] a : new String[][]{{"A−", "-0.1"}, {"A+", "0.1"}}) {
            TextView b = ui.text(a[0], 12, Ui.FG_MID, false);
            b.setPadding(ui.dp(16), ui.dp(4), 0, ui.dp(4));
            float by = Float.parseFloat(a[1]);
            b.setOnClickListener(v -> resize(by));
            actions.addView(b);
        }
        actions.addView(top);
        bar.addView(actions);

        check = ui.button("", Ui.PURPLE_BRIGHT);
        check.setVisibility(View.GONE);
        check.setOnClickListener(v -> {
            if (pkg != null) { check(pkg); return; }
            if (earns.size() == 1) { check(earns.get(0)); return; }
            List<String> ids = earns;
            String[] names = new String[ids.size()];
            for (int i = 0; i < names.length; i++) names[i] = Config.label(this, ids.get(i)) + " · +" + Config.allowance(this, ids.get(i)) + "m";
            ui.menu("refresh which app?", names, -1, i -> check(ids.get(i)));
        });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = ui.dp(10);
        bar.addView(check, cp);
        return bar;
    }

    private void check(String id) {
        startActivity(new Intent(this, QuizActivity.class).putExtra("pkg", id).putExtra("page", path));
    }

    private void contents() {
        if (!pages.isEmpty()) {
            String[] items = new String[pages.size()];
            for (int i = 0; i < items.length; i++) items[i] = "page " + (i + 1);
            ui.menu("pages", items, -1, i -> scroll.smoothScrollTo(0, pages.get(i).getTop()));
            return;
        }
        if (headings.isEmpty()) return;
        String[] items = new String[headings.size()];
        for (int i = 0; i < items.length; i++) {
            TextView h = headings.get(i);
            int level = (Integer) h.getTag();
            items[i] = "  ".repeat(Math.max(0, level - 2)) + h.getText();
        }
        ui.menu("contents", items, -1, i -> scroll.smoothScrollTo(0, Math.max(0, headings.get(i).getTop() - ui.dp(8))));
    }

    private TextView heading(String text) {
        if (text == null) return null;
        for (TextView h : headings) if (h.getText().toString().equalsIgnoreCase(text)) return h;
        return null;
    }

    /** Notes every ## heading that has reached the screen. */
    private void markSeen() {
        int bottom = scroll.getScrollY() + scroll.getHeight();
        for (TextView h : headings) if ((Integer) h.getTag() == 2 && h.getTop() < bottom && h.getHeight() > 0) seen.add(h.getText().toString());
    }

    private void updateTimer() {
        markSeen();
        long now = System.currentTimeMillis();
        if (!Config.windowKey().equals(earnsIn)) {
            earnsIn = Config.windowKey();
            earns = new ArrayList<>();
            for (String id : Bank.ids(this)) if (Config.readEarns(this, id)) earns.add(id);
            if (pkg != null && !earns.contains(pkg)) pkg = null; // earned: the rest of the read goes towards another
        }
        long total = Config.readThisWindow(this) + (now - resumedAt);
        boolean toEarn = !earns.isEmpty();
        timerLabel.setText(pkg != null ? "reading for " + Config.label(this, pkg) + "'s " + Config.windowLabel() + " refresh"
                : toEarn ? "reading for a " + Config.windowLabel() + " refresh" : "reading this window");
        timerCount.setText(toEarn ? clock(Math.min(total, Config.READ_TO_EARN_MS)) + " / " + clock(Config.READ_TO_EARN_MS) : clock(total));
        boolean done = toEarn && total >= Config.READ_TO_EARN_MS;
        if (!done) {
            check.setVisibility(View.GONE);
        } else if (check.getVisibility() != View.VISIBLE) {
            bank(now);
            Config.addReadSections(this, path, seen);
            check.setText("check · " + Config.PAGE_QUESTIONS + " questions on this page  ›");
            check.setVisibility(View.VISIBLE);
            check.setAlpha(0);
            check.animate().alpha(1).setDuration(250).start();
        }
        float minutes = total / 60_000f;
        for (int i = 0; i < SEGMENTS; i++) fills[i].setScaleX(Math.max(0, Math.min(1, minutes - i)));
    }

    static String clock(long ms) {
        long s = ms / 1000;
        return (s / 60) + ":" + String.format(Locale.UK, "%02d", s % 60);
    }

    /** Moves on-screen time since resume into this note's total and the window's pot. */
    private void bank(long now) {
        long ms = now - resumedAt;
        resumedAt = now;
        readMs += ms;
        Config.addRead(this, ms);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumedAt = System.currentTimeMillis();
        earnsIn = null; // a check may have just been passed
        tick.post(ticker);
    }

    /** Only time with the note on screen counts, towards both the history and the window. */
    @Override
    protected void onPause() {
        if (placed && col.getHeight() > 0) Config.setReaderPos(this, path, (float) scroll.getScrollY() / col.getHeight());
        tick.removeCallbacks(ticker);
        markSeen();
        Config.addReadSections(this, path, seen);
        bank(System.currentTimeMillis());
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putLong("readMs", readMs);
        b.putBoolean("placed", placed);
    }

    @Override
    protected void onDestroy() {
        if (readMs >= 20_000 && !isChangingConfigurations()) History.add(this, "read", Notes.title(path) + " · " + Ui.mins(readMs));
        super.onDestroy();
    }

    private String md;
    private float scale = 1f;

    /** sp scaled by the reader's text size. */
    private float sz(float sp) {
        return sp * scale;
    }

    // ── pdf: pages rendered only while near the screen (a long pdf would run out of memory otherwise)

    private final List<android.widget.ImageView> pages = new ArrayList<>();
    private android.graphics.pdf.PdfRenderer renderer;
    private boolean invert = true;

    private void pdf(java.io.File file) {
        col.removeAllViews();
        col.addView(ui.text(Notes.title(path), 12, Ui.FG_DIM, false));
        TextView flip = ui.text("◐ invert colours", 11, Ui.FG_MID, false);
        flip.setPadding(0, ui.dp(8), 0, ui.dp(8));
        flip.setOnClickListener(v -> { invert = !invert; for (var p : pages) p.setColorFilter(invert ? INVERT : null); });
        col.addView(flip);
        try {
            renderer = new android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY));
            int width = getResources().getDisplayMetrics().widthPixels - ui.dp(40);
            for (int i = 0; i < renderer.getPageCount(); i++) {
                android.graphics.pdf.PdfRenderer.Page pg = renderer.openPage(i);
                int h = (int) ((long) width * pg.getHeight() / Math.max(1, pg.getWidth()));
                pg.close();
                android.widget.ImageView iv = new android.widget.ImageView(this);
                iv.setColorFilter(invert ? INVERT : null);
                iv.setBackgroundColor(Ui.SURFACE);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, h);
                lp.bottomMargin = ui.dp(10);
                col.addView(iv, lp);
                pages.add(iv);
            }
            scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> showPages());
            scroll.post(() -> {
                float at = Config.readerPos(this, path);
                if (at > 0) scroll.scrollTo(0, (int) (at * col.getHeight()));
                placed = true;
                showPages();
            });
        } catch (Exception e) {
            Crash.note("pdf", e);
            col.addView(ui.text("couldn't open this pdf", 13, Ui.RED_BRIGHT, false));
        }
    }

    private static final android.graphics.ColorMatrixColorFilter INVERT = new android.graphics.ColorMatrixColorFilter(new float[]{
            -1, 0, 0, 0, 255, 0, -1, 0, 0, 255, 0, 0, -1, 0, 255, 0, 0, 0, 1, 0});

    /** Renders pages within a screen of the viewport and frees the rest. */
    private void showPages() {
        if (renderer == null) return;
        int top = scroll.getScrollY() - scroll.getHeight(), bottom = scroll.getScrollY() + 2 * scroll.getHeight();
        for (int i = 0; i < pages.size(); i++) {
            android.widget.ImageView iv = pages.get(i);
            boolean near = iv.getBottom() > top && iv.getTop() < bottom;
            boolean has = iv.getDrawable() != null;
            if (near && !has) {
                try {
                    android.graphics.pdf.PdfRenderer.Page pg = renderer.openPage(i);
                    android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(iv.getLayoutParams().width, iv.getLayoutParams().height, android.graphics.Bitmap.Config.ARGB_8888);
                    b.eraseColor(0xffffffff);
                    pg.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    pg.close();
                    iv.setImageBitmap(b);
                } catch (Exception e) {
                    Crash.note("pdf page", e);
                }
            } else if (!near && has) {
                iv.setImageDrawable(null);
            }
        }
    }

    private void draw() {
        headings.clear();
        col.removeAllViews();
        col.addView(ui.text(Notes.title(path), 12, Ui.FG_DIM, false));
        if (md != null) render(md);
    }

    /** A− / A+: re-lay the note at the new size, keeping your place. */
    private void resize(float by) {
        float next = Math.max(0.8f, Math.min(1.6f, scale + by));
        if (next == scale || md == null || !pages.isEmpty()) return;
        float at = col.getHeight() == 0 ? 0 : (float) scroll.getScrollY() / col.getHeight();
        scale = next;
        Config.setReaderScale(this, scale);
        draw();
        scroll.post(() -> scroll.scrollTo(0, (int) (at * col.getHeight())));
    }

    private void render(String md) {
        md = md.replaceFirst("(?s)\\A---\\n.*?\\n---\\n", ""); // frontmatter
        String[] lines = md.split("\n", -1);
        StringBuilder para = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i];
            java.util.regex.Matcher img = IMAGE.matcher(l.trim());
            if (img.matches()) {
                flush(para);
                image(img.group(2), img.group(1));
            } else if (l.startsWith("```")) {
                flush(para);
                String lang = l.substring(3).trim();
                StringBuilder code = new StringBuilder();
                for (i++; i < lines.length && !lines[i].startsWith("```"); i++) code.append(lines[i]).append('\n');
                code(code.toString().replaceAll("\\n$", ""), lang);
            } else if (l.startsWith("|")) {
                flush(para);
                List<String> rows = new ArrayList<>();
                for (; i < lines.length && lines[i].startsWith("|"); i++) rows.add(lines[i]);
                i--;
                table(rows);
            } else if (l.matches("#{1,4} .*")) {
                flush(para);
                int level = l.indexOf(' ');
                TextView h = ui.text("", sz(level == 1 ? 22 : level == 2 ? 17 : 15), level == 1 ? Ui.FG_BRIGHT : Ui.RED_BRIGHT, true);
                h.setText(Markup.inline(l.substring(level + 1)));
                h.setPadding(0, ui.dp(level == 1 ? 18 : 26), 0, ui.dp(10));
                h.setLineSpacing(0, 1.2f);
                h.setTag(level);
                if (level >= 2) headings.add(h);
                col.addView(h);
            } else if (l.matches("\\s*([-*]|\\d+\\.) .*")) {
                flush(para);
                String indent = l.replaceAll("^(\\s*).*", "$1");
                String body = l.trim();
                String marker = body.matches("\\d+\\..*") ? body.substring(0, body.indexOf(' ')) : "•";
                body = body.substring(body.indexOf(' ') + 1);
                // fold wrapped continuation lines into the item
                while (i + 1 < lines.length && lines[i + 1].matches("\\s{2,}\\S.*") && !lines[i + 1].trim().matches("([-*]|\\d+\\.) .*")) {
                    body += " " + lines[++i].trim();
                }
                LinearLayout r = ui.row();
                r.setGravity(android.view.Gravity.TOP);
                r.setPadding(ui.dp(4 + indent.length() * 6), ui.dp(3), 0, ui.dp(3));
                r.addView(ui.text(marker, sz(14), Ui.RED_BRIGHT, false), new LinearLayout.LayoutParams(ui.dp(marker.length() > 1 ? 26 : 18), -2));
                TextView t = ui.text("", sz(14), Ui.FG, false);
                t.setText(Markup.inline(body));
                t.setLineSpacing(0, 1.3f);
                r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                col.addView(r);
            } else if (l.isBlank()) {
                flush(para);
            } else {
                if (para.length() > 0) para.append(' ');
                para.append(l.trim());
            }
        }
        flush(para);
    }

    /** ![caption](src) on its own line. Brackets escaped: android's icu regex is strict. */
    private static final java.util.regex.Pattern IMAGE = java.util.regex.Pattern.compile("!\\[([^\\]]*)\\]\\(([^\\)\\s]+)\\)");

    /** A picture the width of the text, its caption under it; tap for a full-screen view to zoom. */
    private void image(String src, String caption) {
        android.graphics.Bitmap bmp = Notes.image(this, path, src);
        if (bmp == null) {
            if (!caption.isEmpty()) col.addView(ui.text("[picture: " + caption + "]", sz(12), Ui.FG_DIM, false));
            return;
        }
        android.widget.ImageView iv = new android.widget.ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        iv.setOnClickListener(v -> zoom(bmp));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = ui.dp(10);
        col.addView(iv, p);
        TextView cap = ui.text(caption, sz(11), Ui.FG_DIM, false);
        cap.setPadding(0, ui.dp(6), 0, ui.dp(14));
        cap.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        if (!caption.isEmpty()) col.addView(cap, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Full screen, pinch to zoom and drag to pan; tap or back closes it (a tap still goes through performClick). */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void zoom(android.graphics.Bitmap bmp) {
        android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        android.widget.ImageView iv = new android.widget.ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setBackgroundColor(Ui.BG);
        iv.setScaleType(android.widget.ImageView.ScaleType.MATRIX);
        android.graphics.Matrix m = new android.graphics.Matrix();
        float[] last = new float[2];
        boolean[] moved = {false};
        android.view.ScaleGestureDetector pinch = new android.view.ScaleGestureDetector(this, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(android.view.ScaleGestureDetector g) {
                m.postScale(g.getScaleFactor(), g.getScaleFactor(), g.getFocusX(), g.getFocusY());
                iv.setImageMatrix(m);
                moved[0] = true;
                return true;
            }
        });
        iv.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l == or - ol && b - t == ob - ot) return;
            float s = Math.min((float) (r - l) / bmp.getWidth(), (float) (b - t) / bmp.getHeight());
            m.setScale(s, s);
            m.postTranslate((r - l - bmp.getWidth() * s) / 2, (b - t - bmp.getHeight() * s) / 2);
            iv.setImageMatrix(m);
        });
        iv.setOnClickListener(v -> d.dismiss());
        iv.setOnTouchListener((v, e) -> {
            pinch.onTouchEvent(e);
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN -> { last[0] = e.getX(); last[1] = e.getY(); moved[0] = false; }
                case android.view.MotionEvent.ACTION_MOVE -> {
                    if (e.getPointerCount() == 1 && !pinch.isInProgress()) {
                        float dx = e.getX() - last[0], dy = e.getY() - last[1];
                        if (Math.abs(dx) + Math.abs(dy) > ui.dp(2)) moved[0] = true;
                        m.postTranslate(dx, dy);
                        iv.setImageMatrix(m);
                    }
                    last[0] = e.getX();
                    last[1] = e.getY();
                }
                case android.view.MotionEvent.ACTION_POINTER_UP -> { // carry on panning from the finger that's left
                    int keep = e.getActionIndex() == 0 ? 1 : 0;
                    last[0] = e.getX(keep);
                    last[1] = e.getY(keep);
                }
                case android.view.MotionEvent.ACTION_UP -> { if (!moved[0]) v.performClick(); }
                default -> {}
            }
            return true;
        });
        d.setContentView(iv);
        d.show();
    }

    private void flush(StringBuilder para) {
        if (para.length() == 0) return;
        TextView t = ui.text("", sz(14), Ui.FG, false);
        t.setText(Markup.inline(para.toString()));
        t.setLineSpacing(0, 1.35f);
        t.setPadding(0, ui.dp(4), 0, ui.dp(8));
        t.setTextIsSelectable(true);
        col.addView(t);
        para.setLength(0);
    }

    /**
     * A markdown table as a real grid: bold header row over a rule, striped rows, cells wrap
     * at a max width and the whole table scrolls sideways when it's wider than the screen.
     */
    private void table(List<String> rows) {
        TableLayout grid = new TableLayout(this);
        int r = 0;
        for (String raw : rows) {
            String line = raw.trim();
            if (line.startsWith("|")) line = line.substring(1);
            if (line.endsWith("|")) line = line.substring(0, line.length() - 1);
            String[] cells = line.split("(?<!\\\\)\\|", -1);
            boolean separator = true;
            for (String c : cells) if (!c.trim().matches(":?-+:?")) { separator = false; break; }
            if (separator) continue; // the |---|---| line
            boolean header = r == 0;
            TableRow row = new TableRow(this);
            row.setBackgroundColor(header ? Ui.SELECTION : (r % 2 == 0 ? Ui.SURFACE : Ui.BG));
            for (String c : cells) {
                TextView cell = ui.text("", 12, header ? Ui.FG_BRIGHT : Ui.FG, header);
                cell.setText(Markup.inline(c.trim().replace("\\|", "|")));
                cell.setMaxWidth(ui.dp(220));
                cell.setLineSpacing(0, 1.25f);
                cell.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
                row.addView(cell);
            }
            grid.addView(row);
            if (header) {
                View rule = new View(this);
                rule.setBackgroundColor(Ui.RED);
                grid.addView(rule, new TableLayout.LayoutParams(-1, ui.dp(1)));
            }
            r++;
        }
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(grid);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = ui.dp(6);
        p.bottomMargin = ui.dp(12);
        col.addView(hs, p);
    }

    /** A code block: red edge, language tag, syntax colours, side-scroll. */
    private void code(String s, String lang) {
        LinearLayout block = ui.row();
        block.setGravity(android.view.Gravity.TOP);
        block.setBackgroundColor(Ui.SURFACE);
        View edge = new View(this);
        edge.setBackgroundColor(lang == null ? Ui.GREY0 : Ui.RED);
        block.addView(edge, new LinearLayout.LayoutParams(ui.dp(2), -1));

        LinearLayout inner = ui.column();
        if (lang != null && !lang.isEmpty()) {
            TextView tag = ui.text(lang.toLowerCase(Locale.UK), 10, Ui.FG_DIM, false);
            tag.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), 0);
            inner.addView(tag);
        }
        TextView t = ui.text("", sz(12), Ui.FG, false);
        t.setText(lang == null ? s : Highlight.code(s, lang));
        t.setLineSpacing(0, 1.3f);
        t.setPadding(ui.dp(12), ui.dp(lang != null && !lang.isEmpty() ? 6 : 12), ui.dp(16), ui.dp(12));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(t);
        inner.addView(hs);
        block.addView(inner, new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = ui.dp(6);
        p.bottomMargin = ui.dp(12);
        col.addView(block, p);
    }
}
