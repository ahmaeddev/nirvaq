package com.ahmaeddev.studio.core;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.PowerManager;
import android.provider.Settings;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * The permissions an IDE needs on a real device: the honest state of each one, and the system
 * screen that grants it.
 *
 * <p>Every check here reads the platform and every request opens the platform's own dialog, so a
 * screen that asks for something asks because the app really does not have it yet.</p>
 */
public final class Perm {
    private Perm() {}

    // ---- state ---------------------------------------------------------------------------

    /** True when the platform granted {@code p}; below API 23 the manifest already did. */
    public static boolean granted(Context c, String p) {
        if (Build.VERSION.SDK_INT < 23) return true;
        return c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    /** File access: All files access on Android 11+, the legacy storage pair below it. */
    public static boolean hasStorage(Context c) {
        return files(c);
    }

    /** File access: All files access on Android 11+, the legacy storage pair below it. */
    public static boolean files(Context c) {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return granted(c, Manifest.permission.WRITE_EXTERNAL_STORAGE);
    }

    /** A real write probe: can this app create a file inside {@code dir}? */
    public static boolean writable(File dir) {
        if (dir == null || !dir.isDirectory() || !dir.canRead()) return false;
        File probe = new File(dir, ".nirvaq-write-probe");
        try (OutputStream o = new FileOutputStream(probe)) {
            o.write("nirvaq".getBytes(Charset.forName("UTF-8")));
        } catch (Throwable t) {
            return false;
        }
        return probe.delete();
    }

    public static boolean battery(Context c) {
        if (Build.VERSION.SDK_INT < 23) return true;
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
    }

    public static boolean notifications(Context c) {
        if (Build.VERSION.SDK_INT < 33) return true;
        return granted(c, "android.permission.POST_NOTIFICATIONS");
    }

    public static boolean install(Context c) {
        if (Build.VERSION.SDK_INT < 26) return true;
        return c.getPackageManager().canRequestPackageInstalls();
    }

    /** One honest line per permission, for a settings row. */
    public static String summary(Context c) {
        return "Files " + (files(c) ? "granted" : "not granted")
                + " \u00B7 Battery " + (battery(c) ? "exempt" : "optimised")
                + " \u00B7 Notifications " + (notifications(c) ? "granted" : "not granted")
                + " \u00B7 Install " + (install(c) ? "allowed" : "not allowed");
    }

    // ---- requests ------------------------------------------------------------------------

    /** The runtime permissions still missing, for {@code requestPermissions} on this API level. */
    public static String[] runtime(Context c) {
        List<String> out = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) {
            add(out, c, "android.permission.POST_NOTIFICATIONS");
            add(out, c, "android.permission.READ_MEDIA_IMAGES");
            add(out, c, "android.permission.READ_MEDIA_VIDEO");
            add(out, c, "android.permission.READ_MEDIA_AUDIO");
        } else if (Build.VERSION.SDK_INT >= 30) {
            // Android 11 and 12 get file access through All files access; notifications do not exist yet
        } else if (Build.VERSION.SDK_INT >= 23) {
            add(out, c, Manifest.permission.READ_EXTERNAL_STORAGE);
            add(out, c, Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
        return out.toArray(new String[0]);
    }

    private static void add(List<String> out, Context c, String p) {
        if (!granted(c, p)) out.add(p);
    }

    /** Android 11+: the All files access screen for this app, or null below 11. */
    public static Intent filesIntent(Activity a) {
        if (Build.VERSION.SDK_INT < 30) return null;
        Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:" + a.getPackageName()));
        if (a.getPackageManager().resolveActivity(i, 0) != null) return i;
        return new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
    }

    /** The battery-optimisation exemption dialog for this app, or null below API 23. */
    public static Intent batteryIntent(Activity a) {
        if (Build.VERSION.SDK_INT < 23) return null;
        return new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:" + a.getPackageName()));
    }

    /** The "install unknown apps" screen, needed to install an APK this app built. */
    public static Intent installIntent(Activity a) {
        if (Build.VERSION.SDK_INT < 26) return null;
        return new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + a.getPackageName()));
    }
}
