package com.ahmaeddev.studio.ai;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Html;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Prefs;
import com.ahmaeddev.studio.ide.ProjectRepo;
import com.ahmaeddev.studio.ide.Sheets;
import com.ahmaeddev.studio.ide.SubActivity;
import com.ahmaeddev.studio.ide.Ui;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** The assistant: a real conversation with a real model that can read and change this project. */
public class AiChatActivity extends SubActivity {
    public static final String EXTRA_PROJECT = "project";
    public static final String EXTRA_FILE = "file";
    public static final String EXTRA_PROMPT = "prompt";

    private static final int REQ_IMAGE = 4401;

    private com.ahmaeddev.studio.ide.Project project;
    private String openFile = "";
    private final List<AiMessage> thread = new ArrayList<>();
    private final boolean[] cancel = new boolean[1];
    private volatile boolean busy;
    private EditText input;
    private ImageButton send, stop, attach;
    private ScrollView scroll;
    private String attached;
    private TextView usage;
    private final List<String> pendingQuick = new ArrayList<>();

    @Override protected int contentLayout() { return R.layout.content_chat; }

    @Override protected String screenTitle() { return "AI assistant"; }

    @Override protected String screenSubtitle() {
        return AiProviders.describe(this).replace('\n', ' ');
    }

    @Override protected int actionIcon() { return R.drawable.ic_set; }

    @Override protected void onAction() {
        startActivity(new Intent(this, AiSettingsActivity.class));
    }

    @Override protected void onReady() {
        Intent from = getIntent();
        String id = from == null ? null : from.getStringExtra(EXTRA_PROJECT);
        project = id == null ? null : ProjectRepo.get().find(id);
        openFile = from == null ? "" : from.getStringExtra(EXTRA_FILE);
        if (project == null) {
            Ui.snack(this, "Open a project first: the assistant works on the project you are editing.");
            finish();
            return;
        }
        if (openFile == null) openFile = "";
        input = findViewById(R.id.chatInput);
        send = findViewById(R.id.chatSend);
        stop = findViewById(R.id.chatStop);
        attach = findViewById(R.id.chatAttach);
        scroll = findViewById(R.id.chatScroll);
        send.setOnClickListener(v -> submit());
        stop.setOnClickListener(v -> {
            cancel[0] = true;
            note("Stopping the answer ...");
        });
        attach.setOnClickListener(v -> pickImage());
        Ui.press(send, send, 0.9f);
        Ui.press(stop, stop, 0.9f);
        buildHead();
        greeting();
        String prompt = from == null ? null : from.getStringExtra(EXTRA_PROMPT);
        if (prompt != null && !prompt.trim().isEmpty()) {
            input.setText(prompt);
            submit();
        }
    }

    // ---- the screen ----------------------------------------------------------------------

