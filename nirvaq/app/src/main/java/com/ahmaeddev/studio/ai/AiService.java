package com.ahmaeddev.studio.ai;

import android.content.Context;

import com.ahmaeddev.studio.core.Net;
import com.ahmaeddev.studio.core.Prefs;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Talks to the chosen model over the OpenAI chat protocol, streaming when the provider does. */
public final class AiService {
    private AiService() {}

    public static final class Reply {
        public String text = "";
        public String thinking = "";
        public String error;
        public boolean stopped;
        public int inTokens, outTokens;
        public final List<AiMessage.Call> calls = new ArrayList<>();
    }

    /** Reads the answer as it arrives, so the screen grows while the model is still writing. */
    public interface Watch {
        void onText(String chunk, String full);

        void onThinking(String chunk, String full);

        void onTool(String name);
    }

    public static Reply chat(Context c, List<AiMessage> messages, String tools, Watch w, boolean[] cancel) {
        Reply r = new Reply();
        AiProviders.Provider p = AiProviders.current(c);
        String base = AiProviders.baseFor(c, p).trim();
        if (base.isEmpty()) {
            r.error = "No endpoint is set for " + p.label + ". Open AI assistant settings and add one.";
            return r;
        }
        String url = (base.endsWith("/") ? base : base + "/") + "chat/completions";
        String key = AiProviders.keyFor(c, p).trim();
        if (p.key && key.isEmpty()) {
            r.error = p.label + " needs an API key. Open AI assistant settings and paste one.";
            return r;
        }
        String model = AiProviders.modelFor(c, p);
        if (model.trim().isEmpty()) {
            r.error = "No model is chosen for " + p.label + ".";
            return r;
        }
        boolean stream = Prefs.bool(c, Prefs.AI_STREAM, true);
        JSONObject body = new JSONObject();
        try {
            body.put("model", model.trim());
            body.put("stream", stream);
            JSONArray arr = new JSONArray();
            for (AiMessage m : messages) arr.put(m.json(c));
            body.put("messages", arr);
            body.put("temperature", (double) (Prefs.num(c, Prefs.AI_TEMP, 30) / 100f));
            int maxTok = Prefs.num(c, Prefs.AI_MAXTOK, 0);
            if (maxTok > 0) body.put("max_tokens", maxTok);
            if (tools != null && !tools.isEmpty()) {
                body.put("tools", new JSONArray(tools));
                body.put("tool_choice", "auto");
            }
        } catch (Throwable t) {
            r.error = "Cannot put the request together: " + t;
            return r;
        }
        String[] headers = key.isEmpty() ? new String[]{} : new String[]{"Authorization", "Bearer " + key};
        final Map<Integer, AiMessage.Call> partial = new LinkedHashMap<>();
        try {
            if (stream) {
                Net.postStream(url, headers, body.toString(), new Net.Line() {
                    @Override public void onLine(String line) {
                        if (cancel != null && cancel[0]) throw new RuntimeException("stopped");
                        read(line, r, partial, w);
                    }
                });
            } else {
                read(Net.post(url, headers, body.toString()), r, partial, w);
            }
        } catch (Throwable t) {
            if (cancel != null && cancel[0]) r.stopped = true;
            else r.error = explain(t, p);
        }
        for (AiMessage.Call call : partial.values()) {
            if (call.args.isEmpty()) call.args = "{}";
            r.calls.add(call);
        }
        if (r.error == null && !r.stopped && r.text.isEmpty() && r.calls.isEmpty()) {
            r.error = "The model sent an empty answer.";
        }
        return r;
    }

    /** One line of a server-sent-event stream, or a whole body from a provider that does not stream. */
    private static void read(String line, Reply r, Map<Integer, AiMessage.Call> partial, Watch w) {
        if (line == null) return;
        String s = line.trim();
        if (s.isEmpty() || s.startsWith(":")) return;
        if (s.startsWith("data:")) {
            String payload = s.substring(5).trim();
            if (payload.startsWith("[DONE")) return;
            readJson(payload, r, partial, w);
            return;
        }
        if (s.startsWith("{")) readJson(s, r, partial, w);
    }

