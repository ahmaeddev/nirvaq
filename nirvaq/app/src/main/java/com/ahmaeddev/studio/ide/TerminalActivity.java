package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.core.Binaries;
import com.termux.terminal.TerminalSession;

import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.io.File;

/**
 * The terminal screen. Every line below comes from a process: the engine's busybox runs inside a real
 * pseudoterminal opened by {@code libtermux.so} (cpp/termux/termux.c), so line editing, prompts,
 * signals and the window size all behave like a terminal instead of a captured pipe.
 *
 * <p>The few keys the app answers itself (help, clear, theme, the Debian bootstrap) are listed by
 * {@code help}; anything else is written to the pty and executed by the shell, and its own output is
 * what appears on screen.</p>
 */
public class TerminalActivity extends SubActivity {

    private final AnsiScreen screen = new AnsiScreen();
    private final Handler main = new Handler(Looper.getMainLooper());

    private TerminalSession session;
    private TextView view;
    private ScrollView scroll;
    private EditText input;
    private File cwd;
    private boolean pty, rendering, busy;

    @Override protected int contentLayout() { return R.layout.content_terminal; }
    @Override protected String screenTitle() { return "Terminal"; }
    @Override protected String screenSubtitle() { return "pty \u00B7 busybox \u00B7 proot"; }
    @Override protected int actionIcon() { return R.drawable.ic_swap; }

    /** Restart: the current session is closed and a fresh shell is started in the same folder. */
    @Override
    protected void onAction() {
        if (busy) {
            note("a download is still running", R.color.term_dim);
            return;
        }
        startShell();
    }

