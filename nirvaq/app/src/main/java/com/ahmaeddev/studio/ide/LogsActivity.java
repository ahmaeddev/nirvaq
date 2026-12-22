package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/** App log viewer: level filter, system logcat of this app, copy, share and clear. */
public class LogsActivity extends SubActivity {

    private static final String[] NAMES = {"All", "Debug", "Info", "Warn", "Error", "System"};
    private static final int[] COLORS = {0xFF8A8F9C, 0xFF7CC0FF, 0xFF8BD49C, 0xFFF2B26B, 0xFFFF6B7A};

    private int filter = 0;
    private TextView body;
    private TextView[] chips = new TextView[NAMES.length];
    private String shown = "";

    @Override protected int contentLayout() { return R.layout.content_list; }
    @Override protected String screenTitle() { return "Logs"; }
    @Override protected String screenSubtitle() { return "Errors, debug output and build events"; }
    @Override protected int actionIcon() { return R.drawable.ic_trash; }

    @Override
    protected void onAction() {
        Sheets.confirm(this, "Clear logs?", "The in-app log is deleted. System logcat is not affected.", "Clear", true, () -> {
            LogStore.clear();
            render();
        });
    }

    @Override
    protected void onReady() {
        LinearLayout slot = findViewById(R.id.headSlot);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 4));
        for (int i = 0; i < NAMES.length; i++) {
            final int idx = i;
            chips[i] = chip(NAMES[i], v -> {
                filter = idx;
                render();
            });
            row.addView(chips[i]);
        }
        row.addView(chip("Copy", v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("logs", shown));
            Ui.snack(this, "Logs copied");
        }));
        row.addView(chip("Share", v -> {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, "NIRVAQ IDE logs");
            send.putExtra(Intent.EXTRA_TEXT, shown);
            startActivity(Intent.createChooser(send, "Share logs"));
        }));
        hs.addView(row);
        slot.addView(hs);

        body = new TextView(this);
        body.setTypeface(Ui.mono(this, 400));
        body.setTextSize(11.5f);
        body.setLineSpacing(Ui.dp(this, 2), 1f);
        body.setTextIsSelectable(true);
        body.setBackground(Ui.round(ContextCompat.getColor(this, R.color.term_bg), 14, this));
        body.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        body.setTextColor(ContextCompat.getColor(this, R.color.term_fg));
        list.addView(body);
        render();
    }

    private TextView chip(String text, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Ui.font(this, 600));
        t.setBackgroundResource(R.drawable.bg_filter_chip);
        t.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(this, 34));
        lp.setMarginEnd(Ui.dp(this, 8));
        t.setLayoutParams(lp);
        t.setOnClickListener(l);
        return t;
    }

    private void paintChips() {
        for (int i = 0; i < chips.length; i++) {
            chips[i].setSelected(i == filter);
            chips[i].setTextColor(i == filter ? Color.WHITE : ContextCompat.getColor(this, R.color.text2));
        }
    }

    private void render() {
        paintChips();
        if (filter == 5) {
            body.setText("Reading system log\u2026");
            new Thread(() -> {
                final List<String> lines = new ArrayList<>();
                try {
                    Process p = new ProcessBuilder("logcat", "-d", "-v", "time", "-t", "600").redirectErrorStream(true).start();
                    try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                        String l;
                        while ((l = r.readLine()) != null) lines.add(l);
                    }
                } catch (Exception e) {
                    lines.add("Could not read logcat: " + e.getMessage());
                }
                main.post(() -> {
                    if (filter != 5) return;
                    SpannableStringBuilder sb = new SpannableStringBuilder();
                    for (String l : lines) {
                        int lv = 0;
                        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\s([VDIWEF])/").matcher(l);
                        if (m.find()) lv = "VDIWE".indexOf(m.group(1).charAt(0) == 'F' ? 'E' : m.group(1).charAt(0));
                        append(sb, l, Math.max(0, lv));
                    }
                    finish(sb, lines.isEmpty() ? "No system log lines for this app." : null);
                });
            }).start();
            return;
        }
        SpannableStringBuilder sb = new SpannableStringBuilder();
        List<LogStore.Entry> all = LogStore.snapshot();
        int count = 0;
        for (int i = Math.max(0, all.size() - 800); i < all.size(); i++) {
            LogStore.Entry en = all.get(i);
            if (filter > 0 && en.level < filter) continue;
            append(sb, LogStore.format(en), en.level);
            count++;
        }
        finish(sb, count == 0 ? "No log entries yet." : null);
    }

    private void append(SpannableStringBuilder sb, String line, int level) {
        int s = sb.length();
        sb.append(line).append('\n');
        sb.setSpan(new ForegroundColorSpan(COLORS[Math.max(0, Math.min(4, level))]), s, sb.length() - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void finish(SpannableStringBuilder sb, String empty) {
        shown = sb.toString();
        body.setText(empty != null ? empty : sb);
        final ScrollView sv = (ScrollView) list.getParent();
        sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
    }
}
