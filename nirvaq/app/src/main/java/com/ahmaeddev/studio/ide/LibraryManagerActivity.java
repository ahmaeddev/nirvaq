package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.content.Intent;

import com.ahmaeddev.studio.build.LocalLibs;

import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** Dependencies of a project, Maven repositories and automatic library download. */
public class LibraryManagerActivity extends SettingsBase {

    private static final Pattern COORD = Pattern.compile("^[A-Za-z0-9_.\\-]+:[A-Za-z0-9_.\\-]+:[A-Za-z0-9_.\\-+]+$");

    private static final String[][] POPULAR = {
            {"androidx.core:core-ktx:1.13.1", "Kotlin extensions for the platform"},
            {"androidx.recyclerview:recyclerview:1.3.2", "Efficient scrolling lists"},
            {"androidx.constraintlayout:constraintlayout:2.1.4", "Flexible layout manager"},
            {"androidx.lifecycle:lifecycle-viewmodel:2.8.4", "Lifecycle aware state holders"},
            {"androidx.room:room-runtime:2.6.1", "SQLite object mapping"},
            {"com.squareup.retrofit2:retrofit:2.11.0", "Type-safe HTTP client"},
            {"com.squareup.okhttp3:okhttp:4.12.0", "HTTP and HTTP/2 client"},
            {"io.coil-kt:coil:2.7.0", "Image loading for Android"},
            {"org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1", "Coroutines for Android"},
            {"com.google.code.gson:gson:2.11.0", "JSON serialisation"},
    };

    private static final int REQ_LIB = 43;

    private Project project;
    private boolean busy;

    @Override protected String screenTitle() { return "Library Manager"; }
    @Override protected String screenSubtitle() { return "Dependencies, repositories and downloads"; }

    @Override
    protected void onReady() {
        String id = getIntent().getStringExtra("project");
        if (id == null) id = Prefs.getS("lib_project", "");
        project = ProjectRepo.get().find(id);
        if (project == null && !ProjectRepo.get().all().isEmpty()) project = ProjectRepo.get().all().get(0);
        build();
    }

    private void build() {
        list.removeAllViews();
        LinearLayout c;
        if (project == null) {
            label(list, "PROJECT");
            c = card();
            action(c, R.drawable.ic_folder, 0, "No projects yet", "Create a project to manage its libraries", false, this::finish);
            return;
        }
        label(list, "PROJECT");
        c = card();
        action(c, R.drawable.ic_folder, 0, project.name, "Tap to switch project", false, this::pickProject);

        label(list, "DEPENDENCIES");
        c = card();
        List<Deps.Dep> deps = Deps.read(this, project);
        if (deps.isEmpty()) {
            action(c, R.drawable.ic_box, 1, "No dependencies", "Add one below, it is written to " + Deps.gradlePath(this, project), false, () -> {});
        }
        for (final Deps.Dep d : deps) {
            java.io.File f = Maven.cached(this, d.coord);
            String[] p = d.coord.split(":");
            String state = f == null ? "Not downloaded" : f.getName().endsWith(".pom") ? "Version catalog only (POM)" : "Downloaded \u00B7 " + com.ahmaeddev.studio.core.FileUtil.human(f.length());
            action(c, f == null ? R.drawable.ic_cloud : R.drawable.ic_ok, f == null ? 3 : 2, p[1] + " " + p[2], p[0] + " \u00B7 " + state, false, () -> depActions(d));
        }

        label(list, "ADD");
        c = card();
        action(c, R.drawable.ic_search, 0, "Search Maven Central", "Find any published library", false, this::searchDialog);
        action(c, R.drawable.ic_tag, 1, "Add by coordinates", "group:artifact:version", false, this::coordDialog);
        action(c, R.drawable.ic_layers, 2, "Popular libraries", "A short list of common ones", false, this::popular);

        label(list, "DOWNLOAD");
        c = card();
        sw(c, R.drawable.ic_cloud, 3, "Download automatically", "Fetch libraries when they are added or missing at build time",
                Prefs::autoDownload, v -> Prefs.b("auto_dl", v));
        action(c, R.drawable.ic_import, 0, "Download all missing", Deps.missing(this, project).size() + " not downloaded", false, this::downloadMissing);
        action(c, R.drawable.ic_trash, 3, "Clear library cache", "Cache size " + com.ahmaeddev.studio.core.FileUtil.human(Maven.cacheSize(this)), true, () ->
                Sheets.confirm(this, "Clear library cache?", "Downloaded libraries are deleted. They can be downloaded again at any time.", "Clear", true, () -> {
                    Maven.clearCache(this);
                    LogStore.i("Libraries", "Library cache cleared");
                    build();
                }));

        label(list, "REPOSITORIES");
        c = card();
        final List<Maven.Repo> repos = Maven.repos();
        for (final Maven.Repo r : repos) {
            String report = repoReport.get(r.url);
            action(c, R.drawable.ic_link, r.custom ? 2 : r.on ? 1 : 3, r.name + (r.on ? "" : " \u00B7 off"),
                    report != null ? report : r.url, false, () -> repoActions(r, repos));
        }
        action(c, R.drawable.ic_search, 0, "Test the repositories", "Ask each one for a known artifact",
                false, this::testRepos);
        action(c, R.drawable.ic_plus, 0, "Add repository", "A custom Maven URL", false, this::addRepo);

        label(list, "LOCAL LIBRARIES");
        c = card();
        final List<java.io.File> locals = LocalLibs.list(core());
        for (final java.io.File f : locals) {
            action(c, f.getName().toLowerCase().endsWith(".aar") ? R.drawable.ic_box : R.drawable.ic_layers, 1,
                    f.getName(), LocalLibs.describe(core(), f), false, () -> libActions(f));
        }
        action(c, R.drawable.ic_import, 0, "Import a .jar or .aar file",
                "Copied into " + LocalLibs.dir(core()).getName() + ", the folder the build already reads",
                false, this::importLibFile);
        action(c, R.drawable.ic_link, 2, "Add a library from a URL", "An address that ends with .jar or .aar",
                false, this::importLibUrl);
    }

