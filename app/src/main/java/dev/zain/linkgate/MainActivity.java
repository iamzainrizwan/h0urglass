package dev.zain.linkgate;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Rice look (~/rice/palette.md): true black, BlexMono, red accent, no green. */
public class MainActivity extends Activity {
    static final int BG = 0xff000000, SURFACE = 0xff0a0a0a, SELECTION = 0xff1a1a1a, GREY0 = 0xff222222;
    static final int FG = 0xffe0e0e0, FG_BRIGHT = 0xffffffff, FG_MID = 0xffa0a0a0, FG_DIM = 0xff666666, COMMENT = 0xff444444;
    static final int RED = 0xffcc2222, RED_BRIGHT = 0xffff4444, CRIMSON_DARK = 0xff8b0000, BLUE_BRIGHT = 0xff5a9fd4;

    private Typeface mono, monoBold;
    private final Handler tick = new Handler(Looper.getMainLooper());
    private final Runnable refresher = new Runnable() {
        @Override
        public void run() {
            refresh();
            tick.postDelayed(this, 15_000);
        }
    };

    private TextView statusDot, statusText, enable, today, todaySub;
    private LinearLayout week, history;
    private TextView debugToggle, debugLog;

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(bold ? monoBold : mono);
        t.setIncludeFontPadding(false);
        return t;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private void section(LinearLayout col, String title) {
        LinearLayout r = row();
        r.setPadding(0, dp(28), 0, dp(12));
        r.addView(text("── " + title + " ", 12, COMMENT, false));
        View rule = new View(this);
        rule.setBackgroundColor(GREY0);
        r.addView(rule, new LinearLayout.LayoutParams(0, dp(1), 1));
        col.addView(r);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        mono = Typeface.createFromAsset(getAssets(), "BlexMonoNerdFontMono-Regular.ttf");
        monoBold = Typeface.createFromAsset(getAssets(), "BlexMonoNerdFontMono-Bold.ttf");
        getWindow().getDecorView().setBackgroundColor(BG);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // header: name left, status right
        LinearLayout head = row();
        head.addView(text("linkgate", 22, FG_BRIGHT, true), new LinearLayout.LayoutParams(0, -2, 1));
        statusDot = text("●", 12, RED, false);
        head.addView(statusDot);
        statusText = text("", 13, FG_MID, false);
        statusText.setPadding(dp(6), 0, 0, 0);
        head.addView(statusText);
        col.addView(head);

        TextView tag = text("tiktok via links only · 10 min per link", 11, FG_DIM, false);
        tag.setPadding(0, dp(6), 0, 0);
        col.addView(tag);

        enable = text("enable in accessibility settings  ›", 13, RED_BRIGHT, false);
        GradientDrawable box = new GradientDrawable();
        box.setStroke(dp(1), RED);
        box.setColor(SURFACE);
        enable.setBackground(box);
        enable.setGravity(Gravity.CENTER);
        enable.setPadding(dp(14), dp(14), dp(14), dp(14));
        enable.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, -2);
        ep.topMargin = dp(16);
        col.addView(enable, ep);

        section(col, "today");
        today = text("", 48, FG_BRIGHT, true);
        col.addView(today);
        todaySub = text("", 12, FG_MID, false);
        todaySub.setPadding(0, dp(8), 0, 0);
        col.addView(todaySub);

        section(col, "last 7 days");
        week = new LinearLayout(this);
        week.setOrientation(LinearLayout.VERTICAL);
        col.addView(week);

        section(col, "history");
        history = new LinearLayout(this);
        history.setOrientation(LinearLayout.VERTICAL);
        col.addView(history);

        section(col, "settings");
        CheckBox notif = new CheckBox(this);
        notif.setText("tiktok notifications can open it");
        notif.setTextColor(FG);
        notif.setTextSize(13);
        notif.setTypeface(mono);
        notif.setButtonTintList(ColorStateList.valueOf(RED));
        notif.setChecked(Prefs.allowNotifications(this));
        notif.setOnCheckedChangeListener((v, on) -> Prefs.setAllowNotifications(this, on));
        col.addView(notif);
        TextView hint = text("turn on if she sends them in tiktok dms", 11, FG_DIM, false);
        hint.setPadding(dp(32), 0, 0, 0);
        col.addView(hint);

