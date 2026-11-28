package dev.zain.hourglass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.util.Random;

/**
 * A faint red rain of glyphs, cmatrix-style, drawn behind a blocked app's learn screen.
 * Dim enough to read over; runs about 20 fps only while attached and visible.
 */
public class MatrixRain extends View {
    private static final String GLYPHS = "01ｱｲｳｴｵｶｷｸｹｺｻｼｽｾｿﾀﾁﾂﾃﾄ0123456789<>{}[]#$%&*+=";
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rng = new Random();
    private float cell;
    private float[] heads, speeds;
    private char[][] cols;
    private long last;

    public MatrixRain(Context c) {
        super(c);
        paint.setTypeface(Ui.font(c, false));
        cell = 14 * getResources().getDisplayMetrics().density;
        paint.setTextSize(cell * 0.85f);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        int n = (int) (w / cell) + 1, rows = (int) (h / cell) + 2;
        heads = new float[n];
        speeds = new float[n];
        cols = new char[n][rows];
        for (int i = 0; i < n; i++) {
            heads[i] = -rng.nextInt(rows * 2);
            speeds[i] = 6 + rng.nextFloat() * 10; // rows per second
            for (int r = 0; r < rows; r++) cols[i][r] = GLYPHS.charAt(rng.nextInt(GLYPHS.length()));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (cols == null) return;
        long now = System.nanoTime();
        float dt = last == 0 ? 0 : Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        int rows = cols[0].length;
        for (int i = 0; i < cols.length; i++) {
            heads[i] += speeds[i] * dt;
            if (heads[i] - 18 > rows) heads[i] = -rng.nextInt(rows);
            int head = (int) heads[i];
            for (int t = 0; t < 18; t++) {
                int r = head - t;
                if (r < 0 || r >= rows) continue;
                if (rng.nextInt(40) == 0) cols[i][r] = GLYPHS.charAt(rng.nextInt(GLYPHS.length()));
                int a = t == 0 ? 150 : Math.max(0, 70 - t * 4); // bright head, fading tail
                paint.setColor((a << 24) | (t == 0 ? 0xff4444 : 0xcc2222));
                canvas.drawText(String.valueOf(cols[i][r]), i * cell, (r + 1) * cell, paint);
            }
        }
        postInvalidateDelayed(50);
    }
}
