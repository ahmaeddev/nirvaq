package com.ahmaeddev.studio.store;

import android.content.Context;

import com.ahmaeddev.studio.core.FileUtil;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Reviews live on this device only.
 *
 * <p>The store has no server, so there is nothing to aggregate: what you write is yours, kept in a
 * JSON file in the app's folder. A shared rating would need a backend and moderation, and showing
 * invented ones would be worse than showing none.</p>
 */
public final class Reviews {
    private Reviews() {}

    private static File file(Context c) {
        return new File(c.getFilesDir(), "store_reviews.json");
    }

    private static JSONObject load(Context c) {
        try {
            File f = file(c);
            if (!f.isFile()) return new JSONObject();
            return new JSONObject(FileUtil.readText(f));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    public static void add(Context c, String repo, String text) {
        try {
            JSONObject all = load(c);
            JSONArray arr = all.optJSONArray(repo);
            if (arr == null) arr = new JSONArray();
            JSONObject r = new JSONObject();
            r.put("t", text);
            r.put("d", new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()));
            arr.put(r);
            all.put(repo, arr);
            FileUtil.writeText(file(c), all.toString());
        } catch (Exception ignored) {
        }
    }

    public static int count(Context c, String repo) {
        JSONArray arr = load(c).optJSONArray(repo);
        return arr == null ? 0 : arr.length();
    }

    /** "2026-12-15 — the text", newest last. */
    public static List<String> list(Context c, String repo) {
        List<String> out = new ArrayList<>();
        JSONArray arr = load(c).optJSONArray(repo);
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject r = arr.optJSONObject(i);
            if (r == null) continue;
            out.add(r.optString("d") + " — " + r.optString("t"));
        }
        return out;
    }
}
