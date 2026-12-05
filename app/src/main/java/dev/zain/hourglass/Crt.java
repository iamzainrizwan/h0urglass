package dev.zain.hourglass;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.graphics.Bitmap;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

/**
 * The CRT power-off: a picture collapses to a bright horizontal line, then to a dot, then
 * nothing. The block screen plays it over a screenshot of the app being left (Android 11+, taken
 * by the accessibility service just before the block); older phones collapse a plain grey frame.
 */
final class Crt {
    private static volatile Bitmap shot;
    private static volatile long shotAt;

    /** The service's screenshot of the app being blocked. */
    static void keep(Bitmap b) {
        shot = b;
        shotAt = System.currentTimeMillis();
    }

    /** The screenshot, if one was taken in the last few seconds (and forget it). */
    static Bitmap take() {
        Bitmap b = shot;
        shot = null;
        return b != null && System.currentTimeMillis() - shotAt < 4000 ? b : null;
    }

    /**
     * Collapse target (a view covering the screen): squash to a line while a white wash
     * brightens it, pinch the line to a dot, then fade. then() runs at the end.
     */
    static void collapse(View target, View wash, Runnable then) {
        target.setPivotX(target.getWidth() / 2f);
        target.setPivotY(target.getHeight() / 2f);
        PathInterpolator ease = new PathInterpolator(0.7f, 0f, 0.3f, 1f);
        ObjectAnimator line = ObjectAnimator.ofFloat(target, "scaleY", 1f, 0.006f).setDuration(225);
        line.setInterpolator(ease);
        AnimatorSet first = new AnimatorSet();
        if (wash != null) first.playTogether(line, ObjectAnimator.ofFloat(wash, "alpha", 0f, 0.85f).setDuration(225));
        else first.play(line);
        ObjectAnimator dot = ObjectAnimator.ofFloat(target, "scaleX", 1f, 0.004f).setDuration(150);
        dot.setInterpolator(ease);
        AnimatorSet gone = new AnimatorSet();
        gone.playTogether(ObjectAnimator.ofFloat(target, "scaleX", 0.004f, 0f), ObjectAnimator.ofFloat(target, "scaleY", 0.006f, 0f),
                ObjectAnimator.ofFloat(target, "alpha", 1f, 0f));
        gone.setDuration(125);
        AnimatorSet all = new AnimatorSet();
        all.playSequentially(first, dot, gone);
        all.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) {
                if (then != null) then.run();
            }
        });
        all.start();
    }

    /**
     * Power off the app being left, over root: its screenshot (or a grey frame) laid on top,
     * collapsed, then removed. then() runs once it's gone.
     */
    static void powerOff(FrameLayout root, Runnable then) {
        FrameLayout tv = new FrameLayout(root.getContext());
        Bitmap b = take();
        if (b != null) {
            android.widget.ImageView iv = new android.widget.ImageView(root.getContext());
            iv.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
            iv.setImageBitmap(b);
            tv.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        } else {
            tv.setBackgroundColor(0xff0e0e0e);
        }
        View wash = new View(root.getContext());
        wash.setBackgroundColor(0xffffffff);
        wash.setAlpha(0);
        tv.addView(wash, new FrameLayout.LayoutParams(-1, -1));
        root.addView(tv, new FrameLayout.LayoutParams(-1, -1));
        tv.post(() -> collapse(tv, wash, () -> {
            ((ViewGroup) tv.getParent()).removeView(tv);
            if (then != null) then.run();
        }));
    }

    private Crt() {}
}
