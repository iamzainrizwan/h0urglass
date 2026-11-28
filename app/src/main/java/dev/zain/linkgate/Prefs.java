package dev.zain.linkgate;

import android.content.Context;

final class Prefs {
    private static final String NAME = "linkgate";
    private static final String ALLOW_NOTIF = "allow_notifications";

    static boolean allowNotifications(Context c) {
        return c.getSharedPreferences(NAME, Context.MODE_PRIVATE).getBoolean(ALLOW_NOTIF, false);
    }

    static void setAllowNotifications(Context c, boolean v) {
        c.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putBoolean(ALLOW_NOTIF, v).apply();
    }
}
