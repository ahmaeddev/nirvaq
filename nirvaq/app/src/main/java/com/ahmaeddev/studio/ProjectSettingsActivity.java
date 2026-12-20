package com.ahmaeddev.studio;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ahmaeddev.studio.BaseActivity;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Fonts;
import com.ahmaeddev.studio.core.MenuSheet;
import com.ahmaeddev.studio.core.Project;
import com.ahmaeddev.studio.core.Res;
import com.ahmaeddev.studio.core.UI;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything about the project that is not the code: the Java level, the libraries it links, the
 * jars and aars dropped in by hand, the Maven dependencies, and the repositories they resolve from.
 */
public class ProjectSettingsActivity extends BaseActivity {
    private Project project;
    private LinearLayout body;
    private static final int PICK_JAR = 71;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        project = Project.load(new File(getIntent().getStringExtra("root")));
        if (project == null) { finish(); return; }

        LinearLayout root = UI.vbox(this);
        root.setBackgroundColor(UI.color(this, R.attr.bBg));

        LinearLayout bar = UI.hbox(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPaddingRelative(UI.dp(this, 8), UI.dp(this, 10), UI.dp(this, 16), UI.dp(this, 6));
        android.widget.ImageButton back = new android.widget.ImageButton(this);
        back.setImageResource(R.drawable.ic_arrow_back);
        back.setBackgroundResource(R.drawable.bg_ripple_rect);
        back.setColorFilter(UI.color(this, R.attr.bText));
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(UI.dp(this, 44), UI.dp(this, 44)));
        TextView title = UI.label(this, Res.s(R.string.project_settings), 18, false);
        title.setTypeface(Fonts.medium());
        title.setPaddingRelative(UI.dp(this, 8), 0, 0, 0);
        bar.addView(title);
        root.addView(bar);

