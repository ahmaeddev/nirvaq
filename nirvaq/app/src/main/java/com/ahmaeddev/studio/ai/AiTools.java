package com.ahmaeddev.studio.ai;

import android.content.Context;

import com.ahmaeddev.studio.BuildManager;
import com.ahmaeddev.studio.build.BuildEngine;
import com.ahmaeddev.studio.build.Keystores;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.ide.LogStore;
import com.ahmaeddev.studio.ide.Engine;
import com.ahmaeddev.studio.ide.ProjectFiles;
import com.ahmaeddev.studio.ide.ProjectRepo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * What the assistant is allowed to do to a real project: read its files, change them, search them,
 * build it and report what the build said. Every call works on the open project through the same
 * classes the screens use, and anything it destroys is moved aside instead of deleted.
 */
public final class AiTools {
    private AiTools() {}

    /** Progress lines for the chat, so a long tool call is visible while it runs. */
    public interface Sink {
        void say(String text);
    }

    private static final int MAX_FILES = 400;
    private static final int MAX_LINES = 200;
    private static final String[] TEXT_EXT = {"java", "kt", "kts", "xml", "gradle", "json", "properties", "txt",
            "md", "pro", "cfg", "html", "css", "js", "toml", "yml", "yaml"};

    /** The catalogue offered to the model, in the shape the chat protocol expects. */
    public static String schema(Context c) {
        JSONArray tools = new JSONArray();
        tools.put(fn("project_info", "Describe the open project: package, versions, SDK range, build types,"
                + " flavours, modules and dependencies.", obj()));
        tools.put(fn("list_files", "List the project's files, relative to its root.",
                params("path", prop("string", "Folder to list; empty for the project root."),
                        "depth", propInt("How many folder levels to walk, 1 to 6."))));
        tools.put(fn("read_file", "Read a project text file.",
                req(params("path", prop("string", "File path relative to the project root."),
                        "start_line", propInt("First line, 1-based."),
                        "end_line", propInt("Last line, inclusive.")), "path")));
        tools.put(fn("write_file", "Replace a project file with new text. The previous file is kept aside first.",
                req(params("path", prop("string", "File path relative to the project root."),
                        "content", prop("string", "The complete new file contents.")), "path", "content")));
        tools.put(fn("search_code", "Search the project's sources for a word or phrase.",
                req(params("query", prop("string", "Text to look for."),
                        "ext", prop("string", "Only files with this extension, e.g. java.")), "query")));
        tools.put(fn("delete_file", "Remove a project file or folder; it is moved into the project's ai-trash folder"
                + " instead of being destroyed.",
                req(params("path", prop("string", "Path relative to the project root.")), "path")));
        tools.put(fn("build_project", "Build the open project for real and report what the build said.",
                params("variant", prop("string", "\"debug\" (the default) or \"release\"."))));
        tools.put(fn("add_dependency", "Add a Maven dependency to the project.",
                req(params("coord", prop("string", "Coordinates, e.g. com.google.code.gson:gson:2.11.0.")), "coord")));
        tools.put(fn("remove_dependency", "Remove a Maven dependency from the project.",
                req(params("coord", prop("string", "Coordinates to remove.")), "coord")));
        tools.put(fn("read_logs", "Read the IDE's own recent log, including the last build's lines.", obj()));
        tools.put(fn("find_definition", "Find where a symbol is declared in the project.",
                req(params("symbol", prop("string", "Class, method or field name.")), "symbol")));
        tools.put(fn("find_usages", "Find where a symbol is used in the project's Java sources.",
                req(params("symbol", prop("string", "Class, method or field name.")), "symbol")));
        return tools.toString();
    }

    private static JSONObject obj() { return new JSONObject(); }

    private static JSONObject put(JSONObject o, String key, Object value) {
        try {
            o.put(key, value);
        } catch (Throwable ignored) {
            // a schema entry that cannot be encoded is simply left out
        }
        return o;
    }

