package com.ahmaeddev.studio.ide;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Application log: kept in memory, mirrored to a file and to Android's logcat. */
public final class LogStore {
    private LogStore() {}

    public static final int V = 0, D = 1, I = 2, W = 3, E = 4;
    private static final char[] CH = {'V', 'D', 'I', 'W', 'E'};
    private static final int MAX = 2000;

    public static final class Entry {
        public final long time;
        public final int level;
        public final String tag, msg;

        Entry(long time, int level, String tag, String msg) {
            this.time = time;
            this.level = level;
            this.tag = tag;
            this.msg = msg;
        }
    }

    private static final List<Entry> ring = new ArrayList<>();
    private static File file;

    public static synchronized void init(Context c) {
        file = new File(c.getFilesDir(), "logs/app.log");
        File dir = file.getParentFile();
        if (dir != null) dir.mkdirs();
        if (file.exists()) {
            try (BufferedReader r = new BufferedReader(new FileReader(file))) {
                String line;
                while ((line = r.readLine()) != null) {
                    String[] p = line.split("\t", 4);
                    if (p.length < 4) continue;
                    ring.add(new Entry(Long.parseLong(p[0]), Integer.parseInt(p[1]), p[2], p[3].replace("\\n", "\n")));
                }
            } catch (Exception ignored) {
                // a damaged log file just starts over
            }
            while (ring.size() > MAX) ring.remove(0);
        }
        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, ex) -> {
            e("Crash", "Uncaught exception in " + t.getName(), ex);
            Prefs.b("crashed_last", true);
            if (old != null) old.uncaughtException(t, ex);
        });
        i("App", "Started");
    }

    public static synchronized void add(int level, String tag, String msg) {
        Entry en = new Entry(System.currentTimeMillis(), level, tag, msg);
        ring.add(en);
        if (ring.size() > MAX) ring.remove(0);
        android.util.Log.println(new int[]{android.util.Log.VERBOSE, android.util.Log.DEBUG, android.util.Log.INFO,
                android.util.Log.WARN, android.util.Log.ERROR}[level], tag, msg);
        if (file == null) return;
        try {
            if (file.length() > 512 * 1024) rewrite();
            try (FileWriter w = new FileWriter(file, true)) {
                w.write(en.time + "\t" + en.level + "\t" + en.tag + "\t" + en.msg.replace("\n", "\\n") + "\n");
            }
        } catch (Exception ignored) {
            // logging must never crash the app
        }
    }

    private static void rewrite() throws java.io.IOException {
        int from = Math.max(0, ring.size() - 500);
        try (FileWriter w = new FileWriter(file, false)) {
            for (int i = from; i < ring.size(); i++) {
                Entry en = ring.get(i);
                w.write(en.time + "\t" + en.level + "\t" + en.tag + "\t" + en.msg.replace("\n", "\\n") + "\n");
            }
        }
    }

    public static void v(String t, String m) { add(V, t, m); }
    public static void d(String t, String m) { add(D, t, m); }
    public static void i(String t, String m) { add(I, t, m); }
    public static void w(String t, String m) { add(W, t, m); }
    public static void e(String t, String m) { add(E, t, m); }

    public static void e(String t, String m, Throwable ex) {
        StringWriter sw = new StringWriter();
        ex.printStackTrace(new PrintWriter(sw));
        add(E, t, m + "\n" + sw);
    }

    public static synchronized List<Entry> snapshot() {
        return new ArrayList<>(ring);
    }

    public static synchronized void clear() {
        ring.clear();
        if (file != null) file.delete();
    }

    public static char letter(int level) {
        return CH[Math.max(0, Math.min(4, level))];
    }

    public static String format(Entry en) {
        return new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(new Date(en.time)) + " " + letter(en.level) + "/" + en.tag + ": " + en.msg;
    }
}
