package com.ahmaeddev.studio.core;

import android.content.Context;
import android.graphics.Typeface;
import android.widget.TextView;

import com.ahmaeddev.studio.App;
import com.ahmaeddev.studio.R;

import java.io.File;
import java.io.IOException;

/**
 * The app typefaces.
 *
 * <p>Four families ship inside the APK: Inter (the interface), Cairo and Amiri (Arabic),
 * Fira Code and Roboto Mono (code). Every other family in
 * {@code assets/fonts/catalog.json} can be downloaded on the device and is picked up from
 * {@code filesDir/fonts}: a missing file never crashes the UI, it falls back to the bundled face.</p>
 */
public final class Fonts {
    private Fonts() {}

    /** Interface families, in the order the picker shows them. */
    public static final String[] UI_IDS = {"inter", "cairo", "amiri", "notosansarabic", "robotomono"};
    public static final String[] UI_LABELS = {"Inter", "Cairo", "Amiri", "Noto Sans Arabic", "Roboto Mono"};

    /** Code families, in the order the picker shows them. */
    public static final String[] CODE_IDS = {"jbmono", "firacode", "robotomono", "sourcecodepro", "ibmplexmono"};
    public static final String[] CODE_LABELS = {"JetBrains Mono", "Fira Code", "Roboto Mono", "Source Code Pro", "IBM Plex Mono"};

    private static Typeface interRegular, interMedium, interSemibold, interBold;
    private static Typeface monoRegular, monoMedium, monoBold;

    // ---- selection -----------------------------------------------------------------------

    public static int uiIndex(Context c) {
        return clamp(Prefs.num(c, Prefs.FONT_UI, 0), UI_IDS.length);
    }

    public static int codeIndex(Context c) {
        return clamp(Prefs.num(c, Prefs.FONT_CODE, 0), CODE_IDS.length);
    }

    public static void setUiIndex(Context c, int i) { Prefs.put(c, Prefs.FONT_UI, clamp(i, UI_IDS.length)); }

    public static void setCodeIndex(Context c, int i) { Prefs.put(c, Prefs.FONT_CODE, clamp(i, CODE_IDS.length)); }

    public static String uiId(Context c) { return UI_IDS[uiIndex(c)]; }

    public static String codeId(Context c) { return CODE_IDS[codeIndex(c)]; }

    private static int clamp(int i, int n) { return Math.max(0, Math.min(n - 1, i)); }

    // ---- the two faces the whole app asks for -------------------------------------------

    /** The interface face for a weight (400, 500, 600 or 700). */
    public static Typeface ui(Context c, int weight) {
        String id = uiId(c);
        int res = bundled(id, weight);
        if (res != 0) return loadRes(res, weight >= 700 ? Typeface.BOLD : Typeface.NORMAL);
        File f = downloaded(c, id);
        if (f != null) return loadFile(f, weight >= 700 ? Typeface.BOLD : Typeface.NORMAL);
        return loadRes(bundled("inter", weight), weight >= 700 ? Typeface.BOLD : Typeface.NORMAL);
    }

    /** The code face for a weight. */
    public static Typeface code(Context c, int weight) {
        String id = codeId(c);
        int res = bundled(id, weight);
        if (res != 0) return loadRes(res, Typeface.NORMAL);
        File f = downloaded(c, id);
        if (f != null) return loadFile(f, Typeface.NORMAL);
        return mono(weight);
    }

    // ---- defaults, kept for the callers that have no Context -----------------------------

    public static Typeface regular() { return ui(App.strings(), 400); }

    public static Typeface medium() { return ui(App.strings(), 500); }

    public static Typeface semibold() { return ui(App.strings(), 600); }

    public static Typeface bold() { return ui(App.strings(), 700); }

    /** JetBrains Mono, the default code face. */
    public static Typeface mono(int weight) {
        if (weight >= 700) {
            if (monoBold == null) monoBold = loadRes(R.font.jbmono_bold, Typeface.BOLD);
            return monoBold;
        }
        if (weight >= 500) {
            if (monoMedium == null) monoMedium = loadRes(R.font.jbmono_medium, Typeface.NORMAL);
            return monoMedium;
        }
        if (monoRegular == null) monoRegular = loadRes(R.font.jbmono_regular, Typeface.NORMAL);
        return monoRegular;
    }

    /** The bundled code face, whatever the user picked. */
    public static Typeface mono() { return mono(400); }

