package com.ahmaeddev.studio.ide;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.Map;

/**
 * The real shell behind the terminal screen: the engine's bundled busybox, the engine's folders and
 * its proot/Debian support. Nothing here invents output — every line comes from a process.
 */
public final class Shell {
    private Shell() {}

    public static final int OUT = 0, DIM = 1, ACCENT = 2, ERR = 3, DONE = 4;

    /** Debian arm64 rootfs, mirrored on GitHub so a phone can reach it. */
    private static final String ROOTFS_URL =
            "https://raw.githubusercontent.com/EXALAB/Anlinux-Resources/master/Rootfs/Debian/arm64/debian-rootfs-arm64.tar.xz";
    private static final String PROOT_DEB_URL =
            "https://mirrors.in2.sahilister.net/termux/termux-main/pool/main/p/proot/proot_5.1.107.105_arm.deb";

    /** Lines arrive on a background thread; {@code null} with {@link #DONE} means "command finished". */
    public interface Sink {
        void line(String text, int kind);
    }

    /** Where a terminal session starts: the engine's project folder, else the app's files folder. */
    public static File home(Context c) {
        File base = com.ahmaeddev.studio.core.Project.baseDir();
        if (base.isDirectory()) return base;
        return c.getFilesDir();
    }

    /** Runs a command in a real shell and streams its output. */
    public static void run(final Context c, final File cwd, final String cmd, final Sink sink) {
        new Thread(() -> {
            try {
                ProcessBuilder pb = new ProcessBuilder(shell(c).getAbsolutePath(), "-c", cmd);
                pb.directory(cwd == null ? home(c) : cwd);
                pb.redirectErrorStream(true);
                Map<String, String> env = pb.environment();
                env.put("HOME", (cwd == null ? home(c) : cwd).getAbsolutePath());
                env.put("PATH", new File(c.getFilesDir(), "bin") + ":/system/bin:/system/xbin");
                env.put("TMPDIR", c.getCacheDir().getAbsolutePath());
                env.put("TERM", "dumb");
                Process p = pb.start();
                BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
                int code = p.waitFor();
                String text = sb.toString().trim();
                if (!text.isEmpty()) sink.line(text, OUT);
                if (code != 0) sink.line("exit " + code, ERR);
                sink.line(null, DONE);
            } catch (Throwable t) {
                sink.line(String.valueOf(t.getMessage()), ERR);
                sink.line(null, DONE);
            }
        }).start();
    }

