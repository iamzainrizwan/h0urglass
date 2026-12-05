package dev.zain.hourglass;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.Locale;
import java.util.Map;

/**
 * A 5x7 dot-matrix font (capitals, digits, : - . + /), drawn as round dots like the Nothing
 * launcher's own type and the music widget beside it. The widgets draw it to bitmaps here;
 * {@link DotView} draws the same glyphs live in the app.
 */
final class DotFont {
    private static final Map<Character, String[]> GLYPHS = Map.ofEntries(
            Map.entry('0', new String[]{"01110", "10001", "10011", "10101", "11001", "10001", "01110"}),
            Map.entry('1', new String[]{"00100", "01100", "00100", "00100", "00100", "00100", "01110"}),
            Map.entry('2', new String[]{"01110", "10001", "00001", "00010", "00100", "01000", "11111"}),
            Map.entry('3', new String[]{"11111", "00010", "00100", "00010", "00001", "10001", "01110"}),
            Map.entry('4', new String[]{"00010", "00110", "01010", "10010", "11111", "00010", "00010"}),
            Map.entry('5', new String[]{"11111", "10000", "11110", "00001", "00001", "10001", "01110"}),
            Map.entry('6', new String[]{"00110", "01000", "10000", "11110", "10001", "10001", "01110"}),
            Map.entry('7', new String[]{"11111", "00001", "00010", "00100", "01000", "01000", "01000"}),
            Map.entry('8', new String[]{"01110", "10001", "10001", "01110", "10001", "10001", "01110"}),
            Map.entry('9', new String[]{"01110", "10001", "10001", "01111", "00001", "00010", "01100"}),
            Map.entry('A', new String[]{"01110", "10001", "10001", "11111", "10001", "10001", "10001"}),
            Map.entry('B', new String[]{"11110", "10001", "10001", "11110", "10001", "10001", "11110"}),
            Map.entry('C', new String[]{"01110", "10001", "10000", "10000", "10000", "10001", "01110"}),
            Map.entry('D', new String[]{"11100", "10010", "10001", "10001", "10001", "10010", "11100"}),
            Map.entry('E', new String[]{"11111", "10000", "10000", "11110", "10000", "10000", "11111"}),
            Map.entry('F', new String[]{"11111", "10000", "10000", "11110", "10000", "10000", "10000"}),
            Map.entry('G', new String[]{"01110", "10001", "10000", "10111", "10001", "10001", "01111"}),
            Map.entry('H', new String[]{"10001", "10001", "10001", "11111", "10001", "10001", "10001"}),
            Map.entry('I', new String[]{"01110", "00100", "00100", "00100", "00100", "00100", "01110"}),
            Map.entry('J', new String[]{"00111", "00010", "00010", "00010", "00010", "10010", "01100"}),
            Map.entry('K', new String[]{"10001", "10010", "10100", "11000", "10100", "10010", "10001"}),
            Map.entry('L', new String[]{"10000", "10000", "10000", "10000", "10000", "10000", "11111"}),
            Map.entry('M', new String[]{"10001", "11011", "10101", "10101", "10001", "10001", "10001"}),
            Map.entry('N', new String[]{"10001", "10001", "11001", "10101", "10011", "10001", "10001"}),
            Map.entry('O', new String[]{"01110", "10001", "10001", "10001", "10001", "10001", "01110"}),
            Map.entry('P', new String[]{"11110", "10001", "10001", "11110", "10000", "10000", "10000"}),
            Map.entry('Q', new String[]{"01110", "10001", "10001", "10001", "10101", "10010", "01101"}),
            Map.entry('R', new String[]{"11110", "10001", "10001", "11110", "10100", "10010", "10001"}),
            Map.entry('S', new String[]{"01111", "10000", "10000", "01110", "00001", "00001", "11110"}),
            Map.entry('T', new String[]{"11111", "00100", "00100", "00100", "00100", "00100", "00100"}),
            Map.entry('U', new String[]{"10001", "10001", "10001", "10001", "10001", "10001", "01110"}),
            Map.entry('V', new String[]{"10001", "10001", "10001", "10001", "10001", "01010", "00100"}),
            Map.entry('W', new String[]{"10001", "10001", "10001", "10101", "10101", "10101", "01010"}),
            Map.entry('X', new String[]{"10001", "10001", "01010", "00100", "01010", "10001", "10001"}),
            Map.entry('Y', new String[]{"10001", "10001", "10001", "01010", "00100", "00100", "00100"}),
            Map.entry('Z', new String[]{"11111", "00001", "00010", "00100", "01000", "10000", "11111"}),
            Map.entry(':', new String[]{"00000", "01100", "01100", "00000", "01100", "01100", "00000"}),
            Map.entry('-', new String[]{"00000", "00000", "00000", "11111", "00000", "00000", "00000"}),
            Map.entry('.', new String[]{"00000", "00000", "00000", "00000", "00000", "01100", "01100"}),
            Map.entry('+', new String[]{"00000", "00100", "00100", "11111", "00100", "00100", "00000"}),
            Map.entry('/', new String[]{"00001", "00010", "00010", "00100", "01000", "01000", "10000"}));

    /** A glyph's 7 rows of 5 '0'/'1' columns, or null for a character the font doesn't have. */
    static String[] glyph(char ch) {
        return GLYPHS.get(Character.toUpperCase(ch));
    }

    /** Width of text in dots at pitchPx: 6 pitches per glyph (5 + a gap), 3 per space, less the trailing gap. */
    static float width(String text, float pitchPx) {
        float w = 0;
        for (char ch : text.toUpperCase(Locale.UK).toCharArray()) w += ch == ' ' ? pitchPx * 3 : GLYPHS.containsKey(ch) ? pitchPx * 6 : 0;
        return Math.max(0, w - pitchPx);
    }

    /** text in dots; pitchPx is the distance between dot centres. Unknown characters are skipped. */
    static Bitmap draw(String text, float pitchPx, int color) {
        String s = text.toUpperCase(Locale.UK);
        float w = 0;
        for (char ch : s.toCharArray()) w += ch == ' ' ? pitchPx * 3 : GLYPHS.containsKey(ch) ? pitchPx * 6 : 0;
        Bitmap b = Bitmap.createBitmap(Math.max(1, (int) Math.ceil(w)), (int) Math.ceil(pitchPx * 7), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        float x = 0, r = pitchPx * 0.4f;
        for (char ch : s.toCharArray()) {
            if (ch == ' ') { x += pitchPx * 3; continue; }
            String[] rows = GLYPHS.get(ch);
            if (rows == null) continue;
            for (int row = 0; row < 7; row++) {
                for (int col = 0; col < 5; col++) {
                    if (rows[row].charAt(col) == '1') c.drawCircle(x + col * pitchPx + pitchPx / 2, row * pitchPx + pitchPx / 2, r, p);
                }
            }
            x += pitchPx * 6;
        }
        return b;
    }

    private DotFont() {}
}
