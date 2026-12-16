package dev.zain.hourglass;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Which cards refreshes, boosts and unfiltered practice ask (none picked: every card). A pick is
 * a place in the tree: a RemNote module, one of its weeks or a topic in a week ("rem", module,
 * week, topic), or a deck topic ("deck", topic), and covers everything below it, so cards added
 * to a picked week later are in too.
 */
final class Picks {
    private static final String SEP = "\n";

    static String key(String... parts) {
        return String.join(SEP, parts);
    }

    /** The last part of a key: what its row is called. */
    static String name(String key) {
        return key.substring(key.lastIndexOf(SEP) + 1);
    }

    /** A RemNote card's place; its path below the topic doesn't count. */
    static String remKey(String module, String path) {
        String[] p = path.split(" / ", 3);
        return key("rem", module, p[0], p.length > 1 ? p[1] : "");
    }

    static String deckKey(String topic) {
        return key("deck", topic);
    }

    private static boolean under(String key, String node) {
        return key.equals(node) || key.startsWith(node + SEP);
    }

    static boolean has(Set<String> picks, String key) {
        for (String p : picks) if (under(key, p)) return true;
        return false;
    }

    /** The nodes one level below node, in the order of leaves (every card's key). */
    static Set<String> children(String node, List<String> leaves) {
        Set<String> out = new LinkedHashSet<>();
        for (String l : leaves) {
            if (!l.startsWith(node + SEP)) continue;
            int end = l.indexOf(SEP, node.length() + 1);
            out.add(end < 0 ? l : l.substring(0, end));
        }
        return out;
    }

    /** How much of a node is picked: 'x' all, '-' some, ' ' none. */
    static char state(Set<String> picks, String node, List<String> leaves) {
        boolean in = false, out = false;
        for (String l : leaves) {
            if (!under(l, node)) continue;
            if (has(picks, l)) in = true; else out = true;
        }
        return !in ? ' ' : out ? '-' : 'x';
    }

    /** Picks all of a node, or drops it if all of it was picked (the rest of a picked parent stays). */
    static Set<String> toggle(Set<String> picks, String node, List<String> leaves) {
        boolean drop = state(picks, node, leaves) == 'x';
        Set<String> out = new LinkedHashSet<>();
        for (String p : picks) {
            if (under(p, node)) continue;
            if (!drop || !under(node, p)) { out.add(p); continue; }
            // a parent was picked: keep its other branches, level by level down to node
            for (String at = p; !at.equals(node); ) {
                String next = null;
                for (String k : children(at, leaves)) {
                    if (under(node, k)) next = k; else out.add(k);
                }
                if (next == null) break;
                at = next;
            }
        }
        if (!drop) out.add(node);
        return out;
    }

    private Picks() {}
}
