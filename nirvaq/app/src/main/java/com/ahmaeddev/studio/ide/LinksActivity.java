package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.build.Links;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every address this app downloads from, and the answer each of them gives right now.
 *
 * <p>The list is built by {@link Links#items} from the packages the SDK screen installs, the NDK
 * archives, the artifact repositories and the terminal rootfs, so a link can only appear here when
 * some part of the app really downloads from it. Each check is a real request made from this phone:
 * a repository is asked about the artifacts it is expected to serve, an archive is asked for its
 * headers, and the row then shows the status, the size and the time it took, or the reason it
 * failed. Nothing is marked working without an answer to show for it.</p>
 */
public class LinksActivity extends SettingsBase {

    private final Map<String, Links.Result> results = new LinkedHashMap<>();
    private final Map<String, TextView> subs = new LinkedHashMap<>();
    private IndeterminateBar bar;
    private TextView progress;
    private boolean busy;

    @Override protected String screenTitle() { return "Download sources"; }
    @Override protected String screenSubtitle() { return "Every address the app fetches from"; }

    @Override
    protected void onReady() {
        LinearLayout slot = findViewById(R.id.headSlot);
        bar = new IndeterminateBar(this);
        slot.addView(bar, new LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 3)));
        bar.setVisibility(View.GONE);
        build();
    }

    private void build() {
        list.removeAllViews();
        List<Links.Item> items = Links.items(this);
        int done = 0;
        for (Links.Item i : items) if (results.containsKey(i.url)) done++;

        label(list, "CHECK");
        LinearLayout head = card();
        action(head, R.drawable.ic_cloud, 0, "Check every address",
                items.size() + " links \u00B7 " + done + " answered so far", false, this::checkAll);
        action(head, R.drawable.ic_trash, 1, "Clear the answers", "Forgets what each address said", false, () -> {
            results.clear();
            build();
        });

        if (bar != null) {
            bar.setVisibility(busy ? View.VISIBLE : View.GONE);
            if (!busy) bar.setProgress(items.isEmpty() ? 1f : (float) done / items.size());
        }
        progress = new TextView(this);
        progress.setText("Checked " + done + " of " + items.size()
                + " \u00B7 one request per address, no library is downloaded");
        progress.setTextColor(ContextCompat.getColor(this, R.color.text2));
        progress.setTextSize(12);
        progress.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 6));
        list.addView(progress);

        String group = null;
        for (final Links.Item i : items) {
            if (!i.group.equals(group)) {
                group = i.group;
                label(list, group);
                final LinearLayout c = card();
                for (final Links.Item j : items) if (j.group.equals(group)) addRow(c, j);
            }
        }

        TextView foot = new TextView(this);
        foot.setText("A repository is asked for a small file it is expected to hold, which is how a host that"
                + " refuses its own root still counts as working. Everything else is asked for its headers, so a"
                + " 60 MB package costs a few hundred bytes to check.");
        foot.setTextColor(ContextCompat.getColor(this, R.color.text2));
        foot.setTextSize(12);
        foot.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 16));
        list.addView(foot);
    }

    /** One address: its result when there is one, otherwise what it is for and an invitation to ask. */
    private void addRow(LinearLayout card, final Links.Item item) {
        Links.Result r = results.get(item.url);
        boolean known = r != null;
        boolean ok = known && r.ok;
        int color = known ? (ok ? 2 : 3) : 0;
        View v = rowTinted(card, known ? (ok ? R.drawable.ic_ok : R.drawable.ic_err) : R.drawable.ic_link,
                Ui.TILE[color % Ui.TILE.length], item.label,
                known ? r.text : "not checked yet \u00B7 " + item.note + "\n" + item.url);
        TextView sub = v.findViewById(R.id.setSub);
        subs.put(item.url, sub);
        v.setOnClickListener(x -> check(item));
    }

    private void checkAll() {
        if (busy) {
            Ui.snack(this, "A check is already running");
            return;
        }
        final List<Links.Item> items = Links.items(this);
        if (items.isEmpty()) return;
        busy = true;
        if (bar != null) {
            bar.setVisibility(View.VISIBLE);
            bar.setIndeterminate();
        }
        Ui.snack(this, "Asking " + items.size() + " addresses\u2026");
        new Thread(() -> {
            final List<String> lines = new ArrayList<>();
            for (int n = 0; n < items.size(); n++) {
                final Links.Item i = items.get(n);
                Links.Result res = Links.probe(i);
                results.put(i.url, res);
                lines.add(i.label + ": " + res.text);
                final int at = n + 1, total = items.size();
                main.post(() -> {
                    TextView sub = subs.get(i.url);
                    if (sub != null) sub.setText(res.text);
                    if (bar != null) bar.setProgress((float) at / total);
                    if (progress != null) progress.setText("Checked " + at + " of " + total
                            + " \u00B7 " + (res.ok ? "this one answers" : "no answer"));
                });
            }
            StringBuilder all = new StringBuilder();
            for (String l : lines) all.append(l).append('\n');
            LogStore.i("Links", "Address check\n" + all);
            main.post(() -> {
                busy = false;
                Ui.snack(this, "Check finished, every answer is under its address");
            });
        }).start();
    }

    private void check(final Links.Item item) {
        final TextView sub = subs.get(item.url);
        if (sub != null) sub.setText("asking\u2026 " + item.url);
        new Thread(() -> {
            final Links.Result res = Links.probe(item);
            results.put(item.url, res);
            LogStore.i("Links", item.label + ": " + res.text);
            main.post(() -> {
                if (sub != null) {
                    TextView fresh = subs.get(item.url);
                    (fresh == null ? sub : fresh).setText(res.text);
                }
                Ui.snack(this, res.text);
            });
        }).start();
    }

}
