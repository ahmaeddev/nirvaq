package com.ahmaeddev.studio.build;

import android.content.Context;
import android.os.Build;

import com.ahmaeddev.studio.core.Binaries;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Net;

import java.io.File;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The Android SDK packages this app can install by itself: a compile platform, build-tools and
 * platform-tools, downloaded and checked here rather than on a computer.
 *
 * <p>Each entry carries the size and the checksum the Android SDK repository publishes for the
 * archive it names ({@code checksum type="sha1"}), plus the sha256 of that exact archive, so a
 * download is verified before anything is unpacked from it. The sha1 is the publisher's own value;
 * the sha256 was taken from the file the same URL served.</p>
 */
public final class SdkRepo {
    private SdkRepo() {}

    public static final String INDEX_URL = "https://dl.google.com/android/repository/repository2-3.xml";
    private static final String BASE = "https://dl.google.com/android/repository/";

    /** Which part of the SDK a package belongs to. */
    public enum Kind {
        PLATFORM("SDK", "platforms"),
        BUILD_TOOLS("SDK", "build-tools"),
        PLATFORM_TOOLS("SDK", "platform-tools");

        public final String group, path;

        Kind(String group, String path) {
            this.group = group;
            this.path = path;
        }
    }

    /** One installable package. */
    public static final class Entry {
        public final Kind kind;
        /** The package path the SDK repository uses, e.g. {@code platforms;android-34}. */
        public final String id;
        public final String label, file;
        /** The file inside the archive that matters: the stubs to compile against, the tool to run. */
        public final String member;
        public final long size;
        public final String sha1, sha256;

        Entry(Kind kind, String id, String label, String file, String member, long size, String sha1, String sha256) {
            this.kind = kind;
            this.id = id;
            this.label = label;
            this.file = file;
            this.member = member;
            this.size = size;
            this.sha1 = sha1;
            this.sha256 = sha256;
        }

        public String url() { return BASE + file; }

        public String path() { return id; }

        /** The folder the archive unpacks into, inside the package's own directory. */
        public File home(Context c) { return SdkRepo.home(c, this); }
    }

    public static final Entry PLATFORM = new Entry(Kind.PLATFORM,
            "platforms;android-34-ext7", "Android 34 platform", "platform-34-ext7_r03.zip", "android-34/android.jar",
            63180081L, "1f2e9478d6a7601425ceaa553311dc43191f103d",
            "16fdb74c55e59ae3ef52def135aec713508467bd56d7dabcd8c9be31fa8b20f3");

    public static final Entry BUILD_TOOLS = new Entry(Kind.BUILD_TOOLS,
            "build-tools;34.0.0", "Build tools 34.0.0", "build-tools_r34-linux.zip", "android-14/aapt2",
            61224257L, "d6d58e0c6925a9e4d9a541e84cd1f405c2f9d2a9",
            "e858c4b60069d0431051b225d384413b1643e1289b00a4825aed347f25bd510f");

    public static final Entry PLATFORM_TOOLS = new Entry(Kind.PLATFORM_TOOLS,
            "platform-tools", "Platform tools 37.0.4", "platform-tools_r37.0.4-linux.zip", "platform-tools/adb",
            9562182L, "ea47cb02c83c6194957d618fe62c3d68bccd7f38",
            "dc3b78d8707b2163a510bc6a4715315e7735df71282d5112544fceeb96ad9ec8");

    public static final Entry[] ALL = { PLATFORM, BUILD_TOOLS, PLATFORM_TOOLS };

