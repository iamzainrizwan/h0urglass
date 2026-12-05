package dev.zain.hourglass;

import android.graphics.Rect;
import android.view.View;

/**
 * A wrong answer tears the card: for under half a second it's shown in jittering horizontal
 * slices (a clip rect, which works back to API 26), then snaps back whole.
 */
final class Tear {
    /** {top fraction, bottom fraction, x offset in dp}; a null slice means whole again. */
    private static final float[][] STEPS = {{0, .3f, -10}, {.3f, .6f, 12}, {.6f, .95f, -6}, {.1f, .4f, 8}, {0, 1, -3}, {0, 1, 2}, {0, 1, 0}};

    static void play(View card, float dp) {
        for (int i = 0; i < STEPS.length; i++) {
            float[] s = STEPS[i];
            boolean last = i == STEPS.length - 1;
            card.postDelayed(() -> {
                int w = card.getWidth(), h = card.getHeight();
                card.setTranslationX(s[2] * dp);
                card.setClipBounds(last || h == 0 || (s[0] == 0 && s[1] == 1) ? null
                        : new Rect(-w, (int) (h * s[0]), 2 * w, (int) (h * s[1])));
            }, i * 65L);
        }
    }

    private Tear() {}
}
