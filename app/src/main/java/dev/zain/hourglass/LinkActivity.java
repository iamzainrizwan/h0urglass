package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import java.util.List;

/**
 * Receives web links for the apps in {@link Known} (each app's own "open supported links" is
 * switched off, h0urglass's on). For a links-only app, each link gets one 10-minute session per
 * day; anything else is just passed straight to its app. Nothing installed: the browser.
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
        String pkg = null;
        List<String> candidates = Known.HOSTS.get(uri.getHost() == null ? "" : uri.getHost().toLowerCase());
        if (candidates != null) {
            for (String p : candidates) {
                Intent probe = new Intent(Intent.ACTION_VIEW, uri).setPackage(p);
                if (probe.resolveActivity(getPackageManager()) != null) { pkg = p; break; }
            }
        }
        if (pkg == null) { toBrowser(uri); return; }

        String label = Usage.label(this, pkg);
        if (Config.linksOnly(this, pkg)) {
            // share links carry tracking params that change per share; the path is the content
            String key = uri.getHost() + uri.getPath();
            long now = System.currentTimeMillis();
            SharedPreferences seen = getSharedPreferences("links", MODE_PRIVATE);
            SharedPreferences.Editor ed = seen.edit();
            for (var entry : seen.getAll().entrySet()) {
                if (now - (Long) entry.getValue() > LINK_COOLDOWN_MS) ed.remove(entry.getKey());
            }
            long first = seen.getLong(key, 0);
            // a link already watched today gets no free session: the app opens on its own
            // allowance, and the service blocks it if that's used up
            boolean reused = first != 0 && now - first <= LINK_COOLDOWN_MS;
            if (!reused) ed.putLong(key, now);
            ed.apply();
            if (reused) {
                GateService.log("link reused, no free session: " + key);
                History.add(this, "reused", uri.toString());
            } else {
                GateService.startSession(this, pkg, "link " + key);
                History.add(this, "link", label + " · " + uri);
            }
        }
        startActivity(new Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** The default browser, found by asking who opens a neutral web link (never ourselves). */
    private void toBrowser(Uri uri) {
        Intent probe = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"));
        for (ResolveInfo r : getPackageManager().queryIntentActivities(probe, 0)) {
            String p = r.activityInfo.packageName;
            if (p.equals(getPackageName())) continue;
            startActivity(new Intent(Intent.ACTION_VIEW, uri).setPackage(p).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        Toast.makeText(this, "nothing installed opens this link", Toast.LENGTH_SHORT).show();
    }
}
