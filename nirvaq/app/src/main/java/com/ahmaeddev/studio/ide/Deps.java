package com.ahmaeddev.studio.ide;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads and edits the dependency list of a project from its app/build.gradle(.kts). */
public final class Deps {
    private Deps() {}

    public static final class Dep {
        public final String config, coord;
        public final int line;

        Dep(String config, String coord, int line) {
            this.config = config;
            this.coord = coord;
            this.line = line;
        }
    }

    private static final Pattern DEP = Pattern.compile(
            "^\\s*(implementation|api|compileOnly|runtimeOnly|kapt|ksp)\\s*\\(?\\s*['\"]([^'\"\\s:]+:[^'\"\\s:]+:[^'\"\\s:]+)['\"]", Pattern.MULTILINE);

    /** The engine keeps dependencies in the project's ahmaeddev.json, not in a Gradle file. */
    public static String gradlePath(Context c, Project p) {
        return com.ahmaeddev.studio.core.Project.CONFIG_NAME;
    }

    public static List<Dep> read(Context c, Project p) {
        List<Dep> out = new ArrayList<>();
        com.ahmaeddev.studio.core.Project e = Engine.project(c, p);
        if (e != null) for (String coord : e.dependencies) out.add(new Dep("implementation", coord, 0));
        return out;
    }

    /**
     * Nothing is missing up front: the engine's Maven resolver downloads what a build needs while
     * the build runs, and reports real failures in the build log.
     */
    public static List<Dep> missing(Context c, Project p) {
        return new ArrayList<>();
    }

    public static boolean has(Context c, Project p, String coord) {
        String[] n = coord.split(":");
        for (Dep d : read(c, p)) if (d.coord.startsWith(n[0] + ":" + n[1] + ":")) return true;
        return false;
    }

    public static boolean add(Context c, Project p, String coord) {
        com.ahmaeddev.studio.core.Project e = Engine.project(c, p);
        if (e == null) return false;
        if (!e.dependencies.contains(coord)) e.dependencies.add(coord);
        try {
            e.save();
            return true;
        } catch (java.io.IOException x) {
            LogStore.e("Deps", "could not save dependencies", x);
            return false;
        }
    }

    public static boolean remove(Context c, Project p, String coord) {
        com.ahmaeddev.studio.core.Project e = Engine.project(c, p);
        if (e == null) return false;
        if (!e.dependencies.remove(coord)) return false;
        try {
            e.save();
            return true;
        } catch (java.io.IOException x) {
            LogStore.e("Deps", "could not save dependencies", x);
            return false;
        }
    }
}