    @Override
    protected void onReady() {
        view = findViewById(R.id.termOut);
        view.setTextSize(Prefs.terminalFont());
        scroll = findViewById(R.id.termScroll);
        input = findViewById(R.id.termIn);
        cwd = Shell.home(this);
        input.setOnEditorActionListener((v, a, e) -> {
            if (a == EditorInfo.IME_ACTION_SEND || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                submit();
                return true;
            }
            return false;
        });
        findViewById(R.id.termSend).setOnClickListener(v -> submit());
        scroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> resize());
        startShell();
        input.requestFocus();
    }

    @Override
    protected void onDestroy() {
        if (session != null) session.destroy();
        session = null;
        super.onDestroy();
    }

    // ---- the session -------------------------------------------------------------------------

    /** Starts the engine's own shell on the pty; without libtermux.so it says so and runs line-wise. */
    private void startShell() {
        File sh = Shell.shell(this);
        TerminalSession old = session;
        if (old != null) old.destroy();
        session = null;
        pty = true;
        final TerminalSession[] box = new TerminalSession[1];
        box[0] = new TerminalSession(new TerminalSession.Listener() {
            @Override public void onStarted(int pid, int rows, int cols) {
                if (session != box[0]) return;
                note("pty " + rows + "x" + cols + " \u00B7 pid " + pid + " \u00B7 started in "
                        + cwd.getAbsolutePath(), R.color.term_dim);
            }

            @Override public void onOutput(String text) {
                if (session != box[0]) return;
                screen.feed(text);
                scheduleRender();
            }

            @Override public void onExit(int status) {
                if (session != box[0]) return;
                note("[session ended with " + (status < 0 ? "signal " + (-status) : "exit " + status)
                        + "]  tap \u21BB to start a new one", R.color.term_dim);
                scheduleRender();
            }
        });
        session = box[0];
        try {
            session.start(sh.getAbsolutePath(), new String[]{sh.getAbsolutePath()}, cwd, environment(cwd),
                    rows(), cols());
        } catch (Throwable t) {
            pty = false;
            session = null;
            LogStore.e("Terminal", "cannot open a pty", t);
            note("libtermux.so could not be loaded on this install (" + brief(t) + ").", R.color.term_dim);
            note("Commands still run, but through a pipe instead of a pty.", R.color.term_dim);
        }
        note("NIRVAQ Terminal 1.0", R.color.term_prompt);
        if (pty) note("Type \u2018help\u2019 for the keys this screen answers itself.", R.color.term_dim);
        scheduleRender();
    }

    /** The whole environment of the child: it clears its own before applying this. */
    private String[] environment(File dir) {
        File bin = Binaries.dir(this);
        return new String[]{
                "PATH=" + bin.getAbsolutePath() + ":/system/bin:/system/xbin",
                "HOME=" + dir.getAbsolutePath(),
                "SHELL=" + new File(bin, "sh").getAbsolutePath(),
                "TERM=xterm-256color",
                "LANG=en_US.UTF-8",
                "TMPDIR=" + getCacheDir().getAbsolutePath(),
                "PS1=nirvaq$ "};
    }

    /** Rows and columns the pty should report, measured from the view that shows the screen. */
    private int rows() {
        int h = scroll == null ? 0 : scroll.getHeight();
        int line = Math.max(1, view.getLineHeight());
        return Math.max(8, h / line);
    }

    private int cols() {
        int w = view == null ? 0 : view.getWidth();
        float cw = view.getPaint().measureText("M");
        return Math.max(24, cw <= 0 ? 80 : (int) (w / cw));
    }

    private void resize() {
        if (session != null) session.resize(rows(), cols());
    }

    private void scheduleRender() {
        if (rendering) return;
        rendering = true;
        main.post(() -> {
            rendering = false;
            if (isFinishing() || isDestroyed()) return;
            view.setTextKeepState(screen.text());
            scroll.post(() -> scroll.fullScroll(android.view.View.FOCUS_DOWN));
        });
    }

    // ---- input -------------------------------------------------------------------------------

    private void submit() {
        String cmd = input.getText().toString();
        input.setText("");
        if (cmd.trim().isEmpty()) {
            if (session != null) session.write("\n");
            return;
        }
        String key = cmd.trim();
        if (key.equals("help")) {
            help();
            return;
        }
        if (key.equals("clear")) {
            screen.clear();
            scheduleRender();
            return;
        }
        if (key.equals("theme")) {
            Ui.toggleTheme(this);
            return;
        }
        if (busy) {
            note("a download is still running", R.color.term_dim);
            scheduleRender();
            return;
        }
        if (key.equals("debian-install") || key.equals("linux-install")) {
            busy = true;
            note("debian-install: fetching a real rootfs through the engine", R.color.term_dim);
            Shell.installDebian(this, shellSink());
            return;
        }
        if (key.equals("proot-install")) {
            busy = true;
            Shell.installProot(this, shellSink());
            return;
        }
        if (key.equals("debian") || key.equals("linux")) {
            enterDebian();
            return;
        }
        run(cmd);
    }

    /** Everything that is not one of the keys above goes to the real shell. */
    private void run(String cmd) {
        if (session != null && session.isRunning()) {
            session.write(cmd + "\n");
            return;
        }
        // no pty on this install: the same command through the engine's shell, line by line
        note(cmd, R.color.term_prompt);
        Shell.run(this, cwd, cmd, shellSink());
    }

    private void help() {
        note("keys this screen answers itself:", R.color.term_dim);
        note("  help            this list", R.color.term_fg);
        note("  clear           clear the screen", R.color.term_fg);
        note("  theme           switch light/dark", R.color.term_fg);
        note("  debian-install  download and unpack a Debian rootfs (~74 MB, once)", R.color.term_fg);
        note("  proot-install   install proot (needed by debian)", R.color.term_fg);
        note("  debian          enter the Debian rootfs on a pty", R.color.term_fg);
        note("  \u21BB (top right)  restart the session", R.color.term_fg);
        note("everything else runs in the shell the engine ships (ls, cat, tar, ps, df, ...)",
                R.color.term_dim);
        note("start folder: " + cwd.getAbsolutePath(), R.color.term_dim);
        scheduleRender();
    }

    /** A real bash inside the rootfs, on its own pty: proot -r root -0 -w /root … /bin/bash -l. */
    private void enterDebian() {
        File root = Shell.debianRoot(this);
        String shellPath = Shell.shellIn(root);
        if (shellPath == null) {
            note("Debian is not installed. Type:  debian-install", R.color.term_fg);
            scheduleRender();
            return;
        }
        File proot = new File(getFilesDir(), "bin/proot");
        if (!proot.isFile()) {
            note("proot is missing, installing it first\u2026", R.color.term_dim);
            busy = true;
            Shell.installProot(this, shellSink());
            return;
        }
        if (session != null) session.destroy();
        session = null;
        pty = true;
        final TerminalSession[] box = new TerminalSession[1];
        box[0] = new TerminalSession(new TerminalSession.Listener() {
            @Override public void onStarted(int pid, int r, int c) {
                if (session != box[0]) return;
                note("debian pty " + r + "x" + c + " \u00B7 " + shellPath + " in " + root.getAbsolutePath(),
                        R.color.term_dim);
            }

            @Override public void onOutput(String text) {
                if (session != box[0]) return;
                screen.feed(text);
                scheduleRender();
            }

            @Override public void onExit(int status) {
                if (session != box[0]) return;
                note("[debian session ended with " + status + "]", R.color.term_dim);
                scheduleRender();
            }
        });
        session = box[0];
        String[] args = new String[]{proot.getAbsolutePath(), "-r", root.getAbsolutePath(), "-0",
                "-w", "/root", "-b", "/dev", "-b", "/proc", "-b", "/sys", "-b", "/storage",
                shellPath, "-l"};
        try {
            session.start(proot.getAbsolutePath(), args, root, environment(root), rows(), cols());
        } catch (Throwable t) {
            pty = false;
            session = null;
            LogStore.e("Terminal", "cannot open the debian pty", t);
            note("could not start proot on a pty: " + brief(t), R.color.term_fg);
        }
        scheduleRender();
    }

    /** The engine's own output, streamed into this screen. */
    private Shell.Sink shellSink() {
        return (text, kind) -> main.post(() -> {
            if (kind == Shell.DONE) {
                busy = false;
                if (!pty) note("done", R.color.term_dim);
                scheduleRender();
                return;
            }
            if (text == null) return;
            int color = kind == Shell.ERR ? R.color.err
                    : kind == Shell.DIM ? R.color.term_dim
                    : kind == Shell.ACCENT ? R.color.term_prompt : R.color.term_fg;
            note(text, color);
            scheduleRender();
        });
    }

    private void note(String text, int colorRes) {
        screen.note(text, ContextCompat.getColor(this, colorRes));
    }

    private static String brief(Throwable t) {
        String m = t.getMessage();
        return m == null || m.isEmpty() ? t.getClass().getSimpleName() : m;
    }
}
