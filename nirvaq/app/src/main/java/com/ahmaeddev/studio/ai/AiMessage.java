package com.ahmaeddev.studio.ai;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;

import com.ahmaeddev.studio.core.Prefs;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** One turn of the conversation: what the user said, what the model answered, or a tool result. */
public final class AiMessage {
    public static final String SYSTEM = "system", USER = "user", ASSISTANT = "assistant", TOOL = "tool";

    public static final class Call {
        public String id = "";
        public String name = "";
        public String args = "";
    }

    public String role = USER;
    public String content = "";
    public String toolCallId;
    public String name;
    public final List<Call> calls = new ArrayList<>();
    /** A picture the user attached, sent to a model that accepts images. */
    public String imagePath;

    public AiMessage() {}

    public AiMessage(String role, String content) {
        this.role = role;
        this.content = content;
    }

    public static AiMessage system(String text) { return new AiMessage(SYSTEM, text); }

    public static AiMessage user(String text) { return new AiMessage(USER, text); }

    public static AiMessage tool(String callId, String name, String text) {
        AiMessage m = new AiMessage(TOOL, text);
        m.toolCallId = callId;
        m.name = name;
        return m;
    }

    public boolean hasCalls() { return !calls.isEmpty(); }

    /** The wire form of this turn, in the shape the chat protocol expects. */
    public JSONObject json(Context c) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("role", role);
        if (toolCallId != null) o.put("tool_call_id", toolCallId);
        if (name != null) o.put("name", name);
        if (TOOL.equals(role)) {
            o.put("content", content);
            return o;
        }
        String image = imageUrl(c);
        if (image != null) {
            JSONArray parts = new JSONArray();
            if (!content.isEmpty()) {
                parts.put(new JSONObject().put("type", "text").put("text", content));
            }
            parts.put(new JSONObject().put("type", "image_url")
                    .put("image_url", new JSONObject().put("url", image)));
            o.put("content", parts);
        } else if (calls.isEmpty()) {
            o.put("content", content);
        } else {
            JSONArray arr = new JSONArray();
            for (Call cl : calls) {
                arr.put(new JSONObject().put("id", cl.id).put("type", "function")
                        .put("function", new JSONObject().put("name", cl.name).put("arguments", cl.args)));
            }
            o.put("tool_calls", arr);
            o.put("content", content.isEmpty() ? JSONObject.NULL : (Object) content);
        }
        return o;
    }

    /** The attached picture as a data URL, already scaled down, or null when there is none. */
    private String imageUrl(Context c) {
        if (imagePath == null || imagePath.isEmpty()) return null;
        File f = new File(imagePath);
        if (!f.isFile()) return null;
        try {
            Bitmap b = BitmapFactory.decodeFile(f.getPath());
            if (b == null) return null;
            int max = Math.max(256, Prefs.num(c, Prefs.AI_IMG_MAX, 1024));
            int longest = Math.max(b.getWidth(), b.getHeight());
            if (longest > max) {
                float scale = (float) max / longest;
                Bitmap small = Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * scale),
                        Math.round(b.getHeight() * scale), true);
                if (small != b) b.recycle();
                b = small;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.JPEG, 85, out);
            b.recycle();
            return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable t) {
            return null;
        }
    }
}