        ScrollView sv = new ScrollView(this);
        body = UI.vbox(this);
        body.setPaddingRelative(UI.dp(this, 16), UI.dp(this, 4), UI.dp(this, 16), UI.dp(this, 28));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        render();
    }

    private void render() {
        body.removeAllViews();

        // ---- Java level
        body.addView(section(Res.s(R.string.java_version)));
        row(Res.s(R.string.java_version), Res.s(R.string.java_version_hint, project.javaVersion),
                () -> pickJavaLevel());

        // ---- libraries
        body.addView(section(Res.s(R.string.libraries)));
        List<String> deps = project.dependencies;
        if (deps.isEmpty()) body.addView(note(Res.s(R.string.no_dependencies)));
        for (int i = 0; i < deps.size(); i++) {
            final int idx = i;
            row(deps.get(i), Res.s(R.string.maven_dependency), () -> confirmRemoveDependency(idx));
        }
        List<File> jars = localJars();
        for (final File f : jars) {
            row(f.getName(), FileUtil.human(f.length()) + "  ·  " + Res.s(R.string.local_library),
                    () -> confirmRemoveJar(f));
        }
        row(Res.s(R.string.add_dependency), Res.s(R.string.add_dependency_hint), this::addDependency);
        row(Res.s(R.string.add_jar_aar), Res.s(R.string.add_jar_aar_hint), this::pickJar);
        row(Res.s(R.string.open_libraries_screen), "", () -> {
            Intent i = new Intent(this, LibrariesActivity.class);
            i.putExtra("root", project.root.getAbsolutePath());
            startActivity(i);
        });

        // ---- repositories
        body.addView(section(Res.s(R.string.repositories)));
        List<String> repos = project.repos.isEmpty() ? defaultRepos() : project.repos;
        for (String r : repos) body.addView(note(r));
        row(Res.s(R.string.add_repository), Res.s(R.string.add_repository_hint), this::addRepo);
        if (!project.repos.isEmpty())
            row(Res.s(R.string.reset_repositories), "", () -> { project.repos.clear(); save(); render(); });

        body.addView(section(Res.s(R.string.build)));
        row(Res.s(R.string.min_sdk) + " · " + project.minSdk,
                Res.s(R.string.target_sdk) + " · " + project.targetSdk, () -> { });
        row(Res.s(R.string.package_id), project.packageName, () -> { });
    }

    private List<String> defaultRepos() {
        List<String> l = new ArrayList<>();
        l.add("https://dl.google.com/dl/android/maven2/");
        l.add("https://repo1.maven.org/maven2/");
        l.add("https://jitpack.io/");
        return l;
    }

    private List<File> localJars() {
        List<File> out = new ArrayList<>();
        File dir = new File(project.root, "app/libs");
        File[] fs = dir.listFiles();
        if (fs != null) for (File f : fs) {
            String n = f.getName().toLowerCase();
            if (n.endsWith(".jar") || n.endsWith(".aar")) out.add(f);
        }
        return out;
    }

    private View section(String t) {
        TextView v = UI.label(this, t, 12, true);
        v.setPaddingRelative(0, UI.dp(this, 20), 0, UI.dp(this, 8));
        return v;
    }

    private View note(String t) {
        TextView v = UI.label(this, t, 11.5f, true);
        v.setPaddingRelative(UI.dp(this, 4), UI.dp(this, 4), UI.dp(this, 4), UI.dp(this, 4));
        return v;
    }

    private void row(String title, String sub, Runnable onClick) {
        LinearLayout r = UI.vbox(this);
        r.setBackgroundResource(R.drawable.bg_ripple_rect);
        r.setPaddingRelative(UI.dp(this, 12), UI.dp(this, 12), UI.dp(this, 12), UI.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UI.dp(this, 6);
        r.setLayoutParams(lp);
        TextView t = UI.label(this, title, 14, false);
        t.setTypeface(Fonts.medium());
        r.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = UI.label(this, sub, 11.5f, true);
            s.setPaddingRelative(0, UI.dp(this, 3), 0, 0);
            r.addView(s);
        }
        r.setOnClickListener(v -> onClick.run());
        body.addView(r);
    }

    // ------------------------------------------------------------------ actions

    private void pickJavaLevel() {
        final int[] levels = {8, 11, 17};
        MenuSheet m = new MenuSheet(this).header(Res.s(R.string.java_version));
        for (int i = 0; i < levels.length; i++) {
            final int lv = levels[i];
            m.add(i, R.drawable.mi_code, "Java " + lv, lv == project.javaVersion ? Res.s(R.string.current) : "");
        }
        m.show(findViewById(android.R.id.content), id -> {
            if (id < 0 || id >= levels.length) return;
            project.javaVersion = levels[id];
            save();
            render();
        });
    }

    private void addDependency() {
        final EditText e = UI.input(this, "group:artifact:version", "");
        UI.dialog(this).setTitle(Res.s(R.string.add_dependency))
                .setMessage(Res.s(R.string.add_dependency_hint))
                .setView(e)
                .setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.add), (d, w) -> {
                    String c = e.getText().toString().trim();
                    if (!c.matches("[\\w.\\-]+:[\\w.\\-]+:[\\w.\\-+]+")) {
                        UI.toast(this, Res.s(R.string.dependency_format_hint));
                        return;
                    }
                    if (!project.dependencies.contains(c)) project.dependencies.add(c);
                    save();
                    render();
                }).show();
    }

    private void confirmRemoveDependency(final int idx) {
        UI.dialog(this).setTitle(Res.s(R.string.remove))
                .setMessage(project.dependencies.get(idx))
                .setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.remove), (d, w) -> {
                    project.dependencies.remove(idx);
                    save();
                    render();
                }).show();
    }

    private void confirmRemoveJar(final File f) {
        UI.dialog(this).setTitle(Res.s(R.string.remove))
                .setMessage(f.getName())
                .setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.remove), (d, w) -> {
                    f.delete();
                    render();
                }).show();
    }

    private void pickJar() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, PICK_JAR);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK_JAR || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            File libs = new File(project.root, "app/libs");
            libs.mkdirs();
            String name = displayName(uri);
            if (name == null || !(name.endsWith(".jar") || name.endsWith(".aar"))) {
                UI.toast(this, Res.s(R.string.only_jar_aar));
                return;
            }
            File out = new File(libs, name);
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                FileUtil.copyStreamToFile(in, out);
            }
            // an aar also carries resources and a manifest: unpack them next to it so the build sees them
            if (name.endsWith(".aar")) FileUtil.unzip(out, new File(libs, name.substring(0, name.length() - 4)));
            UI.toast(this, Res.s(R.string.added_arg_1, name));
            render();
        } catch (Exception e) {
            UI.message(this, Res.s(R.string.failed_arg_1, ""), String.valueOf(e.getMessage()));
        }
    }

    private void addRepo() {
        final EditText e = UI.input(this, "https://…/maven2/", "");
        UI.dialog(this).setTitle(Res.s(R.string.add_repository))
                .setView(e)
                .setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.add), (d, w) -> {
                    String u = e.getText().toString().trim();
                    if (!u.startsWith("http")) { UI.toast(this, Res.s(R.string.invalid_url)); return; }
                    if (!u.endsWith("/")) u = u + "/";
                    if (project.repos.isEmpty()) project.repos.addAll(defaultRepos());
                    if (!project.repos.contains(u)) project.repos.add(u);
                    save();
                    render();
                }).show();
    }

    /** The file name behind a content:// uri. */
    private String displayName(android.net.Uri uri) {
        try (android.database.Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (i >= 0) return c.getString(i);
            }
        } catch (Exception ignored) {
        }
        String p = uri.getLastPathSegment();
        return p == null ? "library.bin" : p.substring(p.lastIndexOf('/') + 1);
    }

    private void save() {
        try { project.save(); } catch (Exception ignored) { }
    }
}
