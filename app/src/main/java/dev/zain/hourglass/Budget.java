package dev.zain.hourglass;

import android.content.Context;

/**
 * What a budget (an app, or {@link Config#SHORT}) has left. Deposits are the refreshes earned
 * (midnight's free) and boosts taken today; spending is the budget's screen time, less time
 * from links (free) and, for instagram and youtube, time in reels/shorts (short form pays it).
 * A normal bank runs all day and empties at midnight; a steep one empties every window.
 */
final class Budget {
    record Status(long left, long deposited, long used) {}

    /** The pure arithmetic: deposits per window today, and what was used over the bank's span. */
    static long balance(boolean steep, int cur, long[] deposits, long used) {
        long in = 0;
        for (int w = steep ? cur : 0; w <= cur; w++) in += deposits[w];
        return in - used;
    }

    static Status status(Context c, String id) {
        long now = System.currentTimeMillis();
        int cur = Config.window();
        boolean steep = Config.steep(c, id);
        long allow = Config.allowance(c, id) * 60_000L;
        long[] dep = new long[Config.WINDOWS];
        for (int w = 0; w <= cur; w++) {
            dep[w] = (Config.refreshed(c, id, w) ? allow : 0) + Config.boostMinutesIn(c, id, w) * 60_000L;
        }
        long from = steep ? Config.windowStart(now) : Usage.dayStart(0);
        long used = used(c, id, Usage.compute(c, from, now), steep ? cur : 0, cur);
        long in = balance(steep, cur, dep, 0);
        return new Status(in - used, in, used);
    }

    static long left(Context c, String id) {
        return status(c, id).left();
    }

    /** id's spending in d, which covers windows fromW..toW of today. */
    static long used(Context c, String id, Usage.Day d, int fromW, int toW) {
        String day = Usage.iso(System.currentTimeMillis());
        long sum = 0;
        if (Config.SHORT.equals(id)) {
            for (String t : Known.TIKTOK) {
                sum += d.of(t);
                for (int w = fromW; w <= toW; w++) sum -= Config.linkMs(c, t, day, w);
            }
            for (int w = fromW; w <= toW; w++) sum += Config.shortMs(c, Config.IG, day, w) + Config.shortMs(c, Config.YT, day, w);
        } else {
            sum = d.of(id);
            for (int w = fromW; w <= toW; w++) sum -= Config.linkMs(c, id, day, w) + Config.shortMs(c, id, day, w);
        }
        return Math.max(0, sum);
    }

    /** Minutes used today across every app in cat. */
    static long categoryUsed(Context c, String cat, Usage.Day today) {
        long sum = 0;
        for (var e : today.perApp().entrySet()) if (Usage.category(c, e.getKey()).equals(cat)) sum += e.getValue();
        return sum;
    }

    private Budget() {}
}
