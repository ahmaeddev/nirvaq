package com.ahmaeddev.studio;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ahmaeddev.studio.BaseActivity;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Fonts;
import com.ahmaeddev.studio.core.Res;
import com.ahmaeddev.studio.core.UI;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Opened from the share sheet: shows what the archive actually contains before anything is
 * imported — its name, format, size, the language it is written in, how many libraries it uses
 * and how many files it holds — then imports it when the user agrees.
 */
public class ShareImportActivity extends BaseActivity {
    private Uri uri;
    private String displayName = "";
    private LinearLayout body;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        uri = getIntent().getData();
        if (uri == null && Intent.ACTION_SEND.equals(getIntent().getAction())) {
            Object extra = getIntent().getParcelableExtra(Intent.EXTRA_STREAM);
            if (extra instanceof Uri) uri = (Uri) extra;
        }
        LinearLayout root = UI.vbox(this);
        root.setBackgroundColor(UI.color(this, R.attr.bBg));
        body = UI.vbox(this);
        body.setPaddingRelative(UI.dp(this, 20), UI.dp(this, 20), UI.dp(this, 20), UI.dp(this, 24));
        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        if (uri == null) { finish(); return; }
        showDetails();
    }

    private void showDetails() {
        TextView title = UI.label(this, Res.s(R.string.import_archive), 20, false);
        title.setTypeface(Fonts.medium());
        body.addView(title);

        final String name = displayName();
        final File tmp = new File(getCacheDir(), "shared-" + System.currentTimeMillis() + ".zip");
        new Thread(() -> {
            final List<String[]> rows = new ArrayList<>();
            int javaFiles = 0, ktFiles = 0, xmlFiles = 0, libs = 0;
            long size = 0;
            boolean hasManifest = false, hasGradle = false;
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                java.io.FileOutputStream fos = new java.io.FileOutputStream(tmp);
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) { fos.write(buf, 0, n); size += n; }
                fos.close();
                try (ZipInputStream z = new ZipInputStream(new java.io.FileInputStream(tmp))) {
                    ZipEntry e;
                    while ((e = z.getNextEntry()) != null) {
                        String nm = e.getName();
                        if (nm.endsWith(".java")) javaFiles++;
                        else if (nm.endsWith(".kt")) ktFiles++;
                        else if (nm.endsWith(".xml")) xmlFiles++;
                        else if (nm.endsWith(".jar") || nm.endsWith(".aar")) libs++;
                        if (nm.endsWith("AndroidManifest.xml")) hasManifest = true;
                        if (nm.endsWith("build.gradle") || nm.endsWith("build.gradle.kts")) hasGradle = true;
                    }
                }
            } catch (Exception ignored) {
            }
            final int jf = javaFiles, kf = ktFiles, xf = xmlFiles, lb = libs;
            final long sz = size;
            final boolean hm = hasManifest, hg = hasGradle;
            runOnUiThread(() -> render(name, sz, jf, kf, xf, lb, hm, hg, tmp));
        }).start();
    }

    private void render(String name, long size, int java, int kotlin, int xml, int libs,
                        boolean manifest, boolean gradle, File tmp) {
        row(Res.s(R.string.details_name), name);
        row(Res.s(R.string.details_format), name.toLowerCase().endsWith(".zip") ? "ZIP" : "archive");
        row(Res.s(R.string.details_size), FileUtil.human(size));
        row(Res.s(R.string.details_language), java > 0 && kotlin > 0 ? "Java + Kotlin"
                : kotlin > 0 ? "Kotlin" : java > 0 ? "Java" : "—");
        row(Res.s(R.string.details_libraries), String.valueOf(libs));
        row(Res.s(R.string.details_files), java + " .java · " + kotlin + " .kt · " + xml + " .xml");
        row(Res.s(R.string.details_android), manifest ? Res.s(R.string.yes) : Res.s(R.string.no));
        row(Res.s(R.string.details_gradle), gradle ? Res.s(R.string.yes) : Res.s(R.string.will_be_created));

        TextView imp = UI.label(this, Res.s(R.string.import_now), 15, false);
        imp.setTypeface(Fonts.medium());
        imp.setGravity(Gravity.CENTER);
        imp.setPadding(0, UI.dp(this, 16), 0, UI.dp(this, 16));
        imp.setBackgroundResource(R.drawable.bg_btn_primary);
        imp.setTextColor(UI.color(this, R.attr.bOnAccent));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UI.dp(this, 20);
        imp.setLayoutParams(lp);
        imp.setOnClickListener(v -> importNow(tmp, name));
        body.addView(imp);
    }

    private void importNow(File zip, String name) {
        final File dst = new File(com.ahmaeddev.studio.core.Project.baseDir(),
                name.replaceAll("\\.[^.]+$", "").replaceAll("[^A-Za-z0-9_-]", "_"));
        new Thread(() -> {
            try {
                FileUtil.deleteRecursive(dst);
                FileUtil.unzip(zip, dst);
                File proj = findRoot(dst);
                if (proj != null && !proj.equals(dst)) {
                    File[] kids = proj.listFiles();
                    if (kids != null) for (File k : kids) FileUtil.copy(k, new File(dst, k.getName()));
                }
                com.ahmaeddev.studio.core.Project p = com.ahmaeddev.studio.core.Project.load(dst);
                p.detectLayout();
                com.ahmaeddev.studio.core.ProjectScaffold.ensure(p);
                p.save();
                prefetchLibraries(p);
                runOnUiThread(() -> {
                    Intent i = new Intent(this, IdeActivity.class);
                    i.putExtra("root", dst.getAbsolutePath());
                    startActivity(i);
                    finish();
                });
            } catch (Exception e) {
                runOnUiThread(() -> UI.message(this, Res.s(R.string.import_failed), String.valueOf(e.getMessage())));
            }
        }).start();
    }

    /**
     * Downloads the libraries the project declares before the first build, so the first build is
     * not a wall of "cannot resolve" errors. Failures are silent: the build reports them properly.
     */
    private void prefetchLibraries(com.ahmaeddev.studio.core.Project p) {
        if (p.dependencies.isEmpty()) return;
        try {
            com.ahmaeddev.studio.build.MavenResolver r = new com.ahmaeddev.studio.build.MavenResolver(
                    new File(getFilesDir(), "m2"), new com.ahmaeddev.studio.build.MavenResolver.Log() {
                        @Override public void log(String s) { }
                    });
            r.resolve(p.dependencies);
        } catch (Exception ignored) {
        }
    }

    private static File findRoot(File dir) {
        File[] kids = dir.listFiles();
        if (kids == null) return dir;
        for (File k : kids)
            if (k.isFile() && (k.getName().equals("AndroidManifest.xml") || k.getName().equals("build.gradle")
                    || k.getName().equals("settings.gradle"))) return dir;
        for (File k : kids) if (k.isDirectory()) { File r = findRoot(k); if (r != null && !r.equals(dir)) return r; }
        return dir;
    }

    private void row(String label, String value) {
        LinearLayout r = UI.vbox(this);
        r.setPaddingRelative(0, UI.dp(this, 10), 0, UI.dp(this, 10));
        TextView l = UI.label(this, label, 11.5f, true);
        r.addView(l);
        TextView v = UI.label(this, value, 14.5f, false);
        v.setTypeface(Fonts.medium());
        v.setPaddingRelative(0, UI.dp(this, 2), 0, 0);
        r.addView(v);
        body.addView(r);
    }

    private String displayName() {
        try (android.database.Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (i >= 0) return c.getString(i);
            }
        } catch (Exception ignored) { }
        String p = uri.getLastPathSegment();
        return p == null ? "project.zip" : p.substring(p.lastIndexOf('/') + 1);
    }
}
