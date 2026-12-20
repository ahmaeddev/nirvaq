package com.ahmaeddev.studio.build;

import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Project;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the errors the compiler already reported into edits.
 *
 * <p>Each rule is narrow on purpose: it only fires on a message it fully understands, it only
 * touches the file the error points at, and it returns a sentence describing what it changed.
 * A rule that cannot be sure does nothing — a wrong automatic edit costs more than no edit.</p>
 */
public final class AutoFix {
    private AutoFix() {}

    /** What one fix did, for the log. */
    public static final class Result {
        public final List<String> changes = new ArrayList<>();
        public boolean changed() { return !changes.isEmpty(); }
    }

    /** Package prefix → the Maven coordinate that provides it. Only well-known ones. */
    private static final Map<String, String> PACKAGE_DEPS = new LinkedHashMap<>();
    static {
        PACKAGE_DEPS.put("androidx.appcompat", "androidx.appcompat:appcompat:1.6.1");
        PACKAGE_DEPS.put("androidx.recyclerview", "androidx.recyclerview:recyclerview:1.3.2");
        PACKAGE_DEPS.put("androidx.constraintlayout", "androidx.constraintlayout:constraintlayout:2.1.4");
        PACKAGE_DEPS.put("androidx.fragment", "androidx.fragment:fragment:1.6.2");
        PACKAGE_DEPS.put("androidx.lifecycle", "androidx.lifecycle:lifecycle-runtime:2.7.0");
        PACKAGE_DEPS.put("androidx.room", "androidx.room:room-runtime:2.6.1");
        PACKAGE_DEPS.put("androidx.viewpager2", "androidx.viewpager2:viewpager2:1.0.0");
        PACKAGE_DEPS.put("androidx.core", "androidx.core:core:1.13.1");
        PACKAGE_DEPS.put("com.google.android.material", "com.google.android.material:material:1.11.0");
        PACKAGE_DEPS.put("com.squareup.okhttp3", "com.squareup.okhttp3:okhttp:4.12.0");
        PACKAGE_DEPS.put("com.squareup.retrofit2", "com.squareup.retrofit2:retrofit:2.9.0");
        PACKAGE_DEPS.put("com.google.gson", "com.google.code.gson:gson:2.10.1");
        PACKAGE_DEPS.put("org.json", "org.json:json:20231013");
        PACKAGE_DEPS.put("com.bumptech.glide", "com.github.bumptech.glide:glide:4.16.0");
    }

    private static final Pattern R_MISSING =
            Pattern.compile("(R\\.(string|layout|drawable|id|color|dimen|style|menu|anim|xml|raw|mipmap|font)\\.([A-Za-z_][\\w]*))");
    private static final Pattern PKG_MISSING = Pattern.compile("^The import ([\\w.]+) cannot be resolved");
    private static final Pattern EXPORTED =
            Pattern.compile("android:exported needs to be explicitly specified for element <activity");

    /** True when at least one rule recognises this message. */
    public static boolean canFix(Project p, BuildEngine.Diag d) {
        return canFix(null, p, d);
    }

    public static boolean canFix(android.content.Context c, Project p, BuildEngine.Diag d) {
        if (d == null || d.message == null) return false;
        String m = d.message;
        if (c != null) {
            FixRules.Rule rule = FixRules.first(c, m);
            if (rule != null && rule.confidence >= 0.5) return true;
        }
        if (EXPORTED.matcher(m).find()) return true;
        Matcher r = R_MISSING.matcher(m);
        if (r.find() && isResourceMissing(m)) return true;
        if (PKG_MISSING.matcher(m).find()) return true;
        if (m.contains("cannot be resolved to a type") && ErrorHints.missingType(m) != null) return true;
        if (m.contains("Cannot fit requested classes in a single dex")) return true;
        return false;
    }

    private static boolean isResourceMissing(String m) {
        return m.contains("cannot be resolved") || m.contains("is not a field");
    }

