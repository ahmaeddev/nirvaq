package com.ahmaeddev.studio.store;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ahmaeddev.studio.IdeActivity;
import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.BaseActivity;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Fonts;
import com.ahmaeddev.studio.core.Net;
import com.ahmaeddev.studio.core.Project;
import com.ahmaeddev.studio.core.ProjectStore;
import com.ahmaeddev.studio.core.Res;
import com.ahmaeddev.studio.core.UI;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Explore: open-source projects pulled live from the GitHub search API.
 *
 * <p>Nothing is hand-written here — the list, the stars, the author, the size and the last push
 * all come from the API. The screen keeps the store's own dark surface so it reads as a catalogue
 * rather than another settings page.</p>
 */
public class StoreActivity extends BaseActivity {
    // store palette (its own surface, independent of the app theme)
    private static final int BG = 0xFF0E1220, CARD = 0xFF171C2E, CARD2 = 0xFF1E2438;
    private static final int TXT = 0xFFEDF0F7, DIM = 0xFF97A0B5, MINT = 0xFF7FE3C4, DEEP = 0xFF2E6F5E;

    private LinearLayout content;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String chip = "";
    private android.animation.ValueAnimator pulse;
    private String query = "android app";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = UI.vbox(this);
        root.setBackgroundColor(BG);

