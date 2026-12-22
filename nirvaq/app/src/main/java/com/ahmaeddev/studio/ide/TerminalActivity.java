package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.graphics.Color;
import android.os.Build;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.io.File;
import java.util.Locale;

/** Small built-in shell. It runs a handful of real commands against the app's own data. */
public class TerminalActivity extends SubActivity {

    private static final String PROMPT = "nirvaq@android:~$ ";
    private boolean busy;
    private java.io.File cwd;
    private final SpannableStringBuilder out = new SpannableStringBuilder();
    private TextView view;
    private ScrollView scroll;
    private EditText input;

    @Override protected int contentLayout() { return R.layout.content_terminal; }
    @Override protected String screenTitle() { return "Terminal"; }
    @Override protected String screenSubtitle() { return "busybox \u00B7 proot"; }
    @Override protected int actionIcon() { return R.drawable.ic_trash; }

    @Override
    protected void onAction() {
        out.clear();
        render();
    }

    @Override
    protected void onReady() {
        view = findViewById(R.id.termOut);
        view.setTextSize(Prefs.terminalFont());
        cwd = Shell.home(this);
        scroll = findViewById(R.id.termScroll);
        input = findViewById(R.id.termIn);
        println("NIRVAQ Terminal 1.0", R.color.term_prompt);
        println("Type \u2018help\u2019 to see the available commands.\n", R.color.term_dim);
        input.setOnEditorActionListener((v, a, e) -> {
            if (a == EditorInfo.IME_ACTION_SEND || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                submit();
                return true;
            }
            return false;
        });
        findViewById(R.id.termSend).setOnClickListener(v -> submit());
        input.requestFocus();
    }

    private void submit() {
        String cmd = input.getText().toString().trim();
        input.setText("");
        int s = out.length();
        out.append(PROMPT).append(cmd).append('\n');
        out.setSpan(new ForegroundColorSpan(ContextCompat.getColor(this, R.color.term_prompt)), s, s + PROMPT.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (!cmd.isEmpty()) run(cmd);
        render();
    }

    private void println(String t, int colorRes) {
        int s = out.length();
        out.append(t).append('\n');
        out.setSpan(new ForegroundColorSpan(ContextCompat.getColor(this, colorRes)), s, out.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        render();
    }

    private void render() {
        view.setText(out);
        scroll.post(() -> scroll.fullScroll(android.view.View.FOCUS_DOWN));
    }

    private void line(String t) {
        out.append(t).append('\n');
    }

    private final Shell.Sink sink = new Shell.Sink() {
        @Override
        public void line(final String text, final int kind) {
            main.post(() -> {
                if (kind == Shell.DONE) {
                    busy = false;
                    render();
                    return;
                }
                if (text == null) return;
                if (kind == Shell.ERR) bad(text);
                else println(text, kind == Shell.DIM ? R.color.term_dim
                        : kind == Shell.ACCENT ? R.color.term_prompt : R.color.term_fg);
                render();
            });
        }
    };

    /**
     * Real commands only: anything that is not one of the few keys below goes to the busybox shell
     * the engine ships, and its output is what appears on screen.
     */
    private void run(String cmd) {
        String c = cmd.trim();
        if (c.isEmpty()) return;
        if (busy) {
            bad("a command is still running");
            render();
            return;
        }
        if (c.equals("help")) {
            println("keys:", R.color.term_dim);
            println("  help            this list", R.color.term_fg);
            println("  clear           clear the screen", R.color.term_fg);
            println("  theme           switch light/dark", R.color.term_fg);
            println("  debian-install  download and unpack a Debian rootfs (~74 MB, once)", R.color.term_fg);
            println("  proot-install   install proot (needed by debian)", R.color.term_fg);
            println("  debian          enter the Debian rootfs", R.color.term_fg);
            println("  cd <dir>        move the working folder", R.color.term_fg);
            println("everything else runs in the busybox shell (ls, cat, tar, ps, df, ...)", R.color.term_dim);
            println("start folder: " + cwd.getAbsolutePath(), R.color.term_dim);
            render();
            return;
        }
        if (c.equals("clear")) {
            out.clear();
            render();
            return;
        }
        if (c.equals("theme")) {
            Ui.toggleTheme(this);
            return;
        }
        if (c.equals("debian") || c.equals("linux")) {
            busy = true;
            Shell.enterDebian(this, sink);
            return;
        }
        if (c.equals("debian-install") || c.equals("linux-install")) {
            busy = true;
            Shell.installDebian(this, sink);
            return;
        }
        if (c.equals("proot-install")) {
            busy = true;
            Shell.installProot(this, sink);
            return;
        }
        if (c.equals("cd")) {
            cwd = Shell.home(this);
            println(cwd.getAbsolutePath(), R.color.term_dim);
            render();
            return;
        }
        if (c.startsWith("cd ")) {
            File d = new File(cwd, c.substring(3).trim());
            if (d.isDirectory()) {
                try {
                    cwd = d.getCanonicalFile();
                } catch (java.io.IOException e) {
                    cwd = d;
                }
                println(cwd.getAbsolutePath(), R.color.term_dim);
            } else {
                bad("cd: no such folder: " + c.substring(3).trim());
            }
            render();
            return;
        }
        busy = true;
        render();
        Shell.run(this, cwd, c, sink);
    }

    /** A failed line keeps the terminal's own red. */
    private void bad(String text) {
        int s = out.length();
        out.append(text).append('\n');
        out.setSpan(new android.text.style.ForegroundColorSpan(android.graphics.Color.parseColor("#E5686C")),
                s, out.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
}
