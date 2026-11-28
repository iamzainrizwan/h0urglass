package dev.zain.hourglass;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Watches which app is in front and enforces everything: TikTok links-only
 * sessions, daily app and category limits, downtime, and the Instagram Reels tab.
 */
public class GateService extends AccessibilityService {
    static final Set<String> TIKTOK = Set.of("com.zhiliaoapp.musically", "com.ss.android.ugc.trill");
    static final long SESSION_MS = 10 * 60_000L;
    /** A TikTok launch this soon after a System UI window counts as a notification tap. */
    static final long NOTIF_WINDOW_MS = 2_000L;
    /** How often the app in front is re-checked against its limits. */
    static final long WATCH_MS = 20_000L;
    static final String SYSTEM_UI = "com.android.systemui";

    static final ArrayDeque<String> LOG = new ArrayDeque<>();
    static volatile GateService instance;
    private static volatile long sessionEnd;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Set<String> imes = new HashSet<>();
    private volatile String current;
    private long lastSystemUiAt = -NOTIF_WINDOW_MS;
    private long lastReelsCheck;
    private boolean reelsProbed;

    private final Runnable kick = () -> {
        sessionEnd = 0;
        if (current != null && TIKTOK.contains(current)) {
            History.add(this, "kicked", "tiktok · 10 minutes up");
            sendHome("10 minutes up");
        }
    };

    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            String p = current;
            if (p != null) enforce(p);
            handler.postDelayed(this, WATCH_MS);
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
        Config.seedDefaults(this);
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        for (InputMethodInfo i : imm.getEnabledInputMethodList()) imes.add(i.getPackageName());
        handler.postDelayed(watch, WATCH_MS);
        log("service on");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        int type = e.getEventType();

        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            if (pkg.equals(Config.IG) && pkg.equals(current)) checkReels();
            return;
        }
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;

        long now = SystemClock.elapsedRealtime();
        if (pkg.equals(SYSTEM_UI)) { lastSystemUiAt = now; return; }
        if (imes.contains(pkg) || pkg.equals(current)) return;

        String prev = current;
        current = pkg;
        log(prev + " -> " + pkg);
        if (pkg.equals(getPackageName())) return;
        if (pkg.equals(Config.IG)) reelsProbed = false;

        if (TIKTOK.contains(pkg) && now >= sessionEnd) {
            if (now - lastSystemUiAt < NOTIF_WINDOW_MS && Config.allowNotifications(this)) {
                startSession("notification");
                History.add(this, "session", "tiktok · from notification");
                Toast.makeText(this, "tiktok: 10 minutes", Toast.LENGTH_SHORT).show();
            } else {
                History.add(this, "blocked", "tiktok · opened from " + prev);
                sendHome("tiktok: links only");
                return;
            }
        }
        enforce(pkg);
    }

    /** Checks limits and downtime off the main thread (usage queries are slow-ish). */
    private void enforce(String pkg) {
        if (pkg.equals(getPackageName()) || Usage.ignored(this).contains(pkg)) return;
        bg.execute(() -> {
            String[] r = check(pkg);
            if (r != null) handler.post(() -> { if (pkg.equals(current)) block(pkg, r[0], r[1]); });
        });
    }

    /** {kind, reason} if pkg must be blocked right now, else null. */
    private String[] check(String pkg) {
        if (Config.granted(this, pkg)) return null;
        if (Config.distracting(this).contains(pkg) && Config.inDowntime(this)) {
            return new String[]{"downtime", "downtime until " + Ui.hhmm(Config.downtimeEnd(this))};
        }
        int lim = Config.limit(this, pkg);
        String cat = Usage.category(this, pkg);
        int catLim = Config.categoryLimit(this, cat);
        if (lim == 0 && catLim == 0) return null;
        Usage.Day today = Usage.today(this);
        if (lim > 0 && today.of(pkg) >= lim * 60_000L) return new String[]{"limit", lim + "m daily limit reached"};
        if (catLim > 0) {
            long sum = 0;
            for (var e : today.perApp().entrySet()) if (Usage.category(this, e.getKey()).equals(cat)) sum += e.getValue();
            if (sum >= catLim * 60_000L) return new String[]{"limit", cat + " apps: " + catLim + "m daily limit reached"};
        }
        return null;
    }

    private void block(String pkg, String kind, String reason) {
        log("blocked " + pkg + ": " + reason);
        History.add(this, kind, Usage.label(this, pkg) + " · " + reason);
        try {
            startActivity(new Intent(this, BlockActivity.class)
                    .putExtra("pkg", pkg).putExtra("reason", reason)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        } catch (RuntimeException ex) {
            sendHome(reason);
        }
    }

    /** Instagram's Reels tab is a bottom-bar tab with this view id; DMs and the feed stay usable. */
    private void checkReels() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastReelsCheck < 500 || !Config.blockReels(this)) return;
        lastReelsCheck = now;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        List<AccessibilityNodeInfo> tabs = root.findAccessibilityNodeInfosByViewId(Config.IG + ":id/clips_tab");
        if (!reelsProbed) { log("reels probe: clips_tab nodes " + tabs.size()); reelsProbed = true; }
        for (AccessibilityNodeInfo n : tabs) {
            if (n.isSelected()) {
                History.add(this, "reels", "instagram reels tab");
                performGlobalAction(GLOBAL_ACTION_BACK);
                Toast.makeText(this, "reels blocked", Toast.LENGTH_SHORT).show();
                return;
            }
        }
    }

    private void sendHome(String why) {
        log("home: " + why);
        performGlobalAction(GLOBAL_ACTION_HOME);
        Toast.makeText(this, why, Toast.LENGTH_SHORT).show();
    }

    static synchronized void log(String line) {
        String t = new SimpleDateFormat("HH:mm:ss", Locale.UK).format(new Date());
        LOG.addFirst(t + "  " + line);
        while (LOG.size() > 80) LOG.removeLast();
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        instance = null;
        handler.removeCallbacksAndMessages(null);
        bg.shutdownNow();
        super.onDestroy();
    }
}