    /** busybox reads its applet from argv[0], so it is linked under real names into files/bin. */
    public static File shell(Context c) {
        try {
            File bin = new File(c.getFilesDir(), "bin");
            bin.mkdirs();
            File real = new File(c.getApplicationInfo().nativeLibraryDir, "libbusybox.so");
            if (!real.isFile()) return new File("/system/bin/sh");
            for (String n : new String[]{"busybox", "sh", "ls", "cat", "grep", "sed", "awk", "find",
                    "cp", "mv", "rm", "mkdir", "touch", "head", "tail", "wc", "sort", "uniq",
                    "tar", "gzip", "df", "du", "ps", "env", "echo", "chmod", "ln", "unzip", "zip"}) {
                File link = new File(bin, n);
                if (link.exists()) continue;
                try {
                    android.system.Os.symlink(real.getAbsolutePath(), link.getAbsolutePath());
                } catch (Throwable t) {
                    try {
                        android.system.Os.link(real.getAbsolutePath(), link.getAbsolutePath());
                    } catch (Throwable ignored) {
                    }
                }
            }
            File prootLib = new File(c.getApplicationInfo().nativeLibraryDir, "libproot.so");
            if (prootLib.isFile()) {
                File link = new File(bin, "proot");
                if (!link.exists()) {
                    try {
                        android.system.Os.symlink(prootLib.getAbsolutePath(), link.getAbsolutePath());
                    } catch (Throwable t) {
                        try {
                            android.system.Os.link(prootLib.getAbsolutePath(), link.getAbsolutePath());
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
            File sh = new File(bin, "sh");
            return sh.exists() ? sh : new File("/system/bin/sh");
        } catch (Throwable t) {
            return new File("/system/bin/sh");
        }
    }

    /** bash inside a rootfs: /bin/bash, or usr/bin/bash when /bin is a merged-usr symlink. */
    private static String shellIn(File root) {
        for (String p : new String[]{"bin/bash", "usr/bin/bash", "bin/sh", "usr/bin/sh"}) {
            if (new File(root, p).isFile()) return "/" + p;
        }
        return null;
    }

    public static File debianRoot(Context c) {
        return new File(c.getFilesDir(), "debian");
    }

    /**
     * One-time bootstrap of a real Debian rootfs with the bundled busybox, the bundled XZ library
     * and the engine's tar extractor (which turns hard links into copies, as a rootfs wants).
     */
    public static void installDebian(final Context c, final Sink sink) {
        final File root = debianRoot(c);
        if (shellIn(root) != null) {
            sink.line("Debian is already installed at " + root, DIM);
            sink.line(null, DONE);
            return;
        }
        new Thread(() -> {
            File tar = new File(c.getCacheDir(), "debian-rootfs.tar.xz");
            try {
                sink.line("downloading rootfs (~74 MB)\u2026", DIM);
                java.net.HttpURLConnection cn =
                        (java.net.HttpURLConnection) new java.net.URL(ROOTFS_URL).openConnection();
                cn.setConnectTimeout(20000);
                cn.setReadTimeout(60000);
                cn.connect();
                long total = cn.getContentLength();
                java.io.InputStream in = cn.getInputStream();
                java.io.FileOutputStream fos = new java.io.FileOutputStream(tar);
                byte[] buf = new byte[64 * 1024];
                long done = 0;
                int step = 0, n;
                while ((n = in.read(buf)) > 0) {
                    fos.write(buf, 0, n);
                    done += n;
                    int pct = total > 0 ? (int) (done * 100 / total) : 0;
                    if (pct >= step + 10) {
                        step = pct;
                        sink.line("  " + pct + "%", DIM);
                    }
                }
                fos.close();
                in.close();
                root.mkdirs();
                sink.line("unpacking\u2026", DIM);
                // busybox tar shells out to an external "xz" for .tar.xz, which Android does not have
                File plainTar = new File(c.getCacheDir(), "debian-rootfs.tar");
                try (java.io.InputStream xin = new org.tukaani.xz.XZInputStream(
                        new java.io.BufferedInputStream(new java.io.FileInputStream(tar)), 64 * 1024 * 1024);
                     java.io.OutputStream xos = new java.io.BufferedOutputStream(
                             new java.io.FileOutputStream(plainTar), 1 << 16)) {
                    byte[] b = new byte[64 * 1024];
                    int r;
                    while ((r = xin.read(b)) > 0) xos.write(b, 0, r);
                }
                sink.line("extracting\u2026", DIM);
                com.ahmaeddev.studio.jvm.TarExtract.extract(plainTar, root, (a, b) -> { });
                tar.delete();
                plainTar.delete();
                sink.line(shellIn(root) != null ? "Debian installed. Type:  debian" : "unpack failed",
                        shellIn(root) != null ? ACCENT : ERR);
                sink.line(null, DONE);
            } catch (Throwable t) {
                sink.line(String.valueOf(t.getMessage()), ERR);
                sink.line(null, DONE);
            }
        }).start();
    }

    /**
     * Fetches proot from a Termux mirror: the .deb is an ar archive holding data.tar.xz, so the
     * binary is pulled out of it and placed in files/bin.
     */
    public static void installProot(final Context c, final Sink sink) {
        final File out = new File(c.getFilesDir(), "bin/proot");
        if (out.isFile()) {
            sink.line("proot already installed", DIM);
            sink.line(null, DONE);
            return;
        }
        new Thread(() -> {
            File deb = new File(c.getCacheDir(), "proot.deb");
            try {
                java.net.HttpURLConnection cn =
                        (java.net.HttpURLConnection) new java.net.URL(PROOT_DEB_URL).openConnection();
                cn.setConnectTimeout(20000);
                cn.setReadTimeout(60000);
                cn.connect();
                java.io.InputStream in = cn.getInputStream();
                java.io.FileOutputStream fos = new java.io.FileOutputStream(deb);
                byte[] b = new byte[32 * 1024];
                int n;
                while ((n = in.read(b)) > 0) fos.write(b, 0, n);
                fos.close();
                in.close();
                sink.line("downloaded " + deb.length() / 1024 + " KB, unpacking\u2026", DIM);

                java.io.RandomAccessFile raf = new java.io.RandomAccessFile(deb, "r");
                raf.seek(8);
                File dataTar = null;
                byte[] hdr = new byte[60];
                while (raf.getFilePointer() + 60 <= raf.length()) {
                    raf.readFully(hdr);
                    String name = new String(hdr, 0, 16, "US-ASCII").trim();
                    int size = Integer.parseInt(new String(hdr, 48, 10, "US-ASCII").trim());
                    if (name.startsWith("data.tar")) {
                        dataTar = new File(c.getCacheDir(), name);
                        java.io.FileOutputStream o = new java.io.FileOutputStream(dataTar);
                        byte[] chunk = new byte[64 * 1024];
                        int left = size;
                        while (left > 0) {
                            int r = raf.read(chunk, 0, Math.min(chunk.length, left));
                            if (r < 0) break;
                            o.write(chunk, 0, r);
                            left -= r;
                        }
                        o.close();
                        break;
                    }
                    raf.seek(raf.getFilePointer() + size + (size % 2));
                }
                raf.close();
                if (dataTar == null) {
                    sink.line("no data.tar in the package", ERR);
                    sink.line(null, DONE);
                    return;
                }
                File tmp = new File(c.getCacheDir(), "proot-x");
                tmp.mkdirs();
                ProcessBuilder pb = new ProcessBuilder(shell(c).getAbsolutePath(), "-c",
                        "tar -xf " + dataTar.getAbsolutePath() + " -C " + tmp.getAbsolutePath());
                pb.redirectErrorStream(true).start().waitFor();
                File bin = new File(tmp, "data/data/com.termux/files/usr/bin/proot");
                if (!bin.isFile()) {
                    sink.line("proot not found inside the package", ERR);
                    sink.line(null, DONE);
                    return;
                }
                out.getParentFile().mkdirs();
                com.ahmaeddev.studio.core.FileUtil.copyFile(bin, out);
                out.setExecutable(true, false);
                deb.delete();
                dataTar.delete();
                sink.line("proot installed (" + (out.length() / 1024) + " KB). Type:  debian", ACCENT);
                sink.line(null, DONE);
            } catch (Throwable t) {
                sink.line(String.valueOf(t.getMessage()), ERR);
                sink.line(null, DONE);
            }
        }).start();
    }

    /** Enters the rootfs with proot, the way Termux does. */
    public static void enterDebian(final Context c, final Sink sink) {
        final File root = debianRoot(c);
        final String shellPath = shellIn(root);
        if (shellPath == null) {
            sink.line("Debian is not installed. Type:  debian-install", ERR);
            sink.line(null, DONE);
            return;
        }
        final File proot = new File(c.getFilesDir(), "bin/proot");
        if (!proot.exists()) {
            sink.line("proot is missing, installing it first\u2026", DIM);
            installProot(c, sink);
            return;
        }
        new Thread(() -> {
            try {
                ProcessBuilder pb = new ProcessBuilder(proot.getAbsolutePath(),
                        "-r", root.getAbsolutePath(), "-0", "-w", "/root",
                        "-b", "/dev", "-b", "/proc", "-b", "/sys", "-b", "/storage",
                        shellPath, "-l");
                pb.redirectErrorStream(true);
                Process p = pb.start();
                BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
                String line;
                while ((line = r.readLine()) != null) sink.line(line, OUT);
                sink.line("session ended (" + p.waitFor() + ")", DIM);
                sink.line(null, DONE);
            } catch (Throwable t) {
                sink.line(String.valueOf(t.getMessage()), ERR);
                sink.line(null, DONE);
            }
        }).start();
    }
}
