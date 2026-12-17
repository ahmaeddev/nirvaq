package com.ahmaeddev.studio.build;

import android.content.Context;

import com.ahmaeddev.studio.core.FileUtil;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The fix knowledge base: 35 rules loaded from {@code assets/fixrules.json}.
 *
 * <p>Keeping the rules in data rather than in code means a new error can be taught to the app
 * without rebuilding it, and every rule carries a confidence so only the ones we are sure about
 * are applied silently. A rule that matches but cannot be applied is reported as a hint.</p>
 */
public final class FixRules {
    private FixRules() {}

    public static final class Rule {
        public String id, source, match, confidenceText;
        public double confidence;
        public Pattern pattern;
        public final List<Action> actions = new ArrayList<>();
    }

    public static final class Action {
        public String action, symbol, pkg, type, name, value, text;
    }

    private static List<Rule> cache;

    public static synchronized List<Rule> load(Context c) {
        if (cache != null) return cache;
        List<Rule> out = new ArrayList<>();
        try {
            String json = FileUtil.readAsset(c, "fixrules.json");
            JSONObject root = new JSONObject(json);
            JSONArray rules = root.optJSONArray("rules");
            for (int i = 0; rules != null && i < rules.length(); i++) {
                JSONObject o = rules.getJSONObject(i);
                Rule r = new Rule();
                r.id = o.optString("id");
                r.source = o.optString("source");
                r.match = o.optString("match");
                r.confidence = o.optDouble("confidence", 0.5);
                r.pattern = Pattern.compile(r.match);
                JSONArray acts = o.optJSONArray("fix");
                for (int k = 0; acts != null && k < acts.length(); k++) {
                    JSONObject a = acts.getJSONObject(k);
                    Action ac = new Action();
                    ac.action = a.optString("action");
                    ac.symbol = a.optString("symbol");
                    ac.pkg = a.optString("package");
                    ac.type = a.optString("type");
                    ac.name = a.optString("name");
                    ac.value = a.optString("value");
                    ac.text = a.optString("text");
                    r.actions.add(ac);
                }
                out.add(r);
            }
        } catch (Exception ignored) {
        }
        cache = out;
        return out;
    }

    /** The first rule that recognises this message, or null. */
    public static Rule first(Context c, String message) {
        if (message == null) return null;
        for (Rule r : load(c)) {
            if (r.pattern.matcher(message).find()) return r;
        }
        return null;
    }

    /** Replaces $1…$n in an action field with the regex groups of the message. */
    public static String expand(String template, Matcher m) {
        if (template == null || template.isEmpty() || m == null) return template;
        String out = template;
        for (int g = 1; g <= m.groupCount(); g++) {
            String v = m.group(g);
            if (v != null) out = out.replace("$" + g, v);
        }
        return out;
    }
}
