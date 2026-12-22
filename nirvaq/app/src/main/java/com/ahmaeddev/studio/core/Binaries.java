package com.ahmaeddev.studio.core;

import android.content.Context;

import java.io.File;

/**
 * The executables the app ships in {@code jniLibs/<abi>/} and runs.
 *
 * <p>Android installs a packaged {@code libNAME.so} under an invented name, and a process may only
 * run a library the app owns, so every native tool is linked into the app's own {@code files/bin}
 * under the name it has to read in {@code argv[0]}: busybox picks its applet from {@code argv[0]},
 * and aapt2, aidl, zipalign, dexdump and proot are executed through the same folder. This is the one
 * place that does the linking, so the terminal ({@code ide/Shell}) and the build engine
 * ({@code jvm/TarExtract} through {@code build/NdkToolchain}) cannot disagree about where a bundled
 * tool is, and a device carrying only half the native tools is visible as exactly that.</p>
 */
public final class Binaries {

    private Binaries() {}

    /** files/bin: the folder the app owns and can execute from (files/ is always rwx). */
    public static File dir(Context c) {
        return new File(c.getFilesDir(), "bin");
    }

    /**
     * The linked entry point for a packaged {@code libNAME.so}. The path is returned even when the
     * library was never packaged: callers test {@code isFile()} and say what is missing instead of
     * running something that is not there.
     */
    public static File tool(Context c, String name) {
        return link(c, "lib" + name + ".so", name);
    }

    /** busybox: the applet dispatcher the terminal and the .tar.xz fallback extractor run. */
    public static File busybox(Context c) {
        return tool(c, "busybox");
    }

    /** Links one packaged library under every applet name it answers to (busybox answers to all). */
    public static void applets(Context c, String libName, String... names) {
        for (String n : names) link(c, "lib" + libName + ".so", n);
    }

    /**
     * Links {@code nativeLibraryDir/<libName>} as {@code files/bin/<name>}.
     *
     * <p>A symbolic link goes first: it keeps one copy on disk and survives the app's own folder
     * being replaced. A hard link is the fallback for the filesystems that refuse symbolic ones.
     * An entry that already exists is kept, because the library it points at is the same on every
     * launch of the same installation.</p>
     */
    public static File link(Context c, String libName, String name) {
        File bin = dir(c);
        bin.mkdirs();
        File link = new File(bin, name);
        File real = new File(c.getApplicationInfo().nativeLibraryDir, libName);
        if (!real.isFile() || link.exists()) return link;
        try {
            android.system.Os.symlink(real.getAbsolutePath(), link.getAbsolutePath());
        } catch (Throwable t) {
            try {
                android.system.Os.link(real.getAbsolutePath(), link.getAbsolutePath());
            } catch (Throwable ignored) {
            }
        }
        return link;
    }
}
