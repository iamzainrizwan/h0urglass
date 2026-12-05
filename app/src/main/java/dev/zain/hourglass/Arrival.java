package dev.zain.hourglass;

import android.app.Activity;
import android.graphics.Rect;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/**
 * The block screen arriving: the app being left powers off like a CRT, the glass (big, in the
 * middle of the screen) drops its last grains, then shrinks into the header; the name glitches
 * in over its red ghost, the reason types out, and the ways back in rise one after another.
 */
final class Arrival {
    static void play(Activity a, FrameLayout root, LearnActivity.Block b) {
        if (b == null) return;
        float d = a.getResources().getDisplayMetrics().density;
        CharSequence reason = b.reason().getText();
        b.reason().setText("");
        View[] head = {b.meta(), b.title()};
        for (View v : head) v.setAlpha(0);
        for (View v : b.rest()) { v.setAlpha(0); v.setTranslationY(10 * d); }
        DotGlass g = b.glass();
        g.set(5, DotGlass.CAP - 5);
        g.setVisibility(View.INVISIBLE);
        Crt.powerOff(root, null);
        root.post(() -> {
            // glass: from the middle of the screen at 2.6x, to its place in the header
            int[] gl = new int[2], rl = new int[2];
            g.getLocationInWindow(gl);
            root.getLocationInWindow(rl);
            float scale = 2.6f;
            float cx = rl[0] + root.getWidth() / 2f, cy = rl[1] + root.getHeight() * 0.42f;
            g.setPivotX(0);
            g.setPivotY(0);
            g.setScaleX(scale);
            g.setScaleY(scale);
            g.setTranslationX(cx - gl[0] - g.getWidth() * scale / 2f);
            g.setTranslationY(cy - gl[1] - g.getHeight() * scale / 2f);
            g.postDelayed(() -> {
                g.setVisibility(View.VISIBLE);
                g.drain(5, 150, () -> g.animate().translationX(0).translationY(0).scaleX(1).scaleY(1).setDuration(700)
                        .setInterpolator(new PathInterpolator2()).withEndAction(() -> settle(b, reason, d)).start());
            }, 480);
        });
    }

    private static void settle(LearnActivity.Block b, CharSequence reason, float d) {
        View[] head = {b.meta(), b.title()};
        for (int i = 0; i < head.length; i++) {
            head[i].setTranslationY(10 * d);
            head[i].animate().alpha(1).translationY(0).setStartDelay(i * 60L).setDuration(350).setInterpolator(new DecelerateInterpolator(2)).start();
        }
        glitch(b.ghost(), d);
        b.reason().postDelayed(() -> Ui.type(b.reason(), reason, 55, null), 200);
        for (int i = 0; i < b.rest().size(); i++) {
            View v = b.rest().get(i);
            v.animate().alpha(1).translationY(0).setStartDelay(300 + i * 70L).setDuration(420).setInterpolator(new DecelerateInterpolator(2)).start();
        }
    }

    /** The red ghost jumps about in slices for half a second, then sits back at its offset. */
    static void glitch(View ghost, float d) {
        float[][] steps = {{-7, 2, 0, .4f}, {9, -1, .4f, .9f}, {-4, 3, .1f, .5f}, {6, 0, .6f, 1}, {3, 2, 0, 1}};
        for (int i = 0; i < steps.length; i++) {
            float[] s = steps[i];
            boolean last = i == steps.length - 1;
            ghost.postDelayed(() -> {
                ghost.setTranslationX(s[0] * d);
                ghost.setTranslationY(s[1] * d);
                int h = ghost.getHeight(), w = ghost.getWidth();
                ghost.setClipBounds(last || h == 0 ? null : new Rect(0, (int) (h * s[2]), w, (int) (h * s[3])));
            }, i * 100L);
        }
    }

    /** The mockup's ease: quick out, long settle. */
    static final class PathInterpolator2 extends android.view.animation.PathInterpolator {
        PathInterpolator2() {
            super(0.2f, 0.8f, 0.2f, 1f);
        }
    }

    private Arrival() {}
}
