package dev.zain.hourglass;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;
import android.content.Intent;

/** The learn widget: also receives its own answer/next taps. Drawing lives in {@link Widgets}. */
public class LearnWidget extends AppWidgetProvider {
    @Override
    public void onReceive(Context c, Intent i) {
        if (Widgets.ANSWER.equals(i.getAction()) || Widgets.NEXT.equals(i.getAction())) {
            PendingResult done = goAsync();
            new Thread(() -> {
                try { Widgets.handle(c, i); } finally { done.finish(); }
            }).start();
            return;
        }
        super.onReceive(c, i);
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        Widgets.updateAll(c);
    }

    @Override
    public void onDeleted(Context c, int[] ids) {
        Widgets.forget(c, ids);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) {
        Widgets.updateAll(c); // resized: redraw at the new size
    }
}
