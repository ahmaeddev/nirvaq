package com.ahmaeddev.studio.core;

import android.content.Context;
import android.content.pm.PackageManager;

/**
 * Shizuku: another app on the phone holds adb-level access (granted once over wireless debugging)
 * and lends it to this one after the user agrees. With it the IDE can read every app's log, not
 * only its own — which is what "why did my app crash" needs.
 *
 * <p>Nothing here is required for a build: without Shizuku the IDE works exactly as before.</p>
 */
public final class ShizukuBridge {
    private ShizukuBridge() {}

    /** Shizuku installed on the device? */
    public static boolean installed(Context c) {
        try {
            c.getPackageManager().getPackageInfo("moe.shizuku.privileged.api", 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Shizuku running (started through adb or wireless debugging)? */
    public static boolean running() {
        try {
            Class<?> s = Class.forName("rikka.shizuku.Shizuku");
            Object binder = s.getMethod("getBinder").invoke(null);
            if (binder == null) return false;
            Object ping = s.getMethod("pingBinder").invoke(null);
            return ping instanceof Boolean && (Boolean) ping;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Already granted? */
    public static boolean granted() {
        try {
            Class<?> s = Class.forName("rikka.shizuku.Shizuku");
            Object v = s.getMethod("checkSelfPermission").invoke(null);
            return v instanceof Boolean && (Boolean) v;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Asks Shizuku for the permission; the answer arrives through the listener. */
    public static void request(Context c, int requestCode) {
        try {
            Class<?> s = Class.forName("rikka.shizuku.Shizuku");
            s.getMethod("requestPermission", int.class).invoke(null, requestCode);
        } catch (Throwable t) {
            UI.toast(c, "Shizuku is not running. Start it with wireless debugging first.");
        }
    }

    /** One line for the settings row. */
    public static String state(Context c) {
        if (!installed(c)) return "Shizuku is not installed";
        if (!running()) return "Installed, not running — start it from wireless debugging";
        if (!granted()) return "Running — tap to grant access";
        return "Connected — logs of every app are readable";
    }
}
