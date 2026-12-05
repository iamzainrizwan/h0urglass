package dev.zain.hourglass;

import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** The learn tab: a prompt with the streak, then {@link LearnContent}. */
final class LearnTab extends Page {
    private final LearnContent content;
    private List<Bank> due = new ArrayList<>();
    private int streak = -1;

    LearnTab(MainActivity s) {
        super(s);
        content = new LearnContent(s, ui);
    }

    @Override
    void show() {
        render();
        s.bg.execute(() -> {
            List<Bank> d = new ArrayList<>();
            for (String id : Bank.ids(s)) if (Config.refreshDue(s, id)) d.add(Bank.of(s, id));
            int st = LearnContent.streak(s);
            LearnContent.loadNotes(s);
            s.runOnUiThread(() -> { due = d; streak = st; render(); });
        });
    }

    @Override
    void render() {
        int y = scroll.getScrollY();
        col.removeAllViews();
        prompt("learn", "a few cards beats a few reels", streakView());
        content.build(col, null, due, this::render);
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    /** The streak, top right (see Streak). */
    View streakView() {
        return Streak.view(s, ui, streak);
    }
}