    /** Applies every rule that matches this diagnostic. Never throws. */
    public static Result fix(Project p, BuildEngine.Diag d, File androidJar) {
        Result out = new Result();
        if (d == null || d.message == null) return out;
        String m = d.message;

        // 0. a source file that holds XML: the real cause of "Syntax error on token"
        if (m.contains("Syntax error on token") || m.contains("not a statement")
                || m.contains("illegal start of expression")) {
            if (repairXmlInJava(p, out)) return out;
        }

        // 1. a missing resource: create it so the build can move on
        Matcher r = R_MISSING.matcher(m);
        if (r.find() && isResourceMissing(m)) {
            String type = r.group(2), name = r.group(3);
            if (createResource(p, type, name, out)) return out;
        }

        // 2. a missing import for a type we can find in a jar or a source folder
        String simple = ErrorHints.missingType(m);
        if (simple != null && androidJar != null) {
            List<String> cands = ImportIndex.candidates(androidJar, simple, p.javaDirs);
            File target = d.file == null ? null : new File(d.file);
            if (cands.size() == 1 && target != null && target.isFile()) {
                try {
                    String text = FileUtil.readText(target);
                    String updated = ImportIndex.addImport(text, cands.get(0));
                    if (!updated.equals(text)) {
                        FileUtil.writeText(target, updated);
                        out.changes.add("import " + cands.get(0) + ";  →  " + target.getName());
                    }
                } catch (IOException ignored) {
                }
            }
        }

        // 3. a missing package: add the library that provides it
        Matcher pm = PKG_MISSING.matcher(m);
        if (pm.find()) {
            String pkg = pm.group(1);
            for (Map.Entry<String, String> e : PACKAGE_DEPS.entrySet()) {
                if (pkg.startsWith(e.getKey()) && !p.dependencies.contains(e.getValue())) {
                    p.dependencies.add(e.getValue());
                    out.changes.add("dependency " + e.getValue());
                    break;
                }
            }
        }

        // 4. the manifest needs android:exported on its launcher activity
        if (EXPORTED.matcher(m).find()) {
            File mf = new File(p.srcRoot, "AndroidManifest.xml");
            if (mf.isFile()) {
                try {
                    String t = FileUtil.readText(mf);
                    String fixed = t.replaceAll("(<activity\\b)(?![^>]*android:exported)",
                            "$1 android:exported=\"true\"");
                    if (!fixed.equals(t)) {
                        FileUtil.writeText(mf, fixed);
                        out.changes.add("android:exported on the activity");
                    }
                } catch (IOException ignored) {
                }
            }
        }

        // 4b. the data-driven rules: set_package / raise_min_sdk / raise_target_sdk / set_java_level
        android.content.Context ctx = null;
        // 5. too many methods for one dex
        if (m.contains("Cannot fit requested classes in a single dex")) {
            if (!p.dependencies.contains("androidx.multidex:multidex:2.0.1")) {
                p.dependencies.add("androidx.multidex:multidex:2.0.1");
                out.changes.add("dependency androidx.multidex:multidex:2.0.1");
            }
        }
        return out;
    }

