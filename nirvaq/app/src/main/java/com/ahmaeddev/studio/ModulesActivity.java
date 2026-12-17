package com.ahmaeddev.studio;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.FormDialog;
import com.ahmaeddev.studio.core.ModuleCfg;
import com.ahmaeddev.studio.core.Project;
import com.ahmaeddev.studio.core.UI;
import com.ahmaeddev.studio.core.Res;
import com.ahmaeddev.studio.core.Fonts;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Multi-module projects: add library modules, set what the app and each module depend on. */
public class ModulesActivity extends BaseActivity {

    private Project project;
    private LinearLayout content;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String r = getIntent().getStringExtra("root");
        if (r == null) { finish(); return; }
        project = Project.load(new File(r));
        LinearLayout root = UI.vbox(this);
        root.setBackgroundColor(UI.color(this, R.attr.bBg));
        root.setFitsSystemWindows(true);
        LinearLayout top = UI.hbox(this);
        top.setPaddingRelative(UI.dp(this, 6), 0, UI.dp(this, 12), 0);
        ImageButton back = new ImageButton(this, null, 0, R.style.BIconBtn);
        back.setImageResource(R.drawable.ic_arrow_back);
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(UI.dp(this, 48), UI.dp(this, 56)));
        TextView title = UI.label(this, Res.s(R.string.modules), 20, false);
        title.setTypeface(Fonts.medium());
        top.addView(title);
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UI.dp(this, 56)));
        ScrollView sv = new ScrollView(this);
        content = UI.vbox(this);
        content.setPaddingRelative(UI.dp(this, 16), UI.dp(this, 4), UI.dp(this, 16), UI.dp(this, 32));
        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        styleBars();
        render();
    }

    private void save() {
        try { project.save(); } catch (Exception e) { UI.toast(this, e.getMessage()); }
    }

    private LinearLayout card(String title, String sub, Runnable tap) {
        LinearLayout r = UI.vbox(this);
        r.setBackgroundResource(R.drawable.bg_card);
        r.setPaddingRelative(UI.dp(this, 14), UI.dp(this, 10), UI.dp(this, 14), UI.dp(this, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UI.dp(this, 6);
        r.setLayoutParams(lp);
        r.addView(UI.label(this, title, 15, false));
        r.addView(UI.label(this, sub, 12, true));
        if (tap != null) r.setOnClickListener(v -> tap.run());
        return r;
    }

    private void render() {
        project.ensureDefaults();
        content.removeAllViews();
        content.addView(UI.label(this, Res.s(R.string.a_project_can_have_extra_modules_next_to_the_app_library_mod), 12, true));
        content.addView(card(Res.s(R.string.app_application), Res.s(R.string.arg_1_uses_arg_2, project.packageName, (project.appModuleDeps.isEmpty() ? "no modules" : String.join(", ", project.appModuleDeps))),
                this::editAppDeps));
        for (final ModuleCfg m : project.modules) {
            String sub = (m.isAndroidLibrary() ? "Android library" : "Java library") + " • folder " + m.path
                    + "\nuses modules: " + (m.moduleDeps.isEmpty() ? "none" : String.join(", ", m.moduleDeps))
                    + (m.dependencies.isEmpty() ? "" : "  •  " + m.dependencies.size() + " libs")
                    + (project.appModuleDeps.contains(m.name) ? "" : "\n(not used by the app yet)");
            content.addView(card(m.name, sub, () -> editModule(m)));
        }
        TextView add = UI.button(this, Res.s(R.string.add_module), true);
        add.setOnClickListener(v -> addModule());
        content.addView(add);
    }

    private void editAppDeps() {
        if (project.modules.isEmpty()) { UI.toast(this, Res.s(R.string.add_a_module_first)); return; }
        final String[] names = new String[project.modules.size()];
        final boolean[] on = new boolean[names.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = project.modules.get(i).name;
            on[i] = project.appModuleDeps.contains(names[i]);
        }
        UI.dialog(this).setTitle(Res.s(R.string.the_app_uses_these_modules)).setMultiChoiceItems(names, on, (d, which, checked) -> on[which] = checked)
                .setNegativeButton(Res.s(R.string.cancel), null).setPositiveButton(Res.s(R.string.save), (d, w) -> {
                    project.appModuleDeps.clear();
                    for (int i = 0; i < names.length; i++) if (on[i]) project.appModuleDeps.add(names[i]);
                    save();
                    render();
                }).show();
    }

    private void editModule(final ModuleCfg m) {
        new com.ahmaeddev.studio.core.MenuSheet(this)
                .header(m.name)
                .add(0, R.drawable.ic_library, Res.s(R.string.edit_libraries_usage))
                .add(1, R.drawable.mi_folder, Res.s(R.string.modules_this_module_depends_on))
                .divider()
                .danger(2, R.drawable.ic_delete, Res.s(R.string.delete_module))
                .show(findViewById(android.R.id.content), new com.ahmaeddev.studio.core.MenuSheet.Pick() {
                    @Override public void on(int id) {
                        if (id == 0) editBasics(m);
                        else if (id == 1) pickModuleDeps(m);
                        else deleteModule(m);
                    }
                });
    }

    private void editBasics(final ModuleCfg m) {
        new FormDialog(this, "Module: " + m.name)
                .note("Folder: " + m.path + "  •  " + (m.isAndroidLibrary() ? "Android library" : "Java library"))
                .check("use", "The app uses this module", project.appModuleDeps.contains(m.name))
                .multiline("deps", "Libraries of this module (one coordinate per line)", String.join("\n", m.dependencies))
                .show("Save", values -> {
                    if ((Boolean) values.get("use")) { if (!project.appModuleDeps.contains(m.name)) project.appModuleDeps.add(m.name); }
                    else project.appModuleDeps.remove(m.name);
                    List<String> deps = new ArrayList<>();
                    for (String l : String.valueOf(values.get("deps")).split("\n")) if (!l.trim().isEmpty()) deps.add(l.trim());
                    m.dependencies = deps;
                    save();
                    render();
                    return null;
                });
    }

    private void pickModuleDeps(final ModuleCfg m) {
        final List<ModuleCfg> others = new ArrayList<>();
        for (ModuleCfg o : project.modules) if (o != m) others.add(o);
        if (others.isEmpty()) { UI.toast(this, Res.s(R.string.there_is_no_other_module_yet)); return; }
        final String[] names = new String[others.size()];
        final boolean[] on = new boolean[names.length];
        for (int i = 0; i < names.length; i++) { names[i] = others.get(i).name; on[i] = m.moduleDeps.contains(names[i]); }
        UI.dialog(this).setTitle(Res.s(R.string.arg_1_uses, m.name)).setMultiChoiceItems(names, on, (d, which, checked) -> on[which] = checked)
                .setNegativeButton(Res.s(R.string.cancel), null).setPositiveButton(Res.s(R.string.save), (d, w) -> {
                    m.moduleDeps.clear();
                    for (int i = 0; i < names.length; i++) if (on[i]) m.moduleDeps.add(names[i]);
                    save();
                    render();
                }).show();
    }

    private void deleteModule(final ModuleCfg m) {
        UI.dialog(this).setTitle(Res.s(R.string.remove_module_arg_1, m.name))
                .setMessage(Res.s(R.string.it_is_removed_from_the_project_its_folder_arg_1_is_kept_on_d, m.path))
                .setNegativeButton(Res.s(R.string.cancel), null).setPositiveButton(Res.s(R.string.remove), (d, w) -> {
                    project.modules.remove(m);
                    project.appModuleDeps.remove(m.name);
                    for (ModuleCfg o : project.modules) o.moduleDeps.remove(m.name);
                    save();
                    render();
                }).show();
    }

    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_]*");

    private void addModule() {
        new FormDialog(this, "New module").text("name", "Module name (lowercase, e.g. core)", "")
                .choice("type", "Type", new String[]{Res.s(R.string.android_library_code_resources), Res.s(R.string.java_library_code_only)}, 0)
                .show("Create", values -> {
                    String name = String.valueOf(values.get("name"));
                    if (!NAME.matcher(name).matches()) return "Use lowercase letters, digits and _ (start with a letter)";
                    if (project.findModule(name) != null || new File(project.root, name).exists() || name.equals(project.moduleDir().getName()))
                        return "A module or folder with that name already exists";
                    boolean lib = (Integer) values.get("type") == 0;
                    try {
                        createModule(name, lib);
                    } catch (Exception e) {
                        return "Failed: " + e.getMessage();
                    }
                    render();
                    return null;
                });
    }

    private void createModule(String name, boolean androidLib) throws Exception {
        ModuleCfg m = new ModuleCfg(name, androidLib ? ModuleCfg.LIBRARY : ModuleCfg.JAVA);
        String pkg = project.packageName + "." + name.replace("_", "");
        File main = new File(project.root, name + "/src/main");
        File javaDir = new File(main, "java/" + pkg.replace('.', '/'));
        javaDir.mkdirs();
        String cls = Character.toUpperCase(name.charAt(0)) + name.substring(1).replace("_", "");
        if (androidLib) {
            FileUtil.writeText(new File(main, "AndroidManifest.xml"),
                    "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\"\n    package=\"" + pkg + "\">\n</manifest>\n");
            FileUtil.writeText(new File(main, "res/values/strings.xml"),
                    "<resources>\n    <string name=\"" + name + "_name\">" + cls + "</string>\n</resources>\n");
            FileUtil.writeText(new File(javaDir, cls + "Lib.java"),
                    "package " + pkg + ";\n\nimport android.content.Context;\n\npublic class " + cls + "Lib {\n\n    public static String hello(Context c) {\n        return c.getString(R.string." + name + "_name);\n    }\n}\n");
        } else {
            FileUtil.writeText(new File(javaDir, cls + "Lib.java"),
                    "package " + pkg + ";\n\npublic class " + cls + "Lib {\n\n    public static String hello() {\n        return \"" + cls + "\";\n    }\n}\n");
        }
        FileUtil.writeText(new File(project.root, name + "/build.gradle"),
                androidLib ? "plugins {\n    id 'com.android.library'\n}\n\nandroid {\n    namespace '" + pkg + "'\n    compileSdk 34\n    defaultConfig { minSdk " + project.minSdk + " }\n}\n"
                        : "plugins {\n    id 'java-library'\n}\n");
        File sg = new File(project.root, "settings.gradle");
        String text = sg.isFile() ? FileUtil.readText(sg) : "";
        if (!text.contains("':" + name + "'")) FileUtil.writeText(sg, text + (text.endsWith("\n") || text.isEmpty() ? "" : "\n") + "include ':" + name + "'\n");
        project.modules.add(m);
        project.appModuleDeps.add(name);
        m.detect(project.root);
        save();
        UI.toast(this, Res.s(R.string.module_arg_1_created_use_arg_2_arg_3_lib_from_your_app, name, pkg, cls));
    }
}
