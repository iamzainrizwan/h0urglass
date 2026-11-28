package dev.zain.linkgate;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Lets TikTok open only when the app in front just before it was another app
 * (a link tapped in WhatsApp, Instagram DMs, Messages...), never from the home
 * screen or recents, and sends you home 10 minutes after the link was tapped.
 */
public class GateService extends AccessibilityService {
    static final Set<String> TIKTOK = Set.of("com.zhiliaoapp.musically", "com.ss.android.ugc.trill");
    static final long SESSION_MS = 10 * 60_000L;
    /** A TikTok launch this soon after a System UI window counts as a notification tap. */
    static final long NOTIF_WINDOW_MS = 2_000L;
    /** "Open with" choosers sit between the chat and TikTok; look straight through them. */
    static final Set<String> PASSTHROUGH = Set.of(
            "android", "com.android.intentresolver", "com.google.android.intentresolver");
    static final String SYSTEM_UI = "com.android.systemui";

    static final ArrayDeque<String> LOG = new ArrayDeque<>();
    static volatile boolean running;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> launchers = new HashSet<>();
    private final Set<String> imes = new HashSet<>();
    private String current;
    private long sessionEnd;
    private long lastSystemUiAt = -NOTIF_WINDOW_MS;

    private final Runnable kick = () -> {
        if (current != null && TIKTOK.contains(current)) {
            sendHome("10 minutes up");
        }
    };

    @Override
    protected void onServiceConnected() {
        running = true;
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        for (ResolveInfo r : getPackageManager().queryIntentActivities(home, 0)) {
            launchers.add(r.activityInfo.packageName);
        }
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        for (InputMethodInfo i : imm.getEnabledInputMethodList()) imes.add(i.getPackageName());
        log("service on; launchers " + launchers);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        long now = SystemClock.elapsedRealtime();

        if (pkg.equals(SYSTEM_UI)) { lastSystemUiAt = now; return; }
        if (pkg.equals(getPackageName()) || PASSTHROUGH.contains(pkg) || imes.contains(pkg)) return;
        if (pkg.equals(current)) return;

        String prev = current;
        current = pkg;
        log(prev + " -> " + pkg + " (" + e.getClassName() + ")");
        if (!TIKTOK.contains(pkg)) return;

        if (now < sessionEnd) return; // still inside a link's 10 minutes

        boolean fromNotif = now - lastSystemUiAt < NOTIF_WINDOW_MS;
        boolean fromHome = prev == null || launchers.contains(prev);
        if (fromNotif && !Prefs.allowNotifications(this)) {
            sendHome("tiktok: links only (notification blocked)");
        } else if (!fromNotif && fromHome) {
            sendHome("tiktok: links only");
        } else {
            sessionEnd = now + SESSION_MS;
            handler.removeCallbacks(kick);
            handler.postDelayed(kick, SESSION_MS);
            log("session started from " + (fromNotif ? "notification" : prev));
            Toast.makeText(this, "tiktok: 10 minutes", Toast.LENGTH_SHORT).show();
        }
    }

    private void sendHome(String why) {
        log("blocked: " + why);
        performGlobalAction(GLOBAL_ACTION_HOME);
        Toast.makeText(this, why, Toast.LENGTH_SHORT).show();
    }

    static synchronized void log(String line) {
        String t = new SimpleDateFormat("HH:mm:ss", Locale.UK).format(new Date());
        LOG.addFirst(t + "  " + line);
        while (LOG.size() > 60) LOG.removeLast();
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacks(kick);
        super.onDestroy();
    }
}