        debugToggle = text("› debug log", 12, COMMENT, false);
        debugToggle.setPadding(0, dp(28), 0, dp(8));
        col.addView(debugToggle);
        debugLog = text("", 10, FG_DIM, false);
        debugLog.setTextIsSelectable(true);
        debugLog.setVisibility(View.GONE);
        col.addView(debugLog);
        debugToggle.setOnClickListener(v -> {
            boolean show = debugLog.getVisibility() != View.VISIBLE;
            debugLog.setVisibility(show ? View.VISIBLE : View.GONE);
            debugToggle.setText((show ? "⌄" : "›") + " debug log");
        });

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setClipToPadding(false);
        scroll.addView(col);
        // targetSdk 35 is edge-to-edge: pad by the status and nav bars ourselves
        scroll.setOnApplyWindowInsetsListener((v, in) -> {
            var bars = in.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(dp(20) + bars.left, dp(24) + bars.top, dp(20) + bars.right, dp(32) + bars.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        tick.post(refresher);
    }

    @Override
    protected void onPause() {
        tick.removeCallbacks(refresher);
        super.onPause();
    }

    private void refresh() {
        boolean on = GateService.instance != null;
        statusDot.setTextColor(on ? RED : COMMENT);
        statusText.setText(on ? "on" : "off");
        statusText.setTextColor(on ? FG : RED_BRIGHT);
        enable.setVisibility(on ? View.GONE : View.VISIBLE);

        List<History.Event> events = History.all(this);
        List<History.Day> days = History.lastWeek(events);

        History.Day d0 = days.get(0);
        today.setText(History.minutes(d0.screenMs()));
        long left = GateService.sessionRemainingMs();
        String sub = d0.links() + (d0.links() == 1 ? " link" : " links") + "  ·  " + d0.blocked() + " blocked";
        if (left > 0) sub += "  ·  " + History.minutes(left) + " left";
        todaySub.setText(sub);

        week.removeAllViews();
        long max = 1;
        for (History.Day d : days) max = Math.max(max, d.screenMs());
        for (History.Day d : days) {
            LinearLayout r = row();
            r.setPadding(0, dp(5), 0, dp(5));
            r.addView(text(d.label().toLowerCase(Locale.UK), 12, d == d0 ? FG : FG_DIM, false),
                    new LinearLayout.LayoutParams(dp(64), -2));

            LinearLayout track = new LinearLayout(this);
            track.setBackgroundColor(SELECTION);
            View fill = new View(this);
            fill.setBackgroundColor(d == d0 ? RED : CRIMSON_DARK);
            float f = (float) d.screenMs() / max;
            track.addView(fill, new LinearLayout.LayoutParams(0, -1, f));
            track.addView(new View(this), new LinearLayout.LayoutParams(0, -1, 1 - f));
            r.addView(track, new LinearLayout.LayoutParams(0, dp(6), 1));

            TextView val = text(History.minutes(d.screenMs()), 12, d == d0 ? FG : FG_MID, false);
            val.setGravity(Gravity.END);
            r.addView(val, new LinearLayout.LayoutParams(dp(56), -2));
            week.addView(r);
        }

        history.removeAllViews();
        SimpleDateFormat time = new SimpleDateFormat("EEE HH:mm", Locale.UK);
        int shown = 0;
        for (int i = events.size() - 1; i >= 0 && shown < 100; i--) {
            History.Event e = events.get(i);
            if (e.type().equals("screen")) continue;
            shown++;
            LinearLayout r = row();
            r.setPadding(0, dp(4), 0, dp(4));
            r.addView(text(time.format(new Date(e.at())).toLowerCase(Locale.UK), 11, FG_DIM, false),
                    new LinearLayout.LayoutParams(dp(84), -2));
            int c = switch (e.type()) {
                case "link" -> BLUE_BRIGHT;
                case "blocked", "reused" -> RED_BRIGHT;
                case "kicked" -> RED;
                default -> FG_MID;
            };
            r.addView(text(e.type(), 11, c, false), new LinearLayout.LayoutParams(dp(64), -2));
            TextView det = text(pretty(e), 11, FG, false);
            det.setSingleLine(true);
            det.setEllipsize(TextUtils.TruncateAt.END);
            r.addView(det, new LinearLayout.LayoutParams(0, -2, 1));
            history.addView(r);
        }
        if (shown == 0) history.addView(text("nothing yet", 12, FG_DIM, false));

        synchronized (GateService.class) {
            debugLog.setText(String.join("\n", GateService.LOG));
        }
    }

    /** URLs as host/path, package names as their last segment. */
    private static String pretty(History.Event e) {
        String d = e.detail();
        if (d.startsWith("http")) {
            Uri u = Uri.parse(d);
            return u.getHost() + u.getPath();
        }
        if (d.startsWith("opened from ")) {
            String pkg = d.substring(12);
            if (pkg.equals("null")) return "opened directly";
            return "from " + pkg.substring(pkg.lastIndexOf('.') + 1);
        }
        return d;
    }
}
