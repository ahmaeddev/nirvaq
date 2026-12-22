package com.ahmaeddev.studio.ide;

import android.content.Context;

import java.io.File;

/**
 * The single place where this UI touches the Studio engine.
 *
 * <p>The UI keeps its own idea of a project (an id, a name, an icon, when it was opened) so the
 * home screen stays exactly the way it looks; everything that has to be real — the folder, the
 * sources, the build and the produced APK — goes through the engine classes in
 * {@code com.ahmaeddev.studio}.</p>
 */
public final class Engine {
    private Engine() {}

    /** The engine project behind a UI project, or null when the folder is gone. */
    public static com.ahmaeddev.studio.core.Project project(Context c, Project p) {
        File root = root(c, p);
        if (root == null || !root.isDirectory()) return null;
        try {
            return com.ahmaeddev.studio.core.Project.load(root);
        } catch (Throwable t) {
            LogStore.e("Engine", "cannot load project at " + root, t);
            return null;
        }
    }

    /** Where a UI project really lives: the folder it recorded, else the engine's base folder. */
    public static File root(Context c, Project p) {
        if (p != null && p.location != null && !p.location.isEmpty()) {
            File f = new File(p.location);
            if (f.isDirectory()) return f;
        }
        File base = p != null && p.id != null ? new File(com.ahmaeddev.studio.core.Project.baseDir(), p.id)
                : com.ahmaeddev.studio.core.Project.baseDir();
        return base;
    }

    /** True when a folder holds nothing yet. */
    public static boolean isEmpty(File dir) {
        File[] kids = dir == null ? null : dir.listFiles();
        return kids == null || kids.length == 0;
    }

    /**
     * Creates a real project on disk with the engine's own scaffolding and, when the UI picked a
     * folder outside the engine's base folder, moves it there so the path the user typed is the
     * path that exists.
     */
    public static File scaffold(Context c, Project p) throws Exception {
        com.ahmaeddev.studio.core.Templates.Options o = new com.ahmaeddev.studio.core.Templates.Options();
        o.projectName = p.name;
        o.appName = p.name;
        o.packageName = p.pkg;
        o.versionName = p.versionName;
        o.versionCode = p.versionCode;
        o.minSdk = p.minSdk;
        o.targetSdk = p.targetSdk;
        o.language = "Kotlin".equals(p.language) ? 1 : 0;
        o.internet = true;
        com.ahmaeddev.studio.core.Project created = com.ahmaeddev.studio.core.Templates.create(c, o);

        File target = p.location != null && !p.location.isEmpty() ? new File(p.location) : created.root;
        if (!created.root.getAbsolutePath().equals(target.getAbsolutePath())) {
            File parent = target.getParentFile();
            if (parent != null) parent.mkdirs();
            if (target.exists()) com.ahmaeddev.studio.core.FileUtil.deleteRecursive(target);
            com.ahmaeddev.studio.core.FileUtil.move(created.root, target);
        }
        adopt(c, p, target);
        p.location = target.getAbsolutePath();
        return target;
    }

    /** Makes an existing folder (a clone, an import) a real project the engine can build. */
    public static void adopt(Context c, Project p) {
        adopt(c, p, root(c, p));
    }

    public static void adopt(Context c, Project p, File target) {
        try {
            com.ahmaeddev.studio.core.Project e = com.ahmaeddev.studio.core.Project.load(target);
            e.name = p.name;
            e.appName = p.name;
            if (p.pkg != null && !p.pkg.isEmpty()) e.packageName = p.pkg;
            e.minSdk = p.minSdk;
            e.targetSdk = p.targetSdk;
            e.versionName = p.versionName;
            e.versionCode = p.versionCode;
            e.detectLayout();
            e.save();
        } catch (Throwable t) {
            LogStore.e("Engine", "cannot adopt " + target, t);
        }
    }

    /** A folder with real sources, or a scaffold written now (creates the project if needed). */
    public static void ensureScaffold(Context c, Project p) {
        File root = root(c, p);
        if (root.isDirectory() && !isEmpty(root)) {
            adopt(c, p, root);
            return;
        }
        try {
            scaffold(c, p);
        } catch (Throwable t) {
            LogStore.e("Engine", "cannot create " + (p == null ? "project" : p.name), t);
        }
    }
}
