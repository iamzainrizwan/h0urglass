package dev.zain.hourglass;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Finds reels and shorts on screen. Instagram shows every reel (feed, reels tab, explore, DMs,
 * profiles) in a clips viewer; youtube plays every short in its reel player, wherever it was
 * opened from. Mapped from the apps' view trees; a changed layout shows up in the debug log as
 * short form never switching on.
 */
final class ShortForm {
    private static final String[][] VIEWERS = {
            {Config.IG, ":id/clips_viewer_container"},
            {Config.YT, ":id/reel_watch_player"}};

    /** Whether pkg has a short-form viewer to watch for (and short form is limited at all). */
    static boolean watches(Context c, String pkg) {
        if (!Config.shortOn(c)) return false;
        for (String[] v : VIEWERS) if (v[0].equals(pkg)) return true;
        return false;
    }

    static boolean onScreen(AccessibilityService s, String pkg) {
        String suffix = null;
        for (String[] v : VIEWERS) if (v[0].equals(pkg)) suffix = v[1];
        if (suffix == null) return false;
        List<AccessibilityNodeInfo> roots = new ArrayList<>();
        for (AccessibilityWindowInfo w : s.getWindows()) {
            AccessibilityNodeInfo r = w.getRoot();
            if (r != null && r.getPackageName() != null && pkg.contentEquals(r.getPackageName())) roots.add(r);
        }
        if (roots.isEmpty()) {
            AccessibilityNodeInfo r = s.getRootInActiveWindow();
            if (r != null) roots.add(r);
        }
        ArrayDeque<AccessibilityNodeInfo> todo = new ArrayDeque<>(roots);
        int seen = 0;
        while (!todo.isEmpty() && seen++ < 2000) {
            AccessibilityNodeInfo n = todo.poll();
            String id = n.getViewIdResourceName();
            if (id != null && id.endsWith(suffix) && n.isVisibleToUser()) return true;
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo ch = n.getChild(i);
                if (ch != null) todo.add(ch);
            }
        }
        return false;
    }

    private ShortForm() {}
}
