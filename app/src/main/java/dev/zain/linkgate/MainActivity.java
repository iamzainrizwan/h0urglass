package dev.zain.linkgate;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Status, the one setting, and a log of app switches for tuning. */
public class MainActivity extends Activity {
    private TextView status;
    private TextView log;
    private TextView summary;
    private TextView history;

    private TextView heading(LinearLayout col, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.GRAY);
        col.addView(t);
        return t;
    }

    private TextView mono(LinearLayout col) {
        TextView t = new TextView(this);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextSize(12);
        t.setTextIsSelectable(true);
        col.addView(t);
        return t;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, pad * 2, pad, pad);
        col.setBackgroundColor(Color.BLACK);

        status = new TextView(this);
        status.setTextSize(18);
        col.addView(status);

        Button open = new Button(this);
        open.setText("open accessibility settings");
        open.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        col.addView(open);

        CheckBox notif = new CheckBox(this);
        notif.setText("let tiktok notifications open it (turn on if she sends in tiktok dms)");
        notif.setChecked(Prefs.allowNotifications(this));
        notif.setOnCheckedChangeListener((v, on) -> Prefs.setAllowNotifications(this, on));
        col.addView(notif);

        heading(col, "\ntiktok, last 7 days");
        summary = mono(col);
        heading(col, "\nhistory (links opened, blocks, cut-offs)");
        history = mono(col);
        heading(col, "\nrecent app switches (debug, since last restart)");
        log = mono(col);
        log.setTextSize(10);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.BLACK);
        scroll.addView(col);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean on = GateService.instance != null;
        status.setText(on ? "on: tiktok opens from links only, 10 min each, once per link per day" : "off: enable linkgate in accessibility settings");
        status.setTextColor(on ? Color.rgb(0x5f, 0xd7, 0x5f) : Color.rgb(0xd7, 0x00, 0x00));
        var events = History.all(this);
        StringBuilder sb = new StringBuilder();
        for (History.Day d : History.lastWeek(events)) {
            sb.append(String.format(java.util.Locale.UK, "%-7s %6s  %2d links  %2d blocked%n",
                    d.label(), History.minutes(d.screenMs()), d.links(), d.blocked()));
        }
        summary.setText(sb.toString().stripTrailing());
        var recent = History.recent(events, 150);
        history.setText(recent.isEmpty() ? "nothing yet" : String.join("\n", recent));
        synchronized (GateService.class) {
            log.setText(String.join("\n", GateService.LOG));
        }
    }
}
