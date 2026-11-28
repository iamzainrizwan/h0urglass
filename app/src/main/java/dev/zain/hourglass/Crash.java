package dev.zain.hourglass;

import android.app.Application;
import android.content.Context;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Records crashes (and caught surprises) to files/crash.txt so the debug log can show them. */
public class Crash extends Application {
    private static Context app;

    @Override
    public void onCreate() {
        super.onCreate();
        app = this;
        Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            note("crash in " + t.getName(), e);
            if (prev != null) prev.uncaughtException(t, e);
        });
    }

    static void note(String where, Throwable e) {
        if (app == null) return;
        StringWriter sw = new StringWriter();
        e.printStackTrace(new PrintWriter(sw));
        String trace = sw.toString();
        if (trace.length() > 3000) trace = trace.substring(0, 3000);
        try (FileWriter w = new FileWriter(file(), true)) {
            w.write(new SimpleDateFormat("EEE HH:mm:ss", Locale.UK).format(new Date()) + "  " + where + "\n" + trace + "\n");
        } catch (Exception ignored) {
        }
    }

    static String read() {
        try {
            File f = file();
            if (!f.exists()) return "";
            String s = new String(Files.readAllBytes(f.toPath()));
            return s.length() > 6000 ? s.substring(s.length() - 6000) : s;
        } catch (Exception e) {
            return "";
        }
    }

    private static File file() {
        return new File(app.getFilesDir(), "crash.txt");
    }
}
