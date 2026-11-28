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

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
    /** Warn when this much time is left (largest first). */
    static final long[] WARN_AT = {5 * 60_000L, 60_000L};
    static final String SYSTEM_UI = "com.android.systemui";

    static final ArrayDeque<String> LOG = new ArrayDeque<>();
    static volatile GateService instance;
    private static volatile long sessionEnd;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Set<String> imes = new HashSet<>();
    /** How many WARN_AT thresholds have been announced for each app since it was opened. */
    private final Map<String, Integer> warned = new HashMap<>();
    private volatile String current;
    private long lastSystemUiAt = -NOTIF_WINDOW_MS;

    /** kind != null means blocked; otherwise remainingMs/used describe what's left. */
    private record Verdict(String kind, String reason, long remainingMs, float used, boolean bonus) {}

    private final Runnable kick = () -> {
        sessionEnd = 0;
        if (current != null && TIKTOK.contains(current)) {
            History.add(this, "kicked", "tiktok · 10 minutes up");
            sendHome(Ui.HOURGLASS_END, "tiktok · 10 minutes up");
        }
    };

    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            String p = current;
            if (p != null) enforce(p, false);
            handler.postDelayed(this, WATCH_MS);
        }
    };

    static long sessionRemainingMs() {
        return Math.max(0, sessionEnd - SystemClock.elapsedRealtime());
    }

    /** Banner from anywhere in the app (no-op if the service is off). */
    static void pill(String glyph, String text, int accent) {
        GateService s = instance;
        if (s != null) Pill.show(s, glyph, text, accent, 0, -1, false);
    }

    /** Called by LinkActivity just before it opens TikTok. */
    static void startSession(String why) {
        sessionEnd = SystemClock.elapsedRealtime() + SESSION_MS;
        log("session started: " + why);
        GateService s = instance;
        if (s != null) {
            s.handler.removeCallbacks(s.kick);
            s.handler.postDelayed(s.kick, SESSION_MS);
            Pill.show(s, Ui.HOURGLASS_START, "tiktok · 10m from a link", Ui.BLUE_BRIGHT, 0, -1, true);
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

        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (pkg.equals(Config.IG) && pkg.equals(current)) scheduleReelsCheck();
            return;
        }

        long now = SystemClock.elapsedRealtime();
        if (pkg.equals(SYSTEM_UI)) { lastSystemUiAt = now; return; }
        if (imes.contains(pkg) || pkg.equals(current)) return;

        String prev = current;
        current = pkg;
        log(prev + " -> " + pkg);
        if (pkg.equals(getPackageName())) return;
        if (pkg.equals(Config.IG)) { lastProbe = ""; handler.removeCallbacks(reelsTick); handler.post(reelsTick); }
        warned.remove(pkg);

        if (TIKTOK.contains(pkg) && now >= sessionEnd) {
            if (now - lastSystemUiAt < NOTIF_WINDOW_MS && Config.allowNotifications(this)) {
                History.add(this, "session", "tiktok · from notification");
                startSession("notification");
            } else {
                History.add(this, "blocked", "tiktok · opened from " + prev);
                sendHome(Ui.LINK, "tiktok · links only");
                return;
            }
        }
        enforce(pkg, true);
    }

    /** Checks limits and downtime off the main thread (usage queries are slow-ish). */
    private void enforce(String pkg, boolean opened) {
        if (pkg.equals(getPackageName()) || Usage.ignored(this).contains(pkg)) return;
        bg.execute(() -> {
            Verdict v = check(pkg);
            if (v != null) handler.post(() -> { if (pkg.equals(current)) act(pkg, v, opened); });
        });
    }

    private void act(String pkg, Verdict v, boolean opened) {
        String label = Usage.label(this, pkg);
        if (v.kind() != null) {
            block(pkg, v, !opened);
            return;
        }
        int accent = v.bonus() ? Ui.PURPLE_BRIGHT : Ui.RED;
        if (opened) {
            String text = label + " · " + Ui.mins(v.remainingMs()) + (v.bonus() ? " of extra time" : " left today");
            Pill.show(this, Ui.HOURGLASS_HALF, text, accent, 0, v.bonus() ? -1 : v.used(), true);
            return;
        }
        int done = warned.getOrDefault(pkg, 0);
        for (int i = done; i < WARN_AT.length; i++) {
            if (v.remainingMs() <= WARN_AT[i]) {
                warned.put(pkg, i + 1);
                if (i + 1 < WARN_AT.length && v.remainingMs() <= WARN_AT[i + 1]) continue; // skip straight to the tighter one
                Pill.show(this, Ui.HOURGLASS_END, label + " · " + Ui.mins(v.remainingMs()) + " left", Ui.RED_BRIGHT,
                        v.used(), v.used(), true);
                return;
            }
        }
    }

    /** null when pkg has no restrictions at all. */
    private Verdict check(String pkg) {
        long until = Config.grantedUntil(this, pkg);
        if (System.currentTimeMillis() < until) return new Verdict(null, null, until - System.currentTimeMillis(), 0, true);
        if (Config.distracting(this).contains(pkg) && Config.inDowntime(this)) {
            return new Verdict("downtime", "downtime until " + Ui.hhmm(Config.downtimeEnd(this)), 0, 1, false);
        }
        int lim = Config.limit(this, pkg);
        String cat = Usage.category(this, pkg);
        int catLim = Config.categoryLimit(this, cat);
        if (lim == 0 && catLim == 0) return null;
        Usage.Day today = Usage.today(this);
        long remaining = Long.MAX_VALUE;
        float used = 0;
        String reason = null;
        if (lim > 0) {
            long l = lim * 60_000L;
            remaining = l - today.of(pkg);
            used = (float) today.of(pkg) / l;
            reason = lim + "m daily limit reached";
        }
        if (catLim > 0) {
            long sum = 0;
            for (var e : today.perApp().entrySet()) if (Usage.category(this, e.getKey()).equals(cat)) sum += e.getValue();
            long l = catLim * 60_000L;
            if (l - sum < remaining) {
                remaining = l - sum;
                used = (float) sum / l;
                reason = cat + " apps: " + catLim + "m daily limit reached";
            }
        }
        if (remaining <= 0) return new Verdict("limit", reason, 0, 1, false);
        return new Verdict(null, null, remaining, used, false);
    }

    private void block(String pkg, Verdict v, boolean live) {
        log("blocked " + pkg + ": " + v.reason() + (live ? " (live)" : ""));
        History.add(this, v.kind(), Usage.label(this, pkg) + " · " + v.reason());
        try {
            startActivity(new Intent(this, BlockActivity.class)
                    .putExtra("pkg", pkg).putExtra("reason", v.reason()).putExtra("live", live)
                    .putExtra("downtime", "downtime".equals(v.kind()))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        } catch (RuntimeException ex) {
            sendHome(Ui.LOCK, v.reason());
        }
    }

    private String lastProbe = "";

    /** Re-check shortly after the last event of a burst, so the final state is always seen. */
    private final Runnable reelsCheck = this::checkReels;

    /** A playing reel sends no events, so also look every 1.5s while Instagram is in front. */
    private final Runnable reelsTick = new Runnable() {
        @Override
        public void run() {
            if (!Config.IG.equals(current)) return;
            checkReels();
            handler.postDelayed(this, 1500);
        }
    };

    private void scheduleReelsCheck() {
        handler.removeCallbacks(reelsCheck);
        handler.postDelayed(reelsCheck, 250);
    }
    private long lastReelsAction = -10_000;

    /**
     * Blocks Instagram's Reels *tab* (a reel opened from DMs has no selected tab, so it plays).
     * Two signals, either is enough: the tab's view id ends in clips_tab, or its
     * accessibility label is "Reels"; and it's selected. Every distinct tab-bar state is
     * written to the debug log so a changed Instagram layout can be diagnosed from the phone.
     */
    private void checkReels() {
        long now = SystemClock.elapsedRealtime();
        // after acting, give Instagram time to switch tabs before looking again (else a second
        // action lands while the old tab still reads as selected)
        if (now - lastReelsAction < 1500 || !Config.blockReels(this) || !Config.IG.equals(current)) return;

        List<AccessibilityNodeInfo> roots = new java.util.ArrayList<>();
        for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) {
            AccessibilityNodeInfo r = w.getRoot();
            if (r != null && r.getPackageName() != null && Config.IG.contentEquals(r.getPackageName())) roots.add(r);
        }
        if (roots.isEmpty()) {
            AccessibilityNodeInfo r = getRootInActiveWindow();
            if (r != null) roots.add(r);
        }

        StringBuilder probe = new StringBuilder();
        boolean onReels = false;
        AccessibilityNodeInfo home = null;
        java.util.ArrayDeque<AccessibilityNodeInfo> todo = new java.util.ArrayDeque<>(roots);
        int seen = 0;
        while (!todo.isEmpty() && seen++ < 1500) {
            AccessibilityNodeInfo n = todo.poll();
            String id = n.getViewIdResourceName();
            CharSequence desc = n.getContentDescription();
            String d = desc == null ? "" : desc.toString();
            if ((id != null && id.endsWith("feed_tab")) || d.equalsIgnoreCase("home")) home = n;
            // only the bottom bar's tabs: enough to diagnose, short enough to read
            boolean tabby = (id != null && id.endsWith("_tab")) || d.equalsIgnoreCase("reels");
            if (tabby) {
                String shortId = id == null ? "-" : id.substring(id.indexOf('/') + 1);
                probe.append(shortId);
                if (!d.isEmpty()) probe.append('"').append(d.length() > 14 ? d.substring(0, 14) : d).append('"');
                if (n.isSelected()) probe.append('*');
                probe.append(' ');
                boolean reelsTab = (id != null && id.endsWith("clips_tab")) || d.equalsIgnoreCase("reels");
                if (reelsTab && n.isSelected()) onReels = true;
            }
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo c = n.getChild(i);
                if (c != null) todo.add(c);
            }
        }
        String p = probe.toString().trim();
        if (!p.equals(lastProbe)) {
            lastProbe = p;
            log("ig " + (p.isEmpty() ? "(no tab/clips/reel nodes)" : p));
        }
        if (onReels) {
            lastReelsAction = now;
            // tap Instagram's own Home tab so you stay in the app; back would exit it when
            // Instagram opened straight onto Reels
            while (home != null && !home.isClickable()) home = home.getParent();
            boolean tapped = home != null && home.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            if (!tapped) performGlobalAction(GLOBAL_ACTION_BACK);
            log("reels blocked via " + (tapped ? "home tab" : "back"));
            History.add(this, "reels", "instagram reels tab");
            Pill.show(this, Ui.BAN, "reels blocked", Ui.RED_BRIGHT, 0, -1, false);
        }
    }

    private void sendHome(String glyph, String why) {
        log("home: " + why);
        performGlobalAction(GLOBAL_ACTION_HOME);
        Pill.show(this, glyph, why, Ui.RED_BRIGHT, 0, -1, false);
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
