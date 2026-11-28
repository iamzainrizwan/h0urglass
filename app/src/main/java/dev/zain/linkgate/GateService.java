package dev.zain.linkgate;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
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
 * TikTok may be in front only during a session: 10 minutes that start when
 * LinkActivity hands it a link (or a notification is tapped, if allowed).
 * Any other time it comes to the front, you're sent home.
 */
public class GateService extends AccessibilityService {
    static final Set<String> TIKTOK = Set.of("com.zhiliaoapp.musically", "com.ss.android.ugc.trill");
    static final long SESSION_MS = 10 * 60_000L;
    /** A TikTok launch this soon after a System UI window counts as a notification tap. */
    static final long NOTIF_WINDOW_MS = 2_000L;
    static final String SYSTEM_UI = "com.android.systemui";

    static final ArrayDeque<String> LOG = new ArrayDeque<>();
    static volatile GateService instance;
    private static volatile long sessionEnd;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> imes = new HashSet<>();
    private String current;
    private long lastSystemUiAt = -NOTIF_WINDOW_MS;
    /** Wall-clock start of the current TikTok visit, 0 when TikTok isn't on screen. */
    private long visitStart;

    // The lock screen doesn't produce a window change, so close/reopen the visit by hand.
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) endVisit();
            else if (current != null && TIKTOK.contains(current)) beginVisit();
        }
    };

    private final Runnable kick = () -> {
        sessionEnd = 0;
        if (current != null && TIKTOK.contains(current)) {
            History.add(this, "kicked", "10 minutes up");
            sendHome("10 minutes up");
        }
    };

    static long sessionRemainingMs() {
        return Math.max(0, sessionEnd - SystemClock.elapsedRealtime());
    }

    /** Called by LinkActivity just before it opens TikTok. */
    static void startSession(String why) {
        sessionEnd = SystemClock.elapsedRealtime() + SESSION_MS;
        log("session started: " + why);
        GateService s = instance;
        if (s != null) {
            s.handler.removeCallbacks(s.kick);
            s.handler.postDelayed(s.kick, SESSION_MS);
        }
    }

    @Override
    protected void onServiceConnected() {
        instance = this;
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        for (InputMethodInfo i : imm.getEnabledInputMethodList()) imes.add(i.getPackageName());
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(screen, f);
        log("service on");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        long now = SystemClock.elapsedRealtime();

        if (pkg.equals(SYSTEM_UI)) { lastSystemUiAt = now; return; }
        if (pkg.equals(getPackageName()) || imes.contains(pkg)) return;
        if (pkg.equals(current)) return;

        String prev = current;
        current = pkg;
        log(prev + " -> " + pkg);
        if (!TIKTOK.contains(pkg)) { endVisit(); return; }
        if (now < sessionEnd) { beginVisit(); return; }

        if (now - lastSystemUiAt < NOTIF_WINDOW_MS && Prefs.allowNotifications(this)) {
            startSession("notification");
            History.add(this, "session", "from notification");
            beginVisit();
            Toast.makeText(this, "tiktok: 10 minutes", Toast.LENGTH_SHORT).show();
        } else {
            History.add(this, "blocked", "opened from " + prev);
            sendHome("tiktok: links only");
        }
    }

    private void beginVisit() {
        if (visitStart == 0) visitStart = System.currentTimeMillis();
    }

    private void endVisit() {
        if (visitStart == 0) return;
        History.add(this, "screen", Long.toString(System.currentTimeMillis() - visitStart));
        visitStart = 0;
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
        instance = null;
        endVisit();
        unregisterReceiver(screen);
        handler.removeCallbacks(kick);
        super.onDestroy();
    }
}
