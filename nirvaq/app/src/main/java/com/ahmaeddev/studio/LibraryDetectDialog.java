package com.ahmaeddev.studio;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ahmaeddev.studio.build.Catalog;
import com.ahmaeddev.studio.build.LibraryDetector;
import com.ahmaeddev.studio.core.ModuleCfg;
import com.ahmaeddev.studio.core.Project;
import com.ahmaeddev.studio.core.UI;
import com.ahmaeddev.studio.core.Variant;
import com.ahmaeddev.studio.core.Res;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** "Libraries your code needs": reads imports and layout tags, then adds and downloads what is missing. */
final class LibraryDetectDialog {
    private LibraryDetectDialog() {}

    static void show(final Activity act, final Project project, final Runnable after) {
        List<File> java = new ArrayList<>(project.javaDirs), res = new ArrayList<>();
        if (project.resDir != null) res.add(project.resDir);
        for (ModuleCfg m : project.orderedModules()) { java.addAll(m.javaDirs); if (m.resDir != null) res.add(m.resDir); }
        Variant v = project.activeVariant();
        for (File d : new File[]{v.flavorDir, v.typeDir}) {
            if (d == null) continue;
            java.add(new File(d, "java"));
            res.add(new File(d, "res"));
        }
        final List<LibraryDetector.Suggestion> sug = LibraryDetector.detect(java, res, project.dependencies);
        if (sug.isEmpty()) { UI.toast(act, Res.s(R.string.no_missing_libraries_found_your_code_is_covered)); return; }

        LinearLayout box = UI.vbox(act);
        box.setPaddingRelative(UI.dp(act, 20), UI.dp(act, 4), UI.dp(act, 20), UI.dp(act, 4));
        box.addView(UI.label(act, Res.s(R.string.these_libraries_are_used_by_your_code_but_not_added_yet), 12, true));
        final List<CheckBox> boxes = new ArrayList<>();
        for (LibraryDetector.Suggestion s : sug) {
            LinearLayout row = UI.vbox(act);
            row.setPaddingRelative(0, UI.dp(act, 8), 0, 0);
            CheckBox cb = new CheckBox(act);
            cb.setText(s.lib.name);
            cb.setTextColor(UI.color(act, R.attr.bText));
            cb.setTextSize(15);
            cb.setChecked(s.auto());
            cb.setEnabled(s.auto());
            row.addView(cb);
            TextView why = UI.label(act, s.reason + (s.auto() ? "" : "\n" + s.lib.note), 11, true);
            why.setPaddingRelative(UI.dp(act, 32), 0, 0, 0);
            row.addView(why);
            box.addView(row);
            boxes.add(cb);
        }
        ScrollView sv = new ScrollView(act);
        sv.addView(box);
        UI.dialog(act).setTitle(Res.s(R.string.detected_libraries)).setView(sv).setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.add_download), (d, w) -> {
                    for (int i = 0; i < sug.size(); i++) {
                        if (!boxes.get(i).isChecked()) continue;
                        Catalog.Lib lib = sug.get(i).lib;
                        for (String c : lib.coords) {
                            String[] cp = c.split(":");
                            boolean has = false;
                            for (String dep : project.dependencies) { String[] dp = dep.split(":"); if (dp.length >= 2 && dp[0].equals(cp[0]) && dp[1].equals(cp[1])) has = true; }
                            if (!has) project.dependencies.add(c);
                        }
                    }
                    try { project.save(); } catch (Exception e) { UI.toast(act, e.getMessage()); }
                    if (after != null) after.run();
                    DownloadDialog.run(act, project.dependencies, null);
                }).show();
    }
}
