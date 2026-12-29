package com.undefeated.volvisionmods;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** A Java crash leaves nothing in Android's exit reasons but the word "crash" (0.1.5's log). Its stack goes to user/crash-java.txt now,
 *  which the copied log shows, and then Android ends the process as before. Errors that the touch buttons catch go there too. */
final class JavaCrash {
    private static File file;
    private static int caught;

    static void install(Context c) {
        File ext = c.getExternalFilesDir(null);
        if (ext == null) return;
        file = new File(ext, "user/crash-java.txt");
        final Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            write("crashed", t, e);
            if (before != null) before.uncaughtException(t, e);
        });
    }
    /* UNDEFEATED 0.2.8: HyperOS watches the graphics memory of each app and, past 1.5 GB, throws RemoteServiceException into the app's
     * main thread ("used 2391460kB GpuMemory is greater than the monitoring threshold", 0.2.7's log on High): "Error occurred" and
     * the game is gone. The main thread's loop is run inside a catch: that one message is written to the log and the game goes on.
     * (Android may still end it a few seconds later; the real cure is less graphics memory, which 0.2.8 also does.) */
    static void survive() {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            while (true) {
                try { android.os.Looper.loop(); return; }
                catch (Throwable e) {
                    String m = String.valueOf(e.getMessage());
                    if (!e.getClass().getName().endsWith("RemoteServiceException") || !m.contains("GpuMemory")) throw e;
                    caught("Android's graphics memory watch", e);
                    gpuWarnings++;
                }
            }
        });
    }
    static volatile int gpuWarnings;
    /** an error that was caught and lived through: the first 5 of a run are written */
    static void caught(String where, Throwable e) { if (caught++ < 5) write("caught in " + where, Thread.currentThread(), e); }

    private static synchronized void write(String what, Thread t, Throwable e) {
        if (file == null) return;
        try {
            StringWriter w = new StringWriter();
            e.printStackTrace(new PrintWriter(w));
            String s = new SimpleDateFormat("dd.MM. HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + what + " (thread " + t.getName() + ")\n" + w + "\n";
            boolean append = file.length() < 64 * 1024;
            try (FileOutputStream o = new FileOutputStream(file, append)) { o.write(s.getBytes(StandardCharsets.UTF_8)); }
        } catch (Throwable ignored) { }
    }
}
