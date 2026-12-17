package com.ahmaeddev.studio;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ahmaeddev.studio.BaseActivity;
import com.ahmaeddev.studio.core.Fonts;
import com.ahmaeddev.studio.core.Res;
import com.ahmaeddev.studio.core.UI;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/**
 * Terminal: a real shell, presented the way a terminal should be — a title bar that names the
 * working directory, a scrollback that keeps the command and its output apart, and a prompt row
 * that always looks like it is waiting for you.
 */
public class TerminalActivity extends BaseActivity {
    private static final int BG = 0xFF0C1116, BAR = 0xFF141B22, LINE = 0xFF1F2A33;
    private static final int TXT = 0xFFDDE6ED, DIM = 0xFF7C8A97, ACCENT = 0xFF6EE7B7;

    private TextView out, prompt, status;
    private EditText input;
    private ScrollView sv;
    private File cwd;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<String> history = new ArrayList<>();
    private int histIndex = -1;
    private boolean busy;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String root = getIntent().getStringExtra("root");
        cwd = root == null ? new File("/") : new File(root);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(BG);

        // ---- title bar: name on the left, state on the right
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(BAR);
        bar.setPadding(UI.dp(this, 16), UI.dp(this, 12), UI.dp(this, 10), UI.dp(this, 12));

        TextView dot = new TextView(this);
        dot.setText("●");
        dot.setTextSize(9);
        dot.setTextColor(ACCENT);
        bar.addView(dot);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(UI.dp(this, 8), 0, 0, 0);
        TextView name = new TextView(this);
        name.setText("Terminal");
        name.setTextSize(15);
        name.setTextColor(TXT);
        name.setTypeface(Fonts.medium());
        titles.addView(name);
        status = new TextView(this);
        status.setTextSize(10.5f);
        status.setTextColor(DIM);
        status.setTypeface(Fonts.mono());
        titles.addView(status);
        bar.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        bar.addView(iconButton("⌫", v -> clearAll()));
        bar.addView(iconButton("⧉", v -> UI.copy(this, Res.s(R.string.terminal_output), out.getText().toString())));
        bar.addView(iconButton("✕", v -> finish()));
        page.addView(bar);

        View rule = new View(this);
        rule.setBackgroundColor(LINE);
        page.addView(rule, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        // ---- scrollback
        sv = new ScrollView(this);
        sv.setFillViewport(true);
        out = new TextView(this);
        out.setTextSize(12.5f);
        out.setTextColor(TXT);
        out.setTypeface(Fonts.mono());
        out.setLineSpacing(UI.dp(this, 2), 1f);
        out.setTextIsSelectable(true);
        out.setPadding(UI.dp(this, 14), UI.dp(this, 12), UI.dp(this, 14), UI.dp(this, 14));
        sv.addView(out);
        page.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- prompt row
        LinearLayout promptRow = new LinearLayout(this);
        promptRow.setOrientation(LinearLayout.HORIZONTAL);
        promptRow.setGravity(Gravity.CENTER_VERTICAL);
        promptRow.setBackgroundColor(BAR);
        promptRow.setPadding(UI.dp(this, 14), UI.dp(this, 8), UI.dp(this, 10), UI.dp(this, 8));

        prompt = new TextView(this);
        cursorTick();
        prompt.setText("$");
        prompt.setTextSize(13);
        prompt.setTextColor(ACCENT);
        prompt.setTypeface(Fonts.mono());
        prompt.setPadding(0, 0, UI.dp(this, 8), 0);
        promptRow.addView(prompt);

        input = new EditText(this);
        input.setHint(Res.s(R.string.terminal_hint));
        input.setHintTextColor(0xFF4E5A66);
        input.setTextColor(TXT);
        input.setTextSize(13);
        input.setTypeface(Fonts.mono());
        input.setSingleLine(true);
        input.setBackground(null);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        input.setPadding(0, UI.dp(this, 6), 0, UI.dp(this, 6));
        promptRow.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView send = new TextView(this);
        send.setText("↵");
        send.setTextSize(16);
        send.setTextColor(ACCENT);
        send.setPadding(UI.dp(this, 10), UI.dp(this, 4), UI.dp(this, 4), UI.dp(this, 4));
        send.setOnClickListener(v -> submit());
        promptRow.addView(send);
        page.addView(promptRow);

        out.setOnLongClickListener(v -> {
            new com.ahmaeddev.studio.core.MenuSheet(this)
                    .header(Res.s(R.string.terminal_actions))
                    .add(0, R.drawable.mi_copy, Res.s(R.string.copy_all))
                    .add(1, R.drawable.mi_search, Res.s(R.string.select_text))
                    .add(2, R.drawable.mi_trash, Res.s(R.string.clear_screen))
                    .show(page, id -> {
                        if (id == 0) UI.copy(this, Res.s(R.string.terminal_output), out.getText().toString());
                        else if (id == 1) { out.setTextIsSelectable(true); out.requestFocus(); }
                        else if (id == 2) clearAll();
                    });
            return true;
        });

        // ---- the key row every terminal on Android has
        page.addView(keyRow());

        setContentView(page);

        input.setOnEditorActionListener((v, action, ev) -> { submit(); return true; });
        input.setOnKeyListener((v, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (code == KeyEvent.KEYCODE_DPAD_UP && !history.isEmpty()) {
                histIndex = histIndex < 0 ? history.size() - 1 : Math.max(0, histIndex - 1);
                input.setText(history.get(histIndex));
                input.setSelection(input.getText().length());
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_DOWN && histIndex >= 0) {
                if (++histIndex >= history.size()) { histIndex = -1; input.setText(""); }
                else input.setText(history.get(histIndex));
                return true;
            }
            return false;
        });

        setDir(cwd);
        write(DIM, "busybox · " + android.os.Build.SUPPORTED_ABIS[0] + " · Android " + android.os.Build.VERSION.RELEASE);
        write(DIM, "↑ ↓ history    ⧉ copy    ⌫ clear");
    }

