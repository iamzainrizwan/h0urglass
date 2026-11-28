package dev.zain.hourglass;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Apps whose web links h0urglass can catch (each host is declared in the manifest), so they
 * can be "links-only": a link from a chat opens them for a short session past their limit.
 */
final class Known {
    static final Set<String> TIKTOK = Set.of("com.zhiliaoapp.musically", "com.ss.android.ugc.trill");

    /** host -> candidate packages, first installed one wins. */
    static final Map<String, List<String>> HOSTS = Map.ofEntries(
            Map.entry("tiktok.com", List.copyOf(TIKTOK)), Map.entry("www.tiktok.com", List.copyOf(TIKTOK)),
            Map.entry("m.tiktok.com", List.copyOf(TIKTOK)), Map.entry("vm.tiktok.com", List.copyOf(TIKTOK)),
            Map.entry("vt.tiktok.com", List.copyOf(TIKTOK)),
            Map.entry("youtube.com", List.of(Config.YT)), Map.entry("www.youtube.com", List.of(Config.YT)),
            Map.entry("m.youtube.com", List.of(Config.YT)), Map.entry("youtu.be", List.of(Config.YT)),
            Map.entry("instagram.com", List.of(Config.IG)), Map.entry("www.instagram.com", List.of(Config.IG)),
            Map.entry("reddit.com", List.of("com.reddit.frontpage")), Map.entry("www.reddit.com", List.of("com.reddit.frontpage")),
            Map.entry("redd.it", List.of("com.reddit.frontpage")),
            Map.entry("x.com", List.of("com.twitter.android")), Map.entry("twitter.com", List.of("com.twitter.android")));

    /** Packages that can be links-only (have a host above). */
    static boolean linkable(String pkg) {
        for (List<String> l : HOSTS.values()) if (l.contains(pkg)) return true;
        return false;
    }

    private Known() {}
}