    private static JSONObject params(Object... pairs) {
        JSONObject o = new JSONObject();
        for (int i = 0; i + 1 < pairs.length; i += 2) put(o, String.valueOf(pairs[i]), pairs[i + 1]);
        return o;
    }

    private static JSONObject req(JSONObject o, String... names) {
        JSONArray a = new JSONArray();
        for (String n : names) a.put(n);
        return put(o, "required", a);
    }

    private static JSONObject prop(String type, String desc) {
        JSONObject o = new JSONObject();
        put(o, "type", type);
        put(o, "description", desc);
        return o;
    }

    private static JSONObject propInt(String desc) { return prop("integer", desc); }

    private static JSONObject fn(String name, String desc, JSONObject props) {
        JSONObject o = new JSONObject();
        put(o, "type", "function");
        put(o, "function", params("name", name, "description", desc, "parameters", props));
        return o;
    }

    private static String one(String key, String value) {
        try {
            return new JSONObject().put(key, value).toString();
        } catch (Throwable t) {
            return "{\"error\":\"" + value.replace('"', '\'') + "\"}";
        }
    }

    // ---- running a call ------------------------------------------------------------------

    /** Runs one tool call on the open project and answers with a compact JSON result. */
    public static String run(Context c, com.ahmaeddev.studio.ide.Project ip, String name, String argsJson, Sink say) {
        if (ip == null) return one("error", "No project is open.");
        File root = ProjectFiles.root(c, ip);
        if (root == null || !root.isDirectory()) return one("error", "The project folder is not there any more: " + root);
        JSONObject args;
        try {
            args = new JSONObject(argsJson == null || argsJson.trim().isEmpty() ? "{}" : argsJson);
        } catch (Throwable t) {
            return one("error", "That call did not carry valid arguments: " + argsJson);
        }
        try {
            if ("project_info".equals(name)) return info(c, ip, root);
            if ("list_files".equals(name)) return listFiles(root, args.optString("path", ""), args.optInt("depth", 3));
            if ("read_file".equals(name)) return readFile(root, args);
            if ("write_file".equals(name)) return writeFile(c, ip, root, args);
            if ("search_code".equals(name)) return search(root, args.optString("query", ""), args.optString("ext", ""));
            if ("delete_file".equals(name)) return deleteFile(c, ip, root, args.optString("path", ""));
            if ("build_project".equals(name)) return build(c, ip, root, args.optString("variant", "debug"), say);
            if ("add_dependency".equals(name)) return dependencies(c, ip, args.optString("coord", ""), true);
            if ("remove_dependency".equals(name)) return dependencies(c, ip, args.optString("coord", ""), false);
            if ("read_logs".equals(name)) return logs();
            if ("find_definition".equals(name)) return find(c, ip, root, args.optString("symbol", ""), true);
            if ("find_usages".equals(name)) return find(c, ip, root, args.optString("symbol", ""), false);
            return one("error", "There is no tool called " + name + ".");
        } catch (Throwable t) {
            return one("error", name + " failed: " + t);
        }
    }

    private static String info(Context c, com.ahmaeddev.studio.ide.Project ip, File root) throws Exception {
        com.ahmaeddev.studio.core.Project p = Engine.project(c, ip);
        JSONObject o = new JSONObject();
        if (p == null) return one("error", "The engine cannot read " + root);
        o.put("name", p.name).put("root", root.getPath()).put("package", p.packageName)
                .put("app_name", p.appName).put("version", p.versionName + " (" + p.versionCode + ")")
                .put("min_sdk", p.minSdk).put("target_sdk", p.targetSdk)
                .put("build_type", p.activeBuildType).put("flavour", p.activeFlavor)
                .put("modules", p.modules.isEmpty() ? "app" : "app + " + p.modules.size())
                .put("dependencies", new JSONArray(p.dependencies))
                .put("java_dirs", dirs(p.javaDirs)).put("source_root", p.srcRoot == null ? "" : p.srcRoot.getPath());
        return o.toString();
    }

