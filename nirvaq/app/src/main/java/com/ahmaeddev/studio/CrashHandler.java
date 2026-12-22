package com.ahmaeddev.studio;

import android.app.ActivityManager;
import android.app.Application;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Process;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStreamReader;

/**
 * Catches everything that would otherwise kill the app silently and opens {@link com.ahmaeddev.studio.ide.LogsActivity}
 * with the report and a copy button.
 *
 * <p>The screen runs in its own process ({@code :crash}), because the process that crashed is about
 * to die: a normal Activity could never draw there.</p>
 */
public final class CrashHandler {
    private CrashHandler() {}

    public static final String EXTRA_TRACE = "trace";
    public static final String FILE_NAME = "last_crash.txt";

    public static void install(final Application app) {
        if (isCrashProcess()) return;
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                try {
                    String report = buildReport(app, t, e);
                    // saved first: if the screen cannot open now, the next launch shows it
                    save(app, report);
                    show(app, report);
                    // give the system time to start the :crash process before this one dies
                    Thread.sleep(900);
                } catch (Throwable failed) {
                    // the crash screen could not open: fall back to the system's own handling
                    if (previous != null) previous.uncaughtException(t, e);
                }
                // not handing over to the system handler: its "crash" clean-up can close our screen too
                Process.killProcess(Process.myPid());
                System.exit(10);
            }
        });
    }

    private static void show(Context c, String report) {
        // an Intent cannot carry a huge trace (StackOverflowError), so cut it
        if (report.length() > 60000) report = report.substring(0, 60000);
        Intent i = new Intent(c, com.ahmaeddev.studio.ide.LogsActivity.class);
        i.putExtra(EXTRA_TRACE, report);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        // after a crash the old screens are dead; on the next launch keep them so "close" returns there
        if (c instanceof Application) i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
        c.startActivity(i);
    }

    /**
     * Shows what the handler could not: a report saved but never displayed, or (Android 11+) a
     * native crash, ANR or out-of-memory kill, which never reach a Java exception handler.
     */
    public static void checkLastRun(Context c) {
        try {
            String report = load(c);
            if (Build.VERSION.SDK_INT >= 30) {
                ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
                for (ApplicationExitInfo x : am.getHistoricalProcessExitReasons(c.getPackageName(), 0, 10)) {
                    if (!c.getPackageName().equals(x.getProcessName())) continue;
                    SharedPreferences p = c.getSharedPreferences("crash", Context.MODE_PRIVATE);
                    if (x.getTimestamp() <= p.getLong("seen", 0)) break;
                    p.edit().putLong("seen", x.getTimestamp()).apply();
                    int r = x.getReason();
                    boolean bad = r == ApplicationExitInfo.REASON_CRASH
                            || r == ApplicationExitInfo.REASON_CRASH_NATIVE
                            || r == ApplicationExitInfo.REASON_ANR
                            || r == ApplicationExitInfo.REASON_INITIALIZATION_FAILURE
                            || (r == ApplicationExitInfo.REASON_LOW_MEMORY
                                && x.getImportance() <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND);
                    if (bad && report.isEmpty()) {
                        report = "AhmaedDev Studio " + version(c)
                                + "\n" + Build.MANUFACTURER + " " + Build.MODEL + " · Android " + Build.VERSION.RELEASE
                                + "\nexit reason: " + r + " (3=low memory, 4=crash, 5=native crash, 6=ANR, 7=init failure)"
                                + "\nstatus: " + x.getStatus()
                                + "\ndescription: " + x.getDescription()
                                + "\nmemory: rss " + x.getRss() + " KB\n";
                    }
                    break;
                }
            }
            if (!report.isEmpty()) show(c, report);
        } catch (Throwable ignored) {
        }
    }

    /** The last lines of this app's own log (no permission needed for our own entries). */
    public static String logcat() {
        try {
            java.lang.Process p = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-t", "200"});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            r.close();
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    public static void clear(Context c) {
        new File(c.getFilesDir(), FILE_NAME).delete();
    }

    /** The report the user copies: what failed, where, and on which device. */
    public static String buildReport(Context c, Thread t, Throwable e) {
        StringBuilder sb = new StringBuilder();
        sb.append("AhmaedDev Studio ").append(version(c)).append('\n');
        sb.append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
          .append(" · Android ").append(Build.VERSION.RELEASE)
          .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("thread: ").append(t == null ? "?" : t.getName()).append('\n');
        sb.append("--------\n");
        sb.append(Log.getStackTraceString(e));
        return sb.toString();
    }

    private static String version(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    public static void save(Context c, String report) {
        try {
            File f = new File(c.getFilesDir(), FILE_NAME);
            FileWriter w = new FileWriter(f, false);
            w.write(report);
            w.close();
        } catch (Exception ignored) {
        }
    }

    public static String load(Context c) {
        try {
            File f = new File(c.getFilesDir(), FILE_NAME);
            if (!f.isFile()) return "";
            BufferedReader r = new BufferedReader(new FileReader(f));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            r.close();
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** True inside the ":crash" process, where the handler must not be installed again. */
    static boolean isCrashProcess() {
        try {
            BufferedReader r = new BufferedReader(new FileReader("/proc/self/cmdline"));
            String line = r.readLine();
            r.close();
            return line != null && line.trim().endsWith(":crash");
        } catch (Exception e) {
            return false;
        }
    }
}