    /** Give a TextView the app font, keeping whatever weight it already asks for. */
    public static void apply(TextView v) {
        if (v == null) return;
        Typeface cur = v.getTypeface();
        boolean isBold = cur != null && cur.isBold();
        v.setTypeface(isBold ? bold() : regular());
    }

    // ---- available families and downloads ------------------------------------------------

    /** True when the family is either inside the APK or already downloaded. */
    public static boolean available(Context c, String id) {
        return bundled(id, 400) != 0 || downloaded(c, id) != null;
    }

    /** "Bundled" or "Downloaded", for the picker. */
    public static String source(Context c, String id) {
        return bundled(id, 400) != 0 ? "Bundled" : downloaded(c, id) != null ? "Downloaded" : "Not downloaded";
    }

    public static File downloadDir(Context c) {
        File d = new File(c.getFilesDir(), "fonts");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** The downloaded file for a family, or null. */
    public static File downloaded(Context c, String id) {
        File d = new File(c.getFilesDir(), "fonts");
        for (String ext : new String[]{".ttf", ".otf"}) {
            File f = new File(d, id + ext);
            if (f.isFile() && f.length() > 0) return f;
        }
        return null;
    }

    /** Where a downloaded family is stored. */
    public static File target(Context c, String id, String url) {
        String ext = url != null && url.toLowerCase().endsWith(".otf") ? ".otf" : ".ttf";
        return new File(downloadDir(c), id + ext);
    }

    private static int bundled(String id, int weight) {
        if ("inter".equals(id)) {
            if (weight >= 700) return R.font.inter_bold;
            if (weight >= 600) return R.font.inter_semibold;
            if (weight >= 500) return R.font.inter_medium;
            return R.font.inter_regular;
        }
        if ("cairo".equals(id)) return R.font.cairo_ui;
        if ("amiri".equals(id)) return R.font.amiri_serif;
        if ("firacode".equals(id)) return R.font.firacode_regular;
        if ("robotomono".equals(id)) return R.font.robotomono_regular;
        if ("jbmono".equals(id)) {
            if (weight >= 700) return R.font.jbmono_bold;
            if (weight >= 500) return R.font.jbmono_medium;
            return R.font.jbmono_regular;
        }
        return 0;
    }

    private static Typeface loadRes(int res, int style) {
        if (res != 0) {
            try {
                Typeface t = App.strings().getResources().getFont(res);
                if (t != null) return t;
            } catch (Exception ignored) {
                // a broken/removed font must never crash the UI: fall back to the platform face
            }
        }
        return Typeface.create("sans-serif", style);
    }

    private static Typeface loadFile(File f, int style) {
        try {
            Typeface t = Typeface.createFromFile(f);
            if (t != null) return t;
        } catch (Exception ignored) {
            // a half-written download falls back to the bundled face
        }
        return loadRes(bundled("inter", 400), style);
    }

    // ---- the catalogue in assets/fonts/catalog.json -------------------------------------

    /** One catalogue entry: where a family comes from and what its bytes are expected to hash to. */
    public static final class Meta {
        public String id, label, url, sha256, file;
        public long size;
        public boolean bundled;
    }

    /** The catalogue id for a picker family ("sourcecodepro" -> "sourcecodepro_regular"). */
    public static String catalogId(String familyId) { return familyId + "_regular"; }

    /** Reads one entry out of assets/fonts/catalog.json, or null when it is not listed there. */
    public static Meta meta(Context c, String familyId) {
        String want = catalogId(familyId);
        String text;
        try {
            text = FileUtil.readAsset(c, "fonts/catalog.json");
        } catch (IOException e) {
            return null;
        }
        try {
            org.json.JSONObject root = new org.json.JSONObject(text);
            org.json.JSONArray a = root.optJSONArray("fonts");
            if (a == null) return null;
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                if (!want.equals(o.optString("id", ""))) continue;
                Meta m = new Meta();
                m.id = o.optString("id", familyId);
                m.label = o.optString("label", m.id);
                m.url = o.optString("url", "");
                m.sha256 = o.optString("sha256", "");
                m.file = o.optString("file", "");
                m.size = o.optLong("size", 0);
                m.bundled = o.optBoolean("bundled", false);
                return m;
            }
        } catch (org.json.JSONException ignored) {
            // a damaged catalogue must not break the settings screen
        }
        return null;
    }
}