    private static JSONArray dirs(List<File> fs) {
        JSONArray a = new JSONArray();
        if (fs != null) for (File f : fs) a.put(f.getPath());
        return a;
    }

    private static String listFiles(File root, String path, int depth) throws Exception {
        File dir = resolve(root, path);
        if (dir == null) return one("error", "That path is outside the project.");
        if (!dir.isDirectory()) return one("error", root.getPath() + "/" + path + " is not a folder.");
        final List<String> out = new ArrayList<>();
        walk(root, dir, Math.max(1, Math.min(6, depth)), out);
        JSONObject o = new JSONObject();
        o.put("root", root.getPath());
        o.put("count", out.size());
        o.put("truncated", out.size() >= MAX_FILES);
        o.put("files", new JSONArray(out));
        return o.toString();
    }

    private static void walk(File root, File dir, int depth, List<String> out) {
        if (depth <= 0 || out.size() >= MAX_FILES) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        java.util.Arrays.sort(kids);
        for (File k : kids) {
            if (out.size() >= MAX_FILES) return;
            String name = k.getName();
            if (name.startsWith(".") || "build".equals(name)) continue;
            String rel = rel(root, k);
            if (k.isDirectory()) {
                out.add(rel + "/");
                walk(root, k, depth - 1, out);
            } else {
                out.add(rel + " (" + FileUtil.human(k.length()) + ")");
            }
        }
    }

    private static String readFile(File root, JSONObject args) throws Exception {
        File f = resolve(root, args.optString("path", ""));
        if (f == null) return one("error", "That path is outside the project.");
        if (!f.isFile()) return one("error", "There is no file at " + args.optString("path", ""));
        String text = FileUtil.readText(f);
        String[] lines = text.split("\n", -1);
        int from = Math.max(1, args.optInt("start_line", 1));
        int to = args.optInt("end_line", 0) > 0 ? Math.min(lines.length, args.optInt("end_line", lines.length)) : lines.length;
        if (from > lines.length) from = lines.length;
        if (to < from) to = from;
        StringBuilder b = new StringBuilder();
        for (int i = from; i <= to && b.length() < 24000; i++) b.append(i).append(": ").append(lines[i - 1]).append('\n');
        JSONObject o = new JSONObject();
        o.put("path", rel(root, f)).put("lines", lines.length).put("from", from).put("to", to)
                .put("content", b.toString());
        return o.toString();
    }

    private static String writeFile(Context c, com.ahmaeddev.studio.ide.Project ip, File root, JSONObject args) throws Exception {
        String path = args.optString("path", "");
        File f = resolve(root, path);
        if (f == null) return one("error", "That path is outside the project.");
        String content = args.optString("content", "");
        String backup = "";
        if (f.isFile()) {
            File keep = new File(new File(root, com.ahmaeddev.studio.core.Project.WORK_NAME), "ai-backup/" + stamp() + "/" + rel(root, f));
            FileUtil.copy(f, keep);
            backup = rel(root, keep);
        }
        if (!ProjectFiles.write(c, ip, rel(root, f), content)) return one("error", "Cannot write " + path);
        JSONObject o = new JSONObject();
        o.put("path", rel(root, f)).put("bytes", content.length()).put("backup", backup)
                .put("note", backup.isEmpty() ? "new file" : "previous contents kept in " + backup);
        return o.toString();
    }

    private static String search(File root, String query, String ext) throws Exception {
        if (query == null || query.trim().isEmpty()) return one("error", "An empty search finds nothing.");
        String q = query.toLowerCase(java.util.Locale.ROOT);
        final List<String> hits = new ArrayList<>();
        final String only = ext == null ? "" : ext.trim().toLowerCase(java.util.Locale.ROOT);
        scan(root, root, q, only, hits);
        JSONObject o = new JSONObject();
        o.put("query", query).put("count", hits.size()).put("truncated", hits.size() >= MAX_LINES)
                .put("hits", new JSONArray(hits));
        return o.toString();
    }

