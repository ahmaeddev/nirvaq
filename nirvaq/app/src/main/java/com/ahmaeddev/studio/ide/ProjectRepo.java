package com.ahmaeddev.studio.ide;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The list of projects this UI shows.
 *
 * <p>An entry carries what the home screen draws — the name, the tile, the glyph, when it was
 * opened — while the project itself is an ordinary Studio project folder on disk
 * ({@code ahmaeddev.json} plus sources). Adding a project creates that folder through the engine's
 * own scaffolder; removing one deletes it. Nothing is simulated.</p>
 */
public final class ProjectRepo {
    private static final String PREFS = "nirvaq_projects";
    private static final String KEY = "list";

    private static ProjectRepo instance;

    public static void init(Context c) {
        if (instance == null) instance = new ProjectRepo(c.getApplicationContext());
    }

    public static ProjectRepo get() {
        return instance;
    }

    private final Context ctx;
    private final SharedPreferences prefs;
    private final List<Project> items = new ArrayList<>();
    private Runnable listener;

    private ProjectRepo(Context c) {
        ctx = c;
        prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        load();
    }

    public void setListener(Runnable r) {
        listener = r;
    }

    private void changed() {
        save();
        if (listener != null) listener.run();
    }

    // ---- reads ---------------------------------------------------------------------------

    public List<Project> all() {
        List<Project> copy = new ArrayList<>(items);
        Collections.sort(copy, (a, b) -> Long.compare(b.opened, a.opened));
        return copy;
    }

    public Project find(String id) {
        for (Project p : items) if (p.id.equals(id)) return p;
        return null;
    }

    /** The entry that points at a given folder, or null. */
    public Project findByPath(String root) {
        if (root == null) return null;
        for (Project p : items) if (root.equals(p.location)) return p;
        return null;
    }

    /** Same lookup, callable from the engine (build notifications) without a repo instance. */
    public static String idForRoot(String root) {
        if (instance == null || root == null) return "";
        Project p = instance.findByPath(root);
        return p == null ? "" : p.id;
    }

    public int buildingCount() {
        int n = 0;
        for (Project p : items) if (Project.BUILDING.equals(p.status)) n++;
        return n;
    }

    public Set<String> ids() {
        Set<String> out = new HashSet<>();
        for (Project p : items) out.add(p.id);
        return out;
    }

    public static long startOfToday() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    public static String relative(long t) {
        long d = Math.max(0, System.currentTimeMillis() - t) / 1000;
        if (d < 60) return "now";
        if (d < 3600) return (d / 60) + " min";
        if (d < 86400) return (d / 3600) + " h";
        return (d / 86400) + " d";
    }

    // ---- writes --------------------------------------------------------------------------

    public static String newId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    /** Registers a project: scaffolds its folder when it is new, adopts it when it already exists. */
    public void add(Project p) {
        if (p.id == null || p.id.isEmpty()) p.id = newId();
        if (p.opened == 0) p.opened = System.currentTimeMillis();
        try {
            File root = Engine.root(ctx, p);
            if (Engine.isEmpty(root)) Engine.scaffold(ctx, p);
            else Engine.adopt(ctx, p, root);
        } catch (Throwable t) {
            LogStore.e("Projects", "could not create " + p.name, t);
            p.status = Project.FAILED;
        }
        items.add(p);
        changed();
    }

    public void remove(String id) {
        Project p = find(id);
        if (p == null) return;
        items.remove(p);
        Icons.delete(ctx, id);
        ProjectFiles.deleteAll(ctx, p);
        changed();
    }

    /** Puts a removed project back (used by the Undo action). */
    public void restore(Project p) {
        items.add(p);
        changed();
    }

    public void update(Project p) {
        changed();
    }

    public void clearAll() {
        for (Project p : items) {
            Icons.delete(ctx, p.id);
            ProjectFiles.deleteAll(ctx, p);
        }
        items.clear();
        changed();
    }

    /** Re-reads the folders that exist on disk (used by Settings → "rescan projects"). */
    public void rescan() {
        adoptEngineProjects();
        save();
        changed();
    }

    public void rename(String id, String name) {
        Project p = find(id);
        if (p == null) return;
        p.name = name;
        Engine.adopt(ctx, p);
        changed();
    }

