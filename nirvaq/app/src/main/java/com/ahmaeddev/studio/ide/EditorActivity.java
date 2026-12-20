package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.content.Intent;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Templates;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Code editor with file tabs, line numbers, syntax colours and an extra-keys bar.
 *
 * <p>The files are the project's real files: the tab strip is built by walking the engine project's
 * own layout (manifest, sources, resources, build script) and every tab is a file under
 * {@code AhmaedDevStudio/<project>/}. Opening a tab reads it from disk, leaving a tab writes it back,
 * so the editor and the build always see the same bytes.
 */
public class EditorActivity extends SubActivity {

    private Project project;
    private com.ahmaeddev.studio.core.Project core;
    /** Tab key (path relative to the project root) -> file on disk. */
    private final Map<String, File> files = new LinkedHashMap<>();
    private String current;
    private EditText code;
    private TextView gutter;
    private LinearLayout tabs;
    private final Runnable highlight = this::highlightNow;

    @Override protected int contentLayout() { return R.layout.content_editor; }
    @Override protected String screenTitle() { return project != null ? project.name : "Editor"; }
    @Override protected String screenSubtitle() { return project != null ? project.pkg : null; }
    @Override protected int actionIcon() { return R.drawable.ic_bolt; }

    @Override
    protected void onCreate(android.os.Bundle s) {
        ProjectRepo.init(this);
        project = ProjectRepo.get().find(getIntent().getStringExtra("project"));
        core = project == null ? null : project.core;
        super.onCreate(s);
    }

    @Override
    protected void onAction() {
        saveCurrent();
        Intent i = new Intent(this, BuildActivity.class);
        i.putExtra("project", project.id);
        startActivity(i);
    }

