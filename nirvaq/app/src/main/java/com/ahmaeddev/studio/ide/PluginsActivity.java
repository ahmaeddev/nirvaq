package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.plugins.Plugins;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * The plugin screen. A plugin here is an ordinary app that declares one marker activity with the action
 * {@link Plugins#ACTION} and carries its manifest in a meta-data string; the IDE finds it through the
 * package manager, reads the manifest rather than the code, and the user decides whether it is on.
 *
 * <p>This screen is the interface the plugin engine was missing: it lists what is installed, shows exactly
 * what each one declares, keeps the on/off choice, and shows what the enabled ones contribute. Running the
 * plugin's own code needs a stable SPI shipped as a library and is not part of this build; the screen says
 * so instead of pretending, and the manifest a plugin must declare is shown in full so one can be written
 * against it.</p>
 */
public class PluginsActivity extends SettingsBase {

    @Override protected String screenTitle() { return "Plugins"; }
    @Override protected String screenSubtitle() { return "Add-ons that live in their own apps"; }
    @Override protected int actionIcon() { return R.drawable.ic_widgets; }

    @Override
    protected void onAction() {
        Sheets.info(this, "How a plugin is declared", Plugins.contract());
    }

    @Override
    protected void onReady() {
        paint();
    }

    private void paint() {
        list.removeAllViews();
        List<Plugins.Info> found = Plugins.installed(this);

        int on = 0;
        for (Plugins.Info i : found) if (i.enabled) on++;

        label(list, "INSTALLED" + (found.isEmpty() ? "" : " (" + found.size() + ")"));
        LinearLayout c = card();
        if (found.isEmpty()) {
            action(c, R.drawable.ic_warn, 3, "No plugin installed",
                    "An app that declares the plugin activity shows up here", false,
                    () -> Sheets.info(this, "No plugin installed",
                            "This screen lists apps that declare:\n\n" + Plugins.contract()
                                    + "\n\nNothing is downloaded here and no plugin ships with this app:"
                                    + " installing one is installing another APK, exactly like any other app."
                                    + " The IDE only reads its manifest, so a plugin cannot reach a project"
                                    + " until it is switched on."));
        }
        for (int i = 0; i < found.size(); i++) {
            final Plugins.Info info = found.get(i);
            String sub = info.version + " \u00B7 " + info.pkg + " \u00B7 " + info.sizeKb + " KB";
            if (info.developer != null && !info.developer.isEmpty()) sub += " \u00B7 " + info.developer;
            sw(c, info.enabled ? R.drawable.ic_ok : R.drawable.ic_widgets, i % Ui.TILE.length,
                    info.label == null ? info.pkg : info.label, sub,
                    () -> Plugins.isEnabled(this, info.pkg), v -> {
                        Plugins.setEnabled(this, info.pkg, v);
                        LogStore.i("Plugins", (v ? "Enabled " : "Disabled ") + info.pkg);
                        paint();
                    });
        }

        if (!found.isEmpty()) {
            label(list, "WHAT EACH ONE DECLARES");
            c = card();
            for (int i = 0; i < found.size(); i++) {
                final Plugins.Info info = found.get(i);
                action(c, R.drawable.ic_file, i % Ui.TILE.length, info.label == null ? info.pkg : info.label,
                        declared(info), false, () -> Sheets.info(this, String.valueOf(info.label), details(info)));
            }
        }

        // what the enabled plugins actually put in the way of the IDE
        List<Plugins.Template> templates = Plugins.templates(this);
        List<Plugins.Snippet> snippets = Plugins.snippets(this);
        List<String> libraries = Plugins.libraries(this);

        label(list, "CONTRIBUTED BY THE ENABLED ONES");
        c = card();
        action(c, R.drawable.ic_folder_open, 0, "Project templates", templates.isEmpty()
                ? (on == 0 ? "Nothing: no plugin is on" : "Nothing declared") : templates.size() + " available",
                false, () -> Sheets.info(this, "Project templates",
                        list(templates.isEmpty() ? null : names(templates),
                                "A template a plugin contributes is offered when a new project is created, and"
                                        + " writes its files into the project it is applied to.")));
        action(c, R.drawable.ic_code, 1, "Snippets", snippets.isEmpty()
                ? (on == 0 ? "Nothing: no plugin is on" : "Nothing declared") : snippets.size() + " available",
                false, () -> Sheets.info(this, "Snippets",
                        list(snippets.isEmpty() ? null : names(snippets),
                                "A snippet a plugin contributes is offered in the editor.")));
        action(c, R.drawable.ic_book, 2, "Maven coordinates", libraries.isEmpty()
                ? (on == 0 ? "Nothing: no plugin is on" : "Nothing declared") : libraries.size() + " declared",
                false, () -> Sheets.info(this, "Maven coordinates",
                        list(libraries.isEmpty() ? null : libraries,
                                "A coordinate a plugin declares is offered by the Library Manager; nothing is"
                                        + " fetched until a project asks for it.")));

        label(list, "WRITING ONE");
        c = card();
        action(c, R.drawable.ic_docs, 0, "Show the manifest contract",
                "The exact activity, action and meta-data a plugin must declare", false,
                () -> Sheets.info(this, "How a plugin is declared", Plugins.contract()));
        action(c, R.drawable.ic_import, 1, "Copy the manifest contract",
                "Puts the snippet on the clipboard", false, () -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("plugin manifest", Plugins.contract()));
                    Ui.snack(this, "Manifest copied");
                });

        TextView foot = new TextView(this);
        foot.setText("A plugin's own code is not run by this build: the contributions above are the ones it"
                + " declares in its manifest. Executing it needs a plugin SPI shipped as a library, and that"
                + " is a separate piece of work.");
        foot.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.text2));
        foot.setTextSize(12);
        foot.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 16));
        list.addView(foot);
    }

    /** One line saying what a plugin declares, for its row. */
    private static String declared(Plugins.Info i) {
        StringBuilder sb = new StringBuilder();
        if (i.templates.size() > 0) sb.append(i.templates.size()).append(" template(s)");
        if (i.snippets.size() > 0) sb.append(sb.length() == 0 ? "" : " \u00B7 ").append(i.snippets.size()).append(" snippet(s)");
        if (i.libraries.size() > 0) sb.append(sb.length() == 0 ? "" : " \u00B7 ").append(i.libraries.size()).append(" coordinate(s)");
        if (sb.length() == 0) sb.append("declares no contributions");
        if (i.capabilities != null && !i.capabilities.isEmpty()) sb.append(" \u00B7 ").append(i.capabilities);
        return sb.toString();
    }

    private String details(Plugins.Info i) {
        StringBuilder sb = new StringBuilder();
        sb.append("package: ").append(i.pkg).append('\n');
        sb.append("version: ").append(i.version).append('\n');
        sb.append("size: ").append(i.sizeKb).append(" KB\n");
        sb.append("developer: ").append(or(i.developer, "not declared")).append('\n');
        sb.append("capabilities: ").append(or(i.capabilities, "not declared")).append('\n');
        sb.append("min host: ").append(or(i.minHost, "not declared")).append('\n');
        sb.append("enabled: ").append(i.enabled ? "yes" : "no").append('\n');
        sb.append("\ndescription:\n").append(or(i.description, "none")).append('\n');
        sb.append("\ntemplates: ").append(i.templates.size()).append('\n');
        for (Plugins.Template t : i.templates) {
            sb.append("  ").append(t.name).append(" (").append(t.id).append(", ")
              .append(t.files.size()).append(" file(s))\n");
            if (t.desc != null && !t.desc.isEmpty()) sb.append("    ").append(t.desc).append('\n');
        }
        sb.append("snippets: ").append(i.snippets.size()).append('\n');
        for (Plugins.Snippet s : i.snippets) sb.append("  ").append(s.name).append('\n');
        sb.append("libraries: ").append(i.libraries.size()).append('\n');
        for (String l : i.libraries) sb.append("  ").append(l).append('\n');
        return sb.toString();
    }

    private static String or(String v, String fallback) {
        return v == null || v.isEmpty() ? fallback : v;
    }

    private static List<String> names(List<?> in) {
        List<String> out = new java.util.ArrayList<>();
        for (Object o : in) {
            if (o instanceof Plugins.Template) out.add(((Plugins.Template) o).plugin + " \u00B7 " + ((Plugins.Template) o).name);
            else if (o instanceof Plugins.Snippet) out.add(((Plugins.Snippet) o).plugin + " \u00B7 " + ((Plugins.Snippet) o).name);
        }
        return out;
    }

    /** The items one per line, then the sentence that explains where they are used. */
    private static String list(List<String> items, String note) {
        StringBuilder sb = new StringBuilder();
        if (items == null || items.isEmpty()) sb.append("Nothing is declared by the enabled plugins.\n\n");
        else for (String s : items) sb.append("\u2022 ").append(s).append('\n');
        sb.append('\n').append(note);
        return sb.toString();
    }
}
