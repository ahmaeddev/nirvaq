package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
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
            String state = f == null ? "Not downloaded" : f.getName().endsWith(".pom") ? "Version catalog only (POM)" : "Downloaded \u00B7 " + size(f.length());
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
        action(c, R.drawable.ic_trash, 3, "Clear library cache", "Cache size " + size(Maven.cacheSize(this)), true, () ->
                Sheets.confirm(this, "Clear library cache?", "Downloaded libraries are deleted. They can be downloaded again at any time.", "Clear", true, () -> {
                    Maven.clearCache(this);
                    LogStore.i("Libraries", "Library cache cleared");
                    build();
                }));

        label(list, "REPOSITORIES");
        c = card();
        final List<Maven.Repo> repos = Maven.repos();
        for (final Maven.Repo r : repos) {
            sw(c, R.drawable.ic_link, r.custom ? 2 : 1, r.name, r.url, () -> r.on, v -> {
                r.on = v;
                Maven.saveRepos(repos);
            });
        }
        action(c, R.drawable.ic_plus, 0, "Add repository", "A custom Maven URL", false, this::addRepo);
        boolean anyCustom = false;
        for (Maven.Repo r : repos) anyCustom |= r.custom;
        if (anyCustom) action(c, R.drawable.ic_trash, 3, "Remove custom repository", null, true, () -> {
            List<String> names = new ArrayList<>();
            for (Maven.Repo r : repos) if (r.custom) names.add(r.name);
            Sheets.choice(this, "Remove repository", names.toArray(new String[0]), -1, i -> {
                String n = names.get(i);
                for (int k = 0; k < repos.size(); k++) if (repos.get(k).custom && repos.get(k).name.equals(n)) {
                    repos.remove(k);
                    break;
                }
                Maven.saveRepos(repos);
                build();
            });
        });
    }

    private static String size(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.US, "%.0f KB", b / 1024f);
        return String.format(Locale.US, "%.1f MB", b / 1048576f);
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
                    Ui.snack(this, total.downloaded.size() + (total.downloaded.size() == 1 ? " library" : " libraries") + " \u00B7 " + size(total.bytes));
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

    private void addRepo() {
        Sheets.input(this, "Repository name", "My repository", "", "Next", v -> v.trim().isEmpty() ? "Enter a name" : null, name ->
                Sheets.input(this, "Repository URL", "https://example.com/maven", "https://", "Add",
                        v -> v.trim().startsWith("https://") ? null : "Only https:// URLs are allowed", url -> {
                            Maven.addRepo(name.trim(), url.trim());
                            build();
                        }));
    }
}
