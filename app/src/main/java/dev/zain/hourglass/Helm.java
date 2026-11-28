package dev.zain.hourglass;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Calendar;

/** Today's helm plan: what you're meant to be on now, what's next, and how far behind you are. */
final class Helm {
    // alexandria.local (LAN) and alexandria (tailscale) each go down on their own; try both.
    private static final String[] BASES = {"http://alexandria.local/helm/api", "http://alexandria/helm/api"};

    record Status(String now, String next, int behind) {}

    private static volatile Status cached;

    static Status cached() {
        return cached;
    }

    /** Blocking; call off the main thread. Null when helm is unreachable or it's past 1am. */
    static Status fetch() {
        Calendar cal = Calendar.getInstance();
        int nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        if (nowMin < 5 * 60) return null; // after ~1am every block shows unticked; ignore helm
        for (String base : BASES) {
            try {
                Status s = parse(new JSONArray(get(base + "/plan")), nowMin);
                cached = s;
                return s;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(2500);
        c.setReadTimeout(4000);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            in.transferTo(out);
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    private static Status parse(JSONArray days, int nowMin) throws Exception {
        if (days.length() == 0) return new Status(null, null, 0);
        JSONArray blocks = days.getJSONObject(0).getJSONArray("blocks");
        String now = null, next = null;
        int behind = 0, nextAt = Integer.MAX_VALUE;
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject b = blocks.getJSONObject(i);
            if (b.optBoolean("superseded") || b.isNull("at")) continue;
            String[] hm = b.getString("at").split(":");
            int at = Integer.parseInt(hm[0]) * 60 + Integer.parseInt(hm[1]);
            int end = at + (int) Math.round(b.optDouble("hours", 1) * 60);
            boolean event = "event".equals(b.optString("kind"));
            boolean done = b.optBoolean("done", false);
            String task = b.optString("task").replaceAll("\\s*\\((learn|do)[^)]*\\)$", "");
            String id = b.isNull("block_id") ? "" : "#" + b.getInt("block_id") + " ";
            String label = event ? task + " (" + b.optString("project") + ")" : id + task;
            String span = Ui.hhmm(at) + "–" + Ui.hhmm(end);
            if (at <= nowMin && nowMin < end && !done && (now == null || !event)) now = label + " · " + span;
            if (at > nowMin && at < nextAt && !done) { nextAt = at; next = label + " · " + span; }
            if (!event && b.optBoolean("floor") && at <= nowMin && !done) behind++;
        }
        // the block you're in counts as started, not behind
        if (now != null && !now.contains("(") && behind > 0) behind--;
        return new Status(now, next, behind);
    }

    private Helm() {}
}
