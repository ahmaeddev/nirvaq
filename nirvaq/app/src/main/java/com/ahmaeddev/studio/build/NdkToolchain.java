package com.ahmaeddev.studio.build;

import android.content.Context;
import android.os.Build;

import com.ahmaeddev.studio.core.Binaries;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Net;
import com.ahmaeddev.studio.jvm.TarExtract;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * C / C++ on the device.
 *
 * <p>An NDK host toolchain runs clang, so it must match the CPU of the machine that runs it, while
 * the libraries it produces are built for the <b>target</b> ABIs. Google publishes NDK r30 for
 * x86_64 hosts only (Windows, macOS, Linux) and added an arm64 Linux host in r31; no revision ships
 * a 32-bit host, r23 having removed the last ones. A phone therefore needs a community build of the
 * same toolchain compiled for Android itself: android-ndk-custom publishes Android hosts for
 * x86_64, aarch64 and armv7a. The aarch64 entry below is a normal clang cross compiler, so one host
 * toolchain produces the libraries for <b>every</b> Android ABI, which is why this file maps a
 * target ABI to a clang triple instead of downloading a toolchain per ABI.</p>
 *
 * <p>The armv7a Android host entry is deliberately absent. Its archive
 * (android-ndk-r30-armv7a-linux-androideabi.tar.xz, 174,078,060 bytes) is packed with a 256 MiB
 * dictionary, and neither decoder here can produce that on a 32-bit device: the bundled busybox
 * refuses dictionaries past 128 MiB ("unxz: corrupted data", measured on the x86_64 twin of the same
 * build), and the built-in xz decoder would need the whole dictionary in one array (measured:
 * 262,248 KiB requested) while a 32-bit ART heap is roughly 256 MB in total. {@link #forDevice()}
 * returns null there, and the callers say so plainly instead of failing deep in a build: the .so
 * files are built on a computer, or by the "Native libraries" job on a GitHub runner, and dropped
 * into app/src/main/jniLibs/&lt;abi&gt;/.</p>
 */
public final class NdkToolchain {
    private NdkToolchain() {}

    public static final String PREBUILT = "toolchains/llvm/prebuilt";

    public static final class Entry {
        public final String id, hostAbi, label, url;
        public final long size;
        /** The dictionary the archive declares in bytes, or 0 when it was never read; see {@link #dictOf}. */
        public final long dict;
        Entry(String id, String hostAbi, String label, String url, long size) {
            this(id, hostAbi, label, url, size, 0L);
        }
        Entry(String id, String hostAbi, String label, String url, long size, long dict) {
            this.id = id; this.hostAbi = hostAbi; this.label = label; this.url = url;
            this.size = size; this.dict = dict;
        }
    }

    /** NDK r30 built to run on aarch64 Android. Size and layout verified against the release. */
    public static final Entry NDK_ARM64 = new Entry("ndk-r30-arm64", "arm64-v8a", "Android NDK r30",
            "https://github.com/HomuHomu833/android-ndk-custom/releases/download/r30/android-ndk-r30-aarch64-linux-android.tar.xz",
            186322532L);

    /**
     * NDK r30 built to run on 32-bit Android, the other Android host of the same community release.
     * Its archive is compressed with an LZMA2 dictionary of 256 MiB (properties byte 0x20, meaning
     * {@code (2|0) << (32/2+11)}), which no decoder available on an Android device can produce, so
     * {@link #unpackProblem} refuses the download instead of spending 166 MB on it. The recorded
     * dictionary is used when the live header cannot be fetched; {@link #dictOf} prefers the header.
     */
    public static final Entry NDK_ARMV7 = new Entry("ndk-r30-armv7a", "armeabi-v7a", "Android NDK r30, 32-bit host",
            "https://github.com/HomuHomu833/android-ndk-custom/releases/download/r30/android-ndk-r30-armv7a-linux-androideabi.tar.xz",
            174078060L, 256L << 20);

    public static final Entry[] ALL = { NDK_ARM64, NDK_ARMV7 };

    /**
     * The biggest dictionary a decoder here produces.
     *
     * <p>The built-in xz decoder allocates the dictionary in one array and is capped at
     * {@link TarExtract#JAVA_DICT_LIMIT}; past that its fallback hands the stream to busybox, which
     * keeps its own buffer and reads up to 128 MiB ("unxz: corrupted data" beyond). 128 MiB is
     * therefore the ceiling for an archive on this device.</p>
     */
    public static final long XZ_LIMIT = 128L << 20;

    /**
     * The dictionary an entry's archive declares: its live header when reachable, else the recorded one.
     *
     * <p>A header is only a hint. A connection that cannot be made from here at all (no network, a
     * refused Range request, a broken reply) falls back to the dictionary recorded with the entry,
     * which is what {@link #unpackProblem} then decides on, so a failed request never reaches the
     * screen as a crash.</p>
     */
    public static long dictOf(Entry e) throws IOException {
        try {
            long d = TarExtract.xzDictionary(Net.peek(e.url, 4096));
            return d > 0 ? d : e.dict;
        } catch (IOException | RuntimeException ex) {
            return e.dict;
        }
    }

    /**
     * Why this entry cannot be unpacked here, or null when nothing stands in the way.
     *
     * <p>Checked before the first byte is downloaded: the 32-bit host toolchain is a 166 MB archive
     * whose dictionary the device cannot decode, and a phone should not pay for that traffic only to
     * watch it fail. The text says what to do instead, and it is what the NDK screen shows.</p>
     */
    public static String unpackProblem(Entry e) {
        long dict;
        try {
            dict = dictOf(e);
        } catch (IOException | RuntimeException ex) {
            dict = e.dict;
        }
        if (dict <= 0 || dict <= XZ_LIMIT) return null;
        return e.label + " is packed with a " + (dict >> 20) + " MiB dictionary and this device reads at most "
                + (XZ_LIMIT >> 20) + " MiB, so the " + (e.size >> 20) + " MB download would be thrown away."
                + " Build the native libraries on a computer or with the \"Native libraries\" GitHub job and copy"
                + " the .so files into app/src/main/jniLibs/<abi>/.";
    }

    /** Target ABIs a single host toolchain can produce. */
    public static final String[] TARGET_ABIS = { "arm64-v8a", "armeabi-v7a", "x86", "x86_64" };

    public static String triple(String abi) {
        if ("arm64-v8a".equals(abi)) return "aarch64-linux-android";
        if ("armeabi-v7a".equals(abi)) return "armv7a-linux-androideabi";
        if ("x86".equals(abi)) return "i686-linux-android";
        if ("x86_64".equals(abi)) return "x86_64-linux-android";
        return "aarch64-linux-android";
    }

    /** The entry that can run on this device, or null (32-bit only devices). */
    public static Entry forDevice() {
        String[] abis = Build.SUPPORTED_ABIS;
        if (abis == null) return null;
        for (String a : abis) for (Entry e : ALL) if (e.hostAbi.equals(a)) return e;
        return null;
    }

    public static File home(Context c, Entry e) {
        return new File(new File(c.getFilesDir(), "ndk"), e.id);
    }

    public static boolean installed(Context c) {
        Entry e = forDevice();
        return e != null && clangBin(home(c, e)) != null;
    }

    /** The prebuilt host folder inside the extracted archive (linux-arm64 in this build). */
    public static File hostDir(File root) {
        File pre = new File(root, PREBUILT);
        if (pre.isDirectory()) {
            File[] kids = pre.listFiles();
            if (kids != null) for (File k : kids) if (k.isDirectory()) return k;
        }
        // the archive unpacks into a single top folder: android-ndk-r30/…
        File[] top = root.listFiles();
        if (top != null) for (File t : top) {
            if (!t.isDirectory()) continue;
            File nested = new File(t, PREBUILT);
            if (nested.isDirectory()) return hostDir(t);
        }
        return null;
    }

    /** The real clang binary (not the per-API wrapper), or null when the toolchain is incomplete. */
    public static File clangBin(File root) {
        File host = hostDir(root);
        if (host == null) return null;
        File bin = new File(host, "bin");
        File c = new File(bin, "clang++");
        if (c.isFile()) return c;
        c = new File(bin, "clang");
        return c.isFile() ? c : null;
    }

    /** clang++ for one target ABI, using the per-API wrapper when it exists. */
    public static File clangFor(File root, String abi, int minSdk) {
        File host = hostDir(root);
        if (host == null) return null;
        File bin = new File(host, "bin");
        String base = triple(abi);
        File wrap = new File(bin, base + minSdk + "-clang++");
        if (wrap.isFile()) return wrap;
        File any = new File(bin, base + "-clang++");
        if (any.isFile()) return any;
        return clangBin(root);
    }

    public static File sysroot(File root) {
        File host = hostDir(root);
        return host == null ? null : new File(host, "sysroot");
    }

    /** Download + unpack the toolchain. Blocking; call from a background thread. */
    public static void install(Context c, Entry e, Net.Progress progress) throws IOException {
        String problem = unpackProblem(e);
        if (problem != null) throw new IOException(problem);
        File dir = home(c, e);
        FileUtil.deleteRecursive(dir);
        dir.mkdirs();
        File archive = new File(c.getCacheDir(), e.id + ".tar.xz");
        try {
            Net.download(e.url, archive, progress, true);
            if (e.size > 0 && archive.length() != e.size) {
                throw new IOException("Downloaded " + archive.length() + " bytes, expected " + e.size
                        + ". The file was changed or the download broke.");
            }
            TarExtract.extract(archive, dir, null, Binaries.busybox(c));
            File clang = clangBin(dir);
            if (clang == null) throw new IOException("The archive has no clang binary in " + PREBUILT + ".");
            makeExecutable(dir);
        } finally {
            archive.delete();
        }
    }

    /** Android mounts some app folders noexec; the binaries need the bit set explicitly. */
    private static void makeExecutable(File dir) {
        File host = hostDir(dir);
        if (host == null) return;
        File bin = new File(host, "bin");
        File[] files = bin.listFiles();
        if (files == null) return;
        for (File f : files) if (f.isFile()) f.setExecutable(true, false);
    }

    public static void remove(Context c) {
        Entry e = forDevice();
        if (e != null) FileUtil.deleteRecursive(home(c, e));
    }

    /** Every .c/.cpp/.cc file under the project's cpp folder. */
    public static List<File> sources(File cppDir) {
        List<File> out = new ArrayList<>();
        collect(cppDir, out);
        return out;
    }

    private static void collect(File d, List<File> out) {
        if (d == null || !d.isDirectory()) return;
        File[] kids = d.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory()) collect(f, out);
            else {
                String n = f.getName().toLowerCase();
                if (n.endsWith(".c") || n.endsWith(".cpp") || n.endsWith(".cc")) out.add(f);
            }
        }
    }
}
