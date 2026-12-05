package dev.zain.hourglass;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Set;

/**
 * Today's helm plan: what you're meant to be on now, what's next, how far behind you are,
 * whether a floor task is running right now (focus), and which blocks are ticked.
 */
final class Helm {

    /**
     * @param focus label of the unticked floor *task* block running now (null if none): during
     *              it, distracting apps are blocked
     * @param done  block ids ticked today
     */
    record Status(String now, String next, int behind, String focus, Set<Integer> done,
                  String nowLabel, int nowFrom, int nowTo, String nextLabel, int nextFrom, int nowId) {}

    private static volatile Status cached;
    private static volatile long cachedAt;

    static Status cached() {
        return cached;
    }

    /** The cached status if it's younger than maxAgeMs, else a fresh fetch. Blocking. */
    static Status recent(android.content.Context c, long maxAgeMs) {
        if (cached != null && System.currentTimeMillis() - cachedAt < maxAgeMs) return cached;
        return fetch(c);
    }

    /** Before 05:00 helm's day hasn't started (every block shows unticked), so it's ignored. */
    static boolean beforeCutoff() {
        return Config.minutesOfDay(System.currentTimeMillis()) < 5 * 60;
    }

    /** Blocking; call off the main thread. Null when helm isn't set up, is unreachable, or it's past 1am. */
    static Status fetch(android.content.Context c) {
        Calendar cal = Calendar.getInstance();
        int nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        if (nowMin < 5 * 60) return null; // after ~1am every block shows unticked; ignore helm
        for (String base : Config.helmBases(c)) { // set in setup; several are tried in order
            try {
                Status s = parse(new JSONArray(get(base + "/plan")), nowMin);
                cached = s;
                cachedAt = System.currentTimeMillis();
                return s;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    /** Blocking connection test, whatever the time: the first base whose /plan parses, or null. */
    static String reachable(android.content.Context c) {
        for (String base : Config.helmBases(c)) {
            try {
                new JSONArray(get(base + "/plan"));
                return base;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    /**
     * Tick block id in helm (the endpoint `helm plan tick` uses), trying each base in order.
     * Blocking. True once one answers 2xx; the cached plan is refetched so the tick shows.
     */
    static boolean tick(android.content.Context c, int id) {
        for (String base : Config.helmBases(c)) {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(base + "/plan/blocks/" + id + "/tick").openConnection();
                h.setConnectTimeout(2500);
                h.setReadTimeout(6000);
                h.setRequestMethod("POST");
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/json");
                try (java.io.OutputStream out = h.getOutputStream()) {
                    out.write("{\"checked\": true}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                int code = h.getResponseCode();
                h.disconnect();
                if (code >= 200 && code < 300) {
                    fetch(c);
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(2500);
        c.setReadTimeout(4000);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Ui.copy(in, out);
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    private static Status parse(JSONArray days, int nowMin) throws Exception {
        Set<Integer> done = new HashSet<>();
        if (days.length() == 0) return new Status(null, null, 0, null, done, null, -1, -1, null, -1, -1);
        JSONArray blocks = days.getJSONObject(0).getJSONArray("blocks");
        String now = null, next = null, focus = null, nowLabel = null, nextLabel = null;
        int nowFrom = -1, nowTo = -1, nowId = -1;
        int behind = 0, nextAt = Integer.MAX_VALUE;
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject b = blocks.getJSONObject(i);
            boolean isDone = b.optBoolean("done", false);
            if (isDone && !b.isNull("block_id")) done.add(b.getInt("block_id"));
            if (b.optBoolean("superseded") || b.isNull("at")) continue;
            String[] hm = b.getString("at").split(":");
            int at = Integer.parseInt(hm[0]) * 60 + Integer.parseInt(hm[1]);
            int end = at + (int) Math.round(b.optDouble("hours", 1) * 60);
            boolean event = "event".equals(b.optString("kind"));
            String task = b.optString("task").replaceAll("\\s*\\((learn|do)[^)]*\\)$", "");
            String id = b.isNull("block_id") ? "" : "#" + b.getInt("block_id") + " ";
            String label = event ? task : id + task; // events (tutoring etc.) read fine by their own name
            String span = Ui.hhmm(at) + "–" + Ui.hhmm(end);
            boolean running = at <= nowMin && nowMin < end;
            if (running && !isDone && (now == null || !event)) {
                now = label + " · " + span;
                nowLabel = label;
                nowFrom = at;
                nowTo = end;
                nowId = b.isNull("block_id") ? -1 : b.getInt("block_id");
            }
            if (running && !isDone && !event && b.optBoolean("floor")) focus = label + " · " + span;
            if (at > nowMin && at < nextAt && !isDone) { nextAt = at; next = label + " · " + span; nextLabel = label; }
            if (!event && b.optBoolean("floor") && at <= nowMin && !isDone) behind++;
        }
        // the block you're in counts as started, not behind
        if (focus != null && behind > 0) behind--;
        return new Status(now, next, behind, focus, done, nowLabel, nowFrom, nowTo, nextLabel,
                nextAt == Integer.MAX_VALUE ? -1 : nextAt, nowId);
    }

    private Helm() {}
}