    private static void scan(File root, File dir, String q, String only, List<String> hits) throws Exception {
        if (hits.size() >= MAX_LINES) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        java.util.Arrays.sort(kids);
        for (File k : kids) {
            if (hits.size() >= MAX_LINES) return;
            String name = k.getName();
            if (name.startsWith(".") || "build".equals(name)) continue;
            if (k.isDirectory()) {
                scan(root, k, q, only, hits);
                continue;
            }
            String e = FileUtil.ext(k);
            boolean text = false;
            for (String t : TEXT_EXT) if (t.equals(e)) text = true;
            if (!text || (only.length() > 0 && !only.equals(e)) || k.length() > 2 * 1024 * 1024) continue;
            String[] lines = FileUtil.readText(k).split("\n", -1);
            for (int i = 0; i < lines.length && hits.size() < MAX_LINES; i++) {
                if (lines[i].toLowerCase(java.util.Locale.ROOT).contains(q)) {
                    String l = lines[i].trim();
                    if (l.length() > 160) l = l.substring(0, 160) + "…";
                    hits.add(rel(root, k) + ":" + (i + 1) + ": " + l);
                }
            }
        }
    }

    private static String deleteFile(Context c, com.ahmaeddev.studio.ide.Project ip, File root, String path) throws Exception {
        File f = resolve(root, path);
        if (f == null) return one("error", "That path is outside the project.");
        if (!f.exists()) return one("error", "There is nothing at " + path + ".");
        if (f.equals(root)) return one("error", "The project root cannot be removed.");
        File bin = new File(new File(root, com.ahmaeddev.studio.core.Project.WORK_NAME), "ai-trash/" + stamp());
        FileUtil.move(f, new File(bin, rel(root, f)));
        JSONObject o = new JSONObject();
        o.put("path", rel(root, f)).put("moved_to", rel(root, new File(bin, rel(root, f))))
                .put("note", "Rather than deleting it, the file was moved into the project's ai-trash folder.");
        return o.toString();
    }

    private static String dependencies(Context c, com.ahmaeddev.studio.ide.Project ip, String coord, boolean add) throws Exception {
        if (coord == null || coord.trim().isEmpty()) return one("error", "No coordinates were given.");
        com.ahmaeddev.studio.core.Project p = Engine.project(c, ip);
        if (p == null) return one("error", "The engine cannot read this project.");
        String clean = coord.trim();
        boolean present = p.dependencies.contains(clean);
        if (add && present) return one("note", clean + " is already a dependency.");
        if (!add && !present) return one("note", clean + " is not a dependency.");
        if (add) p.dependencies.add(clean);
        else p.dependencies.remove(clean);
        p.save();
        ProjectRepo.get().update(ip);
        JSONObject o = new JSONObject();
        o.put(add ? "added" : "removed", clean).put("dependencies", new JSONArray(p.dependencies))
                .put("note", "The project's configuration file now lists " + p.dependencies.size() + " dependencies.");
        return o.toString();
    }

    private static String logs() throws Exception {
        List<LogStore.Entry> all = LogStore.snapshot();
        int from = Math.max(0, all.size() - 80);
        JSONArray a = new JSONArray();
        for (int i = from; i < all.size(); i++) a.put(LogStore.format(all.get(i)));
        JSONObject o = new JSONObject();
        o.put("lines", a.length()).put("log", a);
        return o.toString();
    }

    private static String find(Context c, com.ahmaeddev.studio.ide.Project ip, File root, String symbol, boolean def) throws Exception {
        if (symbol == null || symbol.trim().isEmpty()) return one("error", "No symbol was given.");
        com.ahmaeddev.studio.core.Project p = Engine.project(c, ip);
        List<File> javaDirs = p == null || p.javaDirs.isEmpty()
                ? java.util.Collections.singletonList(root) : p.javaDirs;
        List<com.ahmaeddev.studio.assist.Navigator.Hit> hits = def
                ? com.ahmaeddev.studio.assist.Navigator.definitions(javaDirs, java.util.Collections.<File>emptyList(),
                symbol.trim())
                : com.ahmaeddev.studio.assist.Navigator.usages(javaDirs, symbol.trim());
        JSONArray a = new JSONArray();
        for (com.ahmaeddev.studio.assist.Navigator.Hit h : hits) {
            a.put(h.file.getPath() + ":" + h.line + ": " + h.text);
            if (a.length() >= MAX_LINES) break;
        }
        JSONObject o = new JSONObject();
        o.put("symbol", symbol).put("kind", def ? "definition" : "usage").put("count", a.length()).put("hits", a);
        return o.toString();
    }

