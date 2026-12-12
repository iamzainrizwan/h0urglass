package dev.zain.hourglass;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.ReplacementSpan;
import android.text.style.StyleSpan;
import android.text.style.SubscriptSpan;
import android.text.style.SuperscriptSpan;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Inline formatting shared by the quiz and the reader:
 * `code` as a boxed chip, n^2 / n^(h+1) as superscripts, $latex$ (the common commands),
 * **bold**, and [[wikilinks]] / [text](url) as their text.
 */
final class Markup {
    /**
     * Patterns live in holder classes so one that fails to compile fails inside inline()'s
     * try, not at class load. Every bracket and brace is escaped: Android's ICU regex is
     * stricter than the JDK's.
     */
    private static final class P {
        static final Pattern INLINE = Pattern.compile(
                "`([^`]+)`"                                              // 1 code
                        + "|\\$([^\\$]+)\\$"                             // 2 latex
                        + "|\\*\\*(.+?)\\*\\*"                           // 3 bold
                        + "|\\[\\[([^\\]\\|]+)(?:\\|([^\\]]+))?\\]\\]"   // 4,5 wikilink
                        + "|\\[([^\\]]+)\\]\\([^\\)]*\\)"                // 6 link
                        + "|\\^(\\([^\\)]*\\)|[A-Za-z0-9]+)");           // 7 exponent
    }

