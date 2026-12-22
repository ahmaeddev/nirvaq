package com.ahmaeddev.studio.ide;

import android.app.Activity;
import android.content.Intent;

import com.ahmaeddev.studio.core.Perm;

/**
 * The one place that asks for what an IDE needs on a device, one system dialog at a time.
 *
 * <p>File access, the battery exemption and notification posting are three different system
 * screens, and a flow that needs a folder has to survive all of them before it can read or
 * write anything. Every step here advances only when the platform answers, so no dialog is
 * ever stacked on top of another one, and a flow that runs out of steps still ends.</p>
 */
public final class Perms {
    private Perms() {}

    public static final int RUNTIME = 4201;
    public static final int FILES = 4202;
    public static final int BATTERY = 4203;
    public static final int INSTALL = 4204;

    private static Runnable pending;
    private static boolean askedRuntime, askedFiles, askedBattery, askedInstall;

    /** Ask for everything that is still missing, then report the result as a snack. */
    public static void ask(Activity a) {
        ask(a, null);
    }

    /**
     * Ask for everything that is still missing and hand control back to {@code then} once the
     * last screen closes: the folder flow uses this so the pick is not lost while a permission
     * dialog is up.
     */
    public static void ask(Activity a, Runnable then) {
        if (a == null) {
            if (then != null) then.run();
            return;
        }
        pending = then;
        askedRuntime = askedFiles = askedBattery = askedInstall = false;
        step(a);
    }

    /** Continue the chain after one system screen answered; other request codes are ignored. */
    public static void result(Activity a, int code) {
        if (code != RUNTIME && code != FILES && code != BATTERY && code != INSTALL) return;
        step(a);
    }

    /** The live state of every permission this app asks for, for a settings row. */
    public static String summary(Activity a) {
        return Perm.summary(a);
    }

    private static void step(Activity a) {
        if (a == null || a.isFinishing()) {
            done(a);
            return;
        }
        if (!askedRuntime) {
            String[] missing = Perm.runtime(a);
            if (missing.length > 0) {
                askedRuntime = true;
                a.requestPermissions(missing, RUNTIME);
                return;
            }
        }
        if (!askedFiles) {
            Intent i = Perm.filesIntent(a);
            if (!Perm.files(a) && i != null) {
                askedFiles = true;
                try {
                    a.startActivityForResult(i, FILES);
                    return;
                } catch (Throwable ignored) {
                    // a device without that settings screen simply skips this step
                }
            }
        }
        if (!askedBattery) {
            Intent i = Perm.batteryIntent(a);
            if (!Perm.battery(a) && i != null) {
                askedBattery = true;
                try {
                    a.startActivityForResult(i, BATTERY);
                    return;
                } catch (Throwable ignored) {
                }
            }
        }
        if (!askedInstall) {
            Intent i = Perm.installIntent(a);
            if (!Perm.install(a) && i != null) {
                askedInstall = true;
                try {
                    a.startActivityForResult(i, INSTALL);
                    return;
                } catch (Throwable ignored) {
                }
            }
        }
        done(a);
    }

    private static void done(Activity a) {
        Runnable then = pending;
        pending = null;
        if (then != null) {
            try {
                then.run();
            } catch (Throwable t) {
                if (a != null) Ui.snack(a, "That flow could not continue: " + t);
            }
            return;
        }
        if (a != null) Ui.snack(a, Perm.summary(a));
    }
}
