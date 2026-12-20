package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.animation.ObjectAnimator;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.ahmaeddev.studio.BuildManager;
import com.ahmaeddev.studio.build.BuildEngine;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Installer;

import java.util.Locale;

/**
 * Build screen: overall progress, a step checklist, the build log and the result card.
 *
 * <p>Nothing here simulates a build. The screen is a listener on the engine's {@link BuildManager}:
 * starting a build goes through BuildManager.start (which runs it in BuildService, so it survives
 * leaving the screen), and the checklist, the bar and the log are driven by the stages and log lines
 * the engine reports. The APK shown in the result card is the file the engine actually produced.
 */
public class BuildActivity extends SubActivity implements BuildManager.Listener {

    private static final String[] STEPS = {"Configure project", "Process resources", "Compile sources",
            "Dex and merge", "Package APK", "Sign APK"};

    private Project project;
    private com.ahmaeddev.studio.core.Project core;
    private final ImageView[] icons = new ImageView[STEPS.length];
    private ObjectAnimator pulse;
    private int step = -1;
    private final StringBuilder log = new StringBuilder();
    private boolean finished;

    private IndeterminateBar bar;
    private TextView pct, logView, title;
    private BuildManager manager;

    @Override protected int contentLayout() { return R.layout.content_build; }
    @Override protected String screenTitle() { return "Build APK"; }
    @Override protected String screenSubtitle() { return project != null ? project.name : null; }

    @Override
    protected void onCreate(android.os.Bundle s) {
        ProjectRepo.init(this);
        project = ProjectRepo.get().find(getIntent().getStringExtra("project"));
        core = project == null ? null : project.core;
        super.onCreate(s);
    }

