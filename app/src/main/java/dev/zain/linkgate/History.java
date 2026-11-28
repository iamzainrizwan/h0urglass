package dev.zain.linkgate;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Append-only record kept in the app's own storage, one line per event:
 * {@code epochMillis \t type \t detail}. Types: link, reused, blocked, session,
 * kicked, screen (detail = milliseconds TikTok was in front for one visit).
 */
final class History {
    record Event(long at, String type, String detail) {}

    record Day(String label, long screenMs, int links, int blocked) {}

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

    /** Today first, then the six days before it. */
    static List<Day> lastWeek(List<Event> events) {
        List<Day> days = new ArrayList<>();
        Calendar start = Calendar.getInstance();
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        SimpleDateFormat fmt = new SimpleDateFormat("EEE d", Locale.UK);
        for (int i = 0; i < 7; i++) {
            long from = start.getTimeInMillis();
            start.add(Calendar.DAY_OF_YEAR, 1);
            long to = start.getTimeInMillis();
            start.add(Calendar.DAY_OF_YEAR, -2);
            long screen = 0;
            int links = 0, blocked = 0;
            for (Event e : events) {
                if (e.at < from || e.at >= to) continue;
                switch (e.type) {
                    case "screen" -> screen += Long.parseLong(e.detail);
                    case "link" -> links++;
                    case "blocked", "reused" -> blocked++;
                }
            }
            days.add(new Day(i == 0 ? "today" : fmt.format(new Date(from)), screen, links, blocked));
        }
        return days;
    }

    /** Newest first, screen-time entries left out (they're summed per day instead). */
    static List<String> recent(List<Event> events, int max) {
        SimpleDateFormat fmt = new SimpleDateFormat("EEE HH:mm", Locale.UK);
        List<String> out = new ArrayList<>();
        for (int i = events.size() - 1; i >= 0 && out.size() < max; i--) {
            Event e = events.get(i);
            if (e.type.equals("screen")) continue;
            out.add(fmt.format(new Date(e.at)) + "  " + String.format(Locale.UK, "%-8s", e.type) + e.detail);
        }
        return out;
    }

    static String minutes(long ms) {
        long m = Math.round(ms / 60_000.0);
        return m < 60 ? m + "m" : (m / 60) + "h" + String.format(Locale.UK, "%02d", m % 60);
    }

    private History() {}
}
