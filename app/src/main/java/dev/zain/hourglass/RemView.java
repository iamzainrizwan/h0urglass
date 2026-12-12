package dev.zain.hourglass;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.ReplacementSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Draws a RemNote card line (a list of parts from m3m0's sync): styled text, maths images sitting
 * on the text baseline and tinted to the text colour, pictures on their own row, cloze gaps.
 */
final class RemView {
    /** KaTeX draws maths at 1.21em of the text around it; m3m0 measures the images in those em. */
    private static final float KATEX_SCALE = 1.21f;
    private static final LruCache<String, Bitmap> CACHE = new LruCache<>(12 * 1024 * 1024) {
        @Override
        protected int sizeOf(String k, Bitmap b) {
            return b.getByteCount();
        }
    };

    static Bitmap bitmap(Context c, String name) {
        Bitmap b = CACHE.get(name);
        if (b == null) {
            b = BitmapFactory.decodeFile(RemCards.image(c, name).getPath());
            if (b != null) CACHE.put(name, b);
        }
        return b;
    }

    /** One line as a column: runs of text in TextViews, pictures between them. */
    static LinearLayout line(Ui ui, JSONArray parts, float sp, int color) {
        Context c = ui.a;
        LinearLayout col = ui.column();
        SpannableStringBuilder b = new SpannableStringBuilder();
        for (int i = 0; parts != null && i < parts.length(); i++) {
            JSONObject p = parts.optJSONObject(i);
            if (p == null) continue;
            if (p.has("img")) {
                flush(ui, col, b, sp, color);
                b = new SpannableStringBuilder();
                col.addView(picture(ui, p));
                continue;
            }
            int start = b.length();
            if (p.optBoolean("gap")) {
                b.append(" [ … ] ");
                b.setSpan(new BackgroundColorSpan(Ui.GREY0), start, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                b.setSpan(new ForegroundColorSpan(Ui.BLUE_BRIGHT), start, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }
            if (p.has("m")) {
                Bitmap bm = bitmap(c, p.optString("m"));
                if (bm == null) {
                    b.append(p.optString("tex"));
                } else {
                    b.append("￼");
                    b.setSpan(new MathSpan(bm, (float) p.optDouble("w"), (float) p.optDouble("h"), (float) p.optDouble("a")),
                            start, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            } else {
                b.append(p.optString("t"));
            }
            int end = b.length();
            if (end == start) continue;
            if (p.optBoolean("b")) b.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (p.optBoolean("i")) b.setSpan(new StyleSpan(android.graphics.Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (p.optBoolean("u")) b.setSpan(new UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (p.optBoolean("code")) b.setSpan(new BackgroundColorSpan(Ui.GREY0), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (p.optBoolean("ref")) b.setSpan(new ForegroundColorSpan(Ui.PURPLE_BRIGHT), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (p.optBoolean("hl")) {
                b.setSpan(new ForegroundColorSpan(Ui.BLUE_BRIGHT), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                b.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        flush(ui, col, b, sp, color);
        return col;
    }

    private static void flush(Ui ui, LinearLayout col, SpannableStringBuilder b, float sp, int color) {
        if (b.toString().trim().isEmpty()) return;
        TextView t = ui.text("", sp, color, false);
        t.setText(b);
        t.setLineSpacing(0, 1.3f);
        col.addView(t, new LinearLayout.LayoutParams(-1, -2));
    }

    private static View picture(Ui ui, JSONObject p) {
        ImageView iv = new ImageView(ui.a);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_START);
        Bitmap b = bitmap(ui.a, p.optString("img"));
        if (b != null) iv.setImageBitmap(b);
        iv.setMaxHeight((int) (ui.a.getResources().getDisplayMetrics().heightPixels * 0.38f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = ui.dp(6);
        lp.bottomMargin = ui.dp(6);
        iv.setLayoutParams(lp);
        if (b == null) iv.setVisibility(View.GONE);
        return iv;
    }

    /** A maths image on the text baseline, sized in em of the text and tinted to its colour. */
    static final class MathSpan extends ReplacementSpan {
        private final Bitmap bm;
        private final float w, h, a;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

        MathSpan(Bitmap bm, float w, float h, float a) {
            this.bm = bm;
            this.w = w;
            this.h = h;
            this.a = a;
        }

        private float em(Paint p) {
            return p.getTextSize() * KATEX_SCALE;
        }

        @Override
        public int getSize(Paint p, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            float em = em(p);
            if (fm != null) {
                Paint.FontMetricsInt pf = p.getFontMetricsInt();
                // tall maths (fractions, sums) makes room for itself above and below the line
                fm.ascent = Math.min(pf.ascent, -Math.round(a * em));
                fm.top = Math.min(pf.top, fm.ascent);
                fm.descent = Math.max(pf.descent, Math.round((h - a) * em));
                fm.bottom = Math.max(pf.bottom, fm.descent);
            }
            return Math.round(w * em);
        }

        @Override
        public void draw(Canvas c, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint p) {
            float em = em(p);
            paint.setColorFilter(new PorterDuffColorFilter(p.getColor(), PorterDuff.Mode.SRC_IN));
            float t = y - a * em;
            c.drawBitmap(bm, null, new RectF(x, t, x + w * em, t + h * em), paint);
        }
    }

    private RemView() {}
}