    /**
     * The engine-side project behind this screen's project.
     *
     * <p>{@code LocalLibs} works on the on-disk layout ({@link com.ahmaeddev.studio.core.Project}), which
     * carries the folder the build reads; the screen holds the stored project, so both go through here
     * instead of the folder being rebuilt at each call.</p>
     */
    private com.ahmaeddev.studio.core.Project core() {
        return Engine.project(this, project);
    }

    /** What one repository answered last, keyed by its address; empty until it is tested. */
    private final java.util.Map<String, String> repoReport = new java.util.HashMap<>();

    private void repoActions(final Maven.Repo r, final List<Maven.Repo> repos) {
        List<Sheets.Item> items = new ArrayList<>();
        items.add(new Sheets.Item(1, R.drawable.ic_search, "Test this repository"));
        items.add(new Sheets.Item(2, R.drawable.ic_swap, r.on ? "Switch it off for builds" : "Switch it on for builds"));
        items.add(new Sheets.Item(3, R.drawable.ic_import, "Change the address"));
        items.add(new Sheets.Item(4, R.drawable.ic_swap, "Copy the address"));
        if (r.custom) items.add(new Sheets.Item(5, R.drawable.ic_trash, "Remove this repository", true));
        Sheets.actions(this, r.name, r.url, items, id -> {
            if (id == 1) testRepo(r);
            else if (id == 2) {
                r.on = !r.on;
                Maven.saveRepos(repos);
                LogStore.i("Libraries", r.name + (r.on ? " enabled" : " disabled") + " for " + project.name);
                build();
            } else if (id == 3) {
                Sheets.input(this, "Address of " + r.name, "https://", r.url, "Save",
                        v -> v.trim().startsWith("http") ? null : "An http(s) address is required", v -> {
                            r.url = v.trim().endsWith("/") ? v.trim() : v.trim() + "/";
                            Maven.saveRepos(repos);
                            repoReport.remove(r.url);
                            build();
                        });
            } else if (id == 4) {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("repo", r.url));
                Ui.snack(this, "Copied");
            } else {
                repos.remove(r);
                Maven.saveRepos(repos);
                LogStore.i("Libraries", "Removed the repository " + r.name + " from " + project.name);
                build();
            }
        });
    }

    private void testRepo(final Maven.Repo r) {
        Ui.snack(this, "Asking " + r.name + "\u2026");
        new Thread(() -> {
            final String report = Maven.probe(r);
            main.post(() -> {
                repoReport.put(r.url, report);
                LogStore.i("Libraries", "Repository " + r.name + " (" + r.url + "): " + report);
                build();
            });
        }).start();
    }

    private void testRepos() {
        if (busy) {
            Ui.snack(this, "Something else is already running");
            return;
        }
        busy = true;
        final List<Maven.Repo> repos = Maven.repos();
        Ui.snack(this, "Testing " + repos.size() + " repositories\u2026");
        new Thread(() -> {
            for (Maven.Repo r : repos) repoReport.put(r.url, Maven.probe(r));
            main.post(() -> {
                busy = false;
                StringBuilder sb = new StringBuilder();
                for (Maven.Repo r : repos) sb.append(r.name).append(": ").append(repoReport.get(r.url)).append('\n');
                LogStore.i("Libraries", "Repository test\n" + sb);
                build();
                Ui.snack(this, "Repository test finished, the result is under each address");
            });
        }).start();
    }

    private void libActions(final java.io.File f) {
        List<Sheets.Item> items = new ArrayList<>();
        items.add(new Sheets.Item(1, R.drawable.ic_swap, "Copy the path"));
        items.add(new Sheets.Item(2, R.drawable.ic_trash, "Remove from the project", true));
        Sheets.actions(this, f.getName(), LocalLibs.describe(core(), f), items, id -> {
            if (id == 1) {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("lib", f.getAbsolutePath()));
                Ui.snack(this, "Copied");
            } else {
                LocalLibs.remove(f);
                LogStore.i("Libraries", "Removed " + f.getName() + " from " + project.name);
                build();
            }
        });
    }

    /** Picks a jar or aar anywhere on the phone and copies it into the project's library folder. */
    private void importLibFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_LIB);
    }

    private void importLibUrl() {
        Sheets.input(this, "Library address", "https://", "https://\u2026/library.aar", "Download",
                v -> v.trim().startsWith("http") ? null : "An http(s) address is required", v -> {
                    final String url = v.trim();
                    if (busy) {
                        Ui.snack(this, "Something else is already running");
                        return;
                    }
                    busy = true;
                    Ui.snack(this, "Downloading\u2026");
                    new Thread(() -> {
                        String error = null;
                        java.io.File out = null;
                        try {
                            out = LocalLibs.importUrl(core(), url, (done, total) -> { });
                        } catch (Exception e) {
                            error = e.getMessage() == null ? e.toString() : e.getMessage();
                        }
                        final java.io.File f = out;
                        final String err = error;
                        main.post(() -> {
                            busy = false;
                            if (err != null) {
                                LogStore.w("Libraries", "Library download failed: " + err);
                                Sheets.info(this, "Could not add the library", err);
                            } else {
                                LogStore.i("Libraries", "Added " + f.getName() + " (" + com.ahmaeddev.studio.core.FileUtil.human(f.length()) + ") to " + project.name);
                                build();
                            }
                        });
                    }).start();
                });
    }

    private void pickProject() {
        final List<Project> all = ProjectRepo.get().all();
        String[] names = new String[all.size()];
        int sel = 0;
        for (int i = 0; i < names.length; i++) {
            names[i] = all.get(i).name;
            if (all.get(i).id.equals(project.id)) sel = i;
        }
        Sheets.choice(this, "Project", names, sel, i -> {
            project = all.get(i);
            Prefs.s("lib_project", project.id);
            build();
        });
    }

    private void depActions(final Deps.Dep d) {
        Sheets.actions(this, d.coord, d.config, Arrays.asList(
                new Sheets.Item(1, R.drawable.ic_import, Maven.cached(this, d.coord) == null ? "Download" : "Download again"),
                new Sheets.Item(2, R.drawable.ic_link, "Copy coordinates"),
                new Sheets.Item(3, R.drawable.ic_trash, "Remove from project", true)), id -> {
            if (id == 1) {
                Maven.evict(this, d.coord);
                download(d.coord);
            } else if (id == 2) {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("coord", d.coord));
                Ui.snack(this, "Copied");
            } else {
                Deps.remove(this, project, d.coord);
                Maven.evict(this, d.coord);
                LogStore.i("Libraries", "Removed " + d.coord + " from " + project.name);
                build();
            }
        });
    }

    private void searchDialog() {
        Sheets.input(this, "Search Maven Central", "e.g. okhttp, gson, coil", "", "Search", v -> v.trim().length() < 2 ? "Type at least 2 characters" : null, q -> {
            Ui.snack(this, "Searching\u2026");
            new Thread(() -> {
                List<String> found;
                String err = null;
                try {
                    found = Maven.search(q.trim());
                } catch (Exception e) {
                    found = new ArrayList<>();
                    err = e.getMessage();
                    LogStore.w("Libraries", "Search failed: " + e);
                }
                final List<String> fr = found;
                final String er = err;
                main.post(() -> {
                    if (er != null) Sheets.info(this, "Search failed", "Could not reach Maven Central.\n" + er);
                    else if (fr.isEmpty()) Ui.snack(this, "No libraries found");
                    else {
                        List<Sheets.Item> items = new ArrayList<>();
                        for (int i = 0; i < fr.size(); i++) items.add(new Sheets.Item(i, R.drawable.ic_box, fr.get(i)));
                        Sheets.actions(this, "Results", "Tap to add", items, id -> addDep(fr.get(id)));
                    }
                });
            }).start();
        });
    }

    private void coordDialog() {
        Sheets.input(this, "Add dependency", "group:artifact:version", "", "Add",
                v -> COORD.matcher(v.trim()).matches() ? null : "Use group:artifact:version", v -> addDep(v.trim()));
    }

    private void popular() {
        List<Sheets.Item> items = new ArrayList<>();
        for (int i = 0; i < POPULAR.length; i++) items.add(new Sheets.Item(i, R.drawable.ic_box, POPULAR[i][0].substring(POPULAR[i][0].indexOf(':') + 1)));
        Sheets.actions(this, "Popular libraries", "Tap to add", items, id -> addDep(POPULAR[id][0]));
    }

    private void addDep(String coord) {
        if (Deps.has(this, project, coord)) {
            Ui.snack(this, "Already in this project");
            return;
        }
        if (!Deps.add(this, project, coord)) {
            Ui.snack(this, "Could not edit " + Deps.gradlePath(this, project));
            return;
        }
        LogStore.i("Libraries", "Added " + coord + " to " + project.name);
        build();
        if (Prefs.autoDownload()) download(coord); else Ui.snack(this, "Added. Download is set to manual.");
    }

    private void downloadMissing() {
        List<Deps.Dep> m = Deps.missing(this, project);
        if (m.isEmpty()) {
            Ui.snack(this, "Everything is downloaded");
            return;
        }
        List<String> coords = new ArrayList<>();
        for (Deps.Dep d : m) coords.add(d.coord);
        download(coords.toArray(new String[0]));
    }

    private void download(final String... coords) {
        if (busy) {
            Ui.snack(this, "A download is already running");
            return;
        }
        if (Prefs.offline()) {
            Sheets.info(this, "Offline mode", "Offline mode is on in Settings, so nothing can be downloaded.");
            return;
        }
        busy = true;
        Ui.snack(this, "Downloading\u2026");
        new Thread(() -> {
            final Maven.Result total = new Maven.Result();
            for (String c : coords) {
                Maven.Result r = Maven.resolve(this, c, m -> LogStore.d("Libraries", m));
                total.downloaded.addAll(r.downloaded);
                total.failed.addAll(r.failed);
                total.bytes += r.bytes;
            }
            main.post(() -> {
                busy = false;
                build();
                if (total.failed.isEmpty()) {
                    Ui.snack(this, total.downloaded.size() + (total.downloaded.size() == 1 ? " library" : " libraries") + " \u00B7 " + com.ahmaeddev.studio.core.FileUtil.human(total.bytes));
                } else {
                    StringBuilder sb = new StringBuilder("These could not be downloaded:\n");
                    for (String f : total.failed) sb.append("\n\u2022 ").append(f);
                    sb.append("\n\nCheck your connection and that the right repository is enabled.");
                    LogStore.e("Libraries", sb.toString());
                    Sheets.info(this, "Download failed", sb.toString());
                }
            });
        }).start();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_LIB || res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            java.io.File staged = com.ahmaeddev.studio.core.FileUtil.copyFromUri(this, data.getData(),
                    new java.io.File(getCacheDir(), "libimport"));
            java.io.File out = LocalLibs.importFile(core(), staged);
            staged.delete();
            LogStore.i("Libraries", "Imported " + out.getName() + " into " + project.name);
            build();
        } catch (Exception e) {
            LogStore.w("Libraries", "Library import failed: " + e);
            Sheets.info(this, "Could not import that file", String.valueOf(e.getMessage()));
        }
    }

    private void addRepo() {
        Sheets.input(this, "Repository name", "My repository", "", "Next", v -> v.trim().isEmpty() ? "Enter a name" : null, name ->
                Sheets.input(this, "Repository URL", "https://example.com/maven", "https://", "Add",
                        v -> v.trim().startsWith("https://") ? null : "Only https:// URLs are allowed", url -> {
                            Maven.addRepo(name.trim(), url.trim());
                            build();
                        }));
    }
}
