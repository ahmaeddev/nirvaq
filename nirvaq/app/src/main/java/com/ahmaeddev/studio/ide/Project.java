package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import org.json.JSONException;
import org.json.JSONObject;

public class Project {
    public static final String READY = "ready";
    public static final String BUILDING = "building";
    public static final String FAILED = "failed";

    public String id;
    public String name;

    /** The engine project this row stands for (com.ahmaeddev.studio.core.Project). */
    public transient com.ahmaeddev.studio.core.Project core;
    /** Where {@link ProjectRepo#remove(String)} parked the folder, so Undo can put it back. */
    public transient String trashPath;
    public String pkg;
    public String language = "Kotlin";
    public String branch = "main";
    public String status = READY;
    public long opened;
    public int tile;
    public String glyph = "phone";
    public boolean hasIcon;
    public long iconStamp;

    public String templateId = "empty";
    public int minSdk = 24;
    public int targetSdk = 36;
    public int compileSdk = 36;
    public String versionName = "1.0.0";
    public int versionCode = 1;
    public String location = "";
    public boolean kts = true;
    public boolean viewBinding = true;
    public boolean git = true;

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id).put("name", name).put("pkg", pkg).put("language", language)
                .put("branch", branch).put("status", status).put("opened", opened)
                .put("tile", tile).put("glyph", glyph).put("hasIcon", hasIcon)
                .put("iconStamp", iconStamp).put("templateId", templateId)
                .put("minSdk", minSdk).put("targetSdk", targetSdk).put("compileSdk", compileSdk)
                .put("versionName", versionName).put("versionCode", versionCode)
                .put("location", location).put("kts", kts).put("vb", viewBinding).put("git", git);
        return o;
    }

    public static Project fromJson(JSONObject o) {
        Project p = new Project();
        p.id = o.optString("id");
        p.name = o.optString("name");
        p.pkg = o.optString("pkg");
        p.language = o.optString("language", "Kotlin");
        p.branch = o.optString("branch", "");
        p.status = o.optString("status", READY);
        p.opened = o.optLong("opened");
        p.tile = o.optInt("tile");
        p.glyph = o.optString("glyph", "phone");
        p.hasIcon = o.optBoolean("hasIcon");
        p.iconStamp = o.optLong("iconStamp");
        p.templateId = o.optString("templateId", "empty");
        p.minSdk = o.optInt("minSdk", 24);
        p.targetSdk = o.optInt("targetSdk", 36);
        p.compileSdk = o.optInt("compileSdk", 36);
        p.versionName = o.optString("versionName", "1.0.0");
        p.versionCode = o.optInt("versionCode", 1);
        p.location = o.optString("location", "");
        p.kts = o.optBoolean("kts", true);
        p.viewBinding = o.optBoolean("vb", true);
        p.git = o.optBoolean("git", true);
        return p;
    }
}
