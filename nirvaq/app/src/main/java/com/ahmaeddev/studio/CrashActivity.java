package com.ahmaeddev.studio;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ahmaeddev.studio.core.Fonts;
import com.ahmaeddev.studio.core.Res;
import com.ahmaeddev.studio.core.UI;

/**
 * Shown instead of the app closing by itself: the report, a copy button and a restart button.
 * Runs in its own process, so it survives the crash of the main one.
 */
public class CrashActivity extends BaseActivity {

    private String report = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String extra = getIntent() == null ? null : getIntent().getStringExtra(CrashHandler.EXTRA_TRACE);
        report = extra != null && !extra.isEmpty() ? extra : CrashHandler.load(this);
        CrashHandler.clear(this);   // shown once
        String log = CrashHandler.logcat();
        if (!log.isEmpty()) report = report + "\n-------- logcat --------\n" + log;

        LinearLayout root = UI.vbox(this);
        root.setBackgroundColor(UI.color(this, R.attr.bBg));
        root.setFitsSystemWindows(true);

        // ---- bar: icon + title + close
        LinearLayout bar = UI.hbox(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPaddingRelative(UI.dp(this, 16), 0, UI.dp(this, 8), 0);

        TextView icon = UI.label(this, "", 16, false);
        UI.tintIcon(this, icon, R.drawable.ic_bug, R.attr.bError, 24);
        bar.addView(icon);

        TextView title = UI.label(this, Res.s(R.string.crash_title), 16, false);
        title.setTypeface(Fonts.medium());
        title.setPaddingRelative(UI.dp(this, 8), 0, 0, 0);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        bar.addView(title, tlp);

        ImageButton close = new ImageButton(this, null, 0, R.style.BIconBtn);
        close.setImageResource(R.drawable.ic_close);
        close.setContentDescription(Res.s(R.string.close));
        close.setOnClickListener(v -> finish());
        bar.addView(close, new LinearLayout.LayoutParams(UI.dp(this, 48), UI.dp(this, 48)));
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UI.dp(this, 56)));

        View rule = new View(this);
        rule.setBackgroundColor(UI.color(this, R.attr.bDivider));
        root.addView(rule, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UI.dp(this, 1)));

        // ---- message
        TextView msg = UI.label(this, Res.s(R.string.crash_message), 14, true);
        msg.setPaddingRelative(UI.dp(this, 16), UI.dp(this, 16), UI.dp(this, 16), UI.dp(this, 8));
        root.addView(msg);

        // ---- report, monospace, scrolls both ways
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setFillViewport(true);
        ScrollView vs = new ScrollView(this);
        TextView code = new TextView(this);
        code.setText(report.isEmpty() ? Res.s(R.string.crash_no_report) : report);
        code.setTextSize(11.5f);
        code.setTypeface(Fonts.mono());
        code.setTextColor(UI.color(this, R.attr.bText));
        code.setPaddingRelative(UI.dp(this, 12), UI.dp(this, 12), UI.dp(this, 12), UI.dp(this, 12));
        code.setTextIsSelectable(true);
        hs.addView(code, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        vs.addView(hs, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        slp.setMargins(UI.dp(this, 16), 0, UI.dp(this, 16), UI.dp(this, 8));
        root.addView(vs, slp);

        // ---- actions: icon + label, never text only
        LinearLayout actions = UI.hbox(this);
        actions.setPaddingRelative(UI.dp(this, 16), UI.dp(this, 8), UI.dp(this, 16), UI.dp(this, 16));

        TextView copy = actionButton(Res.s(R.string.crash_copy), R.drawable.ic_copy, true);
        copy.setOnClickListener(v -> copyReport());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, UI.dp(this, 48), 1);
        clp.setMarginEnd(UI.dp(this, 8));
        actions.addView(copy, clp);

        TextView restart = actionButton(Res.s(R.string.crash_restart), R.drawable.ic_refresh, false);
        restart.setOnClickListener(v -> {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
            finish();
        });
        actions.addView(restart, new LinearLayout.LayoutParams(0, UI.dp(this, 48), 1));
        root.addView(actions);

        setContentView(root);
        styleBars();
    }

    private TextView actionButton(String text, int icon, boolean primary) {
        TextView b = UI.label(this, text, 14, false);
        b.setTypeface(Fonts.medium());
        b.setGravity(Gravity.CENTER);
        b.setBackgroundResource(primary ? R.drawable.bg_btn_primary : R.drawable.bg_btn_tonal);
        b.setTextColor(UI.color(this, primary ? R.attr.bOnAccent : R.attr.bText));
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
        b.setCompoundDrawablePadding(UI.dp(this, 8));
        b.setPaddingRelative(UI.dp(this, 12), 0, UI.dp(this, 12), 0);
        // tint the icon to match the label
        android.graphics.drawable.Drawable d = b.getCompoundDrawables()[0];
        if (d != null) {
            d = d.mutate();
            d.setTint(UI.color(this, primary ? R.attr.bOnAccent : R.attr.bText));
            b.setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null);
        }
        return b;
    }

    private void copyReport() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("crash", report));
            UI.toast(this, Res.s(R.string.crash_copied));
        } catch (Exception e) {
            UI.toast(this, Res.s(R.string.crash_no_report));
        }
    }
}
