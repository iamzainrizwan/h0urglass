package dev.zain.hourglass;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A small markdown reader: headings, paragraphs, lists, code blocks (side-scrolling), **bold**, `code`. */
public class ReaderActivity extends Activity {
    private Ui ui;
    private LinearLayout col;
    private long opened;
    private String path;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        col = ui.column();
        setContentView(ui.page(col));
        path = getIntent().getStringExtra("path");
        col.addView(ui.text(Notes.title(path), 12, Ui.FG_DIM, false));
        opened = System.currentTimeMillis();
        Executors.newSingleThreadExecutor().execute(() -> {
            String md = Notes.read(this, path);
            runOnUiThread(() -> { render(md); Ui.stagger(col, ui.dp(8), 12); });
        });
    }

    @Override
    protected void onDestroy() {
        long secs = (System.currentTimeMillis() - opened) / 1000;
        if (secs >= 20) History.add(this, "read", Notes.title(path) + " · " + Ui.mins(secs * 1000));
        super.onDestroy();
    }

    private void render(String md) {
        md = md.replaceFirst("(?s)\\A---\\n.*?\\n---\\n", ""); // frontmatter
        String[] lines = md.split("\n", -1);
        StringBuilder para = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i];
            if (l.startsWith("```")) {
                flush(para);
                StringBuilder code = new StringBuilder();
                for (i++; i < lines.length && !lines[i].startsWith("```"); i++) code.append(lines[i]).append('\n');
                code(code.toString().replaceAll("\\n$", ""));
            } else if (l.startsWith("|")) {
                flush(para);
                StringBuilder table = new StringBuilder();
                for (; i < lines.length && lines[i].startsWith("|"); i++) table.append(lines[i]).append('\n');
                i--;
                code(table.toString().replaceAll("\\n$", ""));
            } else if (l.matches("#{1,4} .*")) {
                flush(para);
                int level = l.indexOf(' ');
                TextView h = ui.text("", level == 1 ? 22 : level == 2 ? 17 : 15, level == 1 ? Ui.FG_BRIGHT : Ui.RED_BRIGHT, true);
                h.setText(inline(l.substring(level + 1)));
                h.setPadding(0, ui.dp(level == 1 ? 18 : 26), 0, ui.dp(10));
                h.setLineSpacing(0, 1.2f);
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
                r.addView(ui.text(marker, 14, Ui.RED_BRIGHT, false), new LinearLayout.LayoutParams(ui.dp(marker.length() > 1 ? 26 : 18), -2));
                TextView t = ui.text("", 14, Ui.FG, false);
                t.setText(inline(body));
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

    private void flush(StringBuilder para) {
        if (para.length() == 0) return;
        TextView t = ui.text("", 14, Ui.FG, false);
        t.setText(inline(para.toString()));
        t.setLineSpacing(0, 1.35f);
        t.setPadding(0, ui.dp(4), 0, ui.dp(8));
        t.setTextIsSelectable(true);
        col.addView(t);
        para.setLength(0);
    }

    private void code(String s) {
        TextView t = ui.text(s, 12, Ui.FG, false);
        t.setLineSpacing(0, 1.25f);
        t.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setBackgroundColor(Ui.SURFACE);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(t);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = ui.dp(6);
        p.bottomMargin = ui.dp(10);
        col.addView(hs, p);
    }

    private static final Pattern INLINE = Pattern.compile("\\*\\*(.+?)\\*\\*|`([^`]+)`|\\[\\[([^\\]|]+)(?:\\|([^\\]]+))?]]|\\[([^\\]]+)]\\([^)]*\\)");

    /** **bold** -> bold white, `code` -> blue, [[link]] and [text](url) -> their text. */
    private CharSequence inline(String s) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        Matcher m = INLINE.matcher(s);
        int last = 0;
        while (m.find()) {
            out.append(s, last, m.start());
            int start = out.length();
            if (m.group(1) != null) {
                out.append(m.group(1));
                out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(Ui.FG_BRIGHT), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(2) != null) {
                out.append(m.group(2));
                out.setSpan(new ForegroundColorSpan(Ui.BLUE_BRIGHT), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(3) != null) {
                out.append(m.group(4) != null ? m.group(4) : m.group(3).replace('-', ' '));
                out.setSpan(new ForegroundColorSpan(Ui.PURPLE_BRIGHT), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else {
                out.append(m.group(5));
                out.setSpan(new ForegroundColorSpan(Ui.PURPLE_BRIGHT), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            last = m.end();
        }
        out.append(s, last, s.length());
        return out;
    }
}
