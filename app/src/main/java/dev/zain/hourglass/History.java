package dev.zain.hourglass;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Append-only log of what h0urglass did, one line per event:
 * {@code epochMillis \t type \t detail}. Types: link, reused, blocked, session,
 * kicked, limit, downtime, reels, quiz, request, override.
 */
final class History {
    record Event(long at, String type, String detail) {}

    private static File file(Context c) {
        return new File(c.getFilesDir(), "history.tsv");
    }

    static synchronized void add(Context c, String type, String detail) {
        try (FileWriter w = new FileWriter(file(c), true)) {
            w.write(System.currentTimeMillis() + "\t" + type + "\t" + detail.replace('\t', ' ').replace('\n', ' ') + "\n");
        } catch (IOException ignored) {
        }
    }

    static synchronized List<Event> all(Context c) {
        List<Event> out = new ArrayList<>();
        File f = file(c);
        if (!f.exists()) return out;
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            for (String line; (line = r.readLine()) != null; ) {
                String[] p = line.split("\t", 3);
                if (p.length == 3) out.add(new Event(Long.parseLong(p[0]), p[1], p[2]));
            }
        } catch (IOException | NumberFormatException ignored) {
        }
        return out;
    }

    static int color(String type) {
        return switch (type) {
            case "link", "quiz", "read", "refresh" -> Ui.BLUE_BRIGHT;
            case "morning", "focus", "backup" -> Ui.PURPLE_BRIGHT;
            case "blocked", "limit", "downtime", "reels", "empty", "category" -> Ui.RED_BRIGHT;
            case "kicked" -> Ui.RED;
            case "override", "request", "bypass" -> Ui.PURPLE_BRIGHT;
            default -> Ui.FG_MID;
        };
    }

    private History() {}
}