    public void touch(String id) {
        Project p = find(id);
        if (p == null) return;
        p.opened = System.currentTimeMillis();
        com.ahmaeddev.studio.core.Project e = Engine.project(ctx, p);
        if (e != null) com.ahmaeddev.studio.core.ProjectStore.touch(e);
        changed();
    }

    public void setStatus(String id, String status) {
        Project p = find(id);
        if (p == null) return;
        p.status = status;
        changed();
    }

    /** Builds for real, in the background, and reports the engine's own verdict on the list. */
    public void startBuild(String id) {
        final Project p = find(id);
        if (p == null || Project.BUILDING.equals(p.status)) return;
        final com.ahmaeddev.studio.core.Project e = Engine.project(ctx, p);
        if (e == null) {
            p.status = Project.FAILED;
            changed();
            return;
        }
        // the build type is the project's own when it has one; the setting is only the default
        // the project's own build type; the app-wide setting only seeds a project that has none yet
        String bt = p.activeBuildType == null || p.activeBuildType.isEmpty()
                ? Prefs.defBuildType() : p.activeBuildType;
        if (p.activeBuildType == null || p.activeBuildType.isEmpty()) p.activeBuildType = bt;
        e.activeBuildType = bt;
        e.activeFlavor = p.activeFlavor == null ? "" : p.activeFlavor;
        com.ahmaeddev.studio.build.BuildEngine.Options opt = new com.ahmaeddev.studio.build.BuildEngine.Options();
        opt.variant = e.activeVariant();
        if ("release".equals(bt)) opt.signKeyId = com.ahmaeddev.studio.build.Keystores.activeId(ctx);
        p.status = Project.BUILDING;
        changed();
        final com.ahmaeddev.studio.BuildManager m = com.ahmaeddev.studio.BuildManager.get();
        final StatusListener l = new StatusListener(id);
        m.attach(l);
        if (!m.start(ctx, e, opt)) m.detach(l);
    }

    /** Keeps the on-screen status honest while a real build runs. */
    private final class StatusListener implements com.ahmaeddev.studio.BuildManager.Listener {
        private final String id;

        StatusListener(String id) {
            this.id = id;
        }

        @Override
        public void onStage(String phase, String step, int percent) {
        }

        @Override
        public void onLog(String line) {
        }

        @Override
        public void onFinished(com.ahmaeddev.studio.build.BuildEngine.Result result) {
            com.ahmaeddev.studio.BuildManager.get().detach(this);
            Project p = find(id);
            if (p == null) return;
            p.status = result.success ? Project.READY : Project.FAILED;
            changed();
        }
    }

    // ---- storage -------------------------------------------------------------------------

    private void load() {
        String raw = prefs.getString(KEY, null);
        if (raw != null) {
            try {
                JSONArray a = new JSONArray(raw);
                for (int i = 0; i < a.length(); i++) items.add(Project.fromJson(a.getJSONObject(i)));
            } catch (Exception e) {
                items.clear();
            }
        }
        adoptEngineProjects();
    }

    /** Studio projects that are already on disk but that this list has never seen. */
    private void adoptEngineProjects() {
        try {
            for (com.ahmaeddev.studio.core.Project e : com.ahmaeddev.studio.core.ProjectStore.list()) {
                if (!e.root.isDirectory()) continue;
                if (findByPath(e.root.getAbsolutePath()) != null) continue;
                Project p = new Project();
                p.id = e.root.getName();
                if (find(p.id) != null) continue;
                p.name = e.name;
                p.pkg = e.packageName;
                p.language = "Kotlin";
                p.branch = "main";
                p.status = Project.READY;
                p.opened = System.currentTimeMillis();
                p.tile = Math.abs(p.name.hashCode()) % Ui.TILE.length;
                p.glyph = "android";
                p.templateId = "empty";
                p.minSdk = e.minSdk;
                p.targetSdk = e.targetSdk;
                p.compileSdk = e.targetSdk;
                p.versionName = e.versionName;
                p.versionCode = e.versionCode;
                p.location = e.root.getAbsolutePath();
                items.add(p);
            }
        } catch (Throwable t) {
            LogStore.e("Projects", "could not scan the project folders", t);
        }
        save();
    }

    private void save() {
        try {
            JSONArray a = new JSONArray();
            for (Project p : items) a.put(p.toJson());
            prefs.edit().putString(KEY, a.toString()).apply();
        } catch (Exception ignored) {
        }
    }
}
