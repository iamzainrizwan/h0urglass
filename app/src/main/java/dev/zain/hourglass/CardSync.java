package dev.zain.hourglass;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Card progress shared with the revise mod in Claude Code through helm's /cards: post every
 * answered card, take back the merged set (the later answer wins per card). Runs in the
 * background when the app opens and shortly after answers; does nothing without a helm address.
 */
final class CardSync {
    private static final ExecutorService BG = Executors.newSingleThreadExecutor();
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    /** Answers in a row are sent together, this long after the last one. */
    private static final long DEBOUNCE_MS = 8_000;
    private static Runnable queued;

    /** Sync now, in the background. */
    static void now(Context c) {
        Context app = c.getApplicationContext();
        if (Config.helmBases(app).length == 0) return;
        BG.execute(() -> run(app));
    }

    /** Sync a few seconds from now, so a run of answers goes as one request. */
    static synchronized void soon(Context c) {
        Context app = c.getApplicationContext();
        if (queued != null) MAIN.removeCallbacks(queued);
        queued = () -> now(app);
        MAIN.postDelayed(queued, DEBOUNCE_MS);
    }

    private static void run(Context c) {
        try {
            byte[] body = new JSONObject().put("cards", Cards.export(c)).toString().getBytes(StandardCharsets.UTF_8);
            for (String base : Config.helmBases(c)) {
                try {
                    JSONObject merged = new JSONObject(post(base + "/cards", body)).getJSONObject("cards");
                    if (Cards.adopt(c, merged)) Widgets.updateAll(c);
                    return;
                } catch (Exception ignored) { // next base
                }
            }
        } catch (Exception e) {
            Crash.note("card sync", e);
        }
    }

    private static String post(String url, byte[] body) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(2500);
        h.setReadTimeout(8000);
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "application/json");
        try (OutputStream out = h.getOutputStream()) {
            out.write(body);
        }
        try (InputStream in = h.getInputStream()) {
            if (h.getResponseCode() != 200) throw new Exception("http " + h.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Ui.copy(in, out);
            return out.toString("UTF-8");
        } finally {
            h.disconnect();
        }
    }

    private CardSync() {}
}
