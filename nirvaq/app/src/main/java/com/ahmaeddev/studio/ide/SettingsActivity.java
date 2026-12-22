package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.core.Perm;

import android.content.pm.PackageInfo;
import android.widget.LinearLayout;

import androidx.appcompat.app.AppCompatDelegate;

import java.util.regex.Pattern;

public class SettingsActivity extends SettingsBase {

    private static final Pattern PREFIX = Pattern.compile("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)*$");

    @Override protected String screenTitle() { return "Settings"; }
    @Override protected String screenSubtitle() { return "Customise NIRVAQ IDE"; }

    private static String[] sdkLabels() {
        String[] out = new String[CreateProjectActivity.API.length];
        for (int i = 0; i < out.length; i++) out[i] = "API " + CreateProjectActivity.API[i] + " \u2014 Android " + CreateProjectActivity.VER[i];
        return out;
    }

    @Override
    protected void onReady() {
        final String[] themes = {"System default", "Light", "Dark"};
        final String[] themeKeys = {"system", "light", "dark"};

        label(list, "APPEARANCE");
        LinearLayout c = card();
        choice(c, R.drawable.ic_theme, 0, "Theme", themes, () -> indexOf(themeKeys, Prefs.theme()), i -> {
            Prefs.s("theme", themeKeys[i]);
            AppCompatDelegate.setDefaultNightMode(Prefs.nightMode());
        });
        sw(c, R.drawable.ic_bolt, 3, "Reduce motion", "Turn off list, press and sheet animations",
                Prefs::reduceMotion, v -> Prefs.b("reduce_motion", v));

        label(list, "PROJECT LIST");
        c = card();
        choice(c, R.drawable.ic_history, 1, "Sort projects", new String[]{"Recently opened", "Name A\u2013Z"},
                () -> Prefs.sortByName() ? 1 : 0, i -> Prefs.s("sort", i == 1 ? "name" : "recent"));
        sw(c, R.drawable.ic_today, 2, "Group by date", "Today and Earlier sections", Prefs::groupByDate, v -> Prefs.b("group_date", v));
        sw(c, R.drawable.ic_layers, 0, "Compact cards", "Hide the language, branch and status chips", Prefs::compact, v -> Prefs.b("compact", v));
        sw(c, R.drawable.ic_box, 1, "Show package names", null, Prefs::showPackage, v -> Prefs.b("show_pkg", v));
        sw(c, R.drawable.ic_trash, 3, "Confirm before removing", null, Prefs::confirmRemove, v -> Prefs.b("confirm_remove", v));

        label(list, "EDITOR");
        c = card();
        final String[] sizes = new String[10];
        for (int i = 0; i < 10; i++) sizes[i] = (11 + i) + " sp";
        final String[] edThemes = EditorTheme.labels();
        choice(c, R.drawable.ic_palette, 2, "Color scheme", edThemes,
                () -> EditorTheme.indexOf(Prefs.editorThemeId()), i -> Prefs.s("ed_theme", EditorTheme.idAt(i)));
        choice(c, R.drawable.ic_line, 3, "Line height", new String[]{"Tight", "Normal", "Relaxed"},
                Prefs::lineHeightIdx, i -> Prefs.i("ed_lineh", i));
        choice(c, R.drawable.ic_code, 0, "Font size", sizes, () -> Prefs.editorFont() - 11, i -> Prefs.i("ed_font", 11 + i));
        final int[] tabs = {2, 4, 8};
        choice(c, R.drawable.ic_right, 1, "Tab width", new String[]{"2 spaces", "4 spaces", "8 spaces"},
                () -> Prefs.tabWidth() == 2 ? 0 : Prefs.tabWidth() == 8 ? 2 : 1, i -> Prefs.i("ed_tab", tabs[i]));
        sw(c, R.drawable.ic_dash, 2, "Line numbers", null, Prefs::lineNumbers, v -> Prefs.b("ed_lines", v));
        sw(c, R.drawable.ic_palette, 3, "Syntax highlighting", null, Prefs::highlight, v -> Prefs.b("ed_hl", v));
        sw(c, R.drawable.ic_edit, 0, "Auto indent", "Keep the indentation of the previous line", Prefs::autoIndent, v -> Prefs.b("ed_indent", v));
        sw(c, R.drawable.ic_phone, 1, "Keep screen on", "While the editor is open", Prefs::keepAwake, v -> Prefs.b("ed_awake", v));
        sw(c, R.drawable.ic_line, 2, "Highlight current line", null, Prefs::highlightLine, v -> Prefs.b("ed_curline", v));
        sw(c, R.drawable.ic_swap, 3, "Match brackets", "Mark the partner of the bracket at the cursor", Prefs::matchBrackets, v -> Prefs.b("ed_brackets", v));
        sw(c, R.drawable.ic_code, 0, "Auto close brackets and quotes", null, Prefs::autoClose, v -> Prefs.b("ed_autoclose", v));
        sw(c, R.drawable.ic_save, 1, "Auto save", "Save while typing and when leaving the editor", Prefs::autoSave, v -> Prefs.b("ed_autosave", v));
        sw(c, R.drawable.ic_trash, 2, "Trim trailing whitespace", "Applied every time a file is saved", Prefs::trimWhitespace, v -> Prefs.b("ed_trim", v));
        sw(c, R.drawable.ic_dash, 3, "Extra keys bar", "Symbols, undo and redo above the keyboard", Prefs::showKeys, v -> Prefs.b("ed_keys", v));
        sw(c, R.drawable.ic_line, 0, "Status bar", "Cursor position, language and save state", Prefs::showStatus, v -> Prefs.b("ed_status", v));
        sw(c, R.drawable.ic_bolt, 1, "Haptic feedback", "Short vibration on key presses", Prefs::haptics, v -> Prefs.b("haptics", v));

        label(list, "FONTS AND ICONS");
        c = card();
        action(c, R.drawable.ic_theme, 0, "Fonts",
                com.ahmaeddev.studio.core.Fonts.UI_LABELS[com.ahmaeddev.studio.core.Fonts.uiIndex(this)] + " · code "
                        + com.ahmaeddev.studio.core.Fonts.CODE_LABELS[com.ahmaeddev.studio.core.Fonts.codeIndex(this)], false,
                () -> startActivity(new android.content.Intent(this, FontsActivity.class)));
        action(c, R.drawable.ic_kotlin, 1, "Language icons",
                com.ahmaeddev.studio.core.LanguageIcons.all(this).size() + " languages · export the pack or download the logos",
                false, () -> startActivity(new android.content.Intent(this, LanguageIconsActivity.class)));

        label(list, "TOOLCHAINS");
        c = card();
        action(c, R.drawable.ic_coffee, 0, "Kotlin runtime",
                com.ahmaeddev.studio.JvmManager.status(this).installed ? "installed" : "not installed", false,
                () -> startActivity(new android.content.Intent(this, JvmRuntimeActivity.class)));
        action(c, R.drawable.ic_code, 1, "C/C++ toolchain",
                com.ahmaeddev.studio.build.NdkToolchain.installed(this) ? "installed" : "not installed", false,
                () -> startActivity(new android.content.Intent(this, NdkActivity.class)));

        label(list, "NEW PROJECT DEFAULTS");
        c = card();
        text(c, R.drawable.ic_tag, 0, "Package prefix", "com.example", Prefs::pkgPrefix, v -> Prefs.s("def_prefix", v),
                v -> PREFIX.matcher(v).matches() ? null : "Use lowercase segments like com.example");
        text(c, R.drawable.ic_folder, 1, "Save location", "/storage/emulated/0/NirvaqProjects", Prefs::location,
                v -> Prefs.s("def_loc", v), v -> v.isEmpty() ? "Enter a path" : null);
        choice(c, R.drawable.ic_code, 2, "Language", new String[]{"Kotlin", "Java"}, () -> Prefs.defKotlin() ? 0 : 1,
                i -> Prefs.s("def_lang", i == 0 ? "kotlin" : "java"));
        choice(c, R.drawable.ic_android, 3, "Minimum SDK", sdkLabels(), Prefs::defMinIdx, i -> Prefs.i("def_min", i));
        choice(c, R.drawable.ic_bolt, 0, "Target SDK", sdkLabels(), Prefs::defTargetIdx, i -> Prefs.i("def_target", i));
        sw(c, R.drawable.ic_kotlin, 1, "Kotlin DSL", null, Prefs::defKts, v -> Prefs.b("def_kts", v));
        sw(c, R.drawable.ic_layers, 2, "View Binding", null, Prefs::defViewBinding, v -> Prefs.b("def_vb", v));
        sw(c, R.drawable.ic_git, 3, "Initialise Git", null, Prefs::defGit, v -> Prefs.b("def_git", v));

        label(list, "GIT IDENTITY");
        c = card();
        text(c, R.drawable.ic_person, 0, "Author name", "Your name", Prefs::gitName, v -> Prefs.s("git_name", v), null);
        text(c, R.drawable.ic_mail, 1, "Author email", "you@example.com", Prefs::gitEmail, v -> Prefs.s("git_email", v),
                v -> v.isEmpty() || v.contains("@") ? null : "Enter a valid email");

        label(list, "BUILD");
        c = card();
        choice(c, R.drawable.ic_build, 0, "Default build type for new projects", new String[]{"Debug", "Release"},
                () -> "release".equals(Prefs.defBuildType()) ? 1 : 0, i -> Prefs.setDefBuildType(i == 1 ? "release" : "debug"));
        action(c, R.drawable.ic_build, 3, "Build type of a project",
                "Each project keeps its own, on the signing screen", false, () ->
                Sheets.info(this, "Build type per project", "The build type is stored with the project (debug or"
                        + " release, plus its flavour when the project declares one), and the build screen assembles"
                        + " exactly that. The choice here only decides what a brand new project starts with."));
        sw(c, R.drawable.ic_layers, 1, "Parallel execution", null, Prefs::parallel, v -> Prefs.b("parallel", v));
        sw(c, R.drawable.ic_cloud, 2, "Offline mode", "Do not download dependencies", Prefs::offline, v -> Prefs.b("offline", v));
        text(c, R.drawable.ic_term, 3, "Gradle JVM arguments", "-Xmx2g", Prefs::jvmArgs, v -> Prefs.s("jvm", v), null);

        label(list, "TERMINAL");
        c = card();
        final String[] tsz = new String[8];
        for (int i = 0; i < 8; i++) tsz[i] = (10 + i * 2 - (i > 4 ? 0 : 0)) + " sp";
        choice(c, R.drawable.ic_term, 0, "Font size", tsz, () -> Math.max(0, Math.min(7, (Prefs.terminalFont() - 10) / 2)),
                i -> Prefs.i("term_font", 10 + i * 2));

        label(list, "PERMISSIONS");
        c = card();
        action(c, R.drawable.ic_bolt, 2, "AI assistant",
                com.ahmaeddev.studio.ai.AiProviders.describe(this).replace('\n', ' '), false,
                () -> startActivity(new android.content.Intent(this,
                        com.ahmaeddev.studio.ai.AiSettingsActivity.class)));
        action(c, R.drawable.ic_warn, 0, "App permissions", Perm.summary(this), false, () -> Perms.ask(this));
        action(c, R.drawable.ic_folder_open, 1, "Files and storage", Perm.files(this)
                ? "Granted: the engine can read and write project folders"
                : "Not granted: folders outside the app cannot be written", false, () -> Perms.ask(this));
        action(c, R.drawable.ic_bolt, 2, "Battery optimisation", Perm.battery(this)
                ? "Exempt: Android will not stop a long build"
                : "Optimised: Android may stop a build that runs long", false, () -> Perms.ask(this));
        action(c, R.drawable.ic_bell, 3, "Notifications", Perm.notifications(this)
                ? "Granted: a finished build can be posted"
                : "Not granted: build results stay inside the app", false, () -> Perms.ask(this));

        label(list, "DATA");
        c = card();
        action(c, R.drawable.ic_image, 0, "Remove unused icons", "Frees launcher images no project uses", false, () -> {
            int n = Icons.cleanup(this, ProjectRepo.get().ids());
            Ui.snack(this, n == 0 ? "Nothing to clean" : n + (n == 1 ? " icon removed" : " icons removed"));
        });
        action(c, R.drawable.ic_link, 2, "Export project list", "Share the list as JSON", false, () -> {
            org.json.JSONArray a = new org.json.JSONArray();
            try {
                for (Project p : ProjectRepo.get().all()) a.put(p.toJson());
            } catch (org.json.JSONException ex) {
                Ui.snack(this, "Export failed");
                return;
            }
            android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(android.content.Intent.EXTRA_SUBJECT, "NIRVAQ projects");
            send.putExtra(android.content.Intent.EXTRA_TEXT, a.toString());
            startActivity(android.content.Intent.createChooser(send, "Export projects"));
        });
        action(c, R.drawable.ic_history, 1, "Rescan project folders",
                "Re-reads every project folder on disk and adopts the ones the engine can build", false, () -> {
            ProjectRepo.get().rescan();
            Ui.snack(this, "Project folders rescanned");
        });
        action(c, R.drawable.ic_set, 3, "Reset settings", "Back to the defaults", true, () ->
                Sheets.confirm(this, "Reset settings?", "Every option on this screen returns to its default value.", "Reset", true, () -> {
                    Prefs.clear();
                    AppCompatDelegate.setDefaultNightMode(Prefs.nightMode());
                    recreate();
                }));
        action(c, R.drawable.ic_trash, 3, "Delete all projects", "Removes every project from the list", true, () ->
                Sheets.confirm(this, "Delete all projects?", "This clears the project list, launcher icons and the editor files of every project.",
                        "Delete all", true, () -> {
                            ProjectRepo.get().clearAll();
                            Ui.snack(this, "All projects removed");
                        }));

        label(list, "INTRO");
        c = card();
        action(c, R.drawable.ic_book, 2, "Show the intro again",
                "The experimental-version notice and the permission explanation", false, () -> {
            Prefs.b("onboard_seen", false);
            Ui.snack(this, "The intro will appear the next time the app starts");
        });
        action(c, R.drawable.ic_warn, 3, "App permissions", Perm.summary(this), false, () -> Perms.ask(this));

        label(list, "ABOUT");
        c = card();
        action(c, R.drawable.ic_box, 0, "NIRVAQ IDE", "Version " + version() + " (beta)", false, () ->
                Sheets.info(this, "NIRVAQ IDE", "Version " + version() + " (experimental, not a stable release)\nPackage " + getPackageName()
                        + "\nAndroid " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")"));
        action(c, R.drawable.ic_book, 1, "Fonts and licences", "Bundled families and the download catalogue", false, () ->
                Sheets.info(this, "Fonts and licences", "The app carries Inter (interface), Cairo and Amiri (Arabic)"
                        + " and JetBrains Mono, Fira Code and Roboto Mono (code). Noto Sans Arabic, Source Code Pro"
                        + " and IBM Plex Mono are downloaded on request from the Fonts screen.\n\nEvery family is"
                        + " licensed under the SIL Open Font License 1.1. The catalogue with the source url, size and"
                        + " sha256 of each file ships in assets/fonts/catalog.json, with the licence text next to it.\n\n"
                        + "Language icons are drawn as vectors or shipped as PNGs, catalogued in"
                        + " assets/language-icons/catalog.json."));
    }

    private static int indexOf(String[] a, String v) {
        for (int i = 0; i < a.length; i++) if (a[i].equals(v)) return i;
        return 0;
    }

    private String version() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.versionName;
        } catch (Exception e) {
            return "1.0";
        }
    }
}
