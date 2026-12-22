package com.ahmaeddev.studio.ide;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

/** User settings. Every getter has a default so the app works before anything is saved. */
public final class Prefs {
    private Prefs() {}

    private static SharedPreferences sp;

    public static void init(Context c) {
        sp = c.getApplicationContext().getSharedPreferences("nirvaq_settings", Context.MODE_PRIVATE);
    }

    // ---- generic -------------------------------------------------------------------------
    public static boolean getB(String k, boolean d) { return sp.getBoolean(k, d); }
    public static void b(String k, boolean v) { sp.edit().putBoolean(k, v).apply(); }
    public static int getI(String k, int d) { return sp.getInt(k, d); }
    public static void i(String k, int v) { sp.edit().putInt(k, v).apply(); }
    public static String getS(String k, String d) { return sp.getString(k, d); }
    public static void s(String k, String v) { sp.edit().putString(k, v).apply(); }
    public static void clear() { sp.edit().clear().apply(); }

    // ---- appearance ----------------------------------------------------------------------
    /** "dark" (default), "light" or "system". */
    public static String theme() { return getS("theme", "dark"); }

    public static int nightMode() {
        switch (theme()) {
            case "light": return AppCompatDelegate.MODE_NIGHT_NO;
            case "system": return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
            default: return AppCompatDelegate.MODE_NIGHT_YES;
        }
    }

    public static boolean compact() { return getB("compact", false); }
    public static boolean showPackage() { return getB("show_pkg", true); }
    public static boolean groupByDate() { return getB("group_date", true); }
    public static boolean sortByName() { return "name".equals(getS("sort", "recent")); }
    public static boolean reduceMotion() { return getB("reduce_motion", false); }

    // ---- editor --------------------------------------------------------------------------
    public static int editorFont() { return getI("ed_font", 13); }
    public static int tabWidth() { return getI("ed_tab", 4); }
    public static boolean lineNumbers() { return getB("ed_lines", true); }
    public static boolean highlight() { return getB("ed_hl", true); }
    public static boolean autoIndent() { return getB("ed_indent", true); }
    public static boolean keepAwake() { return getB("ed_awake", true); }
    public static String editorThemeId() { return getS("ed_theme", "auto"); }
    /** 0 = tight, 1 = normal, 2 = relaxed. */
    public static int lineHeightIdx() { return getI("ed_lineh", 1); }
    public static float lineHeightMult() { return new float[]{1.1f, 1.25f, 1.45f}[Math.max(0, Math.min(2, lineHeightIdx()))]; }
    public static boolean highlightLine() { return getB("ed_curline", true); }
    public static boolean matchBrackets() { return getB("ed_brackets", true); }
    public static boolean autoClose() { return getB("ed_autoclose", true); }
    public static boolean autoSave() { return getB("ed_autosave", true); }
    public static boolean trimWhitespace() { return getB("ed_trim", false); }
    public static boolean showKeys() { return getB("ed_keys", true); }
    public static boolean showStatus() { return getB("ed_status", true); }
    public static boolean haptics() { return getB("haptics", true); }
    public static int terminalFont() { return getI("term_font", 14); }

    // ---- new project defaults ------------------------------------------------------------
    public static String pkgPrefix() { return getS("def_prefix", "com.example"); }
    public static String location() { return getS("def_loc", "/storage/emulated/0/NirvaqProjects"); }
    public static boolean defKotlin() { return "kotlin".equals(getS("def_lang", "kotlin")); }
    public static int defMinIdx() { return getI("def_min", 2); }
    public static int defTargetIdx() { return getI("def_target", 11); }
    public static boolean defKts() { return getB("def_kts", true); }
    public static boolean defGit() { return getB("def_git", true); }
    public static boolean defViewBinding() { return getB("def_vb", true); }

    // ---- git / build ---------------------------------------------------------------------
    public static String gitName() { return getS("git_name", ""); }
    public static String gitEmail() { return getS("git_email", ""); }

    /** The name a commit records: the user's own, or the account this app is signed in as. */
    public static String commitName() {
        String n = gitName();
        return n == null || n.isEmpty() ? "ahmaeddev" : n;
    }

    /** The address a commit records: the user's own, or GitHub's no-reply address for them. */
    public static String commitEmail() {
        String e = gitEmail();
        return e == null || e.isEmpty() ? "ahmaeddev@users.noreply.github.com" : e;
    }
    /**
     * The build type a brand new project starts with: a project default, not a switch that changes
     * what an existing project assembles. The active build type belongs to the project itself
     * ({@code core.Project#activeBuildType}, {@code activeFlavor}), so two projects can build
     * different variants, each with its own outputs and its own log.
     */
    public static String defBuildType() { return "release".equals(getS("def_build_type", "debug")) ? "release" : "debug"; }
    public static void setDefBuildType(String v) { s("def_build_type", "release".equals(v) ? "release" : "debug"); }
    public static boolean parallel() { return getB("parallel", true); }
    public static boolean offline() { return getB("offline", false); }
    public static String jvmArgs() { return getS("jvm", "-Xmx2g"); }

    // ---- general -------------------------------------------------------------------------
    public static boolean autoDownload() { return getB("auto_dl", true); }
    /** "apk" or "aab". */
    public static String packageFormat() { return getS("format", "apk"); }
    public static boolean confirmRemove() { return getB("confirm_remove", true); }
}