        LinearLayout bar = UI.hbox(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPaddingRelative(UI.dp(this, 8), UI.dp(this, 12), UI.dp(this, 16), UI.dp(this, 4));
        android.widget.ImageButton back = new android.widget.ImageButton(this);
        back.setImageResource(R.drawable.ic_arrow_back);
        back.setBackgroundResource(R.drawable.bg_ripple_rect);
        back.setColorFilter(TXT);
        back.setContentDescription(Res.s(R.string.back));
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(UI.dp(this, 44), UI.dp(this, 44)));
        TextView title = UI.label(this, Res.s(R.string.explore_projects), 20, false);
        title.setTypeface(Fonts.medium());
        title.setTextColor(TXT);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar);

        // search field
        final EditText search = new EditText(this);
        search.setHint(Res.s(R.string.store_search_hint));
        search.setHintTextColor(DIM);
        search.setTextColor(TXT);
        search.setTextSize(13);
        search.setSingleLine(true);
        search.setBackground(roundRect(CARD, UI.dp(this, 22), 0));
        search.setPaddingRelative(UI.dp(this, 16), UI.dp(this, 10), UI.dp(this, 16), UI.dp(this, 10));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UI.dp(this, 44));
        slp.setMargins(UI.dp(this, 16), UI.dp(this, 4), UI.dp(this, 16), UI.dp(this, 10));
        root.addView(search, slp);
        search.setOnEditorActionListener((v, action, e) -> { run(search.getText().toString().trim()); return true; });

        // tag chips
        HorizontalScrollView chipsScroll = new HorizontalScrollView(this);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = UI.hbox(this);
        chips.setPaddingRelative(UI.dp(this, 16), 0, UI.dp(this, 16), UI.dp(this, 8));
        String[] tags = {"android", "kotlin", "java", "compose", "plugin", "apk"};
        for (String t : tags) chips.addView(chip(t));
        chipsScroll.addView(chips);
        root.addView(chipsScroll);

        ScrollView sv = new ScrollView(this);
        content = UI.vbox(this);
        content.setPaddingRelative(0, 0, 0, UI.dp(this, 28));
        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        run(query);
    }

    private View chip(final String tag) {
        final TextView t = new TextView(this);
        t.setText(tag);
        t.setTextSize(12);
        t.setTextColor(TXT);
        t.setPaddingRelative(UI.dp(this, 14), UI.dp(this, 7), UI.dp(this, 14), UI.dp(this, 7));
        t.setBackground(roundRect(CARD, UI.dp(this, 18), 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(UI.dp(this, 8));
        t.setLayoutParams(lp);
        t.setOnClickListener(v -> {
            chip = tag.equals(chip) ? "" : tag;
            run(query);
        });
        return t;
    }

    /** Pulsing placeholder cards while the API answers. */
    private void showSkeleton() {
        content.removeAllViews();
        content.addView(sectionTitle(Res.s(R.string.store_loading)));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = UI.hbox(this);
        row.setPaddingRelative(UI.dp(this, 16), 0, UI.dp(this, 16), UI.dp(this, 8));
        for (int i = 0; i < 2; i++) {
            LinearLayout c = UI.vbox(this);
            c.setBackground(roundRect(CARD, UI.dp(this, 18), 0));
            c.setPaddingRelative(UI.dp(this, 14), UI.dp(this, 14), UI.dp(this, 14), UI.dp(this, 14));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(UI.dp(this, 250), UI.dp(this, 190));
            lp.setMarginEnd(UI.dp(this, 12));
            c.setLayoutParams(lp);
            c.addView(bone(56, 56, 16));
            c.addView(bone(-1, 14, 6));
            c.addView(bone(120, 10, 6));
            c.addView(bone(-1, 10, 6));
            row.addView(c);
        }
        hs.addView(row);
        content.addView(hs);
        for (int i = 0; i < 4; i++) {
            LinearLayout r = UI.hbox(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPaddingRelative(UI.dp(this, 16), UI.dp(this, 10), UI.dp(this, 16), UI.dp(this, 10));
            r.addView(bone(42, 42, 10));
            LinearLayout col = UI.vbox(this);
            col.setPaddingRelative(UI.dp(this, 12), 0, 0, 0);
            col.addView(bone(150, 12, 6));
            col.addView(bone(100, 9, 6));
            r.addView(col);
            content.addView(r);
        }
        final View target = content;
        pulse = android.animation.ValueAnimator.ofFloat(0.45f, 1f);
        pulse.setDuration(750);
        pulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        pulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        pulse.addUpdateListener(a -> target.setAlpha((Float) a.getAnimatedValue()));
        pulse.start();
    }

    private View bone(int w, int h, int radius) {
        View v = new View(this);
        v.setBackground(roundRect(CARD2, UI.dp(this, radius), 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                w < 0 ? ViewGroup.LayoutParams.MATCH_PARENT : UI.dp(this, w), UI.dp(this, h));
        lp.topMargin = UI.dp(this, 8);
        v.setLayoutParams(lp);
        return v;
    }

    private void stopSkeleton() {
        if (pulse != null) { pulse.cancel(); pulse = null; }
        if (content != null) content.setAlpha(1f);
    }

    private void run(final String q) {
        query = q.isEmpty() ? "android app" : q;
        showSkeleton();
        new Thread(() -> {
            try {
                String term = query + (chip.isEmpty() ? "" : " " + chip);
                JSONObject trending = search(term + " language:java", "stars");
                JSONObject fresh = search(term, "updated");
                ui.post(() -> render(trending, fresh));
            } catch (Exception e) {
                ui.post(() -> {
                    stopSkeleton();
                    content.removeAllViews();
                    content.addView(sectionTitle(Res.s(R.string.store_offline)));
                });
            }
        }).start();
    }

    private JSONObject search(String q, String sort) throws Exception {
        String url = "https://api.github.com/search/repositories?q="
                + java.net.URLEncoder.encode(q, "UTF-8")
                + "&sort=" + sort + "&order=desc&per_page=20";
        return new JSONObject(Net.getString(url));
    }

    private void render(JSONObject trending, JSONObject fresh) {
        stopSkeleton();
        content.removeAllViews();
        List<JSONObject> tr = items(trending), fr = items(fresh);

        content.addView(sectionTitle(Res.s(R.string.store_trending)));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = UI.hbox(this);
        row.setPaddingRelative(UI.dp(this, 16), 0, UI.dp(this, 16), UI.dp(this, 8));
        for (int i = 0; i < Math.min(6, tr.size()); i++) row.addView(bigCard(tr.get(i)));
        hs.addView(row);
        content.addView(hs);

        content.addView(sectionTitle(Res.s(R.string.store_new_this_week)));
        LinearLayout grid = UI.hbox(this);
        grid.setPaddingRelative(UI.dp(this, 16), 0, UI.dp(this, 16), UI.dp(this, 8));
        for (int i = 0; i < Math.min(3, fr.size()); i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMarginEnd(UI.dp(this, 10));
            View c = smallCard(fr.get(i));
            c.setLayoutParams(lp);
            grid.addView(c);
        }
        content.addView(grid);

        content.addView(sectionTitle(Res.s(R.string.store_all)));
        for (JSONObject o : fr) content.addView(listRow(o));
    }

    private List<JSONObject> items(JSONObject j) {
        List<JSONObject> out = new ArrayList<>();
        JSONArray arr = j.optJSONArray("items");
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) out.add(o);
        }
        return out;
    }

    private View sectionTitle(String text) {
        TextView t = UI.label(this, text, 16, false);
        t.setTypeface(Fonts.medium());
        t.setTextColor(TXT);
        t.setPaddingRelative(UI.dp(this, 16), UI.dp(this, 18), UI.dp(this, 16), UI.dp(this, 10));
        return t;
    }

    private View bigCard(final JSONObject o) {
        LinearLayout c = UI.vbox(this);
        c.setBackground(roundRect(CARD, UI.dp(this, 18), 0));
        c.setPaddingRelative(UI.dp(this, 14), UI.dp(this, 14), UI.dp(this, 14), UI.dp(this, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(UI.dp(this, 250), UI.dp(this, 190));
        lp.setMarginEnd(UI.dp(this, 12));
        c.setLayoutParams(lp);

        ImageView icon = new ImageView(this);
        icon.setBackground(roundRect(DEEP, UI.dp(this, 16), 0));
        c.addView(icon, new LinearLayout.LayoutParams(UI.dp(this, 56), UI.dp(this, 56)));
        loadAvatar(o.optJSONObject("owner") == null ? "" : o.optJSONObject("owner").optString("avatar_url"), icon);

        TextView name = UI.label(this, o.optString("name"), 16, false);
        name.setTypeface(Fonts.medium());
        name.setTextColor(TXT);
        name.setMaxLines(2);
        name.setPaddingRelative(0, UI.dp(this, 10), 0, 0);
        c.addView(name);
        TextView author = UI.label(this, owner(o), 11, true);
        author.setTextColor(DIM);
        c.addView(author);

        LinearLayout foot = UI.hbox(this);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        foot.setPaddingRelative(0, UI.dp(this, 10), 0, 0);
        TextView stars = UI.label(this, "★ " + o.optInt("stargazers_count"), 12, false);
        stars.setTextColor(MINT);
        stars.setTypeface(Fonts.medium());
        foot.addView(stars, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView size = UI.label(this, mb(o), 11, true);
        size.setTextColor(DIM);
        foot.addView(size);
        c.addView(foot);
        c.setOnClickListener(v -> detail(o));
        return c;
    }

    private View smallCard(final JSONObject o) {
        LinearLayout c = UI.vbox(this);
        c.setBackground(roundRect(CARD, UI.dp(this, 14), 0));
        c.setPaddingRelative(UI.dp(this, 10), UI.dp(this, 12), UI.dp(this, 10), UI.dp(this, 12));
        ImageView icon = new ImageView(this);
        icon.setBackground(roundRect(DEEP, UI.dp(this, 14), 0));
        c.addView(icon, new LinearLayout.LayoutParams(UI.dp(this, 48), UI.dp(this, 48)));
        loadAvatar(o.optJSONObject("owner") == null ? "" : o.optJSONObject("owner").optString("avatar_url"), icon);
        TextView name = UI.label(this, o.optString("name"), 12.5f, false);
        name.setTypeface(Fonts.medium());
        name.setTextColor(TXT);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPaddingRelative(0, UI.dp(this, 8), 0, 0);
        c.addView(name);
        TextView meta = UI.label(this, "★ " + o.optInt("stargazers_count") + " · " + mb(o), 10.5f, true);
        meta.setTextColor(DIM);
        c.addView(meta);
        c.setOnClickListener(v -> detail(o));
        return c;
    }

    private View listRow(final JSONObject o) {
        LinearLayout row = UI.hbox(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_ripple_rect);
        row.setPaddingRelative(UI.dp(this, 16), UI.dp(this, 10), UI.dp(this, 16), UI.dp(this, 10));
        ImageView icon = new ImageView(this);
        icon.setBackground(roundRect(CARD2, UI.dp(this, 10), 0));
        row.addView(icon, new LinearLayout.LayoutParams(UI.dp(this, 42), UI.dp(this, 42)));
        loadAvatar(o.optJSONObject("owner") == null ? "" : o.optJSONObject("owner").optString("avatar_url"), icon);
        LinearLayout col = UI.vbox(this);
        col.setPaddingRelative(UI.dp(this, 12), 0, 0, 0);
        TextView name = UI.label(this, o.optString("name"), 14, false);
        name.setTypeface(Fonts.medium());
        name.setTextColor(TXT);
        col.addView(name);
        TextView sub = UI.label(this, owner(o) + " · " + mb(o) + " · " + o.optString("language", ""), 11, true);
        sub.setTextColor(DIM);
        col.addView(sub);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView stars = UI.label(this, "★ " + o.optInt("stargazers_count"), 12, false);
        stars.setTextColor(MINT);
        row.addView(stars);
        row.setOnClickListener(v -> detail(o));
        return row;
    }

    // ------------------------------------------------------------------ detail

    private void detail(final JSONObject o) {
        final LinearLayout root = UI.vbox(this);
        root.setBackgroundColor(BG);
        ScrollView sv = new ScrollView(this);
        sv.addView(root);

        LinearLayout bar = UI.hbox(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPaddingRelative(UI.dp(this, 8), UI.dp(this, 12), UI.dp(this, 16), 0);
        android.widget.ImageButton back = new android.widget.ImageButton(this);
        back.setImageResource(R.drawable.ic_arrow_back);
        back.setBackgroundResource(R.drawable.bg_ripple_rect);
        back.setColorFilter(TXT);
        back.setOnClickListener(v -> recreate());
        bar.addView(back, new LinearLayout.LayoutParams(UI.dp(this, 44), UI.dp(this, 44)));
        TextView name = UI.label(this, o.optString("name"), 18, false);
        name.setTypeface(Fonts.medium());
        name.setTextColor(TXT);
        bar.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar);

        // banner
        LinearLayout banner = UI.vbox(this);
        banner.setBackground(roundRect(CARD, UI.dp(this, 20), 0));
        banner.setPaddingRelative(UI.dp(this, 18), UI.dp(this, 18), UI.dp(this, 18), UI.dp(this, 18));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMargins(UI.dp(this, 14), UI.dp(this, 12), UI.dp(this, 14), 0);
        banner.setLayoutParams(blp);
        ImageView icon = new ImageView(this);
        icon.setBackground(roundRect(DEEP, UI.dp(this, 18), 0));
        banner.addView(icon, new LinearLayout.LayoutParams(UI.dp(this, 72), UI.dp(this, 72)));
        loadAvatar(o.optJSONObject("owner") == null ? "" : o.optJSONObject("owner").optString("avatar_url"), icon);
        TextView desc = UI.label(this, o.optString("description", ""), 13, true);
        desc.setTextColor(DIM);
        desc.setPaddingRelative(0, UI.dp(this, 12), 0, UI.dp(this, 10));
        banner.addView(desc);
        LinearLayout stats = UI.hbox(this);
        stats.addView(stat(Res.s(R.string.store_size), mb(o)));
        stats.addView(stat("★", String.valueOf(o.optInt("stargazers_count"))));
        stats.addView(stat(Res.s(R.string.store_forks), String.valueOf(o.optInt("forks_count"))));
        banner.addView(stats);
        root.addView(banner);

        // install
        TextView install = UI.button(this, Res.s(R.string.import_1), true);
        install.setBackground(roundRect(MINT, UI.dp(this, 26), 0));
        install.setTextColor(0xFF0B2018);
        install.setOnClickListener(v -> confirmImport(o));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UI.dp(this, 50));
        ilp.setMargins(UI.dp(this, 14), UI.dp(this, 14), UI.dp(this, 14), UI.dp(this, 6));
        root.addView(install, ilp);
        TextView meta = UI.label(this, mb(o) + " · " + Res.s(R.string.store_updated_arg_1, shortDate(o.optString("pushed_at")))
                + " · " + o.optString("default_branch", "main"), 11, true);
        meta.setTextColor(DIM);
        meta.setGravity(Gravity.CENTER);
        root.addView(meta);

        // tabs
        LinearLayout tabs = UI.hbox(this);
        tabs.setGravity(Gravity.CENTER);
        tabs.setPaddingRelative(0, UI.dp(this, 14), 0, UI.dp(this, 10));
        final LinearLayout body = UI.vbox(this);
        body.setPaddingRelative(UI.dp(this, 16), 0, UI.dp(this, 16), UI.dp(this, 24));
        String[] labels = {Res.s(R.string.store_overview), Res.s(R.string.store_reviews), Res.s(R.string.store_changelog)};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = UI.label(this, labels[i], 12.5f, false);
            t.setPaddingRelative(UI.dp(this, 14), UI.dp(this, 8), UI.dp(this, 14), UI.dp(this, 8));
            t.setBackground(roundRect(i == 0 ? DEEP : CARD, UI.dp(this, 18), 0));
            t.setTextColor(i == 0 ? 0xFFBFF5E2 : DIM);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.setMarginEnd(UI.dp(this, 8));
            t.setLayoutParams(tlp);
            t.setOnClickListener(v -> {
                for (int k = 0; k < tabs.getChildCount(); k++) {
                    TextView tv = (TextView) tabs.getChildAt(k);
                    boolean on = k == idx;
                    tv.setBackground(roundRect(on ? DEEP : CARD, UI.dp(this, 18), 0));
                    tv.setTextColor(on ? 0xFFBFF5E2 : DIM);
                }
                fillTab(body, o, idx);
            });
            tabs.addView(t);
        }
        root.addView(tabs);
        root.addView(body);
        fillTab(body, o, 0);
        setContentView(sv);
    }

    private View stat(String label, String value) {
        LinearLayout c = UI.vbox(this);
        c.setGravity(Gravity.CENTER);
        c.setPaddingRelative(0, UI.dp(this, 6), UI.dp(this, 18), 0);
        TextView v = UI.label(this, value, 17, false);
        v.setTypeface(Fonts.medium());
        v.setTextColor(TXT);
        v.setGravity(Gravity.CENTER);
        c.addView(v);
        TextView l = UI.label(this, label, 10.5f, true);
        l.setTextColor(DIM);
        l.setGravity(Gravity.CENTER);
        c.addView(l);
        return c;
    }

    private void fillTab(LinearLayout body, JSONObject o, int idx) {
        body.removeAllViews();
        if (idx == 0) {
            body.addView(block(Res.s(R.string.store_about), o.optString("description", "")));
            JSONArray topics = o.optJSONArray("topics");
            if (topics != null && topics.length() > 0) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < Math.min(12, topics.length()); i++) {
                    if (sb.length() > 0) sb.append(" · ");
                    sb.append(topics.optString(i));
                }
                body.addView(block(Res.s(R.string.store_tags), sb.toString()));
            }
            body.addView(block(Res.s(R.string.store_license), license(o)));
            body.addView(block(Res.s(R.string.store_verdict), verdict(o)));
        } else if (idx == 1) {
            List<String> mine = Reviews.list(this, o.optString("full_name"));
            body.addView(block(Res.s(R.string.store_reviews), mine.isEmpty()
                    ? Res.s(R.string.no_reviews_yet)
                    : String.join("\n\n", mine)));
            TextView add = UI.button(this, Res.s(R.string.write_a_review), true);
            add.setOnClickListener(v -> reviewDialog(o));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, UI.dp(this, 46));
            lp.setMargins(0, UI.dp(this, 12), 0, 0);
            body.addView(add, lp);
            TextView note = UI.label(this, Res.s(R.string.store_reviews_note), 10.5f, true);
            note.setTextColor(DIM);
            note.setPaddingRelative(0, UI.dp(this, 10), 0, 0);
            body.addView(note);
        } else {
            body.addView(block(Res.s(R.string.store_changelog), Res.s(R.string.store_loading)));
            new Thread(() -> {
                String text;
                try {
                    JSONArray rel = new JSONArray(Net.getString(
                            "https://api.github.com/repos/" + o.optString("full_name") + "/releases?per_page=5"));
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < rel.length(); i++) {
                        JSONObject r = rel.optJSONObject(i);
                        sb.append(r.optString("tag_name")).append("  ·  ")
                          .append(r.optString("published_at", "").split("T")[0]).append('\n')
                          .append(r.optString("name", "")).append("\n\n");
                    }
                    text = sb.length() == 0 ? Res.s(R.string.store_no_releases) : sb.toString().trim();
                } catch (Exception e) {
                    text = Res.s(R.string.store_offline);
                }
                final String t = text;
                ui.post(() -> { if (body.getChildCount() > 0) { body.removeAllViews(); body.addView(block(Res.s(R.string.store_changelog), t)); } });
            }).start();
        }
    }

    private View block(String title, String text) {
        LinearLayout c = UI.vbox(this);
        c.setBackground(roundRect(CARD, UI.dp(this, 14), 0));
        c.setPaddingRelative(UI.dp(this, 14), UI.dp(this, 12), UI.dp(this, 14), UI.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UI.dp(this, 10);
        c.setLayoutParams(lp);
        TextView t = UI.label(this, title, 11, true);
        t.setTextColor(MINT);
        c.addView(t);
        TextView b = UI.label(this, text, 13, false);
        b.setTextColor(TXT);
        b.setPaddingRelative(0, UI.dp(this, 6), 0, 0);
        b.setTextIsSelectable(true);
        c.addView(b);
        return c;
    }

    // ------------------------------------------------------------------ helpers

    private String owner(JSONObject o) {
        JSONObject ow = o.optJSONObject("owner");
        return ow == null ? "" : ow.optString("login");
    }

    private String mb(JSONObject o) {
        int kb = o.optInt("size");
        return kb > 1024 ? String.format(java.util.Locale.US, "%.1f MB", kb / 1024f) : kb + " KB";
    }

    private String shortDate(String iso) {
        return iso == null || iso.length() < 10 ? "" : iso.substring(0, 10);
    }

    private String license(JSONObject o) {
        JSONObject l = o.optJSONObject("license");
        return l == null ? Res.s(R.string.store_unknown) : l.optString("spdx_id", l.optString("name", ""));
    }

    private String verdict(JSONObject o) {
        String lang = o.optString("language", "");
        String topics = o.optString("topics", "");
        if (topics.contains("compose")) return Res.s(R.string.store_needs_compose);
        if ("Kotlin".equalsIgnoreCase(lang)) return Res.s(R.string.store_importable_kotlin);
        if ("Java".equalsIgnoreCase(lang)) return Res.s(R.string.store_importable_java);
        return Res.s(R.string.store_unknown_language);
    }

    private GradientDrawable roundRect(int color, int radius, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        if (stroke != 0) g.setStroke(UI.dp(this, 1), stroke);
        return g;
    }

    private void loadAvatar(String url, final ImageView into) {
        if (url == null || url.isEmpty()) return;
        new Thread(() -> {
            try {
                File f = new File(getCacheDir(), "av_" + Integer.toHexString(url.hashCode()) + ".png");
                if (!f.isFile()) Net.download(url, f, null);
                final Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (bm != null) ui.post(() -> into.setImageBitmap(bm));
            } catch (Exception ignored) {
            }
        }).start();
    }

    // ------------------------------------------------------------------ import + reviews

    private void confirmImport(final JSONObject o) {
        final String repo = o.optString("full_name");
        final String name = o.optString("name");
        UI.dialog(this).setTitle(Res.s(R.string.import_1))
                .setMessage(Res.s(R.string.store_import_message, name, verdict(o)))
                .setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.import_1), (d, w) -> download(repo, name, o.optString("default_branch", "main"))).show();
    }

    private void download(final String repo, final String name, final String branch) {
        final AlertDialog wait = new AlertDialog.Builder(this).setMessage(Res.s(R.string.downloading))
                .setCancelable(false).create();
        wait.show();
        new Thread(() -> {
            try {
                File zip = new File(getCacheDir(), repo.replace('/', '_') + ".zip");
                Net.download("https://codeload.github.com/" + repo + "/zip/refs/heads/" + branch, zip, null);
                File out = new File(getCacheDir(), "store_" + repo.replace('/', '_'));
                FileUtil.deleteRecursive(out);
                out.mkdirs();
                FileUtil.unzip(zip, out);
                File[] kids = out.listFiles();
                File rootDir = kids != null && kids.length == 1 && kids[0].isDirectory() ? kids[0] : out;
                final String report = analyze(rootDir);
                File dst = ProjectStore.uniqueRoot(name.replaceAll("[^A-Za-z0-9 _-]", "").trim());
                FileUtil.copy(rootDir, dst);
                final Project p = Project.load(dst);
                ui.post(() -> {
                    wait.dismiss();
                    UI.dialog(this).setTitle(Res.s(R.string.imported_arg_1, name)).setMessage(report)
                            .setNegativeButton(Res.s(R.string.close), null)
                            .setPositiveButton(Res.s(R.string.open), (d, w) -> startActivity(
                                    new Intent(this, IdeActivity.class).putExtra("root", p.root.getAbsolutePath())))
                            .show();
                });
            } catch (final Exception e) {
                ui.post(() -> { wait.dismiss(); UI.message(this, Res.s(R.string.import_failed), String.valueOf(e.getMessage())); });
            }
        }).start();
    }

    private String analyze(File root) {
        int java = 0, kt = 0, xml = 0;
        boolean compose = false, ndk = false;
        List<File> all = new ArrayList<>();
        FileUtil.walk(root, all);
        for (File f : all) {
            String n = f.getName().toLowerCase();
            if (n.endsWith(".java")) java++;
            else if (n.endsWith(".kt")) kt++;
            else if (n.endsWith(".xml")) xml++;
            if (n.endsWith(".gradle") || n.endsWith(".kts") || n.endsWith("libs.versions.toml")) {
                try {
                    String t = FileUtil.readText(f);
                    if (t.contains("androidx.compose") || t.contains("compose-bom")) compose = true;
                    if (t.contains("externalNativeBuild") || t.contains("ndkVersion")) ndk = true;
                } catch (Exception ignored) {
                }
            }
        }
        return Res.s(R.string.store_report, java, kt, xml,
                compose ? Res.s(R.string.store_uses_compose) : Res.s(R.string.store_no_compose),
                ndk ? Res.s(R.string.store_uses_ndk) : Res.s(R.string.store_no_ndk));
    }

    private void reviewDialog(final JSONObject o) {
        final String repo = o.optString("full_name");
        final EditText text = UI.input(this, Res.s(R.string.write_a_review), "");
        UI.dialog(this).setTitle(Res.s(R.string.reviews_of_arg_1, o.optString("name")))
                .setView(text)
                .setNegativeButton(Res.s(R.string.close), null)
                .setPositiveButton(Res.s(R.string.save), (d, w) -> {
                    String s = text.getText().toString().trim();
                    if (!s.isEmpty()) { Reviews.add(this, repo, s); recreate(); }
                }).show();
    }
}
