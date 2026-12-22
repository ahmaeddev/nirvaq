package com.ahmaeddev.studio.ai;

import android.content.Context;

import com.ahmaeddev.studio.core.Prefs;

import java.util.ArrayList;
import java.util.List;

/**
 * The models this assistant can talk to. Every one of them speaks the OpenAI chat protocol, so a
 * single client reaches the hosted services, the OpenAI-compatible gateways and a server running
 * on this device or on the local network.
 */
public final class AiProviders {
    private AiProviders() {}

    public static final class Provider {
        public final String id, label, base, model, note;
        public final boolean key, local;

        Provider(String id, String label, String base, String model, boolean key, boolean local, String note) {
            this.id = id;
            this.label = label;
            this.base = base;
            this.model = model;
            this.key = key;
            this.local = local;
            this.note = note;
        }
    }

    private static final List<Provider> ALL = new ArrayList<>();

    static {
        ALL.add(new Provider("openai", "OpenAI", "https://api.openai.com/v1", "gpt-4o-mini", true, false,
                "platform.openai.com"));
        ALL.add(new Provider("gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai",
                "gemini-2.0-flash", true, false, "aistudio.google.com"));
        ALL.add(new Provider("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini",
                true, false, "openrouter.ai/keys"));
        ALL.add(new Provider("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", true, false,
                "platform.deepseek.com"));
        ALL.add(new Provider("kimi", "Moonshot Kimi", "https://api.moonshot.cn/v1", "kimi-k2-0711-preview", true,
                false, "platform.moonshot.cn"));
        ALL.add(new Provider("groq", "Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", true,
                false, "console.groq.com"));
        ALL.add(new Provider("mistral", "Mistral", "https://api.mistral.ai/v1", "mistral-large-latest", true, false,
                "console.mistral.ai"));
        ALL.add(new Provider("ollama", "Local Ollama", "http://127.0.0.1:11434/v1", "llama3.1", false, true,
                "ollama.com: no key, no internet"));
        ALL.add(new Provider("lmstudio", "Local LM Studio", "http://127.0.0.1:1234/v1", "local-model", false, true,
                "lmstudio.ai: no key, no internet"));
        ALL.add(new Provider("custom", "Custom endpoint", "", "", false, false,
                "any OpenAI-compatible server you name"));
    }

    public static List<Provider> all() { return ALL; }

    public static String[] labels() {
        List<String> l = new ArrayList<>();
        for (Provider p : ALL) l.add(p.label);
        return l.toArray(new String[0]);
    }

    public static Provider byId(String id) {
        for (Provider p : ALL) if (p.id.equals(id)) return p;
        return ALL.get(0);
    }

    public static Provider current(Context c) { return byId(Prefs.str(c, Prefs.AI_PROVIDER, "openai")); }

    public static void select(Context c, Provider p) { Prefs.put(c, Prefs.AI_PROVIDER, p.id); }

    public static String keyFor(Context c, Provider p) { return Prefs.str(c, "ai_key_" + p.id, ""); }

    public static void setKey(Context c, Provider p, String k) { Prefs.put(c, "ai_key_" + p.id, k); }

    public static String modelFor(Context c, Provider p) {
        String m = Prefs.str(c, "ai_model_" + p.id, "");
        return m.isEmpty() ? p.model : m;
    }

    public static void setModel(Context c, Provider p, String m) { Prefs.put(c, "ai_model_" + p.id, m); }

    public static String baseFor(Context c, Provider p) {
        String b = Prefs.str(c, "ai_base_" + p.id, "");
        return b.isEmpty() ? p.base : b;
    }

    public static void setBase(Context c, Provider p, String b) { Prefs.put(c, "ai_base_" + p.id, b); }

    /** The models each provider is known to serve, offered as choices but not enforced. */
    public static String[] models(Provider p) {
        if ("openai".equals(p.id)) return new String[]{"gpt-4o-mini", "gpt-4o", "gpt-4.1-mini", "o4-mini"};
        if ("gemini".equals(p.id)) return new String[]{"gemini-2.0-flash", "gemini-2.5-flash", "gemini-2.5-pro"};
        if ("openrouter".equals(p.id)) return new String[]{"openai/gpt-4o-mini", "anthropic/claude-sonnet-4",
                "google/gemini-2.5-flash", "deepseek/deepseek-chat"};
        if ("deepseek".equals(p.id)) return new String[]{"deepseek-chat", "deepseek-reasoner"};
        if ("kimi".equals(p.id)) return new String[]{"kimi-k2-0711-preview", "moonshot-v1-128k"};
        if ("groq".equals(p.id)) return new String[]{"llama-3.3-70b-versatile", "llama-3.1-8b-instant",
                "qwen/qwen3-32b"};
        if ("mistral".equals(p.id)) return new String[]{"mistral-large-latest", "mistral-small-latest"};
        if ("ollama".equals(p.id)) return new String[]{"llama3.1", "qwen2.5-coder", "gemma3", "phi3"};
        if ("lmstudio".equals(p.id)) return new String[]{"local-model"};
        return new String[]{};
    }

    /** One honest line for a settings row: endpoint, model and whether it still needs a key. */
    public static String describe(Context c) {
        Provider p = current(c);
        String base = baseFor(c, p);
        String where = base.isEmpty() ? "no endpoint set" : base;
        String key = p.key && keyFor(c, p).trim().isEmpty() ? "key missing" : "ready";
        return p.label + " \u00B7 " + modelFor(c, p) + "\n" + where + " \u00B7 " + key;
    }
}
