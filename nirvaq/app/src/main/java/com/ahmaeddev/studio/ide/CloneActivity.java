package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.build.GitHelper;
import com.ahmaeddev.studio.core.Perm;

import android.content.Intent;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;

import org.eclipse.jgit.lib.ProgressMonitor;

import java.io.File;
import java.util.Locale;

/**
 * Clone screen: URL, branch, folder and options, driving a real JGit clone.
 *
 * <p>JGit reports its own progress through the monitor below, and the repository becomes a project
 * in the list only once it really arrived on disk. Leaving this screen cancels the download,
 * because the monitor answers {@code isCancelled} from the real lifecycle state.</p>
 */
public class CloneActivity extends SubActivity {

    private EditText url, branch, dir, loc, user, token;
    private SwitchCompat fast, priv;
    private boolean dirDirty, permAsked;
    private View form, go, card;
    private IndeterminateBar bar;
    private TextView status, pct, log;

    @Override protected int contentLayout() { return R.layout.content_clone; }
    @Override protected String screenTitle() { return "Clone repository"; }
    @Override protected String screenSubtitle() { return "Download a Git project"; }

    @Override
    protected void onReady() {
        form = findViewById(R.id.formBox);
        go = findViewById(R.id.btnClone);
        card = findViewById(R.id.cloneCard);
        bar = findViewById(R.id.cBar);
        status = findViewById(R.id.cStatus);
        pct = findViewById(R.id.cPct);
        log = findViewById(R.id.cLog);

        url = findViewById(R.id.cUrl);
        branch = findViewById(R.id.cBranch);
        dir = findViewById(R.id.cDir);
        loc = findViewById(R.id.cLoc);
        user = findViewById(R.id.cUser);
        token = findViewById(R.id.cToken);

        branch.setText("main");
        loc.setText(Prefs.location());

        fast = option(R.id.rowShallow, "Fast clone", "Only the branch you ask for, no tags",
                R.drawable.ic_bolt, false);
        priv = option(R.id.rowPrivate, "Private repository", "Sign in with a personal access token",
                R.drawable.ic_link, false);
        final View auth = findViewById(R.id.authBox);
        auth.setVisibility(View.GONE);
        priv.setOnCheckedChangeListener((b, on) -> auth.setVisibility(on ? View.VISIBLE : View.GONE));

        url.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable e) {
                clear(R.id.err_cUrl);
                String name = GitHelper.repoName(e.toString());
                if (!dirDirty && !e.toString().trim().isEmpty() && !"repo".equals(name)) dir.setText(name);
            }
        });
        dir.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable e) { dirDirty = true; clear(R.id.err_cDir); }
        });
        go.setOnClickListener(v -> start());
        Ui.press(go, go, 0.97f);
    }

    private SwitchCompat option(int rowId, String title, String desc, int icon, boolean on) {
        View row = findViewById(rowId);
        ((TextView) row.findViewById(R.id.rwTitle)).setText(title);
        ((TextView) row.findViewById(R.id.rwDesc)).setText(desc);
        ((ImageView) row.findViewById(R.id.rwIcon)).setImageResource(icon);
        SwitchCompat sw = row.findViewById(R.id.rwSwitch);
        sw.setChecked(on);
        row.setOnClickListener(v -> sw.toggle());
        return sw;
    }

    private void clear(int errId) {
        TextView t = findViewById(errId);
        if (t != null) t.setText("");
    }

    private boolean fail(View field, int errId, String msg) {
        ((TextView) findViewById(errId)).setText(msg);
        field.requestFocus();
        return false;
    }

    // ---- the clone ------------------------------------------------------------------------

    private void start() {
        String u = url.getText().toString().trim();
        String d = dir.getText().toString().trim();
        boolean ok = true;
        if (u.isEmpty()) ok = fail(url, R.id.err_cUrl, "Enter a repository URL");
        else if (!(u.startsWith("https://") || u.startsWith("http://") || u.startsWith("git@")))
            ok = fail(url, R.id.err_cUrl, "Use an https:// or git@ address");
        if (d.isEmpty()) ok = fail(dir, R.id.err_cDir, "Enter a folder name");
        else if (d.contains("/") || d.startsWith("."))
            ok = fail(dir, R.id.err_cDir, "Use a plain folder name, without slashes");
        if (!ok) return;

        String base = loc.getText().toString().trim();
        final File target = base.isEmpty() ? new File(d) : new File(base, d);

        if (target.exists() && GitHelper.isRepo(target)) {
            Sheets.confirm(this, "Already cloned", target.getAbsolutePath()
                    + " already holds a Git repository.", "Open it", false, () -> register(d, target, ""));
            return;
        }
        if (target.exists() && !Engine.isEmpty(target)) {
            fail(dir, R.id.err_cDir, "This folder already exists and is not empty");
            return;
        }
        if (!Perm.files(this) && !Perm.writable(target.getParentFile())) {
            if (permAsked) {
                Ui.snack(this, "Storage access was not granted, so nothing was downloaded");
                return;
            }
            permAsked = true;
            Sheets.confirm(this, "Storage access needed",
                    "A clone writes the repository into " + target.getParentFile().getAbsolutePath()
                            + ", which is outside the app's own folder.\n\nOn the next screen allow \u201cAll files access\u201d"
                            + " for NIRVAQ IDE so the engine can write project folders.",
                    "Allow", false, () -> Perms.ask(this, this::start));
            return;
        }
        beginClone(u, d, target);
    }

    private void beginClone(String u, String d, File target) {
        Sheets.hideKeyboard(url);
        form.animate().alpha(0.4f).setDuration(200).start();
        go.setEnabled(false);
        go.animate().alpha(0.5f).setDuration(200).start();
        card.setVisibility(View.VISIBLE);
        card.setAlpha(0f);
        card.animate().alpha(1f).setDuration(240).start();
        bar.setVisibility(View.VISIBLE);
        pct.setText("");
        status.setText("Cloning");
        log.setText("Cloning " + u + " into " + target.getAbsolutePath()
                + "\nLeaving this screen cancels the download.");

        final String br = branch.getText().toString().trim();
        final String usr = priv.isChecked() ? user.getText().toString().trim() : "";
        final String tok = priv.isChecked() ? token.getText().toString().trim() : "";
        final boolean quick = fast.isChecked();

        new Thread(() -> {
            Throwable err = null;
            try {
                GitHelper.clone(u, target, br, usr, tok, quick, new UiProgress());
            } catch (Throwable t) {
                err = t;
            }
            final Throwable e = err;
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (e == null) done(d, target, br);
                else failed(e);
            });
        }, "git-clone").start();
    }

    /** The repository arrived: register it and hand the branch JGit really checked out to the list. */
    private void done(String name, File target, String asked) {
        if (!GitHelper.isRepo(target)) {
            failed(new IllegalStateException("No repository was written to " + target.getAbsolutePath()));
            return;
        }
        String real = GitHelper.currentBranch(target);
        register(name, target, real.isEmpty() ? asked : real);
    }

    private void register(String name, File target, String branchName) {
        Project p = new Project();
        p.name = name;
        p.pkg = "git." + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        p.branch = branchName == null ? "" : branchName;
        p.remote = url.getText().toString().trim();
        p.git = true;
        p.glyph = "git";
        p.tile = Math.abs(name.hashCode()) % Ui.TILE.length;
        p.location = target.getAbsolutePath();
        ProjectRepo.get().add(p);
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("created", name);
        startActivity(i);
        finish();
    }

    private void failed(Throwable t) {
        String msg = t == null ? "Unknown error"
                : (t.getMessage() == null || t.getMessage().isEmpty() ? t.toString() : t.getMessage());
        LogStore.e("Git", "clone failed", t);
        status.setText("Clone failed");
        pct.setText("");
        bar.setVisibility(View.GONE);
        log.setText(log.getText() + "\n" + msg);
        go.setEnabled(true);
        go.animate().alpha(1f).setDuration(200).start();
        form.animate().alpha(1f).setDuration(200).start();
        Sheets.info(this, "Clone failed", msg
                + "\n\nCheck the URL and the branch name, and the network or the token you used.");
    }

    /** JGit reports real work here; the card shows exactly what it reports. */
    private final class UiProgress implements ProgressMonitor {
        private String title = "Cloning";
        private int total = -1;
        private int done;

        @Override public void start(int totalTasks) {
            show(title, 0, 0);
        }

        @Override public void beginTask(String t, int totalWork) {
            if (t != null && !t.isEmpty()) title = t;
            total = totalWork;
            done = 0;
            show(title, done, total);
        }

        @Override public void update(int completed) {
            done += completed;
            show(title, done, total);
        }

        @Override public void endTask() { }

        @Override public boolean isCancelled() {
            return isFinishing() || isDestroyed();
        }

        private void show(final String label, final int completed, final int workTotal) {
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                card.setVisibility(View.VISIBLE);
                status.setText(label);
                if (workTotal > 1) {
                    float f = Math.max(0f, Math.min(1f, (float) completed / (float) workTotal));
                    bar.setProgress(f);
                    pct.setText(Math.round(f * 100) + "%");
                } else {
                    bar.setIndeterminate();
                    pct.setText("");
                }
            });
        }
    }
}
