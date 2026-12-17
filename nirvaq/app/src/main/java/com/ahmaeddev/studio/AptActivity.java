package com.ahmaeddev.studio;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.ahmaeddev.studio.apt.AptConfig;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.FormDialog;
import com.ahmaeddev.studio.core.Project;
import com.ahmaeddev.studio.core.UI;
import com.ahmaeddev.studio.core.Res;
import com.ahmaeddev.studio.core.Fonts;

import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * Annotation processors of a project: add (Maven coordinate or local .jar), enable/disable, per-build-type
 * scope, processor options, timeout, isolation and incremental switches, generated sources.
 * Saved straight into ahmaeddev.json ("annotationProcessing"); Gradle-style lines can be pasted in.
 */
public class AptActivity extends BaseActivity {

    private Project project;
    private LinearLayout body;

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
        TextView title = UI.label(this, Res.s(R.string.annotation_processors), 20, false);
        title.setTypeface(Fonts.medium());
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton add = new ImageButton(this, null, 0, R.style.BIconBtn);
        add.setImageResource(R.drawable.ic_add);
        add.setOnClickListener(v -> addDialog());
        top.addView(add, new LinearLayout.LayoutParams(UI.dp(this, 48), UI.dp(this, 56)));
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UI.dp(this, 56)));

        ScrollView sv = new ScrollView(this);
        body = UI.vbox(this);
        body.setPaddingRelative(UI.dp(this, 16), UI.dp(this, 4), UI.dp(this, 16), UI.dp(this, 32));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        styleBars();
        render();
    }

    private void save() {
        try { project.save(); } catch (Exception e) { UI.toast(this, e.getMessage()); }
    }

    private void section(String s) {
        TextView h = UI.label(this, s, 11, true);
        h.setTextColor(UI.color(this, R.attr.bAccent));
        h.setPaddingRelative(UI.dp(this, 4), UI.dp(this, 18), 0, UI.dp(this, 4));
        body.addView(h);
    }

    private void render() {
        body.removeAllViews();
        final AptConfig c = project.apt;
        body.addView(UI.label(this, Res.s(R.string.processors_generate_code_at_build_time_room_glide_dagger_aut), 12, true));

        Switch master = new Switch(this);
        master.setText(Res.s(R.string.run_annotation_processing));
        master.setTextColor(UI.color(this, R.attr.bText));
        master.setChecked(c.enabled);
        master.setPaddingRelative(UI.dp(this, 4), UI.dp(this, 14), UI.dp(this, 4), UI.dp(this, 6));
        master.setOnCheckedChangeListener((v, on) -> { c.enabled = on; save(); });
        body.addView(master);

        section(Res.s(R.string.processors));
        if (c.processors.isEmpty()) body.addView(UI.label(this, Res.s(R.string.none_yet_tap_to_add_one_for_example_androidx_room_room_compi), 13, true));
        for (final AptConfig.Entry e : c.processors) {
            LinearLayout row = UI.vbox(this);
            row.setPaddingRelative(UI.dp(this, 4), UI.dp(this, 8), UI.dp(this, 4), UI.dp(this, 8));
            Switch sw = new Switch(this);
            sw.setText(e.artifactName());
            sw.setTextColor(UI.color(this, R.attr.bText));
            sw.setChecked(e.enabled);
            sw.setOnCheckedChangeListener((v, on) -> { e.enabled = on; save(); });
            row.addView(sw);
            String sub = e.coord + "   (hold to remove)" + (e.variants.isEmpty() ? "" : "\nOnly for: " + join(e.variants))
                    + (e.classes.isEmpty() ? "" : "\nProcessors: " + join(e.classes));
            TextView t = UI.label(this, sub, 12, true);
            t.setPaddingRelative(UI.dp(this, 4), 0, 0, 0);
            row.addView(t);
            row.setOnClickListener(v -> editDialog(e));
            row.setOnLongClickListener(v -> {
                UI.dialog(this).setTitle(Res.s(R.string.remove_arg_1, e.artifactName())).setMessage(e.coord)
                        .setNegativeButton(Res.s(R.string.cancel), null)
                        .setPositiveButton(Res.s(R.string.remove), (d, w) -> { c.remove(e.coord); save(); render(); }).show();
                return true;
            });
            body.addView(row);
        }
        if (!c.unsupported.isEmpty()) {
            section(Res.s(R.string.not_supported_from_an_imported_gradle_file));
            for (String u : c.unsupported) body.addView(UI.label(this, Res.s(R.string.arg_1, u), 12, true));
        }

        section(Res.s(R.string.options_a_arguments));
        if (c.options.isEmpty()) body.addView(UI.label(this, Res.s(R.string.no_options_example_room_schemalocation_storage_emulated_0_ap), 12, true));
        for (final Map.Entry<String, String> o : c.options.entrySet()) {
            TextView t = UI.label(this, Res.s(R.string.arg_1_arg_2, o.getKey(), o.getValue()), 13, false);
            t.setPaddingRelative(UI.dp(this, 4), UI.dp(this, 6), 0, UI.dp(this, 6));
            t.setOnClickListener(v -> optionDialog(o.getKey(), o.getValue()));
            body.addView(t);
        }
        TextView addOpt = UI.button(this, Res.s(R.string.add_option), false);
        addOpt.setOnClickListener(v -> optionDialog(null, ""));
        body.addView(addOpt);

        section(Res.s(R.string.execution));
        body.addView(toggle("Run in a separate process", "A crashing, hanging or memory-hungry processor cannot take AhmaedDev Studio down.", c.isolate, on -> c.isolate = on));
        body.addView(toggle("Incremental processing", "Only regenerate code of changed files when every processor is declared isolating.", c.incremental, on -> c.incremental = on));
        body.addView(toggle("Raw processing environment", "Compatibility switch: processors get the compiler's own environment. Disables error attribution and incremental processing.", c.rawEnvironment, on -> c.rawEnvironment = on));
        TextView to = UI.button(this, Res.s(R.string.timeout_arg_1_s, c.timeoutSec), false);
        to.setOnClickListener(v -> new FormDialog(this, "Processing timeout").number("t", "Seconds (30 - 3600)", c.timeoutSec)
                .show("Save", values -> {
                    int t = (Integer) values.get("t");
                    if (t < 30 || t > 3600) return "Use 30 to 3600 seconds";
                    c.timeoutSec = t; save(); render(); return null;
                }));
        body.addView(to);

        section(Res.s(R.string.generated_sources));
        File aptDir = new File(project.root, ".ahmaeddev/cache");
        boolean any = false;
        File[] variants = aptDir.listFiles();
        if (variants != null) for (File v : variants) {
            final File gen = new File(v, "apt/gen");
            List<File> files = FileUtil.listFiles(gen, ".java");
            if (files.isEmpty()) continue;
            any = true;
            TextView h = UI.label(this, Res.s(R.string.arg_1_arg_2_file_arg_3, v.getName(), files.size(), (files.size() == 1 ? "" : "s")), 13, false);
            h.setPaddingRelative(UI.dp(this, 4), UI.dp(this, 8), 0, UI.dp(this, 2));
            body.addView(h);
            for (final File f : files) {
                TextView t = UI.label(this, FileUtil.relPath(gen, f), 12, true);
                t.setPaddingRelative(UI.dp(this, 12), UI.dp(this, 3), 0, UI.dp(this, 3));
                t.setOnClickListener(x -> showSource(f));
                body.addView(t);
            }
        }
        if (!any) body.addView(UI.label(this, Res.s(R.string.nothing_generated_yet_run_the_project_once), 12, true));
        TextView clear = UI.button(this, Res.s(R.string.clear_generated_sources_and_cache), false);
        clear.setOnClickListener(v -> UI.dialog(this).setTitle(Res.s(R.string.clear_generated_sources))
                .setMessage(Res.s(R.string.the_next_build_runs_all_processors_again_over_all_sources))
                .setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.clear), (d, w) -> {
                    File[] vs = aptDir.listFiles();
                    if (vs != null) for (File x : vs) FileUtil.deleteRecursive(new File(x, "apt"));
                    for (File x : new File[]{new File(project.root, ".ahmaeddev/cache")}) { File[] ch = x.listFiles(); if (ch != null) for (File y : ch) new File(y, "java-state.txt").delete(); }
                    UI.toast(this, Res.s(R.string.cleared));
                    render();
                }).show());
        body.addView(clear);

        section(Res.s(R.string.gradle));
        TextView imp = UI.button(this, Res.s(R.string.paste_gradle_lines), false);
        imp.setOnClickListener(v -> new FormDialog(this, "Import from Gradle")
                .note("Paste annotationProcessor lines and annotationProcessorOptions arguments. kapt/ksp lines are listed as not supported.")
                .multiline("g", "build.gradle text", "")
                .show("Import", values -> {
                    project.apt.parseGradle((String) values.get("g"));
                    save(); render(); return null;
                }));
        body.addView(imp);
        TextView exp = UI.button(this, Res.s(R.string.copy_as_gradle_lines), false);
        exp.setOnClickListener(v -> {
            String g = project.apt.toGradleLines() + project.apt.toGradleOptions();
            if (g.isEmpty()) { UI.toast(this, Res.s(R.string.nothing_to_copy)); return; }
            UI.copy(this, Res.s(R.string.annotationprocessor), g);
            UI.toast(this, Res.s(R.string.copied));
        });
        body.addView(exp);
        TextView hint = UI.label(this, Res.s(R.string.honest_limits_processors_run_through_ecj_s_jsr_269_engine_at), 12, true);
        hint.setPaddingRelative(UI.dp(this, 4), UI.dp(this, 14), UI.dp(this, 4), 0);
        body.addView(hint);
    }

    private interface Flag { void set(boolean on); }

    private android.view.View toggle(String title, String desc, boolean value, final Flag f) {
        LinearLayout row = UI.vbox(this);
        row.setPaddingRelative(UI.dp(this, 4), UI.dp(this, 8), UI.dp(this, 4), UI.dp(this, 4));
        Switch sw = new Switch(this);
        sw.setText(title);
        sw.setTextColor(UI.color(this, R.attr.bText));
        sw.setChecked(value);
        sw.setOnCheckedChangeListener((v, on) -> { f.set(on); save(); });
        row.addView(sw);
        row.addView(UI.label(this, desc, 12, true));
        return row;
    }

    private static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) { if (sb.length() > 0) sb.append(", "); sb.append(s); }
        return sb.toString();
    }

    private static List<String> split(String s) {
        List<String> out = new java.util.ArrayList<>();
        for (String x : s.split("[,\\s]+")) if (!x.isEmpty()) out.add(x);
        return out;
    }

    private void addDialog() {
        new FormDialog(this, "Add annotation processor")
                .note("Maven coordinate group:artifact:version (downloaded from Google Maven, Maven Central or JitPack with its dependencies) "
                        + "or the path of a local .jar (relative to the project).\nExample: androidx.room:room-compiler:2.6.1")
                .text("coord", "Coordinate or .jar path", "")
                .show("Add", values -> {
                    String coord = ((String) values.get("coord")).trim();
                    if (coord.isEmpty()) return "Enter a coordinate or a jar path";
                    boolean local = coord.endsWith(".jar") || coord.contains("/");
                    if (!local && coord.split(":").length < 2) return "Use group:artifact:version";
                    project.apt.add(coord);
                    save(); render();
                    return null;
                });
    }

    private void editDialog(final AptConfig.Entry e) {
        new FormDialog(this, e.artifactName())
                .text("coord", "Coordinate or .jar path", e.coord)
                .text("variants", "Only for build types / variants (comma separated, empty = all)", join(e.variants))
                .text("classes", "Processor classes (empty = discover automatically)", join(e.classes))
                .show("Save", values -> {
                    String coord = ((String) values.get("coord")).trim();
                    if (coord.isEmpty()) return "Enter a coordinate or a jar path";
                    e.coord = coord;
                    e.variants.clear(); e.variants.addAll(split((String) values.get("variants")));
                    e.classes.clear(); e.classes.addAll(split((String) values.get("classes")));
                    save(); render();
                    return null;
                });
    }

    private void optionDialog(final String key, String value) {
        new FormDialog(this, key == null ? "Add option" : "Option")
                .text("k", "Name (passed as -Aname=value)", key == null ? "" : key)
                .text("v", "Value (empty removes the option)", value)
                .show("Save", values -> {
                    String k = ((String) values.get("k")).trim();
                    String v = (String) values.get("v");
                    if (!k.matches("[\\w.\\-]+")) return "Names may contain letters, digits, . _ -";
                    if (key != null && !key.equals(k)) project.apt.options.remove(key);
                    if (v.isEmpty()) project.apt.options.remove(k); else project.apt.options.put(k, v);
                    save(); render();
                    return null;
                });
    }

    private void showSource(File f) {
        String text;
        try { text = FileUtil.readText(f); } catch (Exception e) { text = e.getMessage(); }
        TextView t = new TextView(this);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextSize(11);
        t.setTextColor(UI.color(this, R.attr.bText));
        t.setPaddingRelative(UI.dp(this, 16), UI.dp(this, 8), UI.dp(this, 16), UI.dp(this, 8));
        t.setTextIsSelectable(true);
        t.setText(text);
        ScrollView sv = new ScrollView(this);
        sv.addView(t);
        UI.dialog(this).setTitle(Res.s(R.string.arg_1_generated_read_only, f.getName())).setView(sv).setPositiveButton(Res.s(R.string.close), null).show();
    }

    @Override protected void onPause() {
        super.onPause();
        save();
    }
}
