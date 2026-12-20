package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;

import java.util.Locale;

/** Clone screen: URL, branch, folder, options and an animated progress card. */
public class CloneActivity extends SubActivity {

    private EditText url, branch, dir, loc;
    private SwitchCompat shallow, priv;
    private boolean dirDirty, autoSet;
    private ValueAnimator anim;

    @Override protected int contentLayout() { return R.layout.content_clone; }
    @Override protected String screenTitle() { return "Clone repository"; }
    @Override protected String screenSubtitle() { return "Download a Git project"; }

    @Override
    protected void onReady() {
        url = findViewById(R.id.cUrl);
        branch = findViewById(R.id.cBranch);
        dir = findViewById(R.id.cDir);
        loc = findViewById(R.id.cLoc);
        branch.setText("main");
        loc.setText("/storage/emulated/0/NirvaqProjects");
        shallow = option(R.id.rowShallow, "Shallow clone", "Latest commit only, much faster", R.drawable.ic_bolt, false);
        priv = option(R.id.rowPrivate, "Private repository", "Sign in with a personal access token", R.drawable.ic_link, false);
        priv.setOnCheckedChangeListener((b, on) -> findViewById(R.id.authBox).setVisibility(on ? View.VISIBLE : View.GONE));

        url.addTextChangedListener(new Watch() {
            @Override
            public void afterTextChanged(Editable e) {
                hideErr(url, R.id.err_cUrl);
                if (!dirDirty) {
                    autoSet = true;
                    dir.setText(repoName(e.toString()));
                    autoSet = false;
                }
            }
        });
        dir.addTextChangedListener(new Watch() {
            @Override
            public void afterTextChanged(Editable e) {
                if (!autoSet) dirDirty = true;
                hideErr(dir, R.id.err_cDir);
            }
        });
        View go = findViewById(R.id.btnClone);
        go.setOnClickListener(v -> start());
        Ui.press(go, go, 0.97f);
    }

    private abstract static class Watch implements TextWatcher {
        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
    }

    private SwitchCompat option(int id, String title, String desc, int icon, boolean on) {
        View row = findViewById(id);
        ((TextView) row.findViewById(R.id.rwTitle)).setText(title);
        ((TextView) row.findViewById(R.id.rwDesc)).setText(desc);
        ((android.widget.ImageView) row.findViewById(R.id.rwIcon)).setImageResource(icon);
        SwitchCompat sw = row.findViewById(R.id.rwSwitch);
        sw.setChecked(on);
        row.setOnClickListener(v -> sw.toggle());
        return sw;
    }

    private static String repoName(String u) {
        String s = u.trim();
        if (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        s = s.substring(s.lastIndexOf('/') + 1);
        s = s.substring(s.lastIndexOf(':') + 1);
        if (s.endsWith(".git")) s = s.substring(0, s.length() - 4);
        return s;
    }

    private void hideErr(EditText f, int errId) {
        f.setBackgroundResource(R.drawable.ide_bg_input);
        findViewById(errId).setVisibility(View.GONE);
    }

    private boolean fail(EditText f, int errId, String msg) {
        f.setBackgroundResource(R.drawable.bg_input_error);
        TextView e = findViewById(errId);
        e.setText(msg);
        e.setVisibility(View.VISIBLE);
        Sheets.shake(f);
        return false;
    }

    private void start() {
        String u = url.getText().toString().trim();
        String d = dir.getText().toString().trim();
        boolean ok = true;
        if (!(u.startsWith("http://") || u.startsWith("https://") || u.startsWith("git@"))) {
            ok = fail(url, R.id.err_cUrl, u.isEmpty() ? "Enter a repository URL" : "URL must start with https:// or git@");
        }
        if (d.isEmpty() || d.contains("/")) ok = fail(dir, R.id.err_cDir, "Enter a folder name without slashes");
        if (!ok) return;

        Sheets.hideKeyboard(url);
        findViewById(R.id.formBox).animate().alpha(0.4f).setDuration(200).start();
        findViewById(R.id.btnClone).setEnabled(false);
        findViewById(R.id.btnClone).animate().alpha(0.5f).setDuration(200).start();
        View card = findViewById(R.id.cloneCard);
        card.setAlpha(0f);
        card.setVisibility(View.VISIBLE);
        card.animate().alpha(1f).setDuration(240).start();

        final IndeterminateBar bar = findViewById(R.id.cBar);
        final TextView status = findViewById(R.id.cStatus), pct = findViewById(R.id.cPct), log = findViewById(R.id.cLog);
        final String name = d, br = branch.getText().toString().trim().isEmpty() ? "main" : branch.getText().toString().trim();
        final boolean sh = shallow.isChecked();
        log.setText("Cloning into '" + name + "'...");
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(sh ? 2600 : 4600);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            float p = (float) a.getAnimatedValue();
            bar.setProgress(p);
            pct.setText(String.format(Locale.US, "%d%%", Math.round(p * 100)));
            status.setText(p < 0.12f ? "Resolving host" : p < 0.78f ? "Receiving objects" : p < 0.93f ? "Resolving deltas" : "Checking out " + br);
        });
        anim.addListener(new AnimatorListenerAdapter() {
            boolean cancelled;

            @Override
            public void onAnimationCancel(Animator an) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator an) {
                if (cancelled) return;
                finishClone(name, br);
            }
        });
        anim.start();
    }

    private void finishClone(String name, String br) {
        Project p = new Project();
        p.name = name;
        p.pkg = "git." + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        p.branch = br;
        p.glyph = "git";
        p.tile = Math.abs(name.hashCode()) % Ui.TILE.length;
        String base = loc.getText().toString().trim();
        p.location = base + (base.endsWith("/") ? "" : "/") + name;
        ProjectRepo.get().add(p);
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("created", name);
        startActivity(i);
        finish();
    }

    @Override
    protected void onDestroy() {
        if (anim != null) anim.cancel();
        super.onDestroy();
    }
}
