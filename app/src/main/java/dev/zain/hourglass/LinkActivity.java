package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

/**
 * Receives tiktok.com links (TikTok's own "open supported links" is switched off),
 * gives each link one 10-minute session per day, and hands it to TikTok.
 */
public class LinkActivity extends Activity {
    static final long LINK_COOLDOWN_MS = 24 * 60 * 60_000L;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Uri uri = getIntent().getData();
        if (uri != null) open(uri);
        finish();
    }

    private void open(Uri uri) {
        // Share links carry tracking params that change per share; the path is the video.
        String key = uri.getHost() + uri.getPath();
        long now = System.currentTimeMillis();
        SharedPreferences seen = getSharedPreferences("links", MODE_PRIVATE);
        SharedPreferences.Editor ed = seen.edit();
        for (var entry : seen.getAll().entrySet()) {
            if (now - (Long) entry.getValue() > LINK_COOLDOWN_MS) ed.remove(entry.getKey());
        }
        long first = seen.getLong(key, 0);
        // a link already watched today gets no free session: it opens on tiktok's own
        // allowance, and the service blocks it if that's used up
        boolean reused = first != 0 && now - first <= LINK_COOLDOWN_MS;
        if (!reused) ed.putLong(key, now);
        ed.apply();

        for (String pkg : GateService.TIKTOK) {
            Intent view = new Intent(Intent.ACTION_VIEW, uri).setPackage(pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (view.resolveActivity(getPackageManager()) != null) {
                if (reused) {
                    GateService.log("link reused, no free session: " + key);
                    History.add(this, "reused", uri.toString());
                } else {
                    GateService.startSession("link " + key);
                    History.add(this, "link", uri.toString());
                }
                startActivity(view);
                return;
            }
        }
        Toast.makeText(this, "tiktok isn't installed", Toast.LENGTH_SHORT).show();
    }
}
