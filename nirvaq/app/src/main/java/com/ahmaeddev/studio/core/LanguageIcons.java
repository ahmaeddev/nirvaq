package com.ahmaeddev.studio.core;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The language catalogue that ships with the app: {@code assets/language-icons/catalog.json}
 * lists every language the editor knows, the icon it is drawn with and the official project
 * logo that can be downloaded (url + sha256 + size). One source of truth for both sides.
 */
public final class LanguageIcons {
    private LanguageIcons() {}

    public static final String DIR = "language-icons";
    public static final String CATALOG = DIR + "/catalog.json";

    /** One language: how it is recognised, what colour it is drawn in, and where its logo lives. */
    public static final class Entry {
        public String id, name, color = "#8A8F9C", kind = "text", drawable = "ic_ft_text";
        public List<String> extensions = new ArrayList<>();
        public String logoUrl, logoSha256, logoFile, logoLicense, logoSource;
        public long logoBytes;

        public String extList() { return join(extensions); }

        public boolean hasLogo() { return logoUrl != null && !logoUrl.isEmpty(); }

        private static String join(List<String> a) {
            StringBuilder sb = new StringBuilder();
            for (String s : a) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(s);
            }
            return sb.toString();
        }
    }

    private static List<Entry> cache;

    /** Every language in the catalogue, or an empty list when the asset is missing. */
    public static List<Entry> all(Context c) {
        if (cache != null) return new ArrayList<>(cache);
        List<Entry> out = new ArrayList<>();
        String text;
        try {
            text = FileUtil.readAsset(c, CATALOG);
        } catch (IOException e) {
            return out;
        }
        try {
            org.json.JSONObject root = new org.json.JSONObject(text);
            org.json.JSONArray a = root.optJSONArray("languages");
            if (a != null) for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                Entry e = new Entry();
                e.id = o.optString("id", "");
                e.name = o.optString("name", e.id);
                e.color = o.optString("color", e.color);
                e.kind = o.optString("kind", e.kind);
                e.drawable = o.optString("drawable", e.drawable);
                org.json.JSONArray ex = o.optJSONArray("extensions");
                if (ex != null) for (int j = 0; j < ex.length(); j++) e.extensions.add(ex.optString(j, ""));
                org.json.JSONObject lg = o.optJSONObject("logo");
                if (lg != null) {
                    e.logoUrl = lg.optString("url", "");
                    e.logoSha256 = lg.optString("sha256", "");
                    e.logoFile = lg.optString("file", "");
                    e.logoLicense = lg.optString("license", "");
                    e.logoSource = lg.optString("source", "");
                    e.logoBytes = lg.optLong("bytes", 0);
                }
                if (!e.id.isEmpty()) out.add(e);
            }
        } catch (org.json.JSONException ignored) {
            // a damaged catalogue must not break the screen that lists it
        }
        cache = out;
        return new ArrayList<>(out);
    }

    /** The language that owns an extension, or null. */
    public static Entry forExt(Context c, String ext) {
        if (ext == null) return null;
        String e = ext.toLowerCase();
        for (Entry x : all(c)) for (String s : x.extensions) if (s.equals(e)) return x;
        return null;
    }

    /** The drawable for a catalogue entry, resolved by name; falls back to the generic text icon. */
    public static int drawable(Context c, Entry e) {
        if (e == null || e.drawable == null || e.drawable.isEmpty()) return 0;
        return c.getResources().getIdentifier(e.drawable, "drawable", c.getPackageName());
    }

    /** The accent colour of a language, parsed from "#RRGGBB". */
    public static int color(Entry e, int fallback) {
        if (e == null || e.color == null) return fallback;
        String s = e.color.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() != 6) return fallback;
        try {
            return (int) (0xFF000000L | Long.parseLong(s, 16));
        } catch (NumberFormatException x) {
            return fallback;
        }
    }

    // ---- the downloadable pack ------------------------------------------------------------

    /** Where the exported pack lands: Downloads/nirvaq-language-icons. */
    public static File exportDir(Context c) {
        File d = new File(Paths.downloads(), "nirvaq-language-icons");
        return d;
    }

    /** The icons shipped inside the APK, as asset names under "language-icons/icons". */
    public static List<String> iconAssets(Context c) {
        List<String> out = new ArrayList<>();
        AssetManager am = c.getAssets();
        try {
            String[] names = am.list(DIR + "/icons");
            if (names != null) for (String n : names) if (!n.startsWith(".")) out.add(n);
        } catch (IOException ignored) {
            // an empty listing means nothing to export
        }
        return out;
    }

    /** Copies the whole catalogue and every icon into the export folder. Returns how many files. */
    public static int export(Context c, Net.Progress p) throws IOException {
        File dir = exportDir(c);
        File icons = new File(dir, "icons");
        File logos = new File(dir, "logos");
        if (!icons.exists() && !icons.mkdirs()) throw new IOException("Could not create " + icons);
        if (!logos.exists() && !logos.mkdirs()) throw new IOException("Could not create " + logos);
        int n = 0;
        n += copyAsset(c, CATALOG, new File(dir, "catalog.json"));
        for (String name : iconAssets(c)) n += copyAsset(c, DIR + "/icons/" + name, new File(icons, name));
        File readme = new File(dir, "README.txt");
        FileUtil.writeText(readme, readmeText(c));
        n++;
        if (p != null) p.onBytes(n, 0);
        return n;
    }

    private static String readmeText(Context c) {
        StringBuilder sb = new StringBuilder();
        sb.append("NIRVAQ IDE \u00B7 language icons\n\n");
        sb.append("catalog.json  one entry per language: extensions, colour, the icon the app draws "
                + "and the official project logo that can be downloaded.\n");
        sb.append("icons/        the icons as shipped inside the APK (PNG, 192 px).\n");
        sb.append("logos/        the official logos this app has downloaded so far, one SVG per language.\n\n");
        sb.append("Logo sources are listed per entry (source, license, url, sha256).\n");
        sb.append("next: the download folder holds " + all(c).size() + " languages\n");
        return sb.toString();
    }

    private static int copyAsset(Context c, String asset, File out) throws IOException {
        try (InputStream in = c.getAssets().open(asset); OutputStream os = new FileOutputStream(out)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            return 1;
        }
    }

    /** Downloads one language's official logo and checks its sha256. Blocking. */
    public static File downloadLogo(Context c, Entry e, Net.Progress p) throws IOException {
        if (e == null || !e.hasLogo()) throw new IOException("No logo source for this language");
        File logos = new File(exportDir(c), "logos");
        if (!logos.exists() && !logos.mkdirs()) throw new IOException("Could not create " + logos);
        String name = e.logoFile == null || e.logoFile.isEmpty() ? e.id + ".svg" : new File(e.logoFile).getName();
        File tmp = new File(logos, name + ".part");
        if (!Net.download(e.logoUrl, tmp, p)) {
            tmp.delete();
            throw new IOException("The logo was not found at " + e.logoUrl);
        }
        String sha = FileUtil.sha256(tmp);
        if (e.logoSha256 != null && !e.logoSha256.isEmpty() && !sha.equalsIgnoreCase(e.logoSha256)) {
            tmp.delete();
            throw new IOException("Checksum mismatch: expected " + e.logoSha256.substring(0, 12)
                    + "\u2026, got " + sha.substring(0, 12) + "\u2026");
        }
        File out = new File(logos, name);
        if (out.exists() && !out.delete()) throw new IOException("Could not replace " + out.getName());
        if (!tmp.renameTo(out)) throw new IOException("Could not store " + out.getName());
        return out;
    }

    /** True when that language's logo is already in the export folder. */
    public static boolean logoPresent(Context c, Entry e) {
        if (e == null || e.logoFile == null || e.logoFile.isEmpty()) return false;
        File f = new File(new File(exportDir(c), "logos"), new File(e.logoFile).getName());
        return f.isFile() && f.length() > 0;
    }

    /** Where the exported pack goes, without SAF, so a file manager can see it. */
    static final class Paths {
        static File downloads() {
            File d = new File("/storage/emulated/0/Download");
            if (d.isDirectory()) return d;
            File f = new File("/sdcard/Download");
            if (f.isDirectory()) return f;
            return d;
        }
    }
}
