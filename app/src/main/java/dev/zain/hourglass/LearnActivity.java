package dev.zain.hourglass;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.concurrent.Executors;

/** Something useful to do instead of scrolling: trivia practice and the interview-prep notes. */
public class LearnActivity extends Activity {
    private Ui ui;
    private LinearLayout col;
    private boolean animated;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        col = ui.column();
        setContentView(ui.page(col));
    }

    @Override
    protected void onResume() {
        super.onResume();
        render(Helm.cached(), null);
        Executors.newSingleThreadExecutor().execute(() -> {
            Helm.Status h = Helm.fetch();
            List<Notes.Note> notes = Notes.list(this);
            runOnUiThread(() -> render(h, notes));
        });
    }

    private void render(Helm.Status helm, List<Notes.Note> notes) {
        col.removeAllViews();
        LinearLayout head = ui.row();
        head.addView(ui.text("learn", 22, Ui.FG_BRIGHT, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView dash = ui.text("screen time ›", 12, Ui.FG_DIM, false);
        dash.setOnClickListener(v -> startActivity(new Intent(this, MainActivity.class)));
        head.addView(dash);
        col.addView(head);
        int[] p = Config.practiceToday(this);
        TextView sub = ui.text(p[0] == 0 ? "a few cards beats a few reels"
                : p[0] + " cards today · " + Math.round(100f * p[1] / p[0]) + "% right", 11, Ui.FG_DIM, false);
        sub.setPadding(0, ui.dp(6), 0, 0);
        col.addView(sub);

        if (helm != null && helm.now() != null) {
            ui.section(col, "helm");
            TextView now = ui.text(helm.now().replace(" · ", "\n"), 13, Ui.FG_BRIGHT, false);
            now.setLineSpacing(0, 1.2f);
            col.addView(now);
        }

        ui.section(col, "trivia");
        TextView play = ui.button("practice cards  ›", Ui.BLUE_BRIGHT);
        play.setOnClickListener(v -> startActivity(new Intent(this, QuizActivity.class)));
        ui.addButton(col, play);
        TextView deck = ui.text(Cards.size(this) + " cards: data structures, algorithms, java, python, c++, systems, big-o",
                10, Ui.FG_DIM, false);
        deck.setPadding(0, ui.dp(8), 0, 0);
        deck.setLineSpacing(0, 1.2f);
        col.addView(deck);

        ui.section(col, "read");
        if (notes == null) {
            col.addView(ui.text("loading…", 12, Ui.FG_DIM, false));
        } else {
            for (Notes.Note n : notes) {
                LinearLayout r = ui.row();
                r.setPadding(0, ui.dp(11), 0, ui.dp(11));
                TextView t = ui.text(n.title(), 14, Ui.FG, false);
                r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                TextView arrow = ui.text("›", 14, Ui.FG_DIM, false);
                arrow.setGravity(Gravity.END);
                r.addView(arrow);
                r.setOnClickListener(v -> startActivity(new Intent(this, ReaderActivity.class).putExtra("path", n.path())));
                col.addView(r);
            }
        }
        if (notes != null && !animated) {
            animated = true;
            Ui.stagger(col, ui.dp(10), 25);
        }
    }
}
