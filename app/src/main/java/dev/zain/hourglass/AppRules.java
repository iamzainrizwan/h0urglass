package dev.zain.hourglass;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/** One budget's rules as a pick list (shared by setup and the main screen); each pick reopens it. */
final class AppRules {
    static void menu(Context c, Ui ui, String id, Runnable done) {
        List<String> items = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        int allow = Config.allowance(c, id);
        items.add("minutes per refresh: " + (allow == 0 ? "no limit" : allow + "m"));
        acts.add(() -> pick(ui, Config.label(c, id) + " · minutes per refresh", Config.LIMIT_CHOICES, allow, "no limit", "m",
                v -> Config.setAllowance(c, id, v), () -> menu(c, ui, id, done)));
        if (allow > 0) {
            boolean steep = Config.steep(c, id);
            items.add("steep: " + (steep ? "on · bank empties every window" : "off"));
            acts.add(() -> { Config.setSteep(c, id, !steep); menu(c, ui, id, done); });
            int cards = Config.cards(c, id), miss = Config.missCost(c, id);
            items.add("cards per refresh: " + cards);
            acts.add(() -> pick(ui, "cards per refresh", Config.CARD_CHOICES, cards, null, " cards",
                    v -> Config.setCards(c, id, v), () -> menu(c, ui, id, done)));
            items.add("extra cards per wrong guess: " + (miss == 0 ? "none" : "+" + miss));
            acts.add(() -> pick(ui, "extra cards per wrong guess (above 0 = steep)", Config.MISS_CHOICES, miss, "none", "",
                    v -> Config.setMissCost(c, id, v), () -> menu(c, ui, id, done)));
        }
        // links-only is per app: short form's is tiktok's
        List<String> linkable = new ArrayList<>();
        if (!Config.SHORT.equals(id) && Known.linkable(id)) linkable.add(id);
        if (Config.SHORT.equals(id)) for (String t : Known.TIKTOK) if (c.getPackageManager().getLaunchIntentForPackage(t) != null) linkable.add(t);
        for (String p : linkable) {
            boolean on = Config.linksOnly(c, p);
            items.add((linkable.size() > 1 || !p.equals(id) ? Usage.label(c, p) + " " : "") + "links from chats give 10m free: " + (on ? "on" : "off"));
            acts.add(() -> { Config.setLinksOnly(c, p, !on); menu(c, ui, id, done); });
        }
        items.add("done");
        acts.add(done);
        String title = Config.SHORT.equals(id) ? "short form · tiktok, reels, shorts" : Config.label(c, id);
        ui.menu(title, items.toArray(new String[0]), -1, i -> acts.get(i).run());
    }

    private interface Set { void to(int v); }

    private static void pick(Ui ui, String title, int[] choices, int cur, String zero, String unit, Set set, Runnable then) {
        String[] labels = new String[choices.length];
        int at = -1;
        for (int i = 0; i < choices.length; i++) {
            labels[i] = choices[i] == 0 && zero != null ? zero : choices[i] + unit;
            if (choices[i] == cur) at = i;
        }
        ui.menu(title, labels, at, i -> { set.to(choices[i]); then.run(); });
    }

    private AppRules() {}
}
