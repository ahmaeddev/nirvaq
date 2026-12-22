package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.util.Locale;

/** Build screen: overall progress, a step checklist, a Gradle style log and the result card. */
public class BuildActivity extends SubActivity {

    /** The engine's own pipeline; the checklist is paced by its real percentages. */
    private static final String[] APK_STEPS = {"Configure project", "Process resources", "Compile sources",
            "Dex and merge", "Package APK", "Sign APK"};
    private static final int[] APK_AT = {3, 12, 38, 62, 82, 94};
    private static final String[] AAR_STEPS = {"Configure project", "Process resources", "Compile sources",
            "Package classes.jar", "Bundle AAR"};
    private static final int[] AAR_AT = {3, 12, 42, 78, 92};
    private static final String[] AAB_STEPS = {"Configure project", "Process resources", "Compile sources",
            "Dex and merge", "Bundle AAB", "Sign AAB"};
    private static final int[] AAB_AT = {3, 12, 38, 62, 82, 94};
    private static final String[] JAR_STEPS = {"Configure project", "Compile sources", "Package JAR"};
    private static final int[] JAR_AT = {3, 55, 90};

    private String output = "apk";
    private String[] STEPS = APK_STEPS;
    private int[] AT = APK_AT;
    private String signingError;

    private Project project;
    private ImageView[] icons;
    private int step = -1;
    private final StringBuilder log = new StringBuilder();
    private boolean finished;
    private com.ahmaeddev.studio.BuildManager manager;

    @Override protected int contentLayout() { return R.layout.content_build; }
    @Override protected String screenTitle() {
        String o = getIntent().getStringExtra("output");
        return "aar".equals(o) ? "Build AAR library" : "jar".equals(o) ? "Build JAR library"
                : (o == null && "aab".equals(Prefs.packageFormat())) ? "Build AAB" : "Build APK";
    }
    @Override protected String screenSubtitle() { return project != null ? project.name : null; }

    @Override
    protected void onCreate(android.os.Bundle s) {
        project = ProjectRepo.get().find(getIntent().getStringExtra("project"));
        super.onCreate(s);
    }

    @Override
    protected void onReady() {
        if (project == null) {
            finish();
            return;
        }
        String o = getIntent().getStringExtra("output");
        if (o == null || "apk".equals(o)) o = Prefs.packageFormat();
        if ("aab".equals(o)) {
            output = "aab"; STEPS = AAB_STEPS; AT = AAB_AT;
        } else if ("aar".equals(o)) {
            output = "aar"; STEPS = AAR_STEPS; AT = AAR_AT;
        } else if ("jar".equals(o)) {
            output = "jar"; STEPS = JAR_STEPS; AT = JAR_AT;
        }
        icons = new ImageView[STEPS.length];
        // the detailed log starts folded away: phases and progress come first, the flood on request
        showLog(false);
        findViewById(R.id.bDetailToggle).setOnClickListener(v -> showLog(!logShown()));
        signingError = null;
        // a release APK needs a key: the engine keeps one per project and creates it on first use
        final String bt = buildType();
        if ("release".equals(bt) && ("apk".equals(output) || "aab".equals(output))) {
            try {
                // throws when the key the user picked cannot be opened (wrong password, file gone)
                com.ahmaeddev.studio.build.Keystores.active(this);
            } catch (Throwable t) {
                signingError = String.valueOf(t.getMessage());
            }
        }
        LogStore.i("Build", "Started " + output + " build of " + project.name + " (" + bt + ")");
        ProjectRepo.get().setStatus(project.id, Project.BUILDING);
        String variant = bt;
        ((TextView) findViewById(R.id.bTitle)).setText("apk".equals(output) ? "Assembling " + variant + " APK"
                : "Assembling " + variant + " " + output.toUpperCase(Locale.ROOT));
        log.append("Variant: ").append(variant).append('\n');
        log.append("Toolchain: ").append(com.ahmaeddev.studio.build.Toolchain.status(this)).append('\n');
        ((TextView) findViewById(R.id.bLog)).setText(log.toString().trim());
        begin();
    }

    /** The build type this project is set to assemble, kept with the project itself. */
    private String buildType() {
        if (project.activeBuildType == null || project.activeBuildType.isEmpty())
            project.activeBuildType = Prefs.defBuildType();
        return project.activeBuildType;
    }

