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
 * links-only apps (free time), downtime, helm focus, each budget's bank (see {@link Budget}),
 * category caps, and short form: time in instagram reels and youtube shorts is measured and
 * paid from the short-form bucket along with tiktok. Anything blocked lands on the learn screen.
 */
public class GateService extends AccessibilityService {
    static final long SESSION_MS = 10 * 60_000L;
    /** A launch this soon after a System UI window counts as a notification tap. */
    static final long NOTIF_WINDOW_MS = 2_000L;
    /** How often the app in front is re-checked against its limits. */
    static final long WATCH_MS = 20_000L;
    /** Warn when this much of the window's allowance is left (largest first); the last minute gets a Countdown. */
    static final long[] WARN_AT = {5 * 60_000L};
    static final long LAST_MINUTE = 60_000L;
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
    /** kind != null means blocked (id = the budget that ran out); otherwise what's left. */
    private record Verdict(String kind, String id, String reason, long remainingMs, float used) {}

    /** Short form inside instagram/youtube: whether a reel/short is on screen, since when (wall clock). */
    private boolean inShort;
    private long shortMark;
    /** Short form's bank when last computed, and the short-form time counted since then. */
    private volatile long shortLeft = Long.MAX_VALUE;
    private long shortSinceLeft;
    private boolean shortBlocked;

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
            if (inShort) refreshShortLeft();
            // widgets: each minute while a limited app is in front (its glass drains a grain a
            // minute), every five otherwise; never with the screen off
            boolean limitedInFront = p != null && Config.allowance(GateService.this, Config.budgetOf(GateService.this, p)) > 0;
            if (++ticks % (limitedInFront ? 3 : 15) == 0 && getSystemService(android.os.PowerManager.class).isInteractive()) Widgets.updateAll(GateService.this);
            handler.postDelayed(this, WATCH_MS);
        }
    };

    /** Screen off stops the short-form clock; unlock refreshes the widgets. */
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) { setShort(false); return; }
            Widgets.updateAll(c);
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
                    handler.post(() -> Config.refreshAll(GateService.this, "ticked #" + id));
                }
            });
            handler.postDelayed(this, 5 * 60_000L);
        }
    };

    /** Re-check shortly after the last event of a burst, so the final state is always seen. */
    private final Runnable shortCheck = this::checkShort;

    /** A playing reel/short sends no events, so also look every 1.5s while instagram or youtube is in front. */
    private final Runnable shortTick = new Runnable() {
        @Override
        public void run() {
            String p = current;
            if (p == null || !ShortForm.watches(GateService.this, p)) { setShort(false); return; }
            checkShort();
            handler.postDelayed(this, 1500);
        }
    };

    /** The app in front, as the service last saw it (null if the service is off). */
    static String inFront() {
        GateService s = instance;
        return s == null ? null : s.current;
    }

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
        // reconnects happen (uiautomator over adb triggers one), so start from a clean slate
        handler.removeCallbacksAndMessages(null);
        try { unregisterReceiver(screen); } catch (RuntimeException ignored) {}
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
            if (pkg.equals(current) && ShortForm.watches(this, pkg)) scheduleShortCheck();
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
        setShort(false); // banks reel time to the app being left, before current moves on
        Countdown.hide();
        current = pkg;
        log(prev + " -> " + pkg);
        if (prev != null && prev.equals(linkFgPkg)) flushLinkTime();
        if (pkg.equals(getPackageName())) return;
        if (ShortForm.watches(this, pkg)) { handler.removeCallbacks(shortTick); handler.post(shortTick); refreshShortLeft(); }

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
            History.add(this, v.kind(), Config.label(this, v.id()) + " · " + v.reason());
            toLearn(v.id(), pkg, v.kind(), v.reason());
            return;
        }
        // the last minute: a seconds countdown at the top of the app, then the block
        if (v.remainingMs() <= LAST_MINUTE) {
            Countdown.show(this, Config.label(this, v.id()), SystemClock.elapsedRealtime() + v.remainingMs(), () -> {
                enforce(pkg, false);
                handler.postDelayed(() -> { if (pkg.equals(current)) enforce(pkg, false); }, 3000); // usage stats can lag a moment
            });
            return;
        }
        if (v.remainingMs() <= LAST_MINUTE + WATCH_MS) { // the minute starts before the next watch: look again then
            handler.postDelayed(() -> { if (pkg.equals(current)) enforce(pkg, false); }, v.remainingMs() - LAST_MINUTE + 200);
        }
        // only speak up when time is actually running out, once per threshold per window
        String key = pkg + "@" + Config.windowKey();
        int done = warned.getOrDefault(key, 0);
        for (int i = WARN_AT.length - 1; i >= done; i--) {
            if (v.remainingMs() <= WARN_AT[i]) {
                warned.put(key, i + 1);
                Pill.show(this, Ui.HOURGLASS_END, Config.label(this, v.id()) + " · " + Ui.mins(v.remainingMs()) + " left",
                        Ui.RED_BRIGHT, v.used(), v.used(), false);
                return;
            }
        }
    }

    /** null when pkg has no restrictions, or is allowed with no limit to count down. */
    private Verdict check(String pkg) {
        if (sessionRemainingMs(pkg) > 0) return null;
        String id = Config.budgetOf(this, pkg);
        boolean limited = Config.allowance(this, id) > 0;
        String cat = Usage.category(this, pkg);
        int catLim = Config.categoryLimit(this, cat);
        if (!limited && catLim == 0) return null;
        if (Config.inDowntime(this)) {
            return new Verdict("downtime", id, "downtime until " + Ui.hhmm(Config.downtimeEnd(this)), 0, 1);
        }
        Helm.Status helm = Helm.cached();
        if (helm != null && helm.focus() != null && !Config.focusPassed(this, id, helm.focus())) {
            return new Verdict("focus", id, "you're meant to be on " + helm.focus().replace(" · ", ", "), 0, 1);
        }
        long remaining = Long.MAX_VALUE;
        float used = 0;
        if (limited) {
            Budget.Status b = Budget.status(this, id);
            if (b.left() <= 0) {
                String why = b.deposited() == 0 ? "the " + Config.windowLabel() + " refresh isn't earned yet"
                        : Ui.mins(b.used()) + " of " + Ui.mins(b.deposited()) + " used" + (Config.steep(this, id) ? " this window" : " today");
                return new Verdict("empty", id, why, 0, 1);
            }
            remaining = b.left();
            used = (float) b.used() / Math.max(1, b.deposited());
        }
        if (catLim > 0) {
            long sum = Budget.categoryUsed(this, cat, Usage.today(this));
            long l = catLim * 60_000L;
            if (sum >= l) return new Verdict("category", "cat:" + cat, cat + " apps: " + Ui.mins(l) + " a day, all used · resets at midnight", 0, 1);
            if (l - sum < remaining) { remaining = l - sum; used = (float) sum / l; }
        }
        return new Verdict(null, id, null, remaining, used);
    }

    /**
     * Sends whatever was blocked to the block screen, with why. id is the budget; pkg the app it
     * came from. On Android 11+ the app on screen is screenshotted first, so the block screen can
     * power it off like a CRT; the screen opens with no system transition either way.
     */
    void toLearn(String id, String pkg, String kind, String reason) {
        Runnable open = () -> {
            try {
                startActivity(new Intent(this, LearnActivity.class)
                        .putExtra("pkg", id).putExtra("app", pkg).putExtra("kind", kind).putExtra("reason", reason)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
            } catch (RuntimeException ex) {
                performGlobalAction(GLOBAL_ACTION_HOME);
            }
        };
        Countdown.hide();
        if (android.os.Build.VERSION.SDK_INT >= 30) screenshotThen(open);
        else open.run();
    }

    /** Screenshot the display into Crt, then run next (at most ~400ms later, whatever happens). */
    @android.annotation.TargetApi(30)
    private void screenshotThen(Runnable next) {
        boolean[] done = {false};
        Runnable once = () -> { if (!done[0]) { done[0] = true; next.run(); } };
        handler.postDelayed(once, 400);
        try {
            takeScreenshot(android.view.Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                @Override
                public void onSuccess(ScreenshotResult r) {
                    try (android.hardware.HardwareBuffer hb = r.getHardwareBuffer()) {
                        android.graphics.Bitmap hw = android.graphics.Bitmap.wrapHardwareBuffer(hb, r.getColorSpace());
                        if (hw != null) {
                            android.graphics.Bitmap soft = hw.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
                            hw.recycle();
                            if (soft != null) Crt.keep(android.graphics.Bitmap.createScaledBitmap(soft, soft.getWidth() / 2, soft.getHeight() / 2, true));
                        }
                    } catch (RuntimeException ignored) {
                    }
                    once.run();
                }

                @Override
                public void onFailure(int code) {
                    once.run();
                }
            });
        } catch (RuntimeException e) {
            once.run();
        }
    }

    private void scheduleShortCheck() {
        handler.removeCallbacks(shortCheck);
        handler.postDelayed(shortCheck, 250);
    }

    /** Recomputes short form's bank off the main thread; the 1.5s tick counts down from it. */
    private void refreshShortLeft() {
        if (!Config.shortOn(this)) { shortLeft = Long.MAX_VALUE; return; }
        bg.execute(() -> {
            long left = Budget.left(this, Config.SHORT);
            handler.post(() -> { shortLeft = left; shortSinceLeft = 0; });
        });
    }

    /** Starts or stops the short-form clock, banking the time so far into the app's short-form total. */
    private void setShort(boolean on) {
        long now = System.currentTimeMillis();
        if (inShort && current != null) {
            long ms = now - shortMark;
            Config.addShortMs(this, current, ms);
            shortSinceLeft += ms;
        }
        if (on != inShort) log((on ? "short form on " : "short form off ") + current);
        if (inShort && !on) Countdown.hide();
        inShort = on;
        shortMark = now;
        if (!on) shortBlocked = false;
    }

    /** Is a reel/short on screen? If so its time is short form's, and an empty bank closes it. */
    private void checkShort() {
        String pkg = current;
        if (pkg == null || !ShortForm.watches(this, pkg)) return;
        if (sessionRemainingMs(pkg) > 0) { setShort(false); return; } // a link's reel is free
        boolean on = ShortForm.onScreen(this, pkg);
        setShort(on); // also banks the time since the last look
        if (!on || shortBlocked) return;
        long left = shortLeft - shortSinceLeft;
        if (left > 0 && left <= LAST_MINUTE && !Countdown.showing())
            Countdown.show(this, "short form", SystemClock.elapsedRealtime() + left, null);
        if (left > 0) return;
        shortBlocked = true;
        log("short form empty: closing the reel in " + pkg);
        History.add(this, "empty", "short form · " + Usage.label(this, pkg));
        performGlobalAction(GLOBAL_ACTION_BACK); // so the app doesn't reopen on the reel
        handler.postDelayed(() -> toLearn(Config.SHORT, pkg, "empty", "short form's time is used"), 250);
    }

    static synchronized void log(String line) {
        String t = new SimpleDateFormat("HH:mm:ss", Locale.UK).format(new Date());
        LOG.addFirst(t + "  " + line);
        android.util.Log.i("h0urglass", line); // readable over adb: logcat -s h0urglass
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
