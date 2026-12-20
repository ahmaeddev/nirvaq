package com.ahmaeddev.studio.plugins;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import com.ahmaeddev.studio.core.Prefs;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Add-ons as separate apps, the way CodeAssist does it: a plugin is an ordinary APK that declares a
 * marker activity with the action below and carries its manifest in a meta-data string. The IDE
 * finds it through the package manager, reads the manifest (not the code), and the user decides
 * whether it is on.
 *
 * <p>This build reads and shows everything about a plugin — name, developer, version, capabilities,
 * package, signing-independent details — and remembers the enable/disable choice. Executing code
 * from another APK needs a stable plugin SPI shipped as a library; that is the next step, and until
 * it exists a plugin's contributions are declarative only. Saying so is better than pretending.</p>
 */
public final class Plugins {
    private Plugins() {}

    public static final String ACTION = "com.ahmaeddev.studio.action.PLUGIN";
    public static final String META = "com.ahmaeddev.studio.plugin.manifest";
    private static final String PREF = "plugin_enabled_";

    /** A project template a plugin contributes: a name, a sentence and the files to write. */
    public static final class Template {
        public String plugin, id, name, desc;
        public java.util.Map<String, String> files = new java.util.LinkedHashMap<>();
    }

    /** A code snippet a plugin contributes. */
    public static final class Snippet {
        public String plugin, name, code;
    }

    public static final class Info {
        public String pkg, label, version, developer, description, capabilities, minHost;
        public int sizeKb;
        public boolean enabled;
        public List<Template> templates = new ArrayList<>();
        public List<Snippet> snippets = new ArrayList<>();
        public List<String> libraries = new ArrayList<>();
    }

    public static List<Info> installed(Context c) {
        List<Info> out = new ArrayList<>();
        PackageManager pm = c.getPackageManager();
        Intent probe = new Intent(ACTION);
        List<ResolveInfo> hits = pm.queryIntentActivities(probe, 0);
        for (ResolveInfo ri : hits) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(c.getPackageName())) continue;
            Info i = new Info();
            i.pkg = pkg;
            try {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_META_DATA);
                ApplicationInfo ai = pi.applicationInfo;
                i.label = String.valueOf(pm.getApplicationLabel(ai));
                i.version = pi.versionName == null ? String.valueOf(pi.versionCode) : pi.versionName;
                i.sizeKb = (int) (new java.io.File(ai.sourceDir).length() / 1024);
                String json = ai.metaData == null ? null : ai.metaData.getString(META);
                if (json != null) {
                    JSONObject j = new JSONObject(json);
                    i.developer = j.optString("developer", "");
                    i.description = j.optString("description", "");
                    i.capabilities = j.optString("capabilities", "");
                    i.minHost = j.optString("minHost", "");
                    if (!j.optString("name", "").isEmpty()) i.label = j.optString("name");
                    readContributions(i, j.optJSONObject("contributions"));
                }
            } catch (Exception ignored) {
            }
            i.enabled = Prefs.bool(c, PREF + pkg, false);
            out.add(i);
        }
        return out;
    }

    private static void readContributions(Info i, JSONObject c) {
        if (c == null) return;
        org.json.JSONArray ts = c.optJSONArray("templates");
        if (ts != null) for (int k = 0; k < ts.length(); k++) {
            JSONObject t = ts.optJSONObject(k);
            if (t == null) continue;
            Template tp = new Template();
            tp.plugin = i.label;
            tp.id = t.optString("id", "tpl" + k);
            tp.name = t.optString("name", tp.id);
            tp.desc = t.optString("desc", "");
            JSONObject files = t.optJSONObject("files");
            if (files != null) for (java.util.Iterator<String> it = files.keys(); it.hasNext(); ) {
                String path = it.next();
                tp.files.put(path, files.optString(path, ""));
            }
            i.templates.add(tp);
        }
        org.json.JSONArray ss = c.optJSONArray("snippets");
        if (ss != null) for (int k = 0; k < ss.length(); k++) {
            JSONObject t = ss.optJSONObject(k);
            if (t == null) continue;
            Snippet sn = new Snippet();
            sn.plugin = i.label;
            sn.name = t.optString("name", "snippet");
            sn.code = t.optString("code", "");
            i.snippets.add(sn);
        }
        org.json.JSONArray ls = c.optJSONArray("libraries");
        if (ls != null) for (int k = 0; k < ls.length(); k++) {
            String coord = ls.optString(k, "");
            if (!coord.isEmpty()) i.libraries.add(coord);
        }
    }

    /** Templates from every enabled plugin, in install order. */
    public static List<Template> templates(Context c) {
        List<Template> out = new ArrayList<>();
        for (Info i : installed(c)) if (i.enabled) out.addAll(i.templates);
        return out;
    }

    public static List<Snippet> snippets(Context c) {
        List<Snippet> out = new ArrayList<>();
        for (Info i : installed(c)) if (i.enabled) out.addAll(i.snippets);
        return out;
    }

    public static List<String> libraries(Context c) {
        List<String> out = new ArrayList<>();
        for (Info i : installed(c)) if (i.enabled) out.addAll(i.libraries);
        return out;
    }

    /**
     * Writes a plugin template into a freshly created project. {@code ${package}} and
     * {@code ${appName}} in a path or in the content are replaced; files under a package folder
     * are placed in the project's own package directory.
     */
    public static void applyTemplate(com.ahmaeddev.studio.core.Project p, Template t, String packageName) {
        for (java.util.Map.Entry<String, String> e : t.files.entrySet()) {
            String path = e.getKey().replace("${package}", packageName.replace('.', '/'));
            String body = e.getValue().replace("${package}", packageName)
                    .replace("${appName}", p.appName == null ? p.name : p.appName);
            File f = new File(p.root, "app/src/main/" + path);
            try {
                File parent = f.getParentFile();
                if (parent != null) parent.mkdirs();
                com.ahmaeddev.studio.core.FileUtil.writeText(f, body);
            } catch (Exception ignored) {
            }
        }
    }

    public static void setEnabled(Context c, String pkg, boolean on) {
        Prefs.put(c, PREF + pkg, on);
    }

    public static boolean isEnabled(Context c, String pkg) {
        return Prefs.bool(c, PREF + pkg, false);
    }

    /** The exact manifest a plugin app has to declare, shown to developers in the app. */
    public static String contract() {
        return "<activity android:name=\".PluginActivity\" android:exported=\"true\">\n"
                + "    <intent-filter>\n"
                + "        <action android:name=\"" + ACTION + "\" />\n"
                + "        <category android:name=\"android.intent.category.DEFAULT\" />\n"
                + "    </intent-filter>\n"
                + "    <meta-data android:name=\"" + META + "\"\n"
                + "               android:value='{\"name\":\"My plugin\",\"developer\":\"Your name\",\n"
                + "                 \"description\":\"What it adds\",\"capabilities\":\"templates,snippets\",\n"
                + "                 \"minHost\":\"1.0\"}' />\n"
                + "</activity>";
    }
}
