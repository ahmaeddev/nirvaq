package com.ahmaeddev.studio.ai;

import android.widget.LinearLayout;

import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.core.Prefs;
import com.ahmaeddev.studio.ide.SettingsBase;
import com.ahmaeddev.studio.ide.Sheets;
import com.ahmaeddev.studio.ide.Ui;

import java.util.ArrayList;
import java.util.List;

/** Where the assistant points, and how it behaves while it works on the project. */
public class AiSettingsActivity extends SettingsBase {

    private static final int[] STEPS = {1, 2, 4, 8};
    private static final String[] STEP_LABELS = {"One round", "Two rounds", "Four rounds", "Eight rounds"};
    private static final int[] HEAT = {10, 30, 60};
    private static final String[] HEAT_LABELS = {"Precise", "Balanced", "Creative"};
    private static final int[] CTX = {0, 1, 2};
    private static final String[] CTX_LABELS = {"Small (6 turns)", "Medium (16 turns)", "Large (40 turns)"};
    private static final int[] IMG = {512, 1024, 1568};
    private static final String[] IMG_LABELS = {"512 px", "1024 px", "1568 px"};

    @Override protected String screenTitle() { return "AI assistant"; }

    @Override protected String screenSubtitle() {
        return "The endpoint the assistant talks to, and how it works on this project.";
    }

    @Override protected void onReady() { populate(); }

    /** Every row is built against the provider that is chosen right now, so a change rebuilds the screen. */
    private void populate() {
        list.removeAllViews();
        final AiProviders.Provider p = AiProviders.current(this);

        label(list, "Endpoint");
        LinearLayout connect = card();
        choice(connect, R.drawable.ic_bolt, 0, "Provider", AiProviders.labels(),
                this::providerIndex,
                i -> {
                    AiProviders.select(this, AiProviders.all().get(i));
                    populate();
                });
        text(connect, R.drawable.ic_tag, 1, "Model", "the exact model name the endpoint serves",
                () -> AiProviders.modelFor(this, p),
                v -> AiProviders.setModel(this, p, v), null);
        text(connect, R.drawable.ic_link, 2, "Endpoint", "https://host/v1",
                () -> AiProviders.baseFor(this, p),
                v -> AiProviders.setBase(this, p, v), null);
        text(connect, R.drawable.ic_person, 3, p.key ? "API key" : "API key (not needed here)",
                p.key ? "paste a key for " + p.label : "this endpoint runs without a key",
                () -> AiProviders.keyFor(this, p),
                v -> AiProviders.setKey(this, p, v), null);
        action(connect, R.drawable.ic_search, 0, "Test the connection",
                p.local ? p.note : "Sends one short question and shows the real answer", false, this::test);

        label(list, "How it works");
        LinearLayout work = card();
        sw(work, R.drawable.ic_term, 1, "Stream the answer", "Words appear while the model is still writing",
                () -> Prefs.bool(this, Prefs.AI_STREAM, true),
                v -> Prefs.put(this, Prefs.AI_STREAM, v));
        choice(work, R.drawable.ic_history, 2, "Tool rounds", STEP_LABELS, this::stepsIndex,
                i -> Prefs.put(this, Prefs.AI_AGENT_STEPS, STEPS[i]));
        choice(work, R.drawable.ic_theme, 3, "Temperature", HEAT_LABELS, this::heatIndex,
                i -> Prefs.put(this, Prefs.AI_TEMP, HEAT[i]));
        text(work, R.drawable.ic_layers, 0, "Reply size limit", "0 lets the endpoint decide",
                () -> String.valueOf(Prefs.num(this, Prefs.AI_MAXTOK, 0)),
                v -> Prefs.put(this, Prefs.AI_MAXTOK, number(v, 0)),
                t -> {
                    String bad = numeric(t);
                    if (bad != null) return bad;
                    return null;
                });
        choice(work, R.drawable.ic_book, 1, "Conversation sent", CTX_LABELS, this::ctxIndex,
                i -> Prefs.put(this, Prefs.AI_CTX, CTX[i]));

        label(list, "Context of this project");
        LinearLayout ctx = card();
        choice(ctx, R.drawable.ic_image, 0, "Pictures", IMG_LABELS, this::imgIndex,
                i -> Prefs.put(this, Prefs.AI_IMG_MAX, IMG[i]));
        text(ctx, R.drawable.ic_edit, 1, "Standing instructions", "extra rules sent with every question",
                () -> Prefs.str(this, Prefs.AI_EXTRA, ""),
                v -> Prefs.put(this, Prefs.AI_EXTRA, v), null);
        action(ctx, R.drawable.ic_trash, 2, "Remove every saved key", "the keys stay on this device only", true,
                this::clearKeys);
    }

    // ---- values --------------------------------------------------------------------------

    private int providerIndex() {
        List<AiProviders.Provider> all = AiProviders.all();
        return Math.max(0, all.indexOf(AiProviders.current(this)));
    }

    private void test() {
        final AiProviders.Provider p = AiProviders.current(this);
        Ui.snack(this, "Asking " + p.label + " ...");
        new Thread(new Runnable() {
            @Override public void run() {
                List<AiMessage> ask = new ArrayList<>();
                ask.add(AiMessage.system("You are a connection test. Answer with one word."));
                ask.add(AiMessage.user("Reply with exactly: ready"));
                final AiService.Reply r = AiService.chat(AiSettingsActivity.this, ask, null, null, null);
                final String answer;
                if (r.error != null && !r.error.isEmpty()) answer = r.error;
                else {
                    String t = r.text.trim();
                    if (t.isEmpty()) t = "(the endpoint answered with no words)";
                    answer = "It answered: " + (t.length() > 120 ? t.substring(0, 120) + "…" : t);
                }
                main.post(new Runnable() {
                    @Override public void run() {
                        Ui.snack(AiSettingsActivity.this, answer.replace('\n', ' '));
                    }
                });
            }
        }).start();
    }

    private void clearKeys() {
        for (AiProviders.Provider p : AiProviders.all()) AiProviders.setKey(this, p, "");
        Ui.snack(this, "Every saved API key was removed from this device.");
        populate();
    }

    private int stepsIndex() {
        int v = Prefs.num(this, Prefs.AI_AGENT_STEPS, 4);
        for (int i = 0; i < STEPS.length; i++) if (STEPS[i] == v) return i;
        return 2;
    }

    private int heatIndex() {
        int v = Prefs.num(this, Prefs.AI_TEMP, 30);
        for (int i = 0; i < HEAT.length; i++) if (HEAT[i] == v) return i;
        return 1;
    }

    private int ctxIndex() {
        int v = Prefs.num(this, Prefs.AI_CTX, 1);
        for (int i = 0; i < CTX.length; i++) if (CTX[i] == v) return i;
        return 1;
    }

    private int imgIndex() {
        int v = Prefs.num(this, Prefs.AI_IMG_MAX, 1024);
        for (int i = 0; i < IMG.length; i++) if (IMG[i] == v) return i;
        return 1;
    }

    static String numeric(String text) {
        try {
            int v = Integer.parseInt((text == null ? "" : text).trim());
            return v < 0 || v > 100000 ? "Use a number between 0 and 100000" : null;
        } catch (Throwable t) {
            return "Use a whole number, 0 for the endpoint's own default";
        }
    }

    static int number(String text, int fallback) {
        try {
            return Integer.parseInt((text == null ? "" : text).trim());
        } catch (Throwable t) {
            return fallback;
        }
    }
}
