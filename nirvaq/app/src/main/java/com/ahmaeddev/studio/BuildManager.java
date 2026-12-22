package com.ahmaeddev.studio;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import com.ahmaeddev.studio.build.BuildEngine;
import com.ahmaeddev.studio.core.Project;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Process-wide build state. The build itself runs inside {@link BuildService} (a foreground service),
 * so it survives leaving the app or locking the screen. Activities attach as listeners to watch it.
 */
public final class BuildManager {

    public interface Listener {
        void onStage(String phase, String step, int percent);
        void onLog(String line);
        void onFinished(BuildEngine.Result result);
        default void onDownload(String name, long done, long total, int filesDone) { }
    }

    private static final BuildManager INSTANCE = new BuildManager();
    public static BuildManager get() { return INSTANCE; }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Entry> listeners = new CopyOnWriteArrayList<>();
    private final StringBuilder log = new StringBuilder();
    /** Index of the next log line. A listener attached when this was N already has 0..N-1 in its snapshot. */
    private long logSeq;

    /** A listener plus the log position it attached at, so a snapshot and the live feed never overlap. */
    private static final class Entry {
        final Listener listener;
        final long from;
        Entry(Listener listener, long from) { this.listener = listener; this.from = from; }
    }

    private volatile boolean running;
    private String projectRoot = "";
    private String projectName = "";
    private String variant = "";
    private String stage = "";
    private String phase = "";
    private int percent;
    private Project pending;
    private BuildEngine.Options pendingOptions;
    private volatile BuildEngine engine;
    private BuildEngine.Result lastResult;
    private boolean resultSeen = true;
    private String lastRoot = "";

    private BuildManager() { }

    public boolean isRunning() { return running; }
    public boolean isRunningFor(String root) { return running && projectRoot.equals(root); }

    private long buildStartedAt;
    public String projectName() { return projectName; }
    public String variantName() { return variant; }
    public synchronized String stage() { return stage; }
    public synchronized int percent() { return percent; }
    public synchronized String logSnapshot() { return log.toString(); }

    /** The result of the last finished build of this project that the user has not looked at yet. */
    /** When the running build for this project began; recorded once and kept across activity restarts. */
    public synchronized long startedAt(String root, long fallback) {
        if (root != null && root.equals(projectRoot) && buildStartedAt > 0) return buildStartedAt;
        return fallback;
    }

    public synchronized BuildEngine.Result takeUnseenResult(String root) {
        if (lastResult != null && !resultSeen && lastRoot.equals(root)) {
            resultSeen = true;
            return lastResult;
        }
        return null;
    }

    /**
     * Registers a listener and records the log position it starts from. Call it inside
     * {@code synchronized (m)} together with {@link #logSnapshot()} to get a gapless handover:
     * every line before the stamp is in the snapshot, every line from it on arrives live.
     */
    public synchronized void attach(Listener l) {
        for (Entry e : listeners) if (e.listener == l) return;
        listeners.add(new Entry(l, logSeq));
    }

    public void detach(Listener l) {
        for (Entry e : listeners) if (e.listener == l) listeners.remove(e);
    }

    /** Starts the foreground service which runs the build. */
    public synchronized boolean start(Context ctx, Project p, BuildEngine.Options opt) {
        if (running) return false;
        running = true;
        buildStartedAt = System.currentTimeMillis();
        pending = p;
        pendingOptions = opt;
        projectRoot = p.root.getAbsolutePath();
        projectName = p.name;
        variant = opt.variant.name + (opt.aab ? " (AAB)" : "");
        stage = "Starting";
        percent = 0;
        log.setLength(0);
        resultSeen = true;
        Intent i = new Intent(ctx, BuildService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i); else ctx.startService(i);
        } catch (RuntimeException e) {
            running = false;
            return false;
        }
        return true;
    }

    public void cancel() {
        BuildEngine e = engine;
        if (e != null) e.cancel();
    }

    // ---- called by BuildService

    synchronized Project takePendingProject() { return pending; }
    synchronized Project takePendingProjectPeek() { return pending; }
    synchronized BuildEngine.Options takePendingOptions() { return pendingOptions; }
    void setEngine(BuildEngine e) { engine = e; }

    void postStage(final String phase, final String step, final int pc) {
        synchronized (this) { stage = step; this.phase = phase; percent = pc; }
        main.post(new Runnable() {
            @Override public void run() { for (Entry e : listeners) e.listener.onStage(phase, step, pc); }
        });
    }

    void postDownload(final String name, final long done, final long total, final int files) {
        main.post(new Runnable() {
            @Override public void run() { for (Entry e : listeners) e.listener.onDownload(name, done, total, files); }
        });
    }

    void postLog(final String line) {
        final long seq;
        synchronized (this) {
            seq = logSeq++;
            log.append(line).append('\n');
            if (log.length() > 40000) log.delete(0, log.length() - 28000);
        }
        main.post(new Runnable() {
            @Override public void run() {
                // skip the lines a fresh listener already received through its snapshot
                for (Entry e : listeners) if (seq >= e.from) e.listener.onLog(line);
            }
        });
    }

    void postFinished(final BuildEngine.Result r) {
        synchronized (this) {
            lastResult = r;
            lastRoot = projectRoot;
            running = false;
            engine = null;
            pending = null;
            resultSeen = false;
        }
        main.post(new Runnable() {
            @Override public void run() {
                boolean delivered = false;
                for (Entry e : listeners) { e.listener.onFinished(r); delivered = true; }
                if (delivered) markSeen();
            }
        });
    }

    private synchronized void markSeen() { resultSeen = true; }
}
