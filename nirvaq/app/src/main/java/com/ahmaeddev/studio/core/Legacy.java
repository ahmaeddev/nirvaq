package com.ahmaeddev.studio.core;

import android.os.Environment;

import java.io.File;

/**
 * One-time migration from the old "Buildora" install, so nobody loses projects by upgrading.
 *
 * <p>The app used to keep everything in /storage/emulated/0/Buildora, with a buildora.json inside
 * each project and a .buildora work folder. The rename moves all of that to the new names; when a
 * move is impossible (a read-only card, no permission yet) the old folder is still read, so the
 * projects stay visible instead of silently disappearing.</p>
 */
public final class Legacy {
    private Legacy() {}

    public static final String OLD_BASE = "Buildora";
    public static final String OLD_CONFIG = "buildora.json";
    public static final String OLD_WORK = ".buildora";

    private static boolean done;

    /** Called once from App.onCreate, before any project is listed. */
    public static void migrate() {
        if (done) return;
        done = true;
        try {
            File ext = Environment.getExternalStorageDirectory();
            File oldBase = new File(ext, OLD_BASE);
            File newBase = Project.baseDir();
            if (oldBase.isDirectory() && !newBase.exists()) {
                if (!oldBase.renameTo(newBase)) {
                    // cannot move: keep reading the old folder instead of showing an empty list
                    Project.legacyBaseDir = oldBase;
                }
            }
            for (File base : new File[]{newBase, oldBase}) {
                if (!base.isDirectory()) continue;
                File[] kids = base.listFiles();
                if (kids == null) continue;
                for (File d : kids) {
                    if (!d.isDirectory()) continue;
                    File oldCfg = new File(d, OLD_CONFIG);
                    File newCfg = new File(d, Project.CONFIG_NAME);
                    if (oldCfg.isFile() && !newCfg.exists()) oldCfg.renameTo(newCfg);
                    File oldWork = new File(d, OLD_WORK);
                    File newWork = new File(d, Project.WORK_NAME);
                    if (oldWork.isDirectory() && !newWork.exists()) oldWork.renameTo(newWork);
                }
            }
        } catch (Exception ignored) {
            // a failed migration must never stop the app from starting
        }
    }
}
