package dev.zain.hourglass;

import android.widget.LinearLayout;

/** One of setup's steps (decks, notes, helm, links, apps) as a page pushed from settings. */
final class StepPage extends Page {
    interface Build { void into(Steps st, LinearLayout col); }

    private final String name, sub;
    private final Build build;

    StepPage(MainActivity s, String name, String sub, Build build) {
        super(s);
        this.name = name;
        this.sub = sub;
        this.build = build;
    }

    @Override
    void render() {
        int y = scroll.getScrollY();
        col.removeAllViews();
        back();
        prompt(name, sub, null);
        s.steps.openApp = id -> s.push(new AppPage(s, id));
        build.into(s.steps, col);
        scroll.post(() -> scroll.scrollTo(0, y));
    }
}