    /** Widget-safe: the code chip can't cross into another process, so code becomes blue text. */
    static CharSequence forWidget(String s) {
        CharSequence cs = inline(s);
        if (!(cs instanceof SpannableStringBuilder b)) return cs;
        for (Chip chip : b.getSpans(0, b.length(), Chip.class)) {
            int st = b.getSpanStart(chip), en = b.getSpanEnd(chip);
            b.removeSpan(chip);
            b.setSpan(new ForegroundColorSpan(Ui.BLUE_BRIGHT), st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return b;
    }

    /** Code longer than this wraps as shaded text instead of an unbreakable chip. */
    private static final int CHIP_MAX = 18;

        /** Never throws: anything unexpected falls back to the plain text (and is noted). */
    static CharSequence inline(String s) {
        try {
            return format(s);
        } catch (Throwable e) {
            Crash.note("markup", e);
            return s;
        }
    }

    private static CharSequence format(String s) {
        s = s.replace("\\$", "\u0000"); // escaped \$ is money, not maths
        SpannableStringBuilder out = new SpannableStringBuilder();
        Matcher m = P.INLINE.matcher(s);
        int last = 0;
        while (m.find()) {
            out.append(s, last, m.start());
            int start = out.length();
            if (m.group(1) != null) {
                out.append(m.group(1));
                if (m.group(1).length() <= CHIP_MAX) {
                    out.setSpan(new Chip(), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else {
                    // a chip can't break across lines, so long code (a whole loop) gets a shaded
                    // background that wraps like text instead of being clipped at the screen edge
                    out.setSpan(new android.text.style.BackgroundColorSpan(Ui.SELECTION), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new ForegroundColorSpan(Ui.BLUE_BRIGHT), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            } else if (m.group(2) != null) {
                out.append(latex(m.group(2)));
                tint(out, start, Ui.PURPLE_BRIGHT);
            } else if (m.group(3) != null) {
                out.append(format(m.group(3))); // **O(n^2)**: exponents and code inside bold still render
                out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                tint(out, start, Ui.FG_BRIGHT);
            } else if (m.group(4) != null) {
                out.append(m.group(5) != null ? m.group(5) : m.group(4).replace('-', ' '));
                tint(out, start, Ui.PURPLE_BRIGHT);
            } else if (m.group(6) != null) {
                out.append(m.group(6));
                tint(out, start, Ui.PURPLE_BRIGHT);
            } else {
                String e = m.group(7);
                if (e.startsWith("(")) e = e.substring(1, e.length() - 1);
                out.append(e);
                sup(out, start);
            }
            last = m.end();
        }
        out.append(s, last, s.length());
        for (int i = 0; i < out.length(); i++) if (out.charAt(i) == '\u0000') out.replace(i, i + 1, "$");
        return out;
    }

    private static final Map<String, String> SYMBOLS = Map.ofEntries(
            Map.entry("\\le", "≤"), Map.entry("\\leq", "≤"), Map.entry("\\ge", "≥"), Map.entry("\\geq", "≥"),
            Map.entry("\\ne", "≠"), Map.entry("\\neq", "≠"), Map.entry("\\times", "×"), Map.entry("\\cdot", "·"),
            Map.entry("\\to", "→"), Map.entry("\\rightarrow", "→"), Map.entry("\\in", "∈"), Map.entry("\\infty", "∞"),
            Map.entry("\\sum", "Σ"), Map.entry("\\log", "log"), Map.entry("\\ln", "ln"), Map.entry("\\approx", "≈"),
            Map.entry("\\pm", "±"), Map.entry("\\lfloor", "⌊"), Map.entry("\\rfloor", "⌋"), Map.entry("\\lceil", "⌈"),
            Map.entry("\\rceil", "⌉"), Map.entry("\\ldots", "…"), Map.entry("\\dots", "…"), Map.entry("\\alpha", "α"),
            Map.entry("\\theta", "θ"), Map.entry("\\Theta", "Θ"), Map.entry("\\Omega", "Ω"), Map.entry("\\mod", "mod"),
            Map.entry("\\{", "{"), Map.entry("\\}", "}"), Map.entry("\\,", " "), Map.entry("\\;", " "), Map.entry("\\!", ""));

    private static final class L {
        static final Pattern LATEX = Pattern.compile(
                "\\\\frac\\{([^\\{\\}]*)\\}\\{([^\\{\\}]*)\\}"                   // 1,2
                        + "|\\\\sqrt\\{([^\\{\\}]*)\\}"                          // 3
                        + "|\\\\(?:text|mathrm|mathbf|operatorname)\\{([^\\{\\}]*)\\}" // 4
                        + "|\\^\\{([^\\{\\}]*)\\}|\\^(\\w)"                      // 5,6 superscript
                        + "|_\\{([^\\{\\}]*)\\}|_(\\w)"                          // 7,8 subscript
                        + "|(\\\\[A-Za-z]+|\\\\[\\{\\},;!])");                   // 9 symbol
    }

    /** Small LaTeX subset to readable unicode with real super/subscripts. */
    static CharSequence latex(String s) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        Matcher m = L.LATEX.matcher(s);
        int last = 0;
        while (m.find()) {
            out.append(s, last, m.start());
            int start = out.length();
            if (m.group(1) != null) out.append(latex(m.group(1))).append("/").append(latex(m.group(2)));
            else if (m.group(3) != null) out.append("√(").append(latex(m.group(3))).append(")");
            else if (m.group(4) != null) out.append(m.group(4));
            else if (m.group(5) != null || m.group(6) != null) {
                out.append(latex(m.group(5) != null ? m.group(5) : m.group(6)));
                sup(out, start);
            } else if (m.group(7) != null || m.group(8) != null) {
                out.append(latex(m.group(7) != null ? m.group(7) : m.group(8)));
                out.setSpan(new SubscriptSpan(), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new RelativeSizeSpan(.7f), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else {
                out.append(SYMBOLS.getOrDefault(m.group(9), m.group(9).substring(1)));
            }
            last = m.end();
        }
        out.append(s, last, s.length());
        return out;
    }

    private static void sup(SpannableStringBuilder out, int start) {
        out.setSpan(new SuperscriptSpan(), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new RelativeSizeSpan(.7f), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static void tint(SpannableStringBuilder out, int start, int color) {
        out.setSpan(new ForegroundColorSpan(color), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** `code` drawn in a dark box with a hairline border, blue text. */
    static final class Chip extends ReplacementSpan {
        @Override
        public int getSize(Paint p, CharSequence t, int start, int end, Paint.FontMetricsInt fm) {
            return Math.round(p.measureText(t, start, end) + pad(p) * 2);
        }

        @Override
        public void draw(Canvas c, CharSequence t, int start, int end, float x, int top, int y, int bottom, Paint p) {
            float w = p.measureText(t, start, end), pad = pad(p);
            Paint.FontMetrics fm = p.getFontMetrics();
            int old = p.getColor();
            Paint.Style style = p.getStyle();
            p.setColor(Ui.SELECTION);
            c.drawRoundRect(x, y + fm.ascent - pad / 2, x + w + pad * 2, y + fm.descent + pad / 2, pad, pad, p);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(Ui.GREY0);
            c.drawRoundRect(x, y + fm.ascent - pad / 2, x + w + pad * 2, y + fm.descent + pad / 2, pad, pad, p);
            p.setStyle(style);
            p.setColor(Ui.BLUE_BRIGHT);
            c.drawText(t, start, end, x + pad, y, p);
            p.setColor(old);
        }

        private static float pad(Paint p) {
            return p.getTextSize() * .25f;
        }
    }

    private Markup() {}
}