    private View keyRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackgroundColor(0xFF10161C);
        row.setPadding(UI.dp(this, 6), UI.dp(this, 6), UI.dp(this, 6), UI.dp(this, 6));
        String[][] keys = {{"ESC", "\u001b"}, {"CTRL", ""}, {"ALT", ""}, {"TAB", "\t"},
                {"↑", "\u001b[A"}, {"↓", "\u001b[B"}, {"←", "\u001b[D"}, {"→", "\u001b[C"},
                {"/", "/"}, {"|", "|"}, {"~", "~"}, {"-", "-"}};
        for (String[] k : keys) {
            TextView b = new TextView(this);
            b.setText(k[0]);
            b.setTextSize(11.5f);
            b.setTextColor(DIM);
            b.setTypeface(Fonts.mono());
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, UI.dp(this, 8), 0, UI.dp(this, 8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lp.setMarginEnd(UI.dp(this, 2));
            b.setLayoutParams(lp);
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xFF1A232C);
            g.setCornerRadius(UI.dp(this, 6));
            b.setBackground(g);
            b.setOnClickListener(v -> {
                if (k[0].equals("CTRL") || k[0].equals("ALT")) {
                    ctrl = !ctrl;
                    b.setTextColor(ctrl ? ACCENT : DIM);
                    return;
                }
                input.getText().insert(input.getSelectionStart(), k[1]);
            });
            row.addView(b);
        }
        return row;
    }

    private boolean ctrl;

    /** Debian arm64 rootfs, mirrored on GitHub so the phone can reach it. */
    private static final String PROOT_DEB_URL =
            "https://mirrors.in2.sahilister.net/termux/termux-main/pool/main/p/proot/proot_5.1.107.105_arm.deb";

    private static final String ROOTFS_URL =
            "https://raw.githubusercontent.com/EXALAB/Anlinux-Resources/master/Rootfs/Debian/arm64/debian-rootfs-arm64.tar.xz";

    /** A cursor that blinks, so the screen behaves like a terminal and not a text box. */
    private void cursorTick() {
        main.postDelayed(new Runnable() {
            boolean on = true;
            @Override public void run() {
                on = !on;
                prompt.setText(on ? "$" : "$▏");
                main.postDelayed(this, 520);
            }
        }, 520);
    }

    /** Spins while a command runs, in the status line under the title. */
    private void spin(final String label) {
        final String[] f = {"⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏"};
        final int[] i = {0};
        final Runnable r = new Runnable() {
            @Override public void run() {
                if (!busy) return;
                status.setText(f[i[0]++ % f.length] + "  " + label);
                main.postDelayed(this, 90);
            }
        };
        main.post(r);
    }

    private View iconButton(String glyph, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(glyph);
        t.setTextSize(15);
        t.setTextColor(DIM);
        t.setGravity(Gravity.CENTER);
        t.setLayoutParams(new LinearLayout.LayoutParams(UI.dp(this, 40), UI.dp(this, 40)));
        t.setOnClickListener(l);
        return t;
    }

    private void setDir(File d) {
        cwd = d;
        status.setText(shortPath(d.getAbsolutePath()));
    }

    private static String shortPath(String p) {
        String home = "/storage/emulated/0/";
        if (p.startsWith(home)) p = "~/" + p.substring(home.length());
        return p.length() > 46 ? "…" + p.substring(p.length() - 45) : p;
    }

    private void write(int color, String text) {
        android.text.SpannableString ss = new android.text.SpannableString(text + "\n");
        ss.setSpan(new android.text.style.ForegroundColorSpan(color), 0, ss.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.append(ss);
        sv.post(() -> sv.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private void clearAll() { out.setText(""); }

    private void submit() {
        String all = input.getText().toString();
        input.setText("");
        if (all.trim().isEmpty()) return;
        for (String one : all.split("\n")) {
            String line = one;
            int hash = line.indexOf(" #");
            if (hash >= 0) line = line.substring(0, hash);          // drop a trailing comment
            line = line.trim();
            if (!line.isEmpty()) execute(line);
        }
    }

    private void execute(String c) {
        history.add(c);
        histIndex = -1;
        if (c.equals("clear")) { clearAll(); return; }
        if (c.equals("debian-install") || c.equals("linux-install") || c.equals("install-linux")) { installDebian(); return; }
        if (c.equals("debian") || c.equals("linux")) { enterDebian(); return; }
        if (c.equals("proot-install")) { installProot(); return; }
        if (c.startsWith("cd ")) {
            File d = new File(cwd, c.substring(3).trim());
            if (d.isDirectory()) setDir(d);
            else write(0xFFF87171, "cd: no such folder");
            return;
        }
        write(ACCENT, "$ " + c);
        busy = true;
        spin(c.length() > 24 ? c.substring(0, 24) + "…" : c);
        final File sh = shell();
        new Thread(() -> {
            try {
                ProcessBuilder pb = new ProcessBuilder(sh.getAbsolutePath(), "-c", c);
                pb.directory(cwd);
                pb.redirectErrorStream(true);
                pb.environment().put("HOME", cwd.getAbsolutePath());
                pb.environment().put("PATH", new File(getFilesDir(), "bin") + ":/system/bin:/system/xbin");
                pb.environment().put("TERM", "dumb");
                Process p = pb.start();
                BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
                String line;
                StringBuilder sb = new StringBuilder();
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
                int code = p.waitFor();
                final String text = sb.toString().trim();
                main.post(() -> {
                    busy = false;
                    setDir(cwd);
                    if (!text.isEmpty()) write(TXT, text);
                    if (code != 0) write(0xFFF87171, "exit " + code);
                });
            } catch (final Exception e) {
                busy = false;
                main.post(() -> { setDir(cwd); write(0xFFF87171, String.valueOf(e.getMessage())); });
            }
        }).start();
    }

    /**
     * One-time bootstrap of a real Debian rootfs into files/debian.
     *
     * <p>The archive is fetched from a mirror that is reachable from the phone, unpacked with the
     * bundled busybox, and then entered with proot. Progress is printed into the terminal so the
     * user sees what is happening instead of a frozen screen.</p>
     */
    private void installDebian() {
        if (busy) return;
        final File root = new File(getFilesDir(), "debian");
        if (shellIn(root) != null) { write(DIM, "Debian is already installed at " + root); return; }
        busy = true;
        write(ACCENT, "$ install debian");
        write(DIM, "downloading rootfs (~74 MB)…");
        new Thread(() -> {
            File tar = new File(getCacheDir(), "debian-rootfs.tar.xz");
            try {
                java.net.URL url = new java.net.URL(ROOTFS_URL);
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) url.openConnection();
                c.setConnectTimeout(20000);
                c.setReadTimeout(60000);
                c.connect();
                long total = c.getContentLength();
                java.io.InputStream in = c.getInputStream();
                java.io.FileOutputStream fos = new java.io.FileOutputStream(tar);
                byte[] buf = new byte[64 * 1024];
                long done = 0;
                int step = 0, n;
                while ((n = in.read(buf)) > 0) {
                    fos.write(buf, 0, n);
                    done += n;
                    int pct = total > 0 ? (int) (done * 100 / total) : 0;
                    if (pct >= step + 10) { step = pct; final int p2 = pct; main.post(() -> write(DIM, "  " + p2 + "%")); }
                }
                fos.close();
                in.close();
                root.mkdirs();
                main.post(() -> write(DIM, "unpacking…"));
                // busybox tar shells out to an external "xz" for .tar.xz, and that binary does not
                // exist on Android. Decompress here with the bundled XZ library, then plain tar.
                File plainTar = new File(getCacheDir(), "debian-rootfs.tar");
                try (java.io.InputStream xin = new org.tukaani.xz.XZInputStream(
                        new java.io.BufferedInputStream(new java.io.FileInputStream(tar)), 64 * 1024 * 1024);
                     java.io.OutputStream xos = new java.io.BufferedOutputStream(
                             new java.io.FileOutputStream(plainTar), 1 << 16)) {
                    byte[] b2 = new byte[64 * 1024];
                    int r2;
                    while ((r2 = xin.read(b2)) > 0) xos.write(b2, 0, r2);
                }
                main.post(() -> write(DIM, "extracting…"));
                // busybox tar cannot create the hard links inside a Debian rootfs on this
                // filesystem ("can't link ... Permission denied"), and it stops the extraction.
                // TarExtract turns every link into a copy, which is what a rootfs needs anyway.
                com.ahmaeddev.studio.jvm.TarExtract.extract(plainTar, root, null);
                int code = 0;
                tar.delete();
                plainTar.delete();
                final boolean ok = shellIn(root) != null;
                main.post(() -> {
                    busy = false;
                    if (ok) {
                        write(ACCENT, "Debian installed. Type:  debian");
                    } else {
                        write(0xFFF87171, "unpack failed (exit " + code + ")");
                    }
                });
            } catch (final Exception e) {
                busy = false;
                main.post(() -> write(0xFFF87171, String.valueOf(e.getMessage())));
            }
        }).start();
    }

    /**
     * Fetches proot from a Termux mirror, because it cannot be shipped inside the APK: the .deb is
     * an ar archive holding data.tar.xz, so the binary is pulled out here and placed in files/bin.
     * The phone reaches these mirrors; a desktop CI does not.
     */
    private void installProot() {
        final File out = new File(getFilesDir(), "bin/proot");
        if (out.isFile()) { write(DIM, "proot already installed"); return; }
        write(ACCENT, "$ install proot");
        new Thread(() -> {
            File deb = new File(getCacheDir(), "proot.deb");
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                        new java.net.URL(PROOT_DEB_URL).openConnection();
                c.setConnectTimeout(20000);
                c.setReadTimeout(60000);
                c.connect();
                java.io.InputStream in = c.getInputStream();
                java.io.FileOutputStream fos = new java.io.FileOutputStream(deb);
                byte[] b = new byte[32 * 1024];
                int n;
                while ((n = in.read(b)) > 0) fos.write(b, 0, n);
                fos.close();
                in.close();
                main.post(() -> write(DIM, "downloaded " + deb.length() / 1024 + " KB, unpacking…"));

                // ar archive: 8-byte magic, then 60-byte headers with a 10-byte size field
                java.io.RandomAccessFile raf = new java.io.RandomAccessFile(deb, "r");
                raf.seek(8);
                File dataTar = null;
                byte[] hdr = new byte[60];
                while (raf.getFilePointer() + 60 <= raf.length()) {
                    raf.readFully(hdr);
                    String name = new String(hdr, 0, 16, "US-ASCII").trim();
                    int size = Integer.parseInt(new String(hdr, 48, 10, "US-ASCII").trim());
                    if (name.startsWith("data.tar")) {
                        dataTar = new File(getCacheDir(), name);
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
                if (dataTar == null) { main.post(() -> write(0xFFF87171, "no data.tar in the package")); return; }

                File tmp = new File(getCacheDir(), "proot-x");
                tmp.mkdirs();
                Process p = new ProcessBuilder(shell().getAbsolutePath(), "-c",
                        "tar -xf " + dataTar.getAbsolutePath() + " -C " + tmp.getAbsolutePath()).redirectErrorStream(true).start();
                p.waitFor();

                File bin = new File(tmp, "data/data/com.termux/files/usr/bin/proot");
                if (!bin.isFile()) { main.post(() -> write(0xFFF87171, "proot not found inside the package")); return; }
                out.getParentFile().mkdirs();
                java.nio.file.Files.copy(bin.toPath(), out.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                out.setExecutable(true, false);
                deb.delete();
                dataTar.delete();
                final long sz = out.length();
                main.post(() -> write(ACCENT, "proot installed (" + (sz / 1024) + " KB). Type:  debian"));
            } catch (final Exception e) {
                busy = false;
                main.post(() -> { setDir(cwd); write(0xFFF87171, String.valueOf(e.getMessage())); });
            }
        }).start();
    }

    /** Enters the rootfs with proot, the way Termux does. */
    private void enterDebian() {
        File root = new File(getFilesDir(), "debian");
        String shellPath = shellIn(root);
        if (shellPath == null) { write(0xFFF87171, "Debian is not installed. Type:  install"); return; }
        File proot = new File(getFilesDir(), "bin/proot");
        if (!proot.exists()) { installProot(); write(DIM, "run  debian  again when it finishes"); return; }
        write(ACCENT, "$ debian");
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
                while ((line = r.readLine()) != null) { final String l = line; main.post(() -> write(TXT, l)); }
                int code = p.waitFor();
                main.post(() -> write(DIM, "session ended (" + code + ")"));
            } catch (final Exception e) {
                busy = false;
                main.post(() -> { setDir(cwd); write(0xFFF87171, String.valueOf(e.getMessage())); });
            }
        }).start();
    }

    /** bash inside the rootfs: /bin/bash, or usr/bin/bash when /bin is a merged-usr symlink. */
    private static String shellIn(File root) {
        for (String p : new String[]{"bin/bash", "usr/bin/bash", "bin/sh", "usr/bin/sh"}) {
            if (new File(root, p).isFile()) return "/" + p;
        }
        return null;
    }

    /** busybox reads its applet from argv[0], so it is linked under real names into files/bin. */
    private File shell() {
        try {
            File bin = new File(getFilesDir(), "bin");
            bin.mkdirs();
            File real = new File(getApplicationInfo().nativeLibraryDir, "libbusybox.so");
            if (!real.isFile()) return new File("/system/bin/sh");
            for (String n : new String[]{"busybox", "sh", "ls", "cat", "grep", "sed", "awk", "find",
                    "cp", "mv", "rm", "mkdir", "touch", "head", "tail", "wc", "sort", "uniq",
                    "tar", "gzip", "df", "du", "ps", "env", "echo", "chmod", "ln", "unzip", "zip"}) {
                File link = new File(bin, n);
                if (link.exists()) continue;
                try { android.system.Os.symlink(real.getAbsolutePath(), link.getAbsolutePath()); }
                catch (Throwable t) { try { android.system.Os.link(real.getAbsolutePath(), link.getAbsolutePath()); } catch (Throwable ignored) { } }
            }
            File prootLib = new File(getApplicationInfo().nativeLibraryDir, "libproot.so");
            if (prootLib.isFile()) {
                File link = new File(bin, "proot");
                if (!link.exists()) {
                    try { android.system.Os.symlink(prootLib.getAbsolutePath(), link.getAbsolutePath()); }
                    catch (Throwable t) { try { android.system.Os.link(prootLib.getAbsolutePath(), link.getAbsolutePath()); } catch (Throwable ignored) { } }
                }
            }
            File sh = new File(bin, "sh");
            return sh.exists() ? sh : new File("/system/bin/sh");
        } catch (Throwable t) {
            return new File("/system/bin/sh");
        }
    }
}