    /** Where packages unpack: one folder per package, all under the app's own storage. */
    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "sdk");
        d.mkdirs();
        return d;
    }

    public static File home(Context c, Entry e) {
        return new File(dir(c), e.id.replace(';', '-'));
    }

    /** The archive while it is being downloaded: its own name, so a resume finds the bytes already here. */
    public static File archive(Context c, Entry e) {
        return new File(c.getCacheDir(), e.file);
    }

    /** Bytes already unpacked for this package, 0 when nothing is installed. */
    public static long installed(Context c, Entry e) {
        File d = home(c, e);
        return d.isDirectory() ? FileUtil.sizeOf(d) : 0L;
    }

    /** What the screen shows under the package name. */
    public static String state(Context c, Entry e) {
        File d = home(c, e);
        if (d.isDirectory()) {
            File m = new File(d, e.member);
            return "installed \u00B7 " + FileUtil.human(installed(c, e))
                    + (m.isFile() ? " \u00B7 " + e.member + " " + FileUtil.human(m.length()) : "");
        }
        long part = archive(c, e).length();
        return part > 0 ? "not installed \u00B7 download stopped at " + FileUtil.human(part) + ", it resumes"
                : "not installed \u00B7 " + FileUtil.human(e.size);
    }

    /** What an install did, in the words the screen shows. */
    public static final class Outcome {
        public final boolean ok;
        public final String text;
        public final boolean wired;

        Outcome(boolean ok, boolean wired, String text) {
            this.ok = ok;
            this.wired = wired;
            this.text = text;
        }
    }

    /**
     * Downloads, verifies and unpacks one package, then hands what it holds to the engine.
     *
     * <p>Blocking: call it from a background thread. A platform archive gives the engine the
     * {@code android.jar} a project compiles against ({@link Toolchain#importAndroidJar}); the tool
     * archives are unpacked and each binary is inspected, because a package built for a linux PC
     * cannot be run on an Android phone and the screen must not pretend otherwise.</p>
     */
    public static Outcome install(Context c, Entry e, Net.Progress p) throws IOException {
        File zip = archive(c, e);
        if (!zip.isFile() || zip.length() != e.size) {
            if (zip.length() > 0) {
                Net.download(e.url(), zip, p, true);
            } else {
                Net.download(e.url(), zip, p, false);
            }
        }
        if (zip.length() != e.size) {
            throw new IOException("Expected " + e.size + " bytes for " + e.file + ", got " + zip.length()
                    + ". The download is incomplete; run it again and it resumes where it stopped.");
        }
        String sha1 = FileUtil.sha1(zip);
        if (!e.sha1.equalsIgnoreCase(sha1)) {
            FileUtil.deleteRecursive(zip);
            throw new IOException("The archive does not match the checksum Android publishes for " + e.file
                    + " (expected " + e.sha1.substring(0, 12) + "\u2026, got " + sha1.substring(0, 12)
                    + "\u2026). The file was deleted.");
        }
        String sha256 = FileUtil.sha256(zip);
        if (!e.sha256.equalsIgnoreCase(sha256)) {
            FileUtil.deleteRecursive(zip);
            throw new IOException("sha256 of " + e.file + " is " + sha256.substring(0, 16)
                    + "\u2026, not " + e.sha256.substring(0, 16) + "\u2026. The file was deleted.");
        }

        File home = home(c, e);
        FileUtil.deleteRecursive(home);
        home.mkdirs();
        FileUtil.unzip(zip, home);
        File member = new File(home, e.member);
        if (!member.isFile()) throw new IOException(e.file + " was unpacked but " + e.member + " is not inside it.");

        if (e.kind == Kind.PLATFORM) {
            Toolchain.importAndroidJar(c, member);
            return new Outcome(true, true, "installed and in use \u00B7 the compiler now reads "
                    + e.member + " (" + FileUtil.human(member.length()) + ") sha256 "
                    + sha256.substring(0, 12) + "\u2026");
        }

        File tool = new File(home, e.member);
        String arch = tool.isFile() ? elfArch(tool) : "none";
        boolean here = tool.isFile() && runsHere(tool);
        if (!tool.isFile()) {
            return new Outcome(true, false, "installed at " + home.getAbsolutePath()
                    + " \u00B7 the archive holds no " + e.member);
        }
        if (!here) {
            return new Outcome(true, false, "installed at " + home.getAbsolutePath() + " \u00B7 "
                    + tool.getName() + " is built for " + arch + " and cannot run on this "
                    + Build.SUPPORTED_ABIS[0] + " phone, so the tools bundled with the app stay in use");
        }
        if (e.kind == Kind.PLATFORM_TOOLS) {
            File dir = Binaries.dir(c);
            dir.mkdirs();
            FileUtil.copyFile(tool, new File(dir, tool.getName()));
            new File(dir, tool.getName()).setExecutable(true, false);
            return new Outcome(true, true, "installed and in use \u00B7 " + tool.getName() + " is a "
                    + arch + " binary, linked into the terminal's own bin folder");
        }
        if (Toolchain.aapt2IsNative(c)) {
            return new Outcome(true, false, "installed at " + home.getAbsolutePath() + " \u00B7 "
                    + tool.getName() + " is a " + arch + " binary, but this build runs the aapt2 that ships"
                    + " as a native library of the app, so that copy stays in use");
        }
        Toolchain.importAapt2(c, tool);
        return new Outcome(true, true, "installed and in use \u00B7 " + tool.getName() + " is a "
                + arch + " binary, which this " + Build.SUPPORTED_ABIS[0] + " device runs");
    }

    /** Removes an installed package (the downloaded archive is kept for a reinstall). */
    public static void remove(Context c, Entry e) {
        FileUtil.deleteRecursive(home(c, e));
    }

    /** Deletes a half finished download so the next install starts from zero. */
    public static void discardPartial(Context c, Entry e) {
        archive(c, e).delete();
    }

    /**
     * The class and machine of an ELF binary, read from its header.
     *
     * <p>An SDK package for a computer carries linux binaries: {@code aapt2} in build-tools 34 is a
     * 64-bit x86 ELF, and an ARM phone cannot execute it however the file is named. Reading the header
     * is what lets the screen say that instead of installing a tool that would fail at the first run.</p>
     */
    public static String elfArch(File f) {
        try {
            byte[] h = new byte[20];
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                if (in.read(h) < 20) return "unknown";
            }
            if (!(h[0] == 0x7F && h[1] == 'E' && h[2] == 'L' && h[3] == 'F')) return "not an ELF binary";
            int cls = h[4];
            int machine = (h[18] & 0xFF) | ((h[19] & 0xFF) << 8);
            String name = machine == 0x28 ? "ARM" : machine == 0xB7 ? "AArch64" : machine == 0x03 ? "x86"
                    : machine == 0x3E ? "x86_64" : "machine 0x" + Integer.toHexString(machine);
            return (cls == 2 ? "64-bit " : cls == 1 ? "32-bit " : "? ") + name;
        } catch (IOException e) {
            return "unreadable";
        }
    }

    /** True when this device's kernel has a chance of executing the binary. */
    public static boolean runsHere(File f) {
        String arch = elfArch(f);
        for (String abi : Build.SUPPORTED_ABIS) {
            if ("arm64-v8a".equals(abi) && arch.equals("64-bit AArch64")) return true;
            if ("armeabi-v7a".equals(abi) && arch.equals("32-bit ARM")) return true;
            if ("x86".equals(abi) && arch.equals("32-bit x86")) return true;
            if ("x86_64".equals(abi) && arch.equals("64-bit x86_64")) return true;
        }
        return false;
    }

    /** The first entry of a kind, used by the screens that offer one choice per kind. */
    public static Entry first(Kind k) {
        for (Entry e : ALL) if (e.kind == k) return e;
        return null;
    }
}