    private static void readJson(String text, Reply r, Map<Integer, AiMessage.Call> partial, Watch w) {
        try {
            JSONObject o = new JSONObject(text);
            JSONObject err = o.optJSONObject("error");
            if (err != null) {
                r.error = err.optString("message", err.toString());
                return;
            }
            if (o.has("error") && r.error == null) r.error = o.optString("error", "");
            JSONObject usage = o.optJSONObject("usage");
            if (usage != null) {
                r.inTokens = usage.optInt("prompt_tokens", r.inTokens);
                r.outTokens = usage.optInt("completion_tokens", r.outTokens);
            }
            JSONArray choices = o.optJSONArray("choices");
            if (choices == null || choices.length() == 0) return;
            JSONObject choice = choices.optJSONObject(0);
            if (choice == null) return;
            JSONObject delta = choice.optJSONObject("delta");
            JSONObject msg = delta != null ? delta : choice.optJSONObject("message");
            if (msg == null) return;
            String content = msg.optString("content", "");
            if (!content.isEmpty()) {
                r.text += content;
                if (w != null) w.onText(content, r.text);
            }
            String reasoning = msg.optString("reasoning_content", "");
            if (reasoning.isEmpty()) reasoning = msg.optString("reasoning", "");
            if (!reasoning.isEmpty()) {
                r.thinking += reasoning;
                if (w != null) w.onThinking(reasoning, r.thinking);
            }
            JSONArray calls = msg.optJSONArray("tool_calls");
            if (calls == null) return;
            for (int i = 0; i < calls.length(); i++) {
                JSONObject tc = calls.optJSONObject(i);
                if (tc == null) continue;
                int idx = tc.optInt("index", i);
                AiMessage.Call call = partial.get(idx);
                if (call == null) {
                    call = new AiMessage.Call();
                    partial.put(idx, call);
                }
                String id = tc.optString("id", "");
                if (!id.isEmpty()) call.id = id;
                JSONObject fn = tc.optJSONObject("function");
                if (fn == null) continue;
                String name = fn.optString("name", "");
                if (!name.isEmpty() && !name.equals(call.name)) {
                    call.name = name;
                    if (w != null) w.onTool(name);
                }
                String args = fn.optString("arguments", "");
                if (!args.isEmpty()) call.args += args;
            }
        } catch (Throwable ignored) {
            // a malformed line is skipped: the stream keeps its own shape
        }
    }

    /** A failure the user can act on, with the provider's own words kept as they are. */
    private static String explain(Throwable t, AiProviders.Provider p) {
        String m = t.getMessage() == null ? t.toString() : t.getMessage();
        if (t instanceof java.net.UnknownHostException || m.contains("Unable to resolve host")
                || m.contains("Failed to connect") || m.contains("ECONNREFUSED") || m.contains("ConnectException")) {
            if (p.local) {
                return "Cannot reach the local server (" + p.note + ").\n\n"
                        + "Start it on this device or on the same network, then check its address in AI assistant settings.";
            }
            return "Cannot reach " + p.label + ": the device has no working internet right now.\n\n" + m;
        }
        if (m.contains("HTTP 401") || m.contains("HTTP 403")) {
            return p.label + " rejected the API key (HTTP 401/403).\n\nPaste a fresh key in AI assistant settings.";
        }
        if (m.contains("HTTP 404")) {
            return p.label + " answered 404: the endpoint or the model name is wrong.\n\n" + m;
        }
        if (m.contains("HTTP 429")) {
            return p.label + " says the account is over its rate limit (HTTP 429). Wait, or pick another model.";
        }
        if (m.contains("stopped")) return "";
        return m;
    }
}