    private void begin() {
        if (signingError != null) {
            log.append("Release signing: ").append(signingError).append('\n');
            renderFailure(null, "Release signing: " + signingError);
            return;
        }
        LinearLayout steps = findViewById(R.id.steps);
        for (int i = 0; i < STEPS.length; i++) {
            View v = LayoutInflater.from(this).inflate(R.layout.item_step, steps, false);
            ((TextView) v.findViewById(R.id.stepText)).setText(STEPS[i]);
            icons[i] = v.findViewById(R.id.stepIcon);
            setIcon(i, R.drawable.ic_clock, R.color.text2);
            steps.addView(v);
        }
        com.ahmaeddev.studio.core.Project engine = Engine.project(this, project);
        if (engine == null) {
            renderFailure(null, "No project folder at " + Engine.root(this, project));
            return;
        }
        engine.activeBuildType = buildType();
        engine.activeFlavor = project.activeFlavor == null ? "" : project.activeFlavor;
        com.ahmaeddev.studio.build.BuildEngine.Options opt = new com.ahmaeddev.studio.build.BuildEngine.Options();
        opt.variant = engine.activeVariant();
        opt.aab = "aab".equals(output);
        // the engine builds aar and jar as library outputs
        opt.library = ("aar".equals(output) || "jar".equals(output)) ? output : "";
        if ("release".equals(buildType())) {
            // the key chosen on the signing screen; the debug key is the engine's default
            opt.signKeyId = com.ahmaeddev.studio.build.Keystores.activeId(this);
        }
        ((TextView) findViewById(R.id.bLog)).setText(log.toString().trim());
        manager = com.ahmaeddev.studio.BuildManager.get();
        manager.attach(listener);
        if (!manager.start(this, engine, opt)) {
            renderFailure(null, "A build is already running: " + manager.projectName());
        }
    }

    /** Feeds the screen from the real build: its stages, its log lines, its result. */
    private final com.ahmaeddev.studio.BuildManager.Listener listener = new com.ahmaeddev.studio.BuildManager.Listener() {
        @Override
        public void onStage(final String phase, final String step, final int percent) {
            main.post(() -> {
                if (finished) return;
                // the phase names the part of the build, the step says what it is doing inside it;
                // only a change is redrawn, so ticks of the same step do not repaint the screen
                String label = phase + " \u00B7 " + step;
                if (!label.equals(stageLabel)) {
                    stageLabel = label;
                    ((TextView) findViewById(R.id.bTitle)).setText(label);
                }
                ((TextView) findViewById(R.id.bPct)).setText(percent + "%");
                ((IndeterminateBar) findViewById(R.id.bBar)).setProgress(percent / 100f);
                advance(stepFor(percent));
            });
        }

        @Override
        public void onLog(final String line) {
            main.post(() -> {
                if (finished) return;
                log.append(line).append('\n');
                ((TextView) findViewById(R.id.bLog)).setText(log.toString().trim());
            });
        }

        @Override
        public void onFinished(final com.ahmaeddev.studio.build.BuildEngine.Result result) {
            main.post(() -> {
                if (finished) return;
                finished = true;
                com.ahmaeddev.studio.BuildManager.get().detach(this);
                ProjectRepo.get().setStatus(project.id, result.success ? Project.READY : Project.FAILED);
                if (result.success) renderSuccess(result);
                else renderFailure(result, result.errorText);
            });
        }
    };

    /** The phase and step on screen; a redraw only happens when this changes. */
    private String stageLabel = "";
    /** The first error that named a place: what the "Fix in editor" button opens. */
    private com.ahmaeddev.studio.build.BuildEngine.Diag firstError;

    /** Which checklist row a real percentage belongs to. */
    private int stepFor(int percent) {
        int idx = 0;
        for (int i = 0; i < AT.length; i++) if (percent >= AT[i]) idx = i;
        return idx;
    }

    private void advance(int idx) {
        for (int i = 0; i < icons.length && i < idx; i++) setIcon(i, R.drawable.ic_ok, R.color.ok);
        for (int i = idx + 1; i < icons.length; i++) setIcon(i, R.drawable.ic_clock, R.color.text2);
        setIcon(idx, R.drawable.ic_clock, R.color.accent);
        step = idx;
    }