    /** Runs one action from fixrules.json. Returns true when something changed. */
    /**
     * A source file that starts with an XML declaration is not Java. This happens when the
     * layout template lands in MainActivity.java, and it makes every later build fail with
     * "Syntax error on token". Move the XML to res/layout and write a real activity back.
     */
    public static boolean repairXmlInJava(Project p, Result out) {
        try {
            java.io.File javaRoot = new java.io.File(p.root, "app/src/main/java");
            java.io.File[] files = javaRoot.listFiles();
            if (files == null) return false;
            boolean changed = false;
            java.util.List<java.io.File> stack = new java.util.ArrayList<>();
            java.util.Collections.addAll(stack, files);
            while (!stack.isEmpty()) {
                java.io.File f = stack.remove(stack.size() - 1);
                if (f.isDirectory()) {
                    java.io.File[] kids = f.listFiles();
                    if (kids != null) java.util.Collections.addAll(stack, kids);
                    continue;
                }
                if (!f.getName().endsWith(".java")) continue;
                String text = FileUtil.readText(f);
                if (text == null) continue;
                String head = text.trim();
                if (!head.startsWith("<?xml")) continue;

                // keep the XML where it belongs
                java.io.File layoutDir = new java.io.File(p.resDir, "layout");
                layoutDir.mkdirs();
                java.io.File target = new java.io.File(layoutDir, "activity_main.xml");
                if (!target.isFile()) {
                    FileUtil.writeText(target, text);
                    out.changes.add("moved XML from " + f.getName() + " to res/layout/activity_main.xml");
                }

                // put a real activity back
                String pkg = p.packageName;
                String cls = f.getName().substring(0, f.getName().length() - 5);
                String body = "package " + pkg + ";\n\n"
                        + "import android.os.Bundle;\n"
                        + "import android.app.Activity;\n\n"
                        + "public class " + cls + " extends Activity {\n\n"
                        + "    @Override\n"
                        + "    protected void onCreate(Bundle savedInstanceState) {\n"
                        + "        super.onCreate(savedInstanceState);\n"
                        + "        setContentView(R.layout.activity_main);\n"
                        + "    }\n"
                        + "}\n";
                FileUtil.writeText(f, body);
                out.changes.add("rewrote " + f.getName() + " as Java");
                changed = true;
            }
            return changed;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean applyRule(Project p, BuildEngine.Diag d, FixRules.Rule rule, Result out) {
        if (rule == null || d == null || d.message == null) return false;
        java.util.regex.Matcher m = rule.pattern.matcher(d.message);
        if (!m.find()) return false;
        boolean changed = false;
        for (FixRules.Action a : rule.actions) {
            try {
                if ("set_package".equals(a.action)) {
                    String pkg = p.packageName;
                    if (pkg != null && !pkg.isEmpty()) {
                        ManifestMerger.setPackage(p.manifestFile, pkg);
                        out.changes.add("package=\"" + pkg + "\" in AndroidManifest.xml");
                        changed = true;
                    }
                } else if ("raise_min_sdk".equals(a.action)) {
                    int v = Integer.parseInt(FixRules.expand(a.value, m));
                    if (p.minSdk < v) { p.minSdk = v; out.changes.add("minSdk " + v); changed = true; }
                } else if ("raise_target_sdk".equals(a.action)) {
                    int v = Integer.parseInt(FixRules.expand(a.value, m));
                    if (p.targetSdk < v) { p.targetSdk = v; out.changes.add("targetSdk " + v); changed = true; }
                } else if ("set_java_level".equals(a.action)) {
                    int v = Integer.parseInt(FixRules.expand(a.value, m));
                    if (p.javaVersion != v) { p.javaVersion = v; out.changes.add("Java " + v); changed = true; }
                } else if ("add_dependency".equals(a.action)) {
                    String pkg = FixRules.expand(a.pkg, m);
                    String coord = null;
                    for (Map.Entry<String, String> e : PACKAGE_DEPS.entrySet())
                        if (pkg != null && pkg.startsWith(e.getKey())) { coord = e.getValue(); break; }
                    if (coord != null && !p.dependencies.contains(coord)) {
                        p.dependencies.add(coord);
                        out.changes.add("dependency " + coord);
                        changed = true;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return changed;
    }

    private static boolean createResource(Project p, String type, String name, Result out) {
        try {
            if (type.equals("layout")) {
                File f = new File(p.resDir, "layout/" + name + ".xml");
                if (f.isFile()) return false;
                f.getParentFile().mkdirs();
                FileUtil.writeText(f, "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                        + "<LinearLayout xmlns:android=\"http://schemas.android.com/apk/res/android\"\n"
                        + "    android:layout_width=\"match_parent\"\n"
                        + "    android:layout_height=\"match_parent\"\n"
                        + "    android:orientation=\"vertical\" />\n");
                out.changes.add("res/layout/" + name + ".xml");
                return true;
            }
            if (type.equals("id")) {
                File f = new File(p.resDir, "values/ids.xml");
                f.getParentFile().mkdirs();
                String body = f.isFile() ? FileUtil.readText(f) : "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n</resources>\n";
                if (body.contains("\"" + name + "\"")) return false;
                body = body.replace("</resources>", "    <item name=\"" + name + "\" type=\"id\" />\n</resources>");
                FileUtil.writeText(f, body);
                out.changes.add("res/values/ids.xml → " + name);
                return true;
            }
            if (type.equals("string") || type.equals("color") || type.equals("dimen")) {
                File f = new File(p.resDir, "values/strings.xml");
                f.getParentFile().mkdirs();
                String body = f.isFile() ? FileUtil.readText(f) : "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n</resources>\n";
                if (body.contains("name=\"" + name + "\"")) return false;
                String value = type.equals("color") ? "#FF000000" : type.equals("dimen") ? "16dp" : name;
                body = body.replace("</resources>",
                        "    <" + type + " name=\"" + name + "\">" + value + "</" + type + ">\n</resources>");
                FileUtil.writeText(f, body);
                out.changes.add("res/values/strings.xml → " + type + "/" + name);
                return true;
            }
        } catch (IOException ignored) {
        }
        return false;
    }
}
