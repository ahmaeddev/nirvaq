package com.ahmaeddev.studio.jvm;

import org.tukaani.xz.XZInputStream;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Extracts .tar.xz (or .tar) archives. Android has no xz decoder, so the pure-Java xz-java (0BSD) is bundled.
 * Handles ustar, GNU long names and pax path headers. Rejects entries that would leave the target folder.
 * Symbolic links are written as copies of their target (done after all files exist; the JRE only links license files).
 */
public final class TarExtract {

    public interface Progress { void onBytes(long done, long total); }

    private TarExtract() { }

    public static int extract(File archive, File dest, Progress p) throws IOException {
        InputStream raw = new BufferedInputStream(new FileInputStream(archive), 1 << 16);
        InputStream in = archive.getName().endsWith(".xz") ? new XZInputStream(raw, 64 * 1024 * 1024) : raw;
        try {
            return extract(in, dest, archive.length(), p);
        } finally {
            in.close();
        }
    }

    /** The memory the bundled decoder is given: the dictionary an .xz declares has to fit in it. */
    public static final long JAVA_DICT_LIMIT = 64L << 20;

    /**
     * Extracts a {@code .tar.xz} with a fallback for the archives the bundled decoder cannot read.
     *
     * <p>The pure-Java xz decoder allocates the dictionary the archive declares and is only given
     * {@link #JAVA_DICT_LIMIT}: an archive packed with a bigger one fails right away (measured:
     * 262,248 KiB demanded for a 256 MiB build). When that happens and a busybox was supplied, the
     * bytes are decoded again by {@code busybox xzcat}, whose decoder keeps the dictionary in its own
     * buffer (it reads up to 128 MiB and answers anything bigger with "unxz: corrupted data"), and
     * every byte still lands in the same tar reader below, so the fallback yields exactly the archive's
     * content. The header is read first: an archive whose declared dictionary already exceeds the cap
     * goes straight to the fallback instead of failing once and decoding twice.</p>
     */
    public static int extract(File archive, File dest, Progress p, File busybox) throws IOException {
        if (!archive.getName().endsWith(".xz")) return extract(archive, dest, p);
        long dict = xzDictionary(readHead(archive));
        if (dict < 0 || dict <= JAVA_DICT_LIMIT) {
            try {
                return extract(archive, dest, p);
            } catch (IOException e) {
                if (busybox == null || !busybox.isFile()) throw e;
                return throughBusybox(archive, dest, p, busybox, e);
            }
        }
        IOException tooBig = new IOException(archive.getName() + " declares a " + human(dict)
                + " dictionary and the bundled decoder is capped at " + human(JAVA_DICT_LIMIT) + ".");
        if (busybox == null || !busybox.isFile()) throw tooBig;
        return throughBusybox(archive, dest, p, busybox, tooBig);
    }

    /** Decodes the archive with busybox in front of the same tar reader. */
    private static int throughBusybox(File archive, File dest, Progress p, File busybox, IOException why)
            throws IOException {
        Process pr;
        try {
            pr = new ProcessBuilder(busybox.getAbsolutePath(), "xzcat", archive.getAbsolutePath()).start();
        } catch (IOException e) {
            throw new IOException("busybox could not be started (" + e.getMessage()
                    + ") after the bundled decoder failed: " + why.getMessage());
        }
        try (InputStream in = new BufferedInputStream(pr.getInputStream(), 1 << 16)) {
            return extract(in, dest, archive.length(), p);
        } catch (IOException e) {
            throw new IOException("busybox xzcat could not read " + archive.getName() + ": "
                    + err(pr.getErrorStream()) + " (bundled decoder: " + why.getMessage() + ")", e);
        } finally {
            pr.destroy();
        }
    }

