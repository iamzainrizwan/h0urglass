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

        TextView head = new TextView(this);
        head.setText("\nrecent app switches");
        head.setTextColor(Color.GRAY);
        col.addView(head);

        log = new TextView(this);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextSize(11);
        log.setTextIsSelectable(true);
        col.addView(log);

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
        synchronized (GateService.class) {
            log.setText(String.join("\n", GateService.LOG));
        }
    }
}