    @Override
    protected void onReady() {
        if (project == null || core == null) {
            finish();
            return;
        }
        LinearLayout steps = findViewById(R.id.steps);
        for (int i = 0; i < STEPS.length; i++) {
            View v = LayoutInflater.from(this).inflate(R.layout.item_step, steps, false);
            ((TextView) v.findViewById(R.id.stepText)).setText(STEPS[i]);
            icons[i] = v.findViewById(R.id.stepIcon);
            setIcon(i, R.drawable.ide_ic_clock, R.color.text2);
            steps.addView(v);
        }
        bar = findViewById(R.id.bBar);
        pct = findViewById(R.id.bPct);
        logView = findViewById(R.id.bLog);
        title = findViewById(R.id.bTitle);
        Ui.press(findViewById(R.id.btnDone), findViewById(R.id.btnDone), 0.96f);
        Ui.press(findViewById(R.id.btnInstall), findViewById(R.id.btnInstall), 0.96f);

        manager = BuildManager.get();
        manager.attach(this);
        String root = core.root.getAbsolutePath();
        if (manager.isRunningFor(root)) {
            // a build of this project is already running (or was running when the screen was left)
            log.append(manager.logSnapshot());
            onStage(manager.stage(), manager.percent());
        } else {
            ProjectRepo.get().setStatus(project.id, Project.BUILDING);
            BuildEngine.Options o = new BuildEngine.Options();
            o.variant = core.activeVariant();
            if (!manager.start(this, core, o)) {
                finished = true;
                title.setText("Could not start the build");
                logView.setText(manager.isRunning()
                        ? "A build of another project is already running."
                        : "The build service did not start.");
                ProjectRepo.get().setStatus(project.id, Project.FAILED);
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (pulse != null) pulse.cancel();
        if (manager != null) manager.detach(this);
        super.onDestroy();
    }

    // ---- BuildManager.Listener -----------------------------------------------------------

    @Override
    public void onStage(final String stage, final int percent) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (finished) return;
                bar.setProgress(percent / 100f);
                pct.setText(String.format(Locale.US, "%d%%", percent));
                if (stage != null && !stage.isEmpty() && !"Done".equals(stage)) title.setText(stage);
                advance(stepFor(percent));
            }
        });
    }

    @Override
    public void onLog(final String line) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                log.append(line).append('\n');
                logView.setText(tail(log));
                logView.post(new Runnable() {
                    @Override public void run() {
                        View sv = findViewById(R.id.bLog);
                        if (sv.getParent() instanceof android.widget.ScrollView) {
                            ((android.widget.ScrollView) sv.getParent()).fullScroll(View.FOCUS_DOWN);
                        }
                    }
                });
            }
        });
    }

    @Override
    public void onFinished(final BuildEngine.Result result) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (result == null) return;
                if (result.success) done(result);
                else failed(result);
            }
        });
    }

    // ---- progress ------------------------------------------------------------------------

    /** The engine's stages (as percentages) mapped onto the six rows of the checklist. */
    private static int stepFor(int percent) {
        if (percent < 26) return 0;
        if (percent < 44) return 1;
        if (percent < 72) return 2;
        if (percent < 86) return 3;
        if (percent < 94) return 4;
        return 5;
    }

    private void setIcon(int i, int res, int color) {
        if (icons[i] == null) return;
        icons[i].setImageResource(res);
        icons[i].setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this, color)));
    }

    private void advance(int idx) {
        while (step < idx) {
            if (step >= 0) {
                if (pulse != null) pulse.cancel();
                icons[step].setAlpha(1f);
                setIcon(step, R.drawable.ic_ok, R.color.ok);
            }
            step++;
            if (step >= STEPS.length) {
                step = STEPS.length - 1;
                return;
            }
            setIcon(step, R.drawable.ic_bolt, R.color.accent);
            pulse = ObjectAnimator.ofFloat(icons[step], View.ALPHA, 1f, 0.3f);
            pulse.setDuration(500);
            pulse.setRepeatCount(ObjectAnimator.INFINITE);
            pulse.setRepeatMode(ObjectAnimator.REVERSE);
            pulse.start();
        }
    }

    private void done(BuildEngine.Result r) {
        finished = true;
        if (pulse != null) pulse.cancel();
        for (int i = 0; i < STEPS.length; i++) {
            icons[i].setAlpha(1f);
            setIcon(i, R.drawable.ic_ok, R.color.ok);
        }
        bar.setProgress(1f);
        pct.setText("100%");
        title.setText("Build complete");
        log.append(r.log == null ? "" : r.log).append('\n');
        log.append("BUILD SUCCESSFUL in ").append(String.format(Locale.US, "%.1fs", r.millis / 1000f));
        logView.setText(tail(log));
        ProjectRepo.get().setStatus(project.id, Project.READY);

        final java.io.File out = r.output();
        String name = out != null ? out.getName() : project.name + "-debug.apk";
        String size = out != null ? FileUtil.human(out.length()) : "";
        String line = size.isEmpty() ? name : name + " \u00B7 " + size;

        ImageView ic = findViewById(R.id.rIcon);
        int ok = ContextCompat.getColor(this, R.color.ok);
        ic.setColorFilter(ok);
        ic.setBackground(Ui.round(Ui.alpha(ok, 0.16f), 14, this));
        ((TextView) findViewById(R.id.rHead)).setText("Build complete");
        ((TextView) findViewById(R.id.rInfo)).setText(line);
        View card = findViewById(R.id.resultCard);
        card.setAlpha(0f);
        card.setTranslationY(Ui.dp(this, 16));
        card.setVisibility(View.VISIBLE);
        card.animate().alpha(1f).translationY(0).setDuration(300).start();
        findViewById(R.id.btnDone).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        findViewById(R.id.btnInstall).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (out != null && out.isFile()) Installer.install(BuildActivity.this, out);
                else Ui.snack(BuildActivity.this, "The APK is no longer on disk");
            }
        });
    }

    private void failed(BuildEngine.Result r) {
        finished = true;
        if (pulse != null) pulse.cancel();
        for (int i = 0; i < STEPS.length; i++) {
            if (icons[i] == null) continue;
            icons[i].setAlpha(1f);
            setIcon(i, i == step ? R.drawable.ic_err : R.drawable.ic_ok, i == step ? R.color.err : R.color.ok);
        }
        title.setText(r.cancelled ? "Build cancelled" : "Build failed");
        log.append(r.log == null ? "" : r.log).append('\n');
        if (r.errorText != null && !r.errorText.isEmpty()) log.append(r.errorText).append('\n');
        logView.setText(tail(log));
        ProjectRepo.get().setStatus(project.id, Project.FAILED);

        ImageView ic = findViewById(R.id.rIcon);
        int err = ContextCompat.getColor(this, R.color.err);
        ic.setColorFilter(err);
        ic.setBackground(Ui.round(Ui.alpha(err, 0.16f), 14, this));
        ((TextView) findViewById(R.id.rHead)).setText(r.cancelled ? "Build cancelled" : "Build failed");
        String why = r.errorText == null || r.errorText.trim().isEmpty() ? "See the log" : r.errorText.trim();
        ((TextView) findViewById(R.id.rInfo)).setText(why.length() > 160 ? why.substring(0, 160) + "\u2026" : why);
        View card = findViewById(R.id.resultCard);
        card.setAlpha(0f);
        card.setTranslationY(Ui.dp(this, 16));
        card.setVisibility(View.VISIBLE);
        card.animate().alpha(1f).translationY(0).setDuration(300).start();
        findViewById(R.id.btnInstall).setVisibility(View.GONE);
        findViewById(R.id.btnDone).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
    }

    /** The last lines of the log: the end of a build is what matters on screen. */
    private static String tail(CharSequence all) {
        String s = all.toString().trim();
        int lines = 0;
        for (int i = s.length() - 1; i >= 0; i--) {
            if (s.charAt(i) == '\n' && ++lines >= 60) return s.substring(i + 1);
        }
        return s;
    }
}
