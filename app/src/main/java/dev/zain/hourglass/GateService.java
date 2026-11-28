package dev.zain.hourglass;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Watches which app is in front and enforces the rules set in setup: link sessions for
 * links-only apps (which override their limit), per-window limits (four 6-hour windows, all
 * but midnight's earned per app), the morning gate, helm focus, downtime, and blocked sections
 * (Reels, Shorts). Anything blocked lands on the learn screen.
 */
public class GateService extends AccessibilityService {
    static final long SESSION_MS = 10 * 60_000L;
    /** A launch this soon after a System UI window counts as a notification tap. */
    static final long NOTIF_WINDOW_MS = 2_000L;
    /** How often the app in front is re-checked against its limits. */
    static final long WATCH_MS = 20_000L;
    /** Warn when this much of the window's allowance is left (largest first). */
    static final long[] WARN_AT = {5 * 60_000L, 60_000L};
    static final String SYSTEM_UI = "com.android.systemui";

    static final ArrayDeque<String> LOG = new ArrayDeque<>();
    static volatile GateService instance;
    /** Link sessions: package -> elapsedRealtime when its session ends. */
    private static final Map<String, Long> sessions = new ConcurrentHashMap<>();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Set<String> imes = new HashSet<>();
    /** How many WARN_AT thresholds have been announced per app, per window. */
    private final Map<String, Integer> warned = new HashMap<>();
    private volatile String current;
    private int ticks;
    private long lastSystemUiAt = -NOTIF_WINDOW_MS;
    private String lastProbe = "";
    private long lastSectionAction = -10_000;

    /** kind != null means blocked; otherwise remainingMs/used describe what's left in the window. */
    private record Verdict(String kind, String reason, long remainingMs, float used) {}

    /** Wall-clock start of the app in front being on screen during its link session (that time is free). */
    private long linkFgStart;
    private String linkFgPkg;

    private void flushLinkTime() {
        if (linkFgStart == 0 || linkFgPkg == null) return;
        Config.addLinkMs(this, linkFgPkg, System.currentTimeMillis() - linkFgStart);
        linkFgStart = 0;
        linkFgPkg = null;
    }

    /** Ends any link sessions that have run out; if you're in that app, back to its allowance. */
    private final Runnable kick = () -> {
        long now = SystemClock.elapsedRealtime();
        for (var e : new HashMap<>(sessions).entrySet()) {
            if (e.getValue() > now) continue;
            sessions.remove(e.getKey());
            if (e.getKey().equals(current)) {
                flushLinkTime();
                String label = Usage.label(this, e.getKey());
                History.add(this, "kicked", label + " · link's 10 minutes up");
                Pill.show(this, Ui.HOURGLASS_END, label + " · link time over", Ui.RED_BRIGHT, 0, -1, false);
                enforce(e.getKey(), false);
            }
        }
    };

    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            String p = current;
            if (p != null) enforce(p, false);
            // widgets: about once a minute, only while the screen is on
            if (++ticks % 3 == 0 && getSystemService(android.os.PowerManager.class).isInteractive()) Widgets.updateAll(GateService.this);
            handler.postDelayed(this, WATCH_MS);
        }
    };

    /** Screen off/unlock: the first unlock after a long gap (sleep) starts the morning gate. */
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            long now = System.currentTimeMillis();
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) { Config.setScreenOff(c, now); return; }
            Widgets.updateAll(c);
            if (!Config.morningOn(c)) return;
            long off = Config.screenOff(c);
            int m = Config.minutesOfDay(now);
            boolean morningish = m >= 4 * 60 && m < 14 * 60; // a long gap in the afternoon isn't waking up
            if (off > 0 && now - off >= Config.MORNING_GAP_MS && morningish) {
                Config.setScreenOff(c, 0);
                Config.startMorning(c);
                log("morning gate: screen was off " + Ui.mins(now - off));
                toLearn(null, "morning", "good morning");
            }
        }
    };

    /** Every 5 minutes: back up once a day, refresh helm (focus blocks), and pay the window on a tick. */
    private final Runnable helmPoll = new Runnable() {
        @Override
        public void run() {
            bg.execute(() -> {
                Backup.daily(GateService.this);
                Helm.Status s = Helm.fetch(GateService.this);
                if (s == null) return;
                Set<Integer> fresh = Config.newTicks(GateService.this, s.done());
                if (!fresh.isEmpty()) {
                    int id = fresh.iterator().next();
                    handler.post(() -> Config.payAll(GateService.this, "ticked #" + id));
                }
            });
            handler.postDelayed(this, 5 * 60_000L);
        }
    };

    /** Re-check shortly after the last event of a burst, so the final state is always seen. */
    private final Runnable sectionCheck = this::checkSections;

    /** A playing reel/short sends no events, so also look every 1.5s while such an app is in front. */
    private final Runnable sectionTick = new Runnable() {
        @Override
        public void run() {
            String p = current;
            if (p == null || !Sections.anyOn(GateService.this, p)) return;
            checkSections();
            handler.postDelayed(this, 1500);
        }
    };

    static long sessionRemainingMs(String pkg) {
        Long end = sessions.get(pkg);
        return end == null ? 0 : Math.max(0, end - SystemClock.elapsedRealtime());
    }

    /** The app with a running link session, if any (for the main screen). */
    static String activeSession() {
        for (String p : sessions.keySet()) if (sessionRemainingMs(p) > 0) return p;
        return null;
    }

    /** Banner from anywhere in the app (no-op if the service is off). */
    static void pill(String glyph, String text, int accent) {
        GateService s = instance;
        if (s != null) Pill.show(s, glyph, text, accent, 0, -1, false);
    }

    /** Called by LinkActivity just before it opens a links-only app. */
    static void startSession(Context c, String pkg, String why) {
        sessions.put(pkg, SystemClock.elapsedRealtime() + SESSION_MS);
        log("session started for " + pkg + ": " + why);
        GateService s = instance;
        if (s != null) {
            s.handler.postDelayed(s.kick, SESSION_MS + 500);
            Pill.show(s, Ui.HOURGLASS_START, Usage.label(c, pkg) + " · 10m from a link", Ui.BLUE_BRIGHT, 0, -1, true);
        }
    }

    @Override
    protected void onServiceConnected() {
        instance = this;
        Config.seedDefaults(this);
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        for (InputMethodInfo i : imm.getEnabledInputMethodList()) imes.add(i.getPackageName());
        handler.postDelayed(watch, WATCH_MS);
        handler.post(helmPoll);
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(screen, f);
        log("service on");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        int type = e.getEventType();

        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (pkg.equals(current) && Sections.anyOn(this, pkg)) scheduleSectionCheck();
            return;
        }

        long now = SystemClock.elapsedRealtime();
        if (pkg.equals(SYSTEM_UI)) { lastSystemUiAt = now; return; }
        if (imes.contains(pkg) || pkg.equals(current)) return;
        // our own banners are windows too: only our activities count as "being in h0urglass",
        // otherwise every banner made the app underneath look freshly opened
        if (pkg.equals(getPackageName())) {
            CharSequence cls = e.getClassName();
            if (cls == null || !cls.toString().endsWith("Activity")) return;
        }

        String prev = current;
        current = pkg;
        log(prev + " -> " + pkg);
        if (prev != null && prev.equals(linkFgPkg)) flushLinkTime();
        if (pkg.equals(getPackageName())) return;
        if (Sections.anyOn(this, pkg)) { lastProbe = ""; handler.removeCallbacks(sectionTick); handler.post(sectionTick); }

        if (Config.linksOnly(this, pkg)) {
            if (sessionRemainingMs(pkg) == 0 && now - lastSystemUiAt < NOTIF_WINDOW_MS && Config.allowNotifications(this)) {
                History.add(this, "session", Usage.label(this, pkg) + " · from notification");
                startSession(this, pkg, "notification");
            }
            if (sessionRemainingMs(pkg) > 0) { // a link: the limit doesn't apply, and the time is free
                linkFgStart = System.currentTimeMillis();
                linkFgPkg = pkg;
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
        if (v.kind() != null) {
            log("blocked " + pkg + ": " + v.reason());
            History.add(this, v.kind(), Usage.label(this, pkg) + " · " + v.reason());
            toLearn(pkg, v.kind(), v.reason());
            return;
        }
        // only speak up when time is actually running out, once per threshold per window
        String key = pkg + "@" + Config.windowKey();
        int done = warned.getOrDefault(key, 0);
        for (int i = WARN_AT.length - 1; i >= done; i--) {
            if (v.remainingMs() <= WARN_AT[i]) {
                warned.put(key, i + 1);
                Pill.show(this, Ui.HOURGLASS_END, Usage.label(this, pkg) + " · " + Ui.mins(v.remainingMs()) + " left",
                        Ui.RED_BRIGHT, v.used(), v.used(), false);
                return;
            }
        }
    }

    /** null when pkg has no restrictions, or is allowed with no limit to count down. */
    private Verdict check(String pkg) {
        if (Config.granted(this, pkg)) return null;
        if (sessionRemainingMs(pkg) > 0) return null;
        if (Config.distracting(this).contains(pkg) && Config.inDowntime(this)) {
            return new Verdict("downtime", "downtime until " + Ui.hhmm(Config.downtimeEnd(this)), 0, 1);
        }
        int lim = Config.limit(this, pkg);
        String cat = Usage.category(this, pkg);
        int catLim = Config.categoryLimit(this, cat);
        boolean restricted = lim > 0 || catLim > 0 || Config.linksOnly(this, pkg) || Config.distracting(this).contains(pkg);
        if (!restricted) return null;
        if (Config.morningActive(this)) {
            return new Verdict("morning", "morning gate · 5 cards, or it opens at " + Ui.hhmm(Config.minutesOfDay(Config.morningUntil(this))), 0, 1);
        }
        Helm.Status helm = Helm.cached();
        if (helm != null && helm.focus() != null) {
            return new Verdict("focus", "you're meant to be on " + helm.focus().replace(" · ", ", "), 0, 1);
        }
        if (lim == 0 && catLim == 0) return null;
        long now = System.currentTimeMillis();
        Usage.Day win = Usage.compute(this, Config.windowStart(now), now);
        long mine = Math.max(0, win.of(pkg) - Config.linkMs(this, pkg)); // link time is free
        String refreshAt = Ui.hhmm(Config.window() * Config.WINDOW_HOURS * 60);
        // time banked from earlier windows can be spent before this one is earned
        boolean paid = Config.windowPaid(this, pkg);
        long carry = lim > 0 ? Config.carryMs(this, pkg) : 0;
        if (!paid && mine >= carry) {
            return new Verdict("refresh", (carry > 0 ? "banked time used · " : "") + "the " + refreshAt + " refresh isn't earned yet", 0, 1);
        }
        String next = Ui.hhmm((Config.window() + 1) * Config.WINDOW_HOURS * 60);
        long remaining = Long.MAX_VALUE;
        float used = 0;
        String reason = null;
        if (lim > 0) {
            long l = Config.allowanceMs(this, pkg);
            remaining = l - mine;
            used = (float) mine / Math.max(1, l);
            reason = Ui.mins(l) + " used this window" + (carry > 0 ? " (" + Ui.mins(carry) + " banked)" : "") + " · refreshes " + next;
        }
        if (catLim > 0) {
            long sum = 0;
            for (var e : win.perApp().entrySet()) if (Usage.category(this, e.getKey()).equals(cat)) sum += e.getValue();
            long l = catLim * 60_000L;
            if (l - sum < remaining) {
                remaining = l - sum;
                used = (float) sum / l;
                reason = cat + " apps: " + catLim + "m used this window · refreshes " + next;
            }
        }
        if (remaining <= 0) return new Verdict("limit", reason, 0, 1);
        return new Verdict(null, null, remaining, used);
    }

    /** Sends whatever was blocked to the learn screen, with why. */
    void toLearn(String pkg, String kind, String reason) {
        try {
            startActivity(new Intent(this, LearnActivity.class)
                    .putExtra("pkg", pkg).putExtra("kind", kind).putExtra("reason", reason)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        } catch (RuntimeException ex) {
            performGlobalAction(GLOBAL_ACTION_HOME);
        }
        if (pkg != null) Pill.show(this, Ui.LOCK, Usage.label(this, pkg) + " · blocked", Ui.RED_BRIGHT, 0, -1, false);
    }

    private void scheduleSectionCheck() {
        handler.removeCallbacks(sectionCheck);
        handler.postDelayed(sectionCheck, 250);
    }

    /**
     * Blocks an app's switched-on sections (see {@link Sections}): if its tab is selected, tap the
     * app's home tab instead (or press back). A reel or short opened from a chat has no selected
     * tab, so it still plays. Every distinct tab-bar state goes to the debug log, so a changed
     * layout can be diagnosed from the phone.
     */
    private void checkSections() {
        String pkg = current;
        long now = SystemClock.elapsedRealtime();
        if (pkg == null || now - lastSectionAction < 1500) return;
        List<Sections.Section> on = new ArrayList<>();
        for (Sections.Section s : Sections.forApp(pkg)) if (Config.sectionOn(this, s.id())) on.add(s);
        if (on.isEmpty()) return;

        List<AccessibilityNodeInfo> roots = new ArrayList<>();
        for (AccessibilityWindowInfo w : getWindows()) {
            AccessibilityNodeInfo r = w.getRoot();
            if (r != null && r.getPackageName() != null && pkg.contentEquals(r.getPackageName())) roots.add(r);
        }
        if (roots.isEmpty()) {
            AccessibilityNodeInfo r = getRootInActiveWindow();
            if (r != null) roots.add(r);
        }

        StringBuilder probe = new StringBuilder();
        Sections.Section hit = null;
        AccessibilityNodeInfo home = null;
        ArrayDeque<AccessibilityNodeInfo> todo = new ArrayDeque<>(roots);
        int seen = 0;
        while (!todo.isEmpty() && seen++ < 1500) {
            AccessibilityNodeInfo n = todo.poll();
            String id = n.getViewIdResourceName();
            CharSequence desc = n.getContentDescription();
            String d = desc == null ? "" : desc.toString();
            for (Sections.Section s : on) {
                if (matches(id, d, s.homeIds(), s.homeDescs())) home = n;
                if (n.isSelected() && matches(id, d, s.ids(), s.descs())) hit = s;
            }
            if ((id != null && (id.endsWith("_tab") || id.contains("pivot"))) || !d.isEmpty() && d.length() <= 12 && n.isClickable()) {
                probe.append(id == null ? "-" : id.substring(id.indexOf('/') + 1));
                if (!d.isEmpty()) probe.append('"').append(d).append('"');
                if (n.isSelected()) probe.append('*');
                probe.append(' ');
            }
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo c = n.getChild(i);
                if (c != null) todo.add(c);
            }
        }
        String p = probe.toString().trim();
        if (!p.equals(lastProbe)) {
            lastProbe = p;
            String tag = pkg.substring(pkg.lastIndexOf('.') + 1);
            log(tag + " " + (p.isEmpty() ? "(no tab nodes)" : p.length() > 400 ? p.substring(0, 400) : p));
        }
        if (hit != null) {
            lastSectionAction = now;
            while (home != null && !home.isClickable()) home = home.getParent();
            boolean tapped = home != null && home.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            if (!tapped) performGlobalAction(GLOBAL_ACTION_BACK);
            String label = Usage.label(this, pkg) + " " + hit.label();
            log(label + " blocked via " + (tapped ? "home tab" : "back"));
            History.add(this, "reels", label);
            Pill.show(this, Ui.BAN, label + " blocked", Ui.RED_BRIGHT, 0, -1, false);
        }
    }

    private static boolean matches(String id, String desc, String[] ids, String[] descs) {
        if (id != null) for (String s : ids) if (id.endsWith(s)) return true;
        for (String s : descs) if (desc.equalsIgnoreCase(s)) return true;
        return false;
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
        try { unregisterReceiver(screen); } catch (RuntimeException ignored) {}
        handler.removeCallbacksAndMessages(null);
        bg.shutdownNow();
        super.onDestroy();
    }
}
