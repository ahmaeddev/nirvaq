package com.ahmaeddev.studio.ide;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Maven repositories, dependency resolution and library download (blocking: call off the main thread). */
public final class Maven {
    private Maven() {}

    public static final class Repo {
        public String name, url;
        public boolean on, custom;

        Repo(String name, String url, boolean on, boolean custom) {
            this.name = name;
            this.url = url.endsWith("/") ? url : url + "/";
            this.on = on;
            this.custom = custom;
        }
    }

    public static final class Result {
        public final List<String> downloaded = new ArrayList<>();
        public final List<String> failed = new ArrayList<>();
        public long bytes;
    }

    public interface Progress {
        void step(String message);
    }

    // ---- repositories --------------------------------------------------------------------

    public static List<Repo> repos() {
        List<Repo> out = new ArrayList<>();
        String raw = Prefs.getS("repos", "");
        if (!raw.isEmpty()) {
            try {
                JSONArray a = new JSONArray(raw);
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    out.add(new Repo(o.getString("name"), o.getString("url"), o.optBoolean("on", true), o.optBoolean("custom")));
                }
                if (!out.isEmpty()) return out;
            } catch (Exception ignored) {
                // fall back to the defaults
            }
        }
        out.add(new Repo("Google", "https://dl.google.com/dl/android/maven2/", true, false));
        out.add(new Repo("Maven Central", "https://repo1.maven.org/maven2/", true, false));
        out.add(new Repo("Gradle Plugin Portal", "https://plugins.gradle.org/m2/", false, false));
        out.add(new Repo("JitPack", "https://jitpack.io/", false, false));
        return out;
    }

    public static void saveRepos(List<Repo> repos) {
        JSONArray a = new JSONArray();
        try {
            for (Repo r : repos) a.put(new JSONObject().put("name", r.name).put("url", r.url).put("on", r.on).put("custom", r.custom));
        } catch (Exception ignored) {
            return;
        }
        Prefs.s("repos", a.toString());
    }

    /**
     * Marker artifacts a repository test downloads a byte of.
     *
     * <p>A repository is a prefix, not a page: the root answers 404 on Google's Maven mirror and a
     * redirect on the Gradle Plugin Portal, so "does it answer" has to be asked with a real path.
     * These two markers cover the two families this app meets, javax.inject (Maven Central and
     * anything proxy-ing it) and the Android Gradle plugin (Google's maven2), and only the first
     * byte of each is requested.</p>
     */
    private static final String[] MARKERS = {
            "javax/inject/javax.inject/1/javax.inject-1.pom",
            "com/android/tools/build/gradle/8.2.2/gradle-8.2.2.pom",
    };

    /**
     * Asks one repository whether it still serves artifacts, without downloading a library.
     *
     * <p>Blocking: call it off the main thread. The answer is the text a row shows, so it says what
     * was asked rather than a bare "ok".</p>
     */
    public static String probe(Repo r) {
        String last = "no answer";
        for (String m : MARKERS) {
            try {
                com.ahmaeddev.studio.core.Net.Head h = com.ahmaeddev.studio.core.Net.head(r.url + m);
                last = h.text();
                if (h.ok()) {
                    return "answered \u00B7 " + h.text() + " \u00B7 served " + m.substring(m.lastIndexOf('/') + 1);
                }
            } catch (IOException e) {
                last = e.getMessage() == null ? e.toString() : e.getMessage();
            }
        }
        try {
            com.ahmaeddev.studio.core.Net.Head root = com.ahmaeddev.studio.core.Net.head(r.url);
            return root.ok() ? "answered at the repository root \u00B7 " + root.text()
                    : "no answer \u00B7 " + root.text() + " for the test artifacts";
        } catch (IOException e) {
            return "no answer \u00B7 " + (e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    public static void addRepo(String name, String url) {
        List<Repo> r = repos();
        r.add(new Repo(name, url, true, true));
        saveRepos(r);
    }

    // ---- cache ---------------------------------------------------------------------------

    public static File dir(Context c) {
        return new File(c.getFilesDir(), "libs");
    }

    private static File target(Context c, String g, String a, String v, String ext) {
        return new File(dir(c), g + "/" + a + "-" + v + "." + ext);
    }

    /** The cached jar/aar of an artifact, or null. */
    public static File cached(Context c, String coord) {
        String[] p = coord.split(":");
        if (p.length < 3) return null;
        for (String ext : new String[]{"aar", "jar"}) {
            File f = target(c, p[0], p[1], p[2], ext);
            if (f.exists()) return f;
        }
        File marker = target(c, p[0], p[1], p[2], "pom");
        return marker.exists() ? marker : null;
    }

    public static void evict(Context c, String coord) {
        String[] p = coord.split(":");
        if (p.length < 3) return;
        for (String ext : new String[]{"aar", "jar", "pom"}) target(c, p[0], p[1], p[2], ext).delete();
    }

    public static long cacheSize(Context c) {
        return size(dir(c));
    }

    private static long size(File f) {
        if (f.isFile()) return f.length();
        long n = 0;
        File[] fs = f.listFiles();
        if (fs != null) for (File x : fs) n += size(x);
        return n;
    }

    public static void clearCache(Context c) {
        wipe(dir(c));
    }

    private static void wipe(File f) {
        File[] fs = f.listFiles();
        if (fs != null) for (File x : fs) wipe(x);
        f.delete();
    }

    // ---- http ----------------------------------------------------------------------------

    private static byte[] get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "NIRVAQ-IDE");
        try {
            int code = c.getResponseCode();
            if (code == 404 || code == 403) return null;
            if (code != 200) throw new IOException("HTTP " + code + " for " + url);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                return bo.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }

    private static String base(Repo r, String g, String a, String v) {
        return r.url + g.replace('.', '/') + "/" + a + (v == null ? "" : "/" + v);
    }

    // ---- search --------------------------------------------------------------------------

    /** Maven Central search. Each result is "group:artifact:latestVersion". */
    public static List<String> search(String query) throws Exception {
        byte[] b = get("https://search.maven.org/solrsearch/select?rows=15&wt=json&q=" + URLEncoder.encode(query, "UTF-8"));
        List<String> out = new ArrayList<>();
        if (b == null) return out;
        JSONArray docs = new JSONObject(new String(b, "UTF-8")).getJSONObject("response").getJSONArray("docs");
        for (int i = 0; i < docs.length(); i++) {
            JSONObject d = docs.getJSONObject(i);
            out.add(d.getString("g") + ":" + d.getString("a") + ":" + d.optString("latestVersion", d.optString("v")));
        }
        return out;
    }

    // ---- resolution ----------------------------------------------------------------------

    /** Downloads {@code coord} and its compile/runtime dependencies into the library cache. */
    public static Result resolve(Context c, String coord, Progress cb) {
        Result res = new Result();
        List<Repo> on = new ArrayList<>();
        for (Repo r : repos()) if (r.on) on.add(r);
        if (on.isEmpty()) {
            res.failed.add(coord + " (no repository is enabled)");
            return res;
        }
        resolveInto(c, coord, on, new HashSet<>(), 0, res, cb);
        return res;
    }

    private static void resolveInto(Context c, String coord, List<Repo> repos, Set<String> seen, int depth, Result res, Progress cb) {
        if (!seen.add(coord) || seen.size() > 60) return;
        String[] p = coord.split(":");
        if (p.length < 3) {
            res.failed.add(coord + " (expected group:artifact:version)");
            return;
        }
        String g = p[0], a = p[1], v = p[2];
        if (cached(c, coord) != null && depth > 0) return;
        IOException last = null;
        for (Repo r : repos) {
            try {
                if ("latest".equals(v) || "+".equals(v)) {
                    byte[] meta = get(base(r, g, a, null) + "/maven-metadata.xml");
                    if (meta == null) continue;
                    String rel = tag(new String(meta, "UTF-8"), "release");
                    if (rel == null) rel = tag(new String(meta, "UTF-8"), "latest");
                    if (rel == null) continue;
                    v = rel;
                    coord = g + ":" + a + ":" + v;
                }
                if (cb != null) cb.step("Resolving " + coord);
                byte[] pomBytes = get(base(r, g, a, v) + "/" + a + "-" + v + ".pom");
                if (pomBytes == null) continue;
                Pom pom = Pom.parse(new String(pomBytes, "UTF-8"), g, v);
                String ext = "aar".equals(pom.packaging) ? "aar" : "jar";
                if ("pom".equals(pom.packaging)) {
                    ext = "pom";
                    File marker = target(c, g, a, v, "pom");
                    if (marker.getParentFile() != null) marker.getParentFile().mkdirs();
                    try (FileOutputStream o = new FileOutputStream(marker)) {
                        o.write(pomBytes);
                    }
                } else {
                    if (cb != null) cb.step("Downloading " + a + "-" + v + "." + ext);
                    byte[] bin = get(base(r, g, a, v) + "/" + a + "-" + v + "." + ext);
                    if (bin == null) continue;
                    File f = target(c, g, a, v, ext);
                    if (f.getParentFile() != null) f.getParentFile().mkdirs();
                    try (FileOutputStream o = new FileOutputStream(f)) {
                        o.write(bin);
                    }
                    res.bytes += bin.length;
                }
                res.downloaded.add(coord);
                LogStore.i("Maven", "Downloaded " + coord + " from " + r.name);
                if (depth < 4) for (String dep : pom.deps) resolveInto(c, dep, repos, seen, depth + 1, res, cb);
                return;
            } catch (IOException e) {
                last = e;
            } catch (Exception e) {
                last = new IOException(e.getMessage());
            }
        }
        String why = last != null ? last.getMessage() : "not found in the enabled repositories";
        if (depth == 0) res.failed.add(coord + " (" + why + ")");
        else LogStore.w("Maven", "Skipped transitive " + coord + ": " + why);
    }

    private static String tag(String xml, String name) {
        int s = xml.indexOf("<" + name + ">");
        if (s < 0) return null;
        int e = xml.indexOf("</" + name + ">", s);
        return e < 0 ? null : xml.substring(s + name.length() + 2, e).trim();
    }

    /** The parts of a POM needed for resolving: packaging and compile/runtime dependencies with known versions. */
    private static final class Pom {
        String packaging = "jar";
        final List<String> deps = new ArrayList<>();

        static Pom parse(String xml, String g, String v) throws Exception {
            XmlPullParser xp = android.util.Xml.newPullParser();
            xp.setInput(new StringReader(xml));
            Map<String, String> props = new HashMap<>();
            props.put("project.version", v);
            props.put("pom.version", v);
            props.put("project.groupId", g);
            List<String[]> raw = new ArrayList<>();
            String[] cur = null;
            List<String> path = new ArrayList<>();
            StringBuilder text = new StringBuilder();
            Pom pom = new Pom();
            int ev;
            while ((ev = xp.next()) != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    path.add(xp.getName());
                    text.setLength(0);
                    if (join(path).equals("project/dependencies/dependency")) cur = new String[6];
                } else if (ev == XmlPullParser.TEXT) {
                    text.append(xp.getText());
                } else if (ev == XmlPullParser.END_TAG) {
                    String pa = join(path), t = text.toString().trim();
                    if (pa.equals("project/packaging") && !t.isEmpty()) pom.packaging = t;
                    else if (pa.equals("project/parent/version") && !props.containsKey("parent.version")) {
                        props.put("parent.version", t);
                        props.put("project.parent.version", t);
                    }
                    else if (pa.startsWith("project/properties/") && path.size() == 3) props.put(xp.getName(), t);
                    else if (cur != null && path.size() == 4 && pa.startsWith("project/dependencies/dependency/")) {
                        String n = xp.getName();
                        int idx = n.equals("groupId") ? 0 : n.equals("artifactId") ? 1 : n.equals("version") ? 2
                                : n.equals("scope") ? 3 : n.equals("optional") ? 4 : n.equals("type") ? 5 : -1;
                        if (idx >= 0) cur[idx] = t;
                    } else if (pa.equals("project/dependencies/dependency") && cur != null) {
                        raw.add(cur);
                        cur = null;
                    }
                    path.remove(path.size() - 1);
                    text.setLength(0);
                }
            }
            for (String[] d : raw) {
                if (d[0] == null || d[1] == null || d[2] == null) continue;
                if (d[3] != null && !d[3].equals("compile") && !d[3].equals("runtime")) continue;
                if ("true".equals(d[4]) || (d[5] != null && !d[5].equals("jar") && !d[5].equals("aar"))) continue;
                String ver = sub(d[2], props), grp = sub(d[0], props), art = sub(d[1], props);
                if (ver.contains("${") || grp.contains("${") || art.contains("${")) continue;
                if (ver.startsWith("[") || ver.startsWith("(")) {
                    String in = ver.replaceAll("[\\[\\]() ]", "");
                    ver = in.split(",")[0];
                    if (ver.isEmpty()) continue;
                }
                pom.deps.add(grp + ":" + art + ":" + ver);
            }
            return pom;
        }

        private static String join(List<String> p) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < p.size(); i++) sb.append(i > 0 ? "/" : "").append(p.get(i));
            return sb.toString();
        }

        private static String sub(String s, Map<String, String> props) {
            for (int i = 0; i < 4 && s.contains("${"); i++) {
                for (Map.Entry<String, String> e : props.entrySet()) s = s.replace("${" + e.getKey() + "}", e.getValue());
            }
            return s;
        }
    }
}