    @Override
    protected void onReady() {
        if (project == null || core == null) {
            finish();
            return;
        }
        code = findViewById(R.id.code);
        gutter = findViewById(R.id.gutter);
        tabs = findViewById(R.id.fileTabs);
        gather();
        for (final String key : files.keySet()) {
            TextView t = new TextView(this, null, 0, R.style.FilterChip);
            t.setText(label(key));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 36));
            lp.setMarginEnd(Ui.dp(this, 8));
            t.setLayoutParams(lp);
            t.setOnClickListener(v -> open(key));
            tabs.addView(t);
        }
        code.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) {
                updateGutter();
                main.removeCallbacks(highlight);
                main.postDelayed(highlight, 250);
            }
        });
        buildKeys();
        if (!files.isEmpty()) open(files.keySet().iterator().next());
        ProjectRepo.get().touch(project.id);
    }

    @Override
    protected void onPause() {
        saveCurrent();
        super.onPause();
    }

    // ---- the project's real files --------------------------------------------------------

    private void gather() {
        files.clear();
        List<File> found = new ArrayList<>();
        add(found, core.manifestFile);
        add(found, new File(core.moduleDir(), "build.gradle"));
        add(found, new File(core.moduleDir(), "build.gradle.kts"));
        List<File> roots = new ArrayList<>(core.javaDirs);
        if (roots.isEmpty()) roots.add(core.srcRoot == null ? core.root : core.javaRoot());
        for (File d : roots) {
            List<File> all = new ArrayList<>();
            FileUtil.walk(d, all);
            for (File f : all) if (editable(f)) found.add(f);
        }
        if (core.resDir != null) {
            List<File> all = new ArrayList<>();
            FileUtil.walk(core.resDir, all);
            for (File f : all) if (editable(f) && f.getName().endsWith(".xml")) found.add(f);
        }
        if (found.isEmpty()) {
            // a project that has no sources yet: write the engine's default activity and layout
            seed();
            add(found, core.manifestFile);
            for (File d : roots) {
                List<File> all = new ArrayList<>();
                FileUtil.walk(d, all);
                for (File f : all) if (editable(f)) found.add(f);
            }
            if (core.resDir != null) {
                List<File> all = new ArrayList<>();
                FileUtil.walk(core.resDir, all);
                for (File f : all) if (editable(f) && f.getName().endsWith(".xml")) found.add(f);
            }
        }
        for (File f : found) files.put(key(f), f);
    }

    private void seed() {
        try {
            File javaDir = new File(core.javaRoot(), core.packageName.replace('.', '/'));
            javaDir.mkdirs();
            File act = new File(javaDir, "MainActivity.java");
            if (!act.exists()) FileUtil.writeText(act, Templates.defaultJava(core.packageName, "MainActivity"));
            File layoutDir = new File(core.resDir, "layout");
            layoutDir.mkdirs();
            File lay = new File(layoutDir, "activity_main.xml");
            if (!lay.exists()) FileUtil.writeText(lay, Templates.defaultLayout());
            File values = new File(core.resDir, "values");
            values.mkdirs();
            File str = new File(values, "strings.xml");
            if (!str.exists()) FileUtil.writeText(str, Templates.defaultXml());
            core.detectLayout();
            try { core.save(); } catch (Exception ignored) { }
        } catch (Exception ignored) {
        }
    }

    private static boolean editable(File f) {
        if (!f.isFile()) return false;
        String n = f.getName().toLowerCase(Locale.ROOT);
        return n.endsWith(".java") || n.endsWith(".kt") || n.endsWith(".xml") || n.endsWith(".gradle")
                || n.endsWith(".kts") || n.endsWith(".properties") || n.endsWith(".json") || n.endsWith(".txt");
    }

    private void add(List<File> out, File f) {
        if (f != null && f.isFile() && editable(f) && !out.contains(f)) out.add(f);
    }

    private String key(File f) {
        String rel = FileUtil.relPath(core.root, f);
        return rel == null ? f.getName() : rel;
    }

    private static String label(String key) {
        int i = key.lastIndexOf('/');
        return i < 0 ? key : key.substring(i + 1);
    }

    // ---- editing -------------------------------------------------------------------------

    private void saveCurrent() {
        if (current == null || code == null) return;
        File f = files.get(current);
        if (f == null) return;
        try {
            FileUtil.writeText(f, code.getText().toString());
        } catch (Exception ignored) {
        }
    }

    private void open(String key) {
        saveCurrent();
        File f = files.get(key);
        if (f == null) return;
        current = key;
        String text = "";
        try {
            text = FileUtil.readText(f);
        } catch (Exception e) {
            text = "";
        }
        code.setText(text);
        for (int i = 0; i < tabs.getChildCount(); i++) {
            TextView t = (TextView) tabs.getChildAt(i);
            t.setSelected(t.getText().toString().equals(label(key)));
        }
        updateGutter();
        highlightNow();
    }

    private void updateGutter() {
        int n = Math.max(1, code.getLineCount());
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= n; i++) sb.append(i).append(i < n ? "\n" : "");
        gutter.setText(sb);
    }

    private void highlightNow() {
        Highlighter.apply(code.getText(), Ui.isDark(this), current != null && current.endsWith(".xml"));
    }

    private void buildKeys() {
        LinearLayout keys = findViewById(R.id.keys);
        String[] k = {"Tab", "{", "}", "(", ")", "[", "]", ";", "\"", "<", ">", "/", "=", ".", ":"};
        for (final String key : k) {
            TextView t = new TextView(this);
            t.setText(key);
            t.setTextSize(15);
            t.setGravity(android.view.Gravity.CENTER);
            t.setTypeface(android.graphics.Typeface.MONOSPACE);
            t.setTextColor(ContextCompat.getColor(this, R.color.text));
            t.setBackgroundResource(R.drawable.ide_ui_bg_chip);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, key.length() > 1 ? 56 : 40), Ui.dp(this, 36));
            lp.setMarginEnd(Ui.dp(this, 6));
            t.setLayoutParams(lp);
            t.setOnClickListener(v -> insert("Tab".equals(key) ? "    " : key));
            Ui.press(t, t, 0.9f);
            keys.addView(t);
        }
    }

    private void insert(String s) {
        int a = Math.max(0, code.getSelectionStart());
        int b = Math.max(0, code.getSelectionEnd());
        code.getText().replace(Math.min(a, b), Math.max(a, b), s);
    }
}