    /** The result card, filled from the file the build really produced. */
    private void renderSuccess(com.ahmaeddev.studio.build.BuildEngine.Result r) {
        if (icons != null) for (int i = 0; i < icons.length; i++) setIcon(i, R.drawable.ic_ok, R.color.ok);
        ((TextView) findViewById(R.id.bTitle)).setText("Build complete");
        ((TextView) findViewById(R.id.bPct)).setText("100%");
        ((IndeterminateBar) findViewById(R.id.bBar)).setProgress(1f);
        log.append("\nBUILD SUCCESSFUL in ").append(String.format(Locale.US, "%.1fs", r.millis / 1000f));
        if (r.apk != null) log.append('\n').append(r.apk.getAbsolutePath());
        if (r.aab != null) log.append('\n').append(r.aab.getAbsolutePath());
        ((TextView) findViewById(R.id.bLog)).setText(log.toString().trim());
        final java.io.File out = r.output();
        LogStore.i("Build", "Finished " + (out == null ? output + " build" : out.getName()) + " for " + project.name);

        ImageView ic = findViewById(R.id.rIcon);
        int ok = ContextCompat.getColor(this, R.color.ok);
        ic.setColorFilter(ok);
        ic.setBackground(Ui.round(Ui.alpha(ok, 0.16f), 14, this));
        ((TextView) findViewById(R.id.rHead)).setText("apk".equals(output) ? "APK built" : output.toUpperCase(Locale.ROOT) + " built");
        StringBuilder info = new StringBuilder();
        if (out == null) {
            info.append("no output file");
        } else {
            info.append(out.getName()).append(" \u00B7 ").append(com.ahmaeddev.studio.core.FileUtil.human(out.length()));
            if (!r.keyName.isEmpty()) info.append(" \u00B7 ").append(r.keyDebug ? "debug key" : r.keyName);
        }
        ((TextView) findViewById(R.id.rInfo)).setText(info.toString());

        final java.io.File apk = r.apk != null && r.apk.getName().endsWith(".apk") ? r.apk : null;
        TextView install = findViewById(R.id.btnInstall);
        install.setText(apk != null ? "Install" : "Copy path");
        findViewById(R.id.btnDone).setOnClickListener(v -> finish());
        install.setOnClickListener(v -> {
            if (apk != null) {
                com.ahmaeddev.studio.core.Installer.install(this, apk);
            } else if (out != null) {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("path", out.getAbsolutePath()));
                Ui.snack(this, "Path copied");
            }
        });
        showCard();
    }

    /** The failure card, filled from the engine's own diagnostics. */
    private void renderFailure(com.ahmaeddev.studio.build.BuildEngine.Result r, String why) {
        showLog(true);   // a failure is exactly when the detailed log is wanted
        firstError = null;
        ((TextView) findViewById(R.id.bTitle)).setText("Build failed");
        log.append("\nBUILD FAILED in ").append(String.format(Locale.US, "%.1fs", (r == null ? 0 : r.millis) / 1000f));
        if (why != null && !why.isEmpty()) log.append('\n').append(why);
        ((TextView) findViewById(R.id.bLog)).setText(log.toString().trim());
        LogStore.e("Build", "Failed " + output + " build of " + project.name + (why == null ? "" : ": " + why));

        ImageView ic = findViewById(R.id.rIcon);
        int err = ContextCompat.getColor(this, R.color.err);
        ic.setColorFilter(err);
        ic.setBackground(Ui.round(Ui.alpha(err, 0.16f), 14, this));
        int errors = 0, lines = 0;
        java.util.Set<String> files = new java.util.LinkedHashSet<>();
        if (r != null) {
            for (com.ahmaeddev.studio.build.BuildEngine.Diag d : r.diags) {
                if (!d.error) continue;
                errors++;
                if (d.file != null && !d.file.isEmpty()) {
                    files.add(d.file);
                    lines++;
                    log.append('\n').append(d.file).append(d.line > 0 ? ":" + d.line : "").append("  ").append(d.message);
                    errorRow(d);
                    if (firstError == null) firstError = d;
                }
            }
            if (!r.diags.isEmpty()) ((TextView) findViewById(R.id.bLog)).setText(log.toString().trim());
        }
        ((TextView) findViewById(R.id.rHead)).setText("Build failed");
        ((TextView) findViewById(R.id.rInfo)).setText(errors == 0
                ? (why == null || why.isEmpty() ? "see the build log" : why)
                : errors + (errors == 1 ? " error in " : " errors in ") + files.size()
                  + (files.size() == 1 ? " file" : " files") + (lines > 0 ? " · " + lines + " lines" : ""));
        TextView close = findViewById(R.id.btnDone);
        TextView fix = findViewById(R.id.btnInstall);
        close.setText("Close");
        final String first = files.isEmpty() ? null : files.iterator().next();
        fix.setText(firstError != null ? "Fix in editor" : (first == null ? "Copy log" : "Fix in editor"));
        fix.setBackground(Ui.round(err, 12, this));
        close.setOnClickListener(v -> finish());
        fix.setOnClickListener(v -> {
            if (firstError != null) jumpTo(firstError);
            else if (first != null) openInEditor(first, 0);
            else {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("build log", log.toString()));
                Ui.snack(this, "Log copied");
            }
        });
        showCard();
    }

    private void showCard() {
        View card = findViewById(R.id.resultCard);
        card.setAlpha(0f);
        card.setTranslationY(Ui.dp(this, 16));
        card.setVisibility(View.VISIBLE);
        card.animate().alpha(1f).translationY(0).setDuration(300).start();
        Ui.press(findViewById(R.id.btnDone), findViewById(R.id.btnDone), 0.96f);
        Ui.press(findViewById(R.id.btnInstall), findViewById(R.id.btnInstall), 0.96f);
    }

    private void openInEditor(String path, int line) {
        android.content.Intent i = new android.content.Intent(this, EditorActivity.class);
        i.putExtra("project", project.id);
        i.putExtra("file", path);
        if (line > 0) i.putExtra("line", line);   // the editor opens at the line the compiler named
        startActivity(i);
        finish();
    }

    /** The detailed log, folded away until it is asked for. */
    private void showLog(boolean show) {
        findViewById(R.id.bLog).setVisibility(show ? android.view.View.VISIBLE : android.view.View.GONE);
        ((TextView) findViewById(R.id.bDetailToggle)).setText(show ? "Hide" : "Show");
    }

    private boolean logShown() {
        return findViewById(R.id.bLog).getVisibility() == android.view.View.VISIBLE;
    }

    /**
     * One tappable row per error.
     *
     * <p>Tapping it opens the file at the line and column the compiler gave. When the place cannot
     * be resolved (a source that was deleted, or a file from a library the build compiled), a
     * message says so instead of silently opening the wrong file or nothing at all.</p>
     */
    private void errorRow(com.ahmaeddev.studio.build.BuildEngine.Diag d) {
        LinearLayout box = findViewById(R.id.errList);
        box.setVisibility(android.view.View.VISIBLE);
        TextView row = new TextView(this);
        row.setText(d.toString());
        row.setTextSize(12.5f);
        row.setTextColor(ContextCompat.getColor(this, R.color.err));
        row.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        row.setOnClickListener(v -> jumpTo(d));
        box.addView(row);
    }

    /** Opens where an error happened, or explains why that place cannot be opened. */
    private void jumpTo(com.ahmaeddev.studio.build.BuildEngine.Diag d) {
        java.io.File f = d.file == null ? null : new java.io.File(d.file);
        if (f != null && !f.isAbsolute()) f = new java.io.File(Engine.root(this, project), d.file);
        if (f == null || !f.isFile()) {
            Sheets.info(this, "That place cannot be opened",
                    "The build reported:\n\n" + d.toString() + "\n\nThe file it names is not in this project"
                            + " any more, so there is nothing to jump to. The line above it in the log shows where"
                            + " the build stopped.");
            return;
        }
        if (d.line <= 0) {
            Sheets.info(this, "No line number", "The build reported " + d.toString()
                    + "\n\nwithout a line, so the file opens at its start.");
            openInEditor(f.getAbsolutePath(), 0);
            return;
        }
        openInEditor(f.getAbsolutePath(), d.line);
    }

    private void setIcon(int i, int icon, int color) {
        ImageView v = icons[i];
        v.setImageResource(icon);
        v.setColorFilter(ContextCompat.getColor(this, color));
    }

    @Override
    protected void onDestroy() {
        if (manager != null) manager.detach(listener);
        // a build started here keeps running; the status follows the engine, not this screen
        if (!finished && project != null && manager != null
                && !manager.isRunningFor(Engine.root(this, project).getAbsolutePath())) {
            ProjectRepo.get().setStatus(project.id, Project.READY);
        }
        super.onDestroy();
    }
}