    /** Provider, project and the quick asks a small screen benefits from. */
    private void buildHead() {
        LinearLayout head = findViewById(R.id.headSlot);
        head.removeAllViews();
        usage = new TextView(this);
        usage.setTextSize(12f);
        usage.setTextColor(ContextCompat.getColor(this, R.color.text2));
        int p = Ui.dp(this, 16);
        usage.setPadding(p, Ui.dp(this, 4), p, Ui.dp(this, 2));
        usage.setText(AiProviders.describe(this).replace('\n', ' ') + "\nProject: " + project.name
                + (openFile.isEmpty() ? "" : "\nFile: " + openFile));
        head.addView(usage);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 4));
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        hs.addView(bar, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        head.addView(hs);
        chip(bar, "Why is the build failing?", "Look at the IDE log and the last build output. Explain in plain"
                + " English why the build failed and what to change, then fix it if you can do it safely.");
        chip(bar, "Review " + (openFile.isEmpty() ? "the open file" : shortName(openFile)),
                "Review " + (openFile.isEmpty() ? "the main source file of this project" : openFile)
                        + " and list the real problems you find, worst first.");
        chip(bar, "What is in this project?", "List the structure of this project: modules, packages,"
                + " dependencies and where the entry point is.");
        chip(bar, "Add a library", "Ask me which library to add when I write my next message.");
    }

    private void chip(LinearLayout bar, String label, String prompt) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(13f);
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
        t.setTextColor(ContextCompat.getColor(this, R.color.text2));
        t.setBackgroundResource(R.drawable.bg_chip);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(Ui.dp(this, 8));
        t.setLayoutParams(lp);
        t.setOnClickListener(v -> {
            input.setText(prompt);
            input.setSelection(prompt.length());
        });
        bar.addView(t);
    }

    private void greeting() {
        bubble("assistant", "I can read the files of **" + project.name + "**, change them, search them, add"
                + " dependencies and run a real build.\n\nAsk in English, or pick one of the starting points above."
                + (openFile.isEmpty() ? "" : "\n\nThe editor has **" + openFile + "** open, so questions about it"
                + " need no extra words."));
    }

    // ---- talking -------------------------------------------------------------------------

    private void submit() {
        String text = input.getText().toString().trim();
        if (busy || text.isEmpty()) return;
        input.setText("");
        AiMessage m = AiMessage.user(text);
        m.imagePath = attached;
        attached = null;
        send(text, m);
    }

    private void send(final String shown, final AiMessage user) {
        thread.add(user);
        bubble("user", shown + (user.imagePath == null ? "" : "\n(one picture attached)"));
        busy = true;
        cancel[0] = false;
        paintBar();
        final com.ahmaeddev.studio.ide.Project open = project;
        final String file = openFile;
        new Thread(new Runnable() {
            @Override public void run() {
                boolean stopped = false;
                int steps = Math.max(1, Prefs.num(AiChatActivity.this, Prefs.AI_AGENT_STEPS, 4));
                for (int step = 0; step < steps && !stopped; step++) {
                    final List<AiMessage> send = window(file);
                    final TextView live = bubbleOnMain("assistant", "...");
                    final String[] shown2 = {""};
                    final Runnable[] paint = new Runnable[1];
                    final boolean[] posted = {false};
                    AiService.Reply r = AiService.chat(AiChatActivity.this, send, AiTools.schema(AiChatActivity.this),
                            new AiService.Watch() {
                                @Override public void onText(String chunk, String full) {
                                    shown2[0] = full;
                                    flush(paint, posted, live, full, false);
                                }

                                @Override public void onThinking(String chunk, String full) {
                                    flush(paint, posted, live, full, true);
                                }

                                @Override public void onTool(String name) {
                                    main.post(new Runnable() {
                                        @Override public void run() {
                                            drop(live);
                                        }
                                    });
                                }
                            }, cancel);
                    final AiService.Reply reply = r;
                    main.post(new Runnable() {
                        @Override public void run() {
                            drop(live);
                        }
                    });
                    if (reply.error != null && !reply.error.isEmpty()) {
                        bubbleOnMain("error", reply.error);
                        break;
                    }
                    if (reply.stopped) {
                        stopped = true;
                        if (!reply.text.trim().isEmpty()) bubbleOnMain("assistant", reply.text);
                        note("Stopped. " + (reply.inTokens + reply.outTokens > 0
                                ? "Tokens used: " + reply.inTokens + " in, " + reply.outTokens + " out."
                                : ""));
                        break;
                    }
                    if (!reply.text.trim().isEmpty()) bubbleOnMain("assistant", reply.text);
                    if (!reply.calls.isEmpty()) {
                        AiMessage asst = new AiMessage(AiMessage.ASSISTANT, reply.text);
                        asst.calls.addAll(reply.calls);
                        thread.add(asst);
                        for (AiMessage.Call call : reply.calls) {
                            if (cancel[0]) {
                                stopped = true;
                                break;
                            }
                            bubbleOnMain("tool", call.name + "  " + brief(call.args));
                            String out = AiTools.run(AiChatActivity.this, open, call.name, call.args,
                                    new AiTools.Sink() {
                                        @Override public void say(String text) {
                                            bubbleOnMain("tool", text);
                                        }
                                    });
                            thread.add(AiMessage.tool(call.id.isEmpty() ? "call_" + call.name : call.id,
                                    call.name, out));
                        }
                        continue;
                    }
                    if (reply.inTokens + reply.outTokens > 0) {
                        note("Tokens: " + reply.inTokens + " in, " + reply.outTokens + " out.");
                    }
                    break;
                }
                busy = false;
                main.post(new Runnable() {
                    @Override public void run() {
                        paintBar();
                        usage.setText(AiProviders.describe(AiChatActivity.this).replace('\n', ' ')
                                + "\nProject: " + project.name
                                + (openFile.isEmpty() ? "" : "\nFile: " + openFile)
                                + "\nMessages kept: " + thread.size());
                    }
                });
            }
        }).start();
    }

    /** Only what the model may see: the instructions, then the last few turns. */
    private List<AiMessage> window(String file) {
        List<AiMessage> out = new ArrayList<>();
        out.add(AiMessage.system(AiPrompt.system(this, com.ahmaeddev.studio.ide.Engine.project(this, project), file)));
        int limit = AiPrompt.historyLimit(this);
        int from = Math.max(0, thread.size() - limit);
        for (int i = from; i < thread.size(); i++) out.add(thread.get(i));
        return out;
    }

    private void flush(final Runnable[] paint, final boolean[] posted, final TextView live, final String full,
                       final boolean thinking) {
        final String text = full;
        if (posted[0]) return;
        posted[0] = true;
        main.post(new Runnable() {
            @Override public void run() {
                posted[0] = false;
                if (live.getParent() == null) return;
                live.setText(render(text));
                live.setTextColor(ContextCompat.getColor(AiChatActivity.this,
                        thinking ? R.color.text2 : R.color.text));
                scroll.post(new Runnable() {
                    @Override public void run() {
                        scroll.fullScroll(View.FOCUS_DOWN);
                    }
                });
            }
        });
    }

    private void note(String text) {
        if (text == null || text.isEmpty()) return;
        final String t = text;
        main.post(new Runnable() {
            @Override public void run() {
                bubble("note", t);
            }
        });
    }

    // ---- bubbles -------------------------------------------------------------------------

    /** A bubble created on the main thread, so a background turn can still put words on the screen. */
    private TextView bubbleOnMain(String kind, String text) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return bubble(kind, text);
        final TextView[] out = new TextView[1];
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        main.post(new Runnable() {
            @Override public void run() {
                out[0] = bubble(kind, text);
                latch.countDown();
            }
        });
        try {
            latch.await(3, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Throwable ignored) {
            return null;
        }
        return out[0];
    }

    private void drop(final TextView v) {
        if (v != null && v.getParent() != null) ((LinearLayout) v.getParent()).removeView(v);
    }

    private TextView bubble(String kind, String text) {
        final TextView t = new TextView(this);
        t.setText(render(text));
        t.setTextSize(14f);
        t.setTextIsSelectable(true);
        int pad = Ui.dp(this, 12);
        t.setPadding(pad, pad, pad, pad);
        int color;
        if ("user".equals(kind)) {
            t.setBackgroundResource(R.drawable.bg_qa_main);
            color = R.color.text;
        } else if ("error".equals(kind)) {
            t.setBackgroundResource(R.drawable.bg_qa);
            color = R.color.err;
        } else if ("tool".equals(kind)) {
            t.setBackgroundResource(R.drawable.bg_chip);
            color = R.color.text2;
            t.setTextSize(12f);
            t.setTypeface(Ui.mono(this, 400));
        } else if ("note".equals(kind)) {
            t.setBackgroundResource(R.drawable.bg_chip);
            color = R.color.text2;
            t.setTextSize(12f);
        } else {
            t.setBackgroundResource(R.drawable.bg_qa);
            color = R.color.text;
        }
        t.setTextColor(ContextCompat.getColor(this, color));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 8);
        if ("user".equals(kind)) lp.setMarginStart(Ui.dp(this, 28));
        else lp.setMarginEnd(Ui.dp(this, 16));
        t.setLayoutParams(lp);
        list.addView(t);
        scroll.post(new Runnable() {
            @Override public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        });
        return t;
    }

    /** Markdown in, readable text out: the model writes in Markdown and the screen renders it. */
    private CharSequence render(String text) {
        if (text == null) return "";
        try {
            return Html.fromHtml(com.ahmaeddev.studio.assist.Markdown.toHtml(text), Html.FROM_HTML_MODE_COMPACT);
        } catch (Throwable t) {
            return text;
        }
    }

    // ---- the picture ---------------------------------------------------------------------

    private void pickImage() {
        Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
        pick.setType("image/*");
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(pick, "Pick a picture"), REQ_IMAGE);
        } catch (Throwable t) {
            Ui.snack(this, "No gallery app answered the request to pick a picture.");
        }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != REQ_IMAGE || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            File dir = new File(getCacheDir(), "ai-images");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("no cache folder");
            File out = new File(dir, "attach-" + System.currentTimeMillis() + ".jpg");
            java.io.InputStream in = getContentResolver().openInputStream(uri);
            FileUtil.copyStreamToFile(in, out);
            attached = out.getPath();
            Ui.snack(this, "Picture attached to the next message (" + FileUtil.human(out.length()) + ").");
        } catch (Throwable t) {
            Ui.snack(this, "That picture could not be read: " + t);
        }
    }

    // ---- small helpers -------------------------------------------------------------------

    private void paintBar() {
        send.setEnabled(!busy);
        send.setAlpha(busy ? 0.4f : 1f);
        stop.setVisibility(busy ? View.VISIBLE : View.GONE);
    }

    private String brief(String args) {
        if (args == null || args.isEmpty()) return "";
        String s = args.replace('\n', ' ');
        return s.length() > 90 ? s.substring(0, 90) + "…" : s;
    }

    private String shortName(String path) {
        int i = path.lastIndexOf('/');
        return i < 0 ? path : path.substring(i + 1);
    }
}
