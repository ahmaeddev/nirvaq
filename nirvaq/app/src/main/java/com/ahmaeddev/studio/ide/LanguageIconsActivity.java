package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.LanguageIcons;
import com.ahmaeddev.studio.core.Net;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.util.List;

/** What icon each language is drawn with, and the downloadable pack of real icons and logos. */
public class LanguageIconsActivity extends SettingsBase {

    private TextView foot;

    @Override protected String screenTitle() { return "Language icons"; }
    @Override protected String screenSubtitle() { return "Icons the editor draws, and the packs it can save"; }

    @Override
    protected void onReady() {
        build();
    }

    private void build() {
        list.removeAllViews();
        final List<LanguageIcons.Entry> all = LanguageIcons.all(this);
        if (all.isEmpty()) {
            label(list, "CATALOGUE");
            LinearLayout c = card();
            action(c, R.drawable.ic_warn, 3, "catalog.json is missing or unreadable",
                    "Reinstall the app, or copy assets/language-icons/catalog.json back into the repository", false, () -> {});
            return;
        }

        label(list, "PACK");
        LinearLayout c = card();
        action(c, R.drawable.ic_save, 0, "Export the icon pack",
                all.size() + " languages \u00B7 icons + catalog.json \u2192 Downloads/nirvaq-language-icons", false, this::exportPack);
        action(c, R.drawable.ic_cloud, 1, "Download every official logo",
                "One SVG per language, each checked against its sha256", false, this::downloadAll);
        action(c, R.drawable.ic_folder_open, 2, "Open the export folder", LanguageIcons.exportDir(this).getAbsolutePath(), false, () -> {
            File d = LanguageIcons.exportDir(this);
            if (!d.isDirectory()) {
                Ui.snack(this, "Export the pack first");
                return;
            }
            Sheets.info(this, "Export folder", d.getAbsolutePath());
        });

        label(list, "LANGUAGES");
        c = card();
        for (int i = 0; i < all.size(); i++) languageRow(c, i, all.get(i));

        foot = new TextView(this);
        foot.setText("The icon in the tree comes from this catalogue, so a language is never drawn with a"
                + " generic square. Logos are the projects' own marks, downloaded only when you ask.");
        foot.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.text2));
        foot.setTextSize(12);
        foot.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 16));
        list.addView(foot);
    }

    private void languageRow(LinearLayout card, int idx, final LanguageIcons.Entry e) {
        int icon = LanguageIcons.drawable(this, e);
        if (icon == 0) icon = R.drawable.ic_ft_text;
        int color = LanguageIcons.color(e, androidx.core.content.ContextCompat.getColor(this, R.color.text2));
        View r = rowTinted(card, icon, color, e.name, subtitle(e));
        r.setOnClickListener(v -> Sheets.info(this, e.name, detail(e)));
    }

    private String subtitle(LanguageIcons.Entry e) {
        String exts = e.extList();
        if (exts.isEmpty()) exts = "(no extension)";
        String state = LanguageIcons.logoPresent(this, e) ? "logo saved" : e.hasLogo() ? "logo downloadable" : "logo not available";
        return exts + " \u00B7 " + state;
    }

    private String detail(LanguageIcons.Entry e) {
        StringBuilder sb = new StringBuilder();
        sb.append("Language: ").append(e.name).append('\n');
        sb.append("Extensions: ").append(e.extList()).append('\n');
        sb.append("Kind: ").append(e.kind).append(" \u00B7 colour ").append(e.color).append('\n');
        sb.append("Icon: ").append(e.drawable).append(" (drawn inside the app)\n");
        if (!e.hasLogo()) {
            sb.append("Logo: none listed for this language");
            return sb.toString();
        }
        sb.append("Logo: ").append(e.logoFile == null || e.logoFile.isEmpty() ? e.id + ".svg" : e.logoFile).append('\n');
        sb.append("Source: ").append(e.logoSource).append(" (").append(e.logoLicense).append(")\n");
        sb.append("Size: ").append(FileUtil.human(e.logoBytes)).append('\n');
        sb.append("sha256: ").append(e.logoSha256).append('\n');
        sb.append("url: ").append(e.logoUrl).append('\n');
        sb.append(LanguageIcons.logoPresent(this, e) ? "\nSaved to the export folder" : "\nNot downloaded yet");
        return sb.toString();
    }

    private void exportPack() {
        Ui.snack(this, "Exporting\u2026");
        new Thread(() -> {
            try {
                int n = LanguageIcons.export(this, new Net.Progress() {
                    @Override public void onBytes(long done, long total) {}
                });
                LogStore.i("LanguageIcons", "Exported " + n + " files");
                final String where = LanguageIcons.exportDir(this).getAbsolutePath();
                main.post(() -> Ui.snack(this, "Exported to " + where));
            } catch (IOException e) {
                LogStore.w("LanguageIcons", "Export failed: " + e.getMessage());
                final String msg = e.getMessage();
                main.post(() -> Ui.snack(this, "Export failed: " + msg));
            }
        }).start();
    }

    private void downloadAll() {
        final List<LanguageIcons.Entry> all = LanguageIcons.all(this);
        new Thread(() -> {
            int ok = 0, failed = 0;
            for (LanguageIcons.Entry e : all) {
                if (!e.hasLogo()) continue;
                try {
                    LanguageIcons.downloadLogo(this, e, null);
                    ok++;
                } catch (IOException x) {
                    failed++;
                    LogStore.w("LanguageIcons", e.id + ": " + x.getMessage());
                }
            }
            final int a = ok, f = failed;
            main.post(() -> {
                Ui.snack(this, a + " logos saved" + (f > 0 ? ", " + f + " failed (see the log)" : ""));
                build();
            });
        }).start();
    }
}
