package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.ahmaeddev.studio.BuildManager;
import com.ahmaeddev.studio.build.BuildEngine;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.ProjectStore;
import com.ahmaeddev.studio.core.Templates;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The home screen's project list.
 *
 * <p>The engine already owns the projects: {@link ProjectStore} lists the folders under
 * AhmaedDevStudio and {@link com.ahmaeddev.studio.core.Project} reads each one's config. This class
 * is the thin UI view of that store — it wraps every engine project in a {@link Project} row (id,
 * tile colour, build state) and sends the row actions (create, rename, remove, touch) back to the
 * engine, so there is exactly one list of projects and one source of truth for it.
 */
public final class ProjectRepo {
    private static ProjectRepo instance;

    public static void init(Context c) {
        if (instance == null) instance = new ProjectRepo(c.getApplicationContext());
    }

    public static ProjectRepo get() {
        return instance;
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Row id -> the engine project it stands for. Rebuilt on every {@link #all()}. */
    private final Map<String, Project> rows = new HashMap<>();
    /** Build states the screen asked for that the engine does not report itself. */
    private final Map<String, String> status = new HashMap<>();
    private Runnable listener;

    private ProjectRepo(Context c) {
        ctx = c;
    }

    public void setListener(Runnable r) {
        listener = r;
    }

    private void changed() {
        if (listener != null) listener.run();
    }

    // ---- reads ---------------------------------------------------------------------------

    /** A stable, file-name-safe handle for a project folder (also names its cached icon file). */
    static String idOf(File root) {
        return "p" + Integer.toHexString(root.getAbsolutePath().hashCode());
    }

    /** Every project the engine knows about, newest first. */
    public List<Project> all() {
        rows.clear();
        List<Project> out = new ArrayList<>();
        for (com.ahmaeddev.studio.core.Project core : ProjectStore.list()) out.add(wrap(core));
        return out;
    }

    public Project find(String id) {
        if (id == null) return null;
        Project p = rows.get(id);
        if (p != null) return p;
        all();
        return rows.get(id);
    }

    /** The engine project behind a row; null when the folder is gone. */
    public com.ahmaeddev.studio.core.Project coreOf(String id) {
        Project p = find(id);
        return p == null ? null : p.core;
    }

    public int buildingCount() {
        int n = 0;
        BuildManager m = BuildManager.get();
        for (Project p : rows.values()) {
            if (p.core != null && m.isRunningFor(p.core.root.getAbsolutePath())) n++;
        }
        return n;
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

    public static String newId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    // ---- writes (forwarded to the engine) -------------------------------------------------

    /** Creates the project on disk with the engine's template writer, then shows it. */
    public void add(Project p) {
        if (p == null) return;
        String name = p.name == null || p.name.trim().isEmpty() ? "Project" : p.name.trim();
        Templates.Options o = new Templates.Options();
        o.projectName = name;
        o.appName = name;
        o.packageName = p.pkg == null || p.pkg.trim().isEmpty() ? defaultPackage(name) : p.pkg.trim();
        o.versionName = p.versionName == null || p.versionName.isEmpty() ? "1.0" : p.versionName;
        o.versionCode = p.versionCode <= 0 ? 1 : p.versionCode;
        o.minSdk = p.minSdk <= 0 ? 21 : p.minSdk;
        o.targetSdk = p.targetSdk <= 0 ? 34 : p.targetSdk;
        o.template = templateIndex(p.templateId);
        o.language = "Kotlin".equals(p.language) ? 1 : 0;
        o.internet = false;
        try {
            com.ahmaeddev.studio.core.Project core = Templates.create(ctx, o);
            if (p.location != null && !p.location.trim().isEmpty()) relocate(core, new File(p.location.trim()));
            String id = idOf(core.root);
            if (p.hasIcon && p.id != null && !p.id.equals(id)) Icons.rename(ctx, p.id, id);
            p.id = id;
            p.core = core;
            p.pkg = core.packageName;
            p.location = core.root.getAbsolutePath();
            rows.put(id, p);
        } catch (Exception e) {
            status.put(p.id, Project.FAILED);
        }
        changed();
    }

    /** Moves a project out of the way, keeping the folder so the Undo action can put it back. */
    public void remove(String id) {
        Project p = find(id);
        if (p == null) return;
        com.ahmaeddev.studio.core.Project core = p.core;
        if (core != null && core.root.exists()) {
            File trash = new File(com.ahmaeddev.studio.core.Project.baseDir(), ".trash");
            trash.mkdirs();
            File dst = new File(trash, System.currentTimeMillis() + "_" + core.root.getName());
            try {
                FileUtil.move(core.root, dst);
                p.trashPath = dst.getAbsolutePath();
            } catch (Exception ignored) {
            }
        }
        Icons.delete(ctx, id);
        rows.remove(id);
        status.remove(id);
        changed();
    }

    /** Puts a removed project back where it came from (used by the Undo action). */
    public void restore(Project p) {
        if (p == null) return;
        if (p.trashPath != null) {
            File src = new File(p.trashPath);
            if (src.exists()) {
                try {
                    File dst = FileUtil.unique(new File(com.ahmaeddev.studio.core.Project.baseDir(), src.getName().replaceFirst("^\\d+_", "")));
                    FileUtil.move(src, dst);
                } catch (Exception ignored) {
                }
            }
            p.trashPath = null;
        }
        all();
        changed();
    }

    /** Renames the project (its config and its label); the folder keeps its path. */
    public void rename(String id, String name) {
        Project p = find(id);
        if (p == null || p.core == null || name == null || name.trim().isEmpty()) return;
        p.name = name.trim();
        p.core.appName = p.name;
        p.core.name = p.name;
        try {
            p.core.save();
        } catch (Exception ignored) {
        }
        changed();
    }

    public void touch(String id) {
        Project p = find(id);
        if (p == null || p.core == null) return;
        p.opened = System.currentTimeMillis();
        ProjectStore.touch(p.core);
        changed();
    }

    public void setStatus(String id, String s) {
        if (id == null) return;
        status.put(id, s);
        changed();
    }

    /** Starts a real build through the engine's BuildManager (it runs in the build service). */
    public void startBuild(String id) {
        Project p = find(id);
        if (p == null || p.core == null) return;
        BuildManager m = BuildManager.get();
        if (m.isRunning()) return;
        BuildEngine.Options o = new BuildEngine.Options();
        o.variant = p.core.activeVariant();
        if (m.start(ctx, p.core, o)) status.put(id, Project.BUILDING);
        changed();
    }

    // ---- mapping -------------------------------------------------------------------------

    private Project wrap(com.ahmaeddev.studio.core.Project core) {
        Project p = new Project();
        p.core = core;
        p.id = idOf(core.root);
        p.name = core.appName != null && !core.appName.trim().isEmpty() ? core.appName : core.name;
        p.pkg = core.packageName == null ? "" : core.packageName;
        p.language = hasKotlin(core) ? "Kotlin" : "Java";
        p.branch = new File(core.root, ".git").isDirectory() ? "main" : "";
        p.git = new File(core.root, ".git").isDirectory();
        p.status = BuildManager.get().isRunningFor(core.root.getAbsolutePath())
                ? Project.BUILDING
                : (status.containsKey(p.id) ? status.get(p.id) : Project.READY);
        p.opened = ProjectStore.lastTouched(core);
        p.tile = Math.abs(p.name.hashCode()) % Ui.TILE.length;
        p.glyph = "phone";
        p.hasIcon = Icons.exists(ctx, p.id);
        p.templateId = "empty";
        p.minSdk = core.minSdk;
        p.targetSdk = core.targetSdk;
        p.compileSdk = core.targetSdk;
        p.versionName = core.versionName;
        p.versionCode = core.versionCode;
        p.location = core.root.getAbsolutePath();
        p.kts = false;
        p.viewBinding = false;
        rows.put(p.id, p);
        return p;
    }

    private static boolean hasKotlin(com.ahmaeddev.studio.core.Project core) {
        List<File> roots = core.javaDirs.isEmpty() ? java.util.Collections.singletonList(core.root) : core.javaDirs;
        for (File dir : roots) {
            List<File> all = new ArrayList<>();
            FileUtil.walk(dir, all);
            for (File f : all) if (f.getName().endsWith(".kt")) return true;
        }
        return false;
    }

    private static String defaultPackage(String name) {
        String s = name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return "com.example." + (s.isEmpty() ? "app" : s);
    }

    /** The IDE's template ids mapped onto the engine's template set. */
    private static int templateIndex(String templateId) {
        if (templateId == null) return 0;
        if ("basic".equals(templateId)) return 3;   // AppCompat Activity
        if ("none".equals(templateId)) return 0;
        return 0;
    }

    private void relocate(com.ahmaeddev.studio.core.Project core, File target) {
        try {
            File parent = target.getParentFile();
            if (parent == null || !parent.isDirectory() || !parent.canWrite()) return;
            if (parent.getAbsolutePath().equals(com.ahmaeddev.studio.core.Project.baseDir().getAbsolutePath())) return;
            File dst = FileUtil.unique(target);
            FileUtil.move(core.root, dst);
            core.root = dst;
            core.name = dst.getName();
            core.save();
        } catch (Exception ignored) {
        }
    }
}
