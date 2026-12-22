package com.termux.terminal;

import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.system.OsConstants;

import java.io.File;
import java.io.FileDescriptor;
import java.nio.charset.Charset;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * A real pseudoterminal session: {@link JNI#createSubprocess} forks a child on a new pty, a reader thread
 * drains the master descriptor, a waiter thread reaps the child and a writer thread feeds the keyboard
 * into the same descriptor. Nothing here fakes output; the bytes that arrive are the bytes the child
 * wrote to its own terminal.
 */
public final class TerminalSession {

    /** Callbacks, always delivered on the main thread. */
    public interface Listener {
        void onStarted(int pid, int rows, int cols);
        void onOutput(String text);
        void onExit(int status);
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final byte[] POISON = new byte[0];

    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinkedBlockingQueue<byte[]> keys = new LinkedBlockingQueue<>();

    private int fd = -1, pid = -1, exit = Integer.MIN_VALUE, rows = 0, cols = 0;
    private ParcelFileDescriptor master;
    private volatile boolean running, closed;
    private Thread reader, waiter, writer;

    public TerminalSession(Listener listener) { this.listener = listener; }

    public boolean isRunning() { return running; }
    public int exitStatus() { return exit; }
    public int processId() { return pid; }

    /**
     * Starts {@code cmd} with {@code args} (arg[0] is argv[0]) inside {@code cwd}. {@code env} is the whole
     * environment: the forked child clears its own before applying it, so PATH and everything else must
     * arrive here.
     */
    public void start(String cmd, String[] args, File cwd, String[] env, int rows, int cols) throws Exception {
        if (running) return;
        this.rows = Math.max(4, rows);
        this.cols = Math.max(20, cols);
        final int[] outPid = new int[1];
        int ptm = JNI.createSubprocess(cmd, cwd == null ? "/" : cwd.getAbsolutePath(), args, env, outPid,
                this.rows, this.cols, 0, 0);
        if (ptm < 0) throw new IllegalStateException("createSubprocess() gave no pty (fd " + ptm + ")");
        fd = ptm;
        pid = outPid[0];
        master = ParcelFileDescriptor.fromFd(fd);
        JNI.setPtyWindowSize(fd, this.rows, this.cols, 0, 0);
        JNI.setPtyUTF8Mode(fd);
        closed = false;
        running = true;

        reader = new Thread(this::pump, "nv-pty-read");
        reader.setDaemon(true);
        reader.start();

        writer = new Thread(this::feed, "nv-pty-write");
        writer.setDaemon(true);
        writer.start();

        waiter = new Thread(this::reap, "nv-pty-wait");
        waiter.setDaemon(true);
        waiter.start();

        post(() -> listener.onStarted(pid, this.rows, this.cols));
    }

    /** Sends text to the child exactly as a keyboard would; a missing newline is the caller's choice. */
    public void write(String text) {
        if (!running || closed || text == null) return;
        byte[] b = text.getBytes(UTF8);
        if (b.length == 0) return;
        keys.offer(b);
    }

    /** Resizes the pty (a change of rows/cols is what a real terminal reports on rotation). */
    public void resize(int rows, int cols) {
        if (!running || closed) return;
        int r = Math.max(4, rows), c = Math.max(20, cols);
        if (r == this.rows && c == this.cols) return;
        this.rows = r;
        this.cols = c;
        JNI.setPtyWindowSize(fd, r, c, 0, 0);
    }

    /** Asks the child to stop (SIGTERM); the session's own exit callback follows when it really exits. */
    public void stop() {
        if (pid > 0 && running) {
            try { Os.kill(pid, OsConstants.SIGTERM); } catch (Throwable ignored) { }
        }
    }

    /** Ends the session now: kill the child, unblock the reader and release both descriptors. */
    public void destroy() {
        if (pid > 0 && running) {
            try { Os.kill(pid, OsConstants.SIGKILL); } catch (Throwable ignored) { }
        }
        running = false;
        release();
    }

    // ---- the three real threads ---------------------------------------------------------------

    /** Blocks in read(2) on the master; every positive result is output from the child. */
    private void pump() {
        byte[] buf = new byte[8192];
        byte[] hold = new byte[8196];
        int held = 0;
        FileDescriptor from = master == null ? null : master.getFileDescriptor();
        while (from != null) {
            int n;
            try {
                n = Os.read(from, buf, 0, buf.length);
            } catch (Throwable t) {
                break;
            }
            if (n <= 0) break;
            System.arraycopy(buf, 0, hold, held, n);
            int total = held + n;
            // UTF-8 can be split across two reads, so an incomplete trailing sequence is held back
            int cut = total;
            int i = total - 1, cont = 0;
            while (i >= 0 && (hold[i] & 0xC0) == 0x80 && cont < 3) { i--; cont++; }
            if (i >= 0) {
                int lead = hold[i] & 0xFF;
                int need = lead < 0x80 ? 1 : lead < 0xE0 ? 2 : lead < 0xF0 ? 3 : 4;
                if (cont + 1 < need) cut = i;
            }
            String out = cut > 0 ? new String(hold, 0, cut, UTF8) : "";
            int keep = total - cut;
            if (keep > 0) System.arraycopy(hold, cut, hold, 0, keep);
            held = keep;
            if (!out.isEmpty()) post(() -> listener.onOutput(out));
        }
    }

    /** Takes keystrokes off the queue and writes them to the master (never on the UI thread). */
    private void feed() {
        FileDescriptor to = master == null ? null : master.getFileDescriptor();
        while (to != null) {
            byte[] b;
            try {
                b = keys.take();
            } catch (InterruptedException e) {
                return;
            }
            if (b == POISON) return;
            if (b.length == 0 || closed) continue;
            try {
                Os.write(to, b, 0, b.length);
            } catch (Throwable t) {
                return;
            }
        }
    }

    /** Reaps the child; only then does the session disappear from the UI. */
    private void reap() {
        int status;
        try {
            status = JNI.waitFor(pid);
        } catch (Throwable t) {
            status = -1;
        }
        running = false;
        exit = status;
        keys.offer(POISON);
        release();
        final int s = status;
        post(() -> listener.onExit(s));
    }

    /** Closes the master once: the pfd owns its own descriptor (fromFd dups), the raw fd is the JNI one. */
    private void release() {
        synchronized (this) {
            if (closed) return;
            closed = true;
        }
        keys.offer(POISON);
        int raw = fd;
        fd = -1;
        ParcelFileDescriptor p = master;
        master = null;
        if (p != null) {
            try { p.close(); } catch (Throwable ignored) { }
        }
        if (raw > 0) {
            try { JNI.close(raw); } catch (Throwable ignored) { }
        }
    }

    private void post(Runnable r) {
        if (Looper.myLooper() == Looper.getMainLooper()) r.run();
        else main.post(r);
    }
}