    /** Starts the real build and waits for the engine's own verdict before answering the model. */
    private static String build(Context c, com.ahmaeddev.studio.ide.Project ip, File root, String variant, Sink progress) throws Exception {
        BuildManager mgr = BuildManager.get();
        if (mgr.isRunning()) return one("error", "A build is already running: " + mgr.projectName());
        com.ahmaeddev.studio.core.Project p = Engine.project(c, ip);
        if (p == null) return one("error", "The engine cannot read this project.");
        boolean release = "release".equalsIgnoreCase(variant);
        p.activeBuildType = release ? "release" : "debug";
        BuildEngine.Options opt = new BuildEngine.Options();
        opt.variant = p.activeVariant();
        if (release) opt.signKeyId = Keystores.activeId(c);
        final List<String> tail = new ArrayList<>();
        final BuildEngine.Result[] res = new BuildEngine.Result[1];
        final CountDownLatch done = new CountDownLatch(1);
        BuildManager.Listener l = new BuildManager.Listener() {
            @Override public void onStage(String phase, String step, int percent) { }

            @Override public void onLog(String line) {
                synchronized (tail) {
                    tail.add(line);
                    if (tail.size() > 120) tail.remove(0);
                }
            }

            @Override public void onFinished(BuildEngine.Result result) {
                res[0] = result;
                done.countDown();
            }
        };
        if (progress != null) progress.say("Building " + opt.variant.name + " for real ...");
        mgr.attach(l);
        try {
            if (!mgr.start(c, p, opt)) return one("error", "The build service refused to start.");
            if (!done.await(20, TimeUnit.MINUTES)) return one("error", "The build did not finish within 20 minutes.");
        } finally {
            mgr.detach(l);
        }
        BuildEngine.Result r = res[0];
        JSONObject o = new JSONObject();
        if (r == null) return one("error", "The build ended without a verdict.");
        o.put("success", r.success).put("variant", r.variant).put("cancelled", r.cancelled)
                .put("error", r.errorText == null ? "" : r.errorText)
                .put("output", r.output() == null ? "" : r.output().getPath())
                .put("output_bytes", r.output() == null ? 0 : r.output().length())
                .put("seconds", r.millis / 1000)
                .put("signed_with", r.keyName + (r.keyDebug ? " (debug key)" : ""));
        JSONArray diags = new JSONArray();
        for (BuildEngine.Diag d : r.diags) {
            diags.put((d.error ? "error " : "warning ") + d.file + ":" + d.line + " " + d.message);
            if (diags.length() >= 40) break;
        }
        o.put("diagnostics", diags);
        synchronized (tail) {
            o.put("log_tail", new JSONArray(tail));
        }
        return o.toString();
    }

    // ---- helpers --------------------------------------------------------------------------

    private static File resolve(File root, String path) {
        String rel = path == null ? "" : path.trim();
        while (rel.startsWith("/")) rel = rel.substring(1);
        File f = rel.isEmpty() ? root : new File(root, rel);
        try {
            f = f.getCanonicalFile();
            return FileUtil.isInside(root.getCanonicalFile(), f) ? f : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String rel(File root, File f) {
        try {
            String r = root.getCanonicalPath();
            String s = f.getCanonicalPath();
            return s.startsWith(r) ? s.substring(r.length() + 1) : s;
        } catch (Throwable t) {
            return f.getName();
        }
    }

    private static String stamp() {
        return new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.ROOT)
                .format(new java.util.Date());
    }
}
