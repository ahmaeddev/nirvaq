package com.ahmaeddev.studio.build;

import android.content.Context;

import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Net;
import com.ahmaeddev.studio.core.Project;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * A library someone adds by hand: a {@code .jar} or an {@code .aar} copied (or downloaded) into a
 * folder the build already reads.
 *
 * <p>This adds nothing to the build's own handling of libraries. {@code core.Project.detectLayout}
 * already declares {@code <root>/libs}, {@code <root>/app/libs} and {@code <srcRoot>/libs} as library
 * folders, and {@code BuildEngine.resolveLibs} reads every {@code .jar} in them and, for every
 * {@code .aar}, unpacks it once and merges what it holds: {@code classes.jar} joins the compile
 * classpath and the dex step, {@code res/} is merged with the project's resources, {@code
 * AndroidManifest.xml} is merged into the manifest, {@code assets/}, {@code jni/} and {@code
 * jniLibs/} are picked up, and {@code proguard.txt} joins the shrinker rules. So the honest way to
 * support "add a jar or an aar by hand" is to put the file where that code looks, and this class is
 * only that: choose the folder, keep the file name, list what is there.</p>
 */
public final class LocalLibs {
    private LocalLibs() {}

    /**
     * The folder a hand-added library goes into: {@code app/libs} in a project that has an
     * {@code app} module, {@code libs} otherwise (both are folders the engine reads), created now so
     * the next load of the project picks it up.
     */
    public static File dir(Project p) {
        File app = new File(p.root, "app");
        File d = app.isDirectory() ? new File(app, "libs") : new File(p.root, "libs");
        d.mkdirs();
        return d;
    }

    /** Every jar and aar the engine will read from this project, in the order it reads them. */
    public static List<File> list(Project p) {
        List<File> out = new ArrayList<>();
        for (File d : p.libDirs) {
            File[] fs = d.listFiles();
            if (fs == null) continue;
            java.util.Arrays.sort(fs);
            for (File f : fs) {
                String n = f.getName().toLowerCase();
                if (f.isFile() && (n.endsWith(".jar") || n.endsWith(".aar")) && !out.contains(f)) out.add(f);
            }
        }
        return out;
    }

    /** True when the file already sits in a folder the build reads. */
    public static boolean inside(Project p, File f) {
        for (File d : p.libDirs) if (FileUtil.isInside(d, f)) return true;
        return false;
    }

    /**
     * Copies a jar or aar that lives somewhere on the phone into the project's library folder.
     * The name is kept: the build log, the manifest merge and the aar's own unpack folder are all
     * keyed on it, so a renamed library would be a different library.
     */
    public static File importFile(Project p, File src) throws IOException {
        if (src == null || !src.isFile()) throw new IOException("No file was picked");
        String n = src.getName().toLowerCase();
        if (!n.endsWith(".jar") && !n.endsWith(".aar")) {
            throw new IOException(src.getName() + " is not a .jar or a .aar library");
        }
        File dst = new File(dir(p), src.getName());
        if (src.getAbsolutePath().equals(dst.getAbsolutePath()) || inside(p, src)) return src;
        FileUtil.copyFile(src, dst);
        return dst;
    }

    /** Downloads a jar or aar straight into the project's library folder. */
    public static File importUrl(Project p, String url, Net.Progress progress) throws IOException {
        url = url == null ? "" : url.trim();
        if (!url.startsWith("http")) throw new IOException("Enter an http(s) address");
        String name = url.substring(url.lastIndexOf('/') + 1);
        int q = name.indexOf('?');
        if (q >= 0) name = name.substring(0, q);
        String lower = name.toLowerCase();
        if (!lower.endsWith(".jar") && !lower.endsWith(".aar")) {
            throw new IOException("The address must end with .jar or .aar, not \"" + name + "\"");
        }
        File dst = new File(dir(p), name);
        Net.download(url, dst, progress, true);
        return dst;
    }

    /** What one library is, in the words a row shows. */
    public static String describe(Project p, File f) {
        String kind = f.getName().toLowerCase().endsWith(".aar") ? "aar" : "jar";
        String where = inside(p, f) ? "a folder the build reads" : "outside the project";
        String note = kind.equals("aar")
                ? "aar \u00B7 classes.jar \u2192 compile and dex, res \u2192 merged, manifest \u2192 merged, jni \u2192 .so"
                : "jar \u00B7 added to the compile classpath and the dex step";
        return note + " \u00B7 " + FileUtil.human(f.length()) + " \u00B7 " + where
                + " \u00B7 sha256 " + FileUtil.sha256(f).substring(0, 12) + "\u2026";
    }

    /** Deletes a hand-added library and the unpacked copy of it, if any. */
    public static void remove(File f) {
        f.delete();
    }

    /** Files left in the library folder that the build will not accept as libraries. */
    public static List<File> ignored(Project p) {
        List<File> out = new ArrayList<>();
        for (File d : p.libDirs) {
            File[] fs = d.listFiles();
            if (fs == null) continue;
            for (File f : fs) {
                String n = f.getName().toLowerCase();
                if (f.isFile() && !n.endsWith(".jar") && !n.endsWith(".aar")) out.add(f);
            }
        }
        return out;
    }
}
