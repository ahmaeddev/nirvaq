package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.widget.LinearLayout;

import java.util.regex.Pattern;

/** Edit the details of one project. */
public class ProjectSettingsActivity extends SettingsBase {

    private static final Pattern PKG = Pattern.compile("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$");
    private Project p;

    @Override protected String screenTitle() { return "Project settings"; }
    @Override protected String screenSubtitle() { return p != null ? p.name : null; }

    @Override
    protected void onCreate(android.os.Bundle s) {
        p = ProjectRepo.get().find(getIntent().getStringExtra("project"));
        super.onCreate(s);
    }

    private void save() {
        ProjectRepo.get().update(p);
    }

    private static String[] sdkLabels() {
        String[] out = new String[CreateProjectActivity.API.length];
        for (int i = 0; i < out.length; i++) out[i] = "API " + CreateProjectActivity.API[i] + " \u2014 Android " + CreateProjectActivity.VER[i];
        return out;
    }

    private static int idx(int api) {
        for (int i = 0; i < CreateProjectActivity.API.length; i++) if (CreateProjectActivity.API[i] == api) return i;
        return 0;
    }

    @Override
    protected void onReady() {
        if (p == null) {
            finish();
            return;
        }
        label(list, "GENERAL");
        LinearLayout c = card();
        text(c, R.drawable.ic_edit, 0, "Name", "Project name", () -> p.name, v -> { p.name = v; save(); },
                v -> v.isEmpty() ? "Name can\u2019t be empty" : null);
        text(c, R.drawable.ic_tag, 1, "Package name", "com.example.app", () -> p.pkg, v -> { p.pkg = v; save(); },
                v -> PKG.matcher(v).matches() ? null : "Use lowercase segments like com.example.app");
        text(c, R.drawable.ic_folder, 2, "Location", "/storage/emulated/0/NirvaqProjects/App", () -> p.location,
                v -> { p.location = v; save(); }, v -> v.isEmpty() ? "Enter a path" : null);
        Template t = TemplateCatalog.byId(p.templateId);
        action(c, R.drawable.ic_widgets, 3, "Template", t.name + " \u00B7 " + p.language, false, () ->
                Sheets.info(this, t.name, t.desc + "\n\nLanguage: " + p.language + "\nCreated from the " + t.tag + " template."));

        label(list, "VERSION");
        c = card();
        text(c, R.drawable.ic_tag, 0, "Version name", "1.0.0", () -> p.versionName, v -> { p.versionName = v; save(); },
                v -> v.isEmpty() ? "Enter a version name" : null);
        text(c, R.drawable.ic_layers, 1, "Version code", "1", () -> String.valueOf(p.versionCode),
                v -> { p.versionCode = Integer.parseInt(v); save(); }, v -> {
                    try {
                        return Integer.parseInt(v) >= 1 ? null : "Must be 1 or more";
                    } catch (NumberFormatException e) {
                        return "Enter a whole number";
                    }
                });

        label(list, "ANDROID SDK");
        c = card();
        final int[] API = CreateProjectActivity.API;
        choice(c, R.drawable.ic_android, 0, "Minimum SDK", sdkLabels(), () -> idx(p.minSdk), i -> { p.minSdk = API[i]; save(); });
        choice(c, R.drawable.ic_bolt, 1, "Target SDK", sdkLabels(), () -> idx(p.targetSdk), i -> { p.targetSdk = API[i]; save(); });
        choice(c, R.drawable.ic_build, 2, "Compile SDK", sdkLabels(), () -> idx(p.compileSdk), i -> { p.compileSdk = API[i]; save(); });

        label(list, "BUILD OPTIONS");
        c = card();
        sw(c, R.drawable.ic_kotlin, 0, "Kotlin DSL", "Use build.gradle.kts files", () -> p.kts, v -> { p.kts = v; save(); });
        if (!TemplateCatalog.byId(p.templateId).isCompose()) {
            sw(c, R.drawable.ic_layers, 1, "View Binding", null, () -> p.viewBinding, v -> { p.viewBinding = v; save(); });
        }
        sw(c, R.drawable.ic_git, 2, "Git repository", "Shows the branch chip on the card", () -> p.git, v -> {
            p.git = v;
            if (v && (p.branch == null || p.branch.isEmpty())) p.branch = "main";
            if (!v) p.branch = "";
            save();
        });

        label(list, "TOOLS");
        c = card();
        action(c, R.drawable.ic_set, 0, "Signing and build type", "Debug or release, APK or AAB, keystore", false, () -> {
            android.content.Intent i = new android.content.Intent(this, SigningActivity.class);
            i.putExtra("project", p.id);
            startActivity(i);
        });
        action(c, R.drawable.ic_book, 1, "Libraries and repositories", "Dependencies and automatic download", false, () -> {
            android.content.Intent i = new android.content.Intent(this, LibraryManagerActivity.class);
            i.putExtra("project", p.id);
            startActivity(i);
        });
        action(c, R.drawable.ic_history, 2, "Logs", "Errors, debug output and build events", false, () ->
                startActivity(new android.content.Intent(this, LogsActivity.class)));

        label(list, "DANGER ZONE");
        c = card();
        action(c, R.drawable.ic_trash, 3, "Remove project", "Removes it from the list", true, () ->
                Sheets.confirm(this, "Remove \u201C" + p.name + "\u201D?", "The project leaves your list and its editor files are deleted.",
                        "Remove", true, () -> {
                            ProjectRepo.get().remove(p.id);
                            finish();
                        }));
    }
}
