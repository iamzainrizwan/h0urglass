package dev.zain.hourglass;

import java.util.List;

/**
 * Blockable sections inside apps: a tab in the bottom bar, found by view-id suffix or by its
 * accessibility label, and the tab to tap instead (so you stay in the app). Each needs
 * app-specific detection, which is why this is a fixed list.
 */
final class Sections {
    record Section(String id, String pkg, String label, String[] ids, String[] descs, String[] homeIds, String[] homeDescs) {}

    static final List<Section> ALL = List.of(
            new Section("ig_reels", Config.IG, "reels tab",
                    new String[]{"clips_tab"}, new String[]{"reels"},
                    new String[]{"feed_tab"}, new String[]{"home"}),
            new Section("yt_shorts", Config.YT, "shorts tab",
                    new String[]{"shorts_tab", "pivot_shorts"}, new String[]{"shorts"},
                    new String[]{"pivot_home"}, new String[]{"home"}));

    static List<Section> forApp(String pkg) {
        return ALL.stream().filter(s -> s.pkg().equals(pkg)).collect(java.util.stream.Collectors.toList());
    }

    static boolean anyOn(android.content.Context c, String pkg) {
        for (Section s : forApp(pkg)) if (Config.sectionOn(c, s.id())) return true;
        return false;
    }

    private Sections() {}
}
