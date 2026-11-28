package dev.zain.hourglass;

import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Light syntax colouring for code blocks, in helm's code colours (keywords red, strings blue,
 * numbers purple, comments grey), brightened where needed to pass AA on the block's background.
 * One tokenizer covers Java, Python, C++, Go and shell well enough to read.
 */
final class Highlight {
    private static final Set<String> KEYWORDS = Set.of(
            // java / c++ / go
            "abstract", "auto", "boolean", "break", "byte", "case", "catch", "char", "class", "const", "constexpr",
            "continue", "default", "delete", "do", "double", "else", "enum", "extends", "final", "finally", "float",
            "for", "func", "go", "if", "implements", "import", "instanceof", "int", "interface", "long", "map", "new",
            "nullptr", "null", "package", "private", "protected", "public", "return", "short", "static", "struct",
            "super", "switch", "synchronized", "template", "this", "throw", "throws", "try", "typename", "unsigned",
            "var", "void", "volatile", "while", "record", "yield", "using", "namespace", "virtual", "override",
            "true", "false", "assert", "range", "defer", "chan", "select", "type", "std",
            // python
            "def", "lambda", "None", "True", "False", "and", "or", "not", "in", "is", "elif", "from", "as", "with",
            "pass", "raise", "except", "global", "nonlocal", "async", "await", "self");

    private static final class P {
        static final Pattern TOKENS = Pattern.compile(
                "(//[^\\n]*|/\\*[\\s\\S]*?\\*/|#[^\\n]*)"            // 1 comment (# only when language allows)
                        + "|(\"(?:[^\"\\\\\\n]|\\\\.)*\"|'(?:[^'\\\\\\n]|\\\\.)*')" // 2 string
                        + "|\\b(\\d[\\d_]*(?:\\.\\d+)?[LlFfDd]?)\\b"  // 3 number
                        + "|\\b([A-Za-z_][A-Za-z0-9_]*)\\b");          // 4 word
    }

    static CharSequence code(String src, String lang) {
        try {
            SpannableString out = new SpannableString(src);
            boolean hashComments = lang.matches("(?i)py|python|sh|bash|zsh|shell|yaml|toml|");
            Matcher m = P.TOKENS.matcher(src);
            while (m.find()) {
                int color;
                if (m.group(1) != null) {
                    if (m.group(1).startsWith("#") && !hashComments) continue; // e.g. C++ #include
                    color = Ui.FG_DIM;
                } else if (m.group(2) != null) {
                    color = Ui.BLUE_BRIGHT;
                } else if (m.group(3) != null) {
                    color = Ui.PURPLE_BRIGHT;
                } else if (KEYWORDS.contains(m.group(4))) {
                    color = Ui.RED_BRIGHT;
                } else {
                    continue;
                }
                out.setSpan(new ForegroundColorSpan(color), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            return out;
        } catch (Throwable e) {
            Crash.note("highlight", e);
            return src;
        }
    }

    private Highlight() {}
}
