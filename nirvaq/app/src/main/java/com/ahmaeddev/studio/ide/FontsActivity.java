package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Fonts;
import com.ahmaeddev.studio.core.Net;

import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;

/** The typeface picker: interface family, code family, downloads and the licence note. */
public class FontsActivity extends SettingsBase {

    private TextView foot;

    @Override protected String screenTitle() { return "Fonts"; }
    @Override protected String screenSubtitle() { return "Interface, code and terminal"; }

    @Override
    protected void onReady() {
        build();
    }

    private void build() {
        list.removeAllViews();

        label(list, "INTERFACE");
        LinearLayout c = card();
        choice(c, R.drawable.ic_theme, 0, "Typeface", Fonts.UI_LABELS, () -> Fonts.uiIndex(this),
                i -> {
                    Fonts.setUiIndex(this, i);
                    build();
                });
        for (int i = 0; i < Fonts.UI_IDS.length; i++) {
            String id = Fonts.UI_IDS[i];
            if (Fonts.available(this, id)) continue;
            downloadRow(c, i, id, Fonts.UI_LABELS[i]);
        }

        label(list, "CODE");
        c = card();
        choice(c, R.drawable.ic_code, 1, "Typeface", Fonts.CODE_LABELS, () -> Fonts.codeIndex(this),
                i -> {
                    Fonts.setCodeIndex(this, i);
                    build();
                });
        for (int i = 0; i < Fonts.CODE_IDS.length; i++) {
            String id = Fonts.CODE_IDS[i];
            if (Fonts.available(this, id)) continue;
            downloadRow(c, i, id, Fonts.CODE_LABELS[i]);
        }

        label(list, "PREVIEW");
        c = card();
        TextView ui = sample("NIRVAQ IDE \u00B7 \u0627\u0644\u0645\u0634\u0631\u0648\u0639 \u0627\u0644\u062C\u062F\u064A\u062F",
                Fonts.ui(this, 500), 17);
        c.addView(ui);
        TextView code = sample("public static void main(String[] args) { run(); }",
                Fonts.code(this, 400), 14);
        c.addView(code);

        label(list, "STATUS");
        c = card();
        for (int i = 0; i < Fonts.UI_IDS.length; i++) sourceRow(c, i, Fonts.UI_LABELS[i], Fonts.UI_IDS[i]);
        for (int i = 0; i < Fonts.CODE_IDS.length; i++) sourceRow(c, i + 1, Fonts.CODE_LABELS[i], Fonts.CODE_IDS[i]);

        foot = new TextView(this);
        foot.setText("Downloaded typefaces live in this app's own storage and are never sent anywhere.");
        foot.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.text2));
        foot.setTextSize(12);
        foot.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 16));
        list.addView(foot);

        label(list, "LICENCE");
        c = card();
        action(c, R.drawable.ic_book, 1, "SIL Open Font License 1.1",
                "Inter, Cairo, Amiri, JetBrains Mono, Fira Code, Roboto Mono, Noto and Adobe's sources", false, () ->
                Sheets.info(this, "Fonts and licences",
                        "Every family here is licensed under the SIL Open Font License 1.1, which allows bundling"
                                + " and redistribution inside an application.\n\nBundled: " + bundledList()
                                + "\nDownloaded on request: Noto Sans Arabic (Google), Source Code Pro (Adobe),"
                                + " IBM Plex Mono (IBM).\n\nThe catalogue with the exact source url, size and sha256"
                                + " of every file is shipped in assets/fonts/catalog.json, next to OFL.txt."));
    }

    private String bundledList() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Fonts.UI_IDS.length; i++)
            if (Fonts.source(this, Fonts.UI_IDS[i]).startsWith("Bundled")) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(Fonts.UI_LABELS[i]);
            }
        for (int i = 0; i < Fonts.CODE_IDS.length; i++)
            if (Fonts.source(this, Fonts.CODE_IDS[i]).startsWith("Bundled")) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(Fonts.CODE_LABELS[i]);
            }
        return sb.toString();
    }

    private TextView sample(String text, android.graphics.Typeface t, int sp) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTypeface(t);
        v.setTextSize(sp);
        v.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.text));
        v.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        v.setGravity(Gravity.START);
        return v;
    }

    private void sourceRow(LinearLayout c, int col, String label, String id) {
        String src = Fonts.source(this, id);
        File f = Fonts.downloaded(this, id);
        String sub = src;
        if (f != null) sub = src + " \u00B7 " + FileUtil.human(f.length());
        action(c, R.drawable.ic_book, col, label, sub, false, () -> {
            if (f != null) Sheets.info(this, label + " \u00B7 " + src, f.getAbsolutePath());
        });
    }

    private void downloadRow(LinearLayout c, int col, final String id, String label) {
        final Fonts.Meta m = Fonts.meta(this, id);
        String sub = m == null || m.sha256 == null || m.sha256.isEmpty()
                ? "Not bundled \u00B7 no download source in the catalogue"
                : "Not bundled \u00B7 download " + FileUtil.human(m.size) + " and check sha256";
        action(c, R.drawable.ic_cloud, col, "Download " + label, sub, false, () -> download(id, label, m));
    }

    private void download(final String id, final String label, final Fonts.Meta m) {
        if (m == null || m.url == null || m.url.isEmpty() || m.sha256 == null || m.sha256.isEmpty()) {
            Ui.snack(this, "That typeface has no download source");
            return;
        }
        Ui.snack(this, "Downloading " + label + "\u2026");
        new Thread(() -> {
            File out = Fonts.target(this, id, m.url);
            try {
                File tmp = new File(out.getPath() + ".part");
                boolean ok = Net.download(m.url, tmp, new Net.Progress() {
                    @Override public void onBytes(long done, long total) {
                        final int pct = total > 0 ? (int) (done * 100 / total) : -1;
                        main.post(() -> {
                            if (foot != null && pct >= 0) foot.setText("Downloading " + label + " \u00B7 " + pct + "%");
                        });
                    }
                });
                if (!ok) throw new IOException("the file was not found at the url");
                String sha = FileUtil.sha256(tmp);
                if (m.sha256 != null && !m.sha256.isEmpty() && !sha.equalsIgnoreCase(m.sha256))
                    throw new IOException("checksum mismatch: expected " + m.sha256.substring(0, 12)
                            + "\u2026, got " + sha.substring(0, 12) + "\u2026");
                if (out.exists() && !out.delete()) throw new IOException("could not replace the old file");
                if (!tmp.renameTo(out)) throw new IOException("could not store the file");
                LogStore.i("Fonts", "Installed typeface " + id + " (" + FileUtil.human(out.length()) + ")");
                main.post(() -> {
                    Ui.snack(this, label + " installed");
                    build();
                });
            } catch (IOException e) {
                LogStore.w("Fonts", "Download of " + id + " failed: " + e.getMessage());
                final String msg = e.getMessage();
                main.post(() -> {
                    Ui.snack(this, "Download failed: " + msg);
                    build();
                });
            }
        }).start();
    }
}
