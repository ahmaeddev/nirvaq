package com.ahmaeddev.studio.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public final class Net {
    private Net() {}

    public interface Progress { void onBytes(long done, long total); }

    /**
     * Request settings that have to be in place before the connection is used.
     *
     * <p>A {@code HttpURLConnection} refuses any further header once the request has been sent
     * ("cannot set request property after connection is made"), and the redirect walk below reads the
     * response code, so a header set after {@link #open} would always throw. Callers that need a
     * header (a {@code Range} to resume, a POST body) hand it over here and it is applied on every hop
     * before the request goes out.</p>
     */
    public interface Tune { void on(HttpURLConnection c); }

    private static HttpURLConnection open(String url) throws IOException {
        return open(url, null);
    }

    private static HttpURLConnection open(String url, Tune tune) throws IOException {
        String cur = url;
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(cur).openConnection();
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "AhmaedDev Studio/1.0 (Android)");
            if (tune != null) tune.on(c);
            int code = c.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) throw new IOException("Redirect without Location");
                cur = new URL(new URL(cur), loc).toString();
                continue;
            }
            return c;
        }
        throw new IOException("Too many redirects: " + url);
    }

    /** Downloads url to out. Returns false when the server answers 404 / 403. */
    public static boolean download(String url, File out, Progress p) throws IOException {
        HttpURLConnection c = open(url);
        int code = c.getResponseCode();
        if (code == 404 || code == 403 || code == 410) { c.disconnect(); return false; }
        if (code != 200) { c.disconnect(); throw new IOException("HTTP " + code + " for " + url); }
        File parent = out.getParentFile();
        if (parent != null) parent.mkdirs();
        File tmp = new File(out.getPath() + ".part");
        long total = c.getContentLengthLong();
        try (InputStream in = c.getInputStream(); OutputStream os = new FileOutputStream(tmp)) {
            byte[] buf = new byte[32768];
            long done = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                os.write(buf, 0, n);
                done += n;
                if (p != null) p.onBytes(done, total);
            }
        } finally {
            c.disconnect();
        }
        if (out.exists()) out.delete();
        if (!tmp.renameTo(out)) throw new IOException("Cannot write " + out);
        return true;
    }

    /**
     * Downloads url to out, resuming from what an earlier attempt already wrote when resume is set.
     *
     * <p>A 166 MB toolchain over a phone connection gets interrupted, and starting again from zero
     * every time is how a download never finishes. The server is asked for the bytes after the ones
     * already on disk ({@code Range}), and a server that answers 200 instead of 206 simply starts the
     * file over. Nothing is renamed until the last byte is in, so a partial file stays a partial file
     * and {@code .part} keeps holding only whole downloads.</p>
     */
    public static boolean download(String url, File out, Progress p, boolean resume) throws IOException {
        if (!resume || out.length() <= 0) return download(url, out, p);
        final long have0 = out.length();
        HttpURLConnection c = open(url, new Tune() {
            @Override public void on(HttpURLConnection conn) {
                conn.setRequestProperty("Range", "bytes=" + have0 + "-");
            }
        });
        long have = have0;
        try {
            int code = c.getResponseCode();
            if (code == 404 || code == 403 || code == 410) return false;
            if (code == 200) { c.disconnect(); out.delete(); return download(url, out, p); }
            if (code != 206) throw new IOException("HTTP " + code + " for " + url);
            long total = c.getContentLengthLong();
            if (total > 0) total += have;
            File parent = out.getParentFile();
            if (parent != null) parent.mkdirs();
            try (InputStream in = c.getInputStream(); OutputStream os = new FileOutputStream(out, true)) {
                byte[] buf = new byte[32768];
                long done = have;
                int n;
                while ((n = in.read(buf)) > 0) {
                    os.write(buf, 0, n);
                    done += n;
                    if (p != null) p.onBytes(done, total);
                }
            }
            return true;
        } finally {
            c.disconnect();
        }
    }

    /** What was written by an earlier attempt, in bytes: a resume starts from here. */
    public static long partial(File out) {
        return out != null && out.isFile() ? out.length() : 0L;
    }

    /**
     * The first bytes of url, without pulling the rest of the body.
     *
     * <p>Used to read a header (an .xz dictionary, a ZIP20) before committing to a download: the
     * request asks for {@code bytes=0-N} and the stream is dropped as soon as those bytes are read,
     * so a server that ignores Range still only costs a few kilobytes.</p>
     */
    public static byte[] peek(String url, int bytes) throws IOException {
        final int n0 = bytes;
        HttpURLConnection c = open(url, new Tune() {
            @Override public void on(HttpURLConnection conn) {
                conn.setRequestProperty("Range", "bytes=0-" + (n0 - 1));
            }
        });
        try {
            int code = c.getResponseCode();
            if (code != 200 && code != 206) throw new IOException("HTTP " + code + " for " + url);
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[bytes];
                int off = 0, n;
                while (off < bytes && (n = in.read(buf, off, bytes - off)) > 0) off += n;
                return java.util.Arrays.copyOf(buf, off);
            }
        } catch (IllegalStateException e) {
            throw new IOException("The request to " + url + " was refused before it could be sent ("
                    + e.getMessage() + "). The address cannot be read from here.", e);
        } finally {
            c.disconnect();
        }
    }

    /** A POST with the given header pairs ("Name", "value", ...) and body; the reply as text. */
    public static String post(String url, String[] headers, String body) throws IOException {
        final IOException[] fail = new IOException[1];
        HttpURLConnection c = open(url, new Tune() {
            @Override public void on(HttpURLConnection conn) {
                try {
                    send(conn, headers, body, "application/json");
                } catch (IOException e) {
                    fail[0] = e;
                }
            }
        });
        if (fail[0] != null) {
            c.disconnect();
            throw fail[0];
        }
        try {
            int code = c.getResponseCode();
            InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
            String text = in == null ? "" : new String(FileUtil.readAll(in), "UTF-8");
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code + ": " + text);
            return text;
        } finally {
            c.disconnect();
        }
    }

    public interface Line { void onLine(String line); }

    /**
     * A POST whose reply is read as it arrives, one line at a time: the streaming providers answer
     * with server-sent events, so a caller sees the answer grow instead of waiting for the end.
     */
    public static int postStream(String url, String[] headers, String body, Line sink) throws IOException {
        final IOException[] fail = new IOException[1];
        HttpURLConnection c = open(url, new Tune() {
            @Override public void on(HttpURLConnection conn) {
                try {
                    send(conn, headers, body, "text/event-stream");
                } catch (IOException e) {
                    fail[0] = e;
                }
            }
        });
        if (fail[0] != null) {
            c.disconnect();
            throw fail[0];
        }
        try {
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) {
                InputStream in = c.getErrorStream();
                String text = in == null ? "" : new String(FileUtil.readAll(in), "UTF-8");
                throw new IOException("HTTP " + code + ": " + text);
            }
            try (InputStream in = c.getInputStream()) {
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(in, "UTF-8"));
                String line;
                while ((line = r.readLine()) != null) {
                    if (sink != null) sink.onLine(line);
                }
            }
            return code;
        } finally {
            c.disconnect();
        }
    }

    /** Writes a POST body into a connection that is still open for headers. */
    private static void send(HttpURLConnection c, String[] headers, String body, String accept) throws IOException {
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        c.setRequestProperty("Accept", accept);
        if (headers != null) {
            for (int i = 0; i + 1 < headers.length; i += 2) c.setRequestProperty(headers[i], headers[i + 1]);
        }
        byte[] out = body.getBytes("UTF-8");
        c.setFixedLengthStreamingMode(out.length);
        try (OutputStream os = c.getOutputStream()) {
            os.write(out);
        }
    }

    /** What a link check needs: the status, the real length and where the request ended up. */
    public static final class Head {
        public final int code;
        public final long length;
        public final String type;
        public final String url;
        public final long ms;

        Head(int code, long length, String type, String url, long ms) {
            this.code = code;
            this.length = length;
            this.type = type;
            this.url = url;
            this.ms = ms;
        }

        public boolean ok() { return code >= 200 && code < 400; }

        public String text() {
            return (ok() ? "HTTP " + code : "failed \u00B7 HTTP " + code)
                    + (length > 0 ? " \u00B7 " + FileUtil.human(length) : "")
                    + (type != null && !type.isEmpty() ? " \u00B7 " + type : "")
                    + " \u00B7 " + ms + " ms";
        }
    }

    /**
     * Asks a URL for its headers only.
     *
     * <p>The request asks for the single byte {@code 0-0}, so a server that honours {@code Range}
     * answers 206 with a one-byte body and the full size in {@code Content-Range}; the body is
     * dropped without being read. This is how the link checker and the repository tester ask
     * "does this answer, and how big is it" without paying for the file.</p>
     */
    public static Head head(String url) throws IOException {
        long t0 = System.currentTimeMillis();
        final HttpURLConnection c = open(url, new Tune() {
            @Override public void on(HttpURLConnection conn) {
                conn.setRequestProperty("Range", "bytes=0-0");
            }
        });
        try {
            int code = c.getResponseCode();
            long len = -1;
            String cr = c.getHeaderField("Content-Range");
            if (cr != null) {
                int i = cr.lastIndexOf('/');
                if (i > 0) {
                    String tail = cr.substring(i + 1).trim();
                    if (tail.matches("\\d+")) len = Long.parseLong(tail);
                }
            }
            if (len < 0) {
                long cl = c.getContentLengthLong();
                if (cl > 0 && !"bytes=0-0".equals(c.getHeaderField("Range"))) len = cl;
            }
            return new Head(code, len, c.getContentType(), c.getURL().toString(), System.currentTimeMillis() - t0);
        } finally {
            c.disconnect();
        }
    }

    public static String getString(String url) throws IOException {
        HttpURLConnection c = open(url);
        int code = c.getResponseCode();
        if (code != 200) { c.disconnect(); return null; }
        try (InputStream in = c.getInputStream()) {
            return new String(FileUtil.readAll(in), "UTF-8");
        } finally {
            c.disconnect();
        }
    }
}