    /** The first bytes of the archive: enough for its stream header and block header. */
    private static byte[] readHead(File f) {
        byte[] b = new byte[4096];
        try (InputStream in = new FileInputStream(f)) {
            int off = 0;
            while (off < b.length) {
                int n = in.read(b, off, b.length - off);
                if (n <= 0) break;
                off += n;
            }
            return java.util.Arrays.copyOf(b, off);
        } catch (IOException e) {
            return new byte[0];
        }
    }

    /** The error output of a finished process, trimmed and short enough for one message. */
    private static String err(InputStream in) {
        try (InputStream s = in) {
            String t = new String(readN(s, 4096), StandardCharsets.UTF_8).trim();
            return t.isEmpty() ? "no error output" : t.replace('\n', ' ');
        } catch (IOException e) {
            return String.valueOf(e.getMessage());
        }
    }

    /**
     * The dictionary an .xz needs, read out of its own header, or -1 when the layout is not the plain
     * single-block .xz an archive is. The stream starts with 6 bytes of magic, then 2 bytes of stream
     * flags and a 4-byte CRC32; the block header that follows begins with its own size byte
     * ({@code (V+1)*4} bytes) and a flags byte, then a filter list. LZMA2 is filter 0x21 with a single
     * properties byte, and its dictionary is {@code (2 | (p&1)) << (p/2 + 11)} bytes.
     */
    public static long xzDictionary(byte[] head) {
        if (head == null || head.length < 20) return -1;
        if (!(head[0] == (byte) 0xFD && head[1] == '7' && head[2] == 'z' && head[3] == 'X'
                && head[4] == 'Z' && head[5] == 0)) return -1;
        int size = ((head[12] & 0xFF) + 1) * 4;
        if (size < 8 || 12 + size > head.length) return -1;
        int i = 14;
        while (i + 3 <= 12 + size) {
            int id = (head[i] & 0xFF) | ((head[i + 1] & 0xFF) << 8);
            int props = head[i + 2] & 0xFF;
            i += 3 + props;
            if (id == 0x21 && props == 1) {
                int prop = head[i - 1] & 0xFF;
                return (2L | (prop & 1L)) << (prop / 2 + 11);
            }
        }
        return -1;
    }

    private static String human(long bytes) { return (bytes >> 20) + " MiB"; }

    static int extract(InputStream in, File dest, long total, Progress p) throws IOException {
        dest.mkdirs();
        String canonDest = dest.getCanonicalPath() + File.separator;
        byte[] h = new byte[512];
        String longName = null, paxPath = null;
        int files = 0;
        long done = 0;
        List<String[]> links = new ArrayList<>();
        while (true) {
            if (!readFully(in, h)) break;
            boolean zero = true;
            for (byte b : h) if (b != 0) { zero = false; break; }
            if (zero) break;
            String name = str(h, 0, 100);
            long size = num(h, 124, 12);
            char type = (char) (h[156] == 0 ? '0' : h[156]);
            String link = str(h, 157, 100);
            String magic = str(h, 257, 6);
            if (magic.startsWith("ustar")) {
                String prefix = str(h, 345, 155);
                if (!prefix.isEmpty()) name = prefix + "/" + name;
            }
            if (type == 'L') { longName = new String(readN(in, size), StandardCharsets.UTF_8).replace("\0", ""); skipPad(in, size); continue; }
            if (type == 'x' || type == 'g') {
                String pax = new String(readN(in, size), StandardCharsets.UTF_8);
                skipPad(in, size);
                if (type == 'x') paxPath = paxValue(pax, "path");
                continue;
            }
            if (paxPath != null) { name = paxPath; paxPath = null; }
            if (longName != null) { name = longName; longName = null; }
            while (name.startsWith("./")) name = name.substring(2);
            if (name.isEmpty() || name.equals(".")) { skip(in, size + pad(size)); continue; }
            File out = new File(dest, name);
            if (!(out.getCanonicalPath() + File.separator).startsWith(canonDest) && !(out.getCanonicalPath() + File.separator).equals(canonDest))
                throw new IOException("Unsafe path in archive: " + name);
            if (type == '5') {
                out.mkdirs();
            } else if (type == '2' || type == '1') {
                links.add(new String[]{name, link, type == '2' ? "s" : "h"});
            } else if (type == '0' || type == '7') {
                File parent = out.getParentFile();
                if (parent != null) parent.mkdirs();
                try (OutputStream os = new FileOutputStream(out)) {
                    byte[] buf = new byte[65536];
                    long left = size;
                    while (left > 0) {
                        int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                        if (n < 0) throw new EOFException("Archive is truncated");
                        os.write(buf, 0, n);
                        left -= n;
                    }
                }
                skip(in, pad(size));
                files++;
                if ((modeBits(h) & 0111) != 0) out.setExecutable(true, false);
            } else {
                skip(in, size + pad(size));
            }
            done += size;
            if (p != null) p.onBytes(done, total);
        }
        for (String[] l : links) {
            File out = new File(dest, l[0]);
            File target = l[2].equals("s") ? new File(out.getParentFile(), l[1]) : new File(dest, l[1]);
            String c = target.getCanonicalPath();
            if (!c.startsWith(canonDest)) throw new IOException("Unsafe link in archive: " + l[0]);
            if (target.isFile()) {
                File parent = out.getParentFile();
                if (parent != null) parent.mkdirs();
                com.ahmaeddev.studio.core.FileUtil.copyFile(target, out);
                files++;
            }
        }
        return files;
    }

    private static int modeBits(byte[] h) { return (int) num(h, 100, 8); }

    private static String paxValue(String pax, String key) {
        int i = 0;
        while (i < pax.length()) {
            int sp = pax.indexOf(' ', i);
            if (sp < 0) break;
            int len;
            try { len = Integer.parseInt(pax.substring(i, sp)); } catch (NumberFormatException e) { break; }
            String rec = pax.substring(sp + 1, Math.min(pax.length(), i + len)).trim();
            if (rec.startsWith(key + "=")) return rec.substring(key.length() + 1);
            i += Math.max(len, 1);
        }
        return null;
    }

    private static String str(byte[] b, int off, int len) {
        int e = off;
        while (e < off + len && b[e] != 0) e++;
        return new String(b, off, e - off, StandardCharsets.UTF_8);
    }

    private static long num(byte[] b, int off, int len) {
        if ((b[off] & 0x80) != 0) {                      // base-256 (GNU) for very large values
            long v = b[off] & 0x7f;
            for (int i = 1; i < len; i++) v = (v << 8) | (b[off + i] & 0xff);
            return v;
        }
        String s = str(b, off, len).trim();
        if (s.isEmpty()) return 0;
        return Long.parseLong(s, 8);
    }

    private static long pad(long size) { return (512 - (size % 512)) % 512; }

    private static boolean readFully(InputStream in, byte[] b) throws IOException {
        int o = 0;
        while (o < b.length) {
            int n = in.read(b, o, b.length - o);
            if (n < 0) return o != 0 ? fail("Archive is truncated") : false;
            o += n;
        }
        return true;
    }

    private static boolean fail(String m) throws IOException { throw new EOFException(m); }

    private static byte[] readN(InputStream in, long n) throws IOException {
        if (n > 1 << 20) throw new IOException("Archive header too large");
        byte[] b = new byte[(int) n];
        int o = 0;
        while (o < b.length) {
            int r = in.read(b, o, b.length - o);
            if (r < 0) throw new EOFException("Archive is truncated");
            o += r;
        }
        return b;
    }

    private static void skipPad(InputStream in, long size) throws IOException { skip(in, pad(size)); }

    private static void skip(InputStream in, long n) throws IOException {
        byte[] b = new byte[8192];
        while (n > 0) {
            int r = in.read(b, 0, (int) Math.min(b.length, n));
            if (r < 0) throw new EOFException("Archive is truncated");
            n -= r;
        }
    }
}
