package com.ahmaeddev.studio;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ahmaeddev.studio.build.BuildEngine;
import com.ahmaeddev.studio.build.KeyTool;
import com.ahmaeddev.studio.build.Keystores;
import com.ahmaeddev.studio.core.Prefs;
import com.ahmaeddev.studio.core.Project;
import com.ahmaeddev.studio.core.UI;
import com.ahmaeddev.studio.core.Variant;
import com.ahmaeddev.studio.core.Res;
import com.ahmaeddev.studio.core.Fonts;

import java.io.File;
import java.util.List;

/**
 * "Sign APK" and "Export AAB": rebuilds the release variant and signs it with a real release key.
 * A key is generated automatically when the project has none.
 */
final class SignDialog {
    private SignDialog() {}

    private static String shortFp(String sha256) {
        if (sha256 == null || sha256.length() < 17) return sha256 == null ? "" : sha256;
        return sha256.substring(0, 17) + "…";
    }

    static void show(final IdeActivity act, final Project p0, final boolean aab) {
        final Project p = Project.load(p0.root);
        final Variant v = p.releaseVariant();
        final String[] keyId = {""};             // "" = automatic (project key, active key, else a new one)

        LinearLayout box = UI.vbox(act);
        box.setPaddingRelative(UI.dp(act, 20), UI.dp(act, 4), UI.dp(act, 20), UI.dp(act, 8));

        TextView info = UI.label(act, Res.s(R.string.arg_1_variant_arg_2_arg_3_version_arg_4_arg_5, (aab ? "Creates a signed App Bundle (.aab) for Google Play." : "Rebuilds the app as a release and signs it with a real key (v1 + v2 + v3)."), v.name, v.applicationId, v.versionName, v.versionCode), 13, true);
        box.addView(info);

        final TextView keyLine = UI.label(act, "", 13, false);
        keyLine.setPaddingRelative(0, UI.dp(act, 12), 0, UI.dp(act, 4));
        keyLine.setTypeface(Fonts.medium());
        box.addView(keyLine);
        final TextView keySub = UI.label(act, "", 12, true);
        box.addView(keySub);
        Runnable refreshKey = new Runnable() {
            @Override public void run() {
                Keystores.Entry e = null;
                if (!keyId[0].isEmpty()) e = Keystores.byId(act, keyId[0]);
                else {
                    if (v.signingKey != null && !v.signingKey.isEmpty() && !v.signingKey.equals(Keystores.DEBUG_ID)) e = Keystores.byId(act, v.signingKey);
                    if (e == null && !Keystores.activeId(act).equals(Keystores.DEBUG_ID)) e = Keystores.byId(act, Keystores.activeId(act));
                    if (e == null) e = Keystores.findAuto(act, p.name);
                }
                if (e == null) {
                    keyLine.setText(Res.s(R.string.key_new_release_key));
                    keySub.setText(Res.s(R.string.no_signing_key_yet_a_2048_bit_rsa_key_valid_30_years_with_a));
                } else {
                    keyLine.setText(Res.s(R.string.key_arg_1, e.name));
                    String d = "alias " + e.alias;
                    try { KeyTool.Info i = KeyTool.describe(e.path(act), e.storePass.toCharArray(), e.alias); d += "  •  valid to " + i.validTo + "\nSHA-256 " + shortFp(i.sha256); } catch (Exception ignored) { }
                    keySub.setText(d);
                }
            }
        };
        refreshKey.run();

        TextView choose = UI.button(act, Res.s(R.string.choose_another_key), false);
        box.addView(choose);

        final CheckBox r8 = new CheckBox(act);
        r8.setText(Res.s(R.string.shrink_and_obfuscate_with_r8));
        r8.setChecked(v.minify);
        r8.setTextSize(13.5f);
        r8.setTextColor(UI.color(act, R.attr.bText));
        final CheckBox bump = new CheckBox(act);
        bump.setText(Res.s(R.string.increase_version_code_by_1));
        bump.setChecked(Prefs.bool(act, Prefs.AUTO_VERSION, false));
        bump.setTextSize(13.5f);
        bump.setTextColor(UI.color(act, R.attr.bText));
        final CheckBox backup = new CheckBox(act);
        backup.setText(Res.s(R.string.back_up_the_key_to_app_keystores));
        backup.setChecked(true);
        backup.setTextSize(13.5f);
        backup.setTextColor(UI.color(act, R.attr.bText));
        box.addView(r8);
        box.addView(bump);
        box.addView(backup);

        TextView go = UI.button(act, aab ? "Sign and export AAB" : "Sign and build APK", true);
        TextView cancel = UI.button(act, Res.s(R.string.cancel), false);
        box.addView(go);
        box.addView(cancel);
        TextView warn = UI.label(act, Res.s(R.string.keep_a_backup_of_your_key_an_app_can_only_be_updated_with_th), 11, true);
        warn.setPaddingRelative(0, UI.dp(act, 6), 0, 0);
        box.addView(warn);

        ScrollView sv = new ScrollView(act);
        sv.addView(box);
        final AlertDialog d = UI.dialog(act).setTitle(aab ? "Export AAB (signed)" : "Sign APK").setView(sv).create();
        d.show();

        choose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) {
                final List<Keystores.Entry> all = Keystores.list(act);
                com.ahmaeddev.studio.core.MenuSheet m = new com.ahmaeddev.studio.core.MenuSheet(act)
                        .header(Res.s(R.string.signing_key))
                        .add(0, R.drawable.mi_check, Res.s(R.string.key_automatic));
                for (int i = 0; i < all.size(); i++)
                    m.add(i + 1, R.drawable.mi_shield, all.get(i).name);
                m.show(x, new com.ahmaeddev.studio.core.MenuSheet.Pick() {
                    @Override public void on(int w) {
                        keyId[0] = w == 0 ? "" : all.get(w - 1).id;
                        refreshKey.run();
                    }
                });
            }
        });
        cancel.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { d.dismiss(); } });
        go.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) {
                d.dismiss();
                act.runSignedBuild(aab, keyId[0], r8.isChecked(), bump.isChecked(), backup.isChecked());
            }
        });
    }

    /** Resolves the key (generating one when needed). Runs off the main thread. */
    static Keystores.Entry resolveKey(IdeActivity act, Project p, Variant v, String chosenId, boolean backup) throws Exception {
        String pick = chosenId;
        if (pick == null || pick.isEmpty()) pick = v.signingKey;
        boolean existed = Keystores.findAuto(act, p.name) != null;
        Keystores.Entry e = Keystores.forRelease(act, p.name, pick);
        if (!existed && e.name.equals(Keystores.autoKeyName(p.name))) {
            // remember the new key for this project's release build type
            Project q = Project.load(p.root);
            com.ahmaeddev.studio.core.BuildTypeCfg bt = q.findBuildType(v.buildType);
            if (bt != null && !"debug".equals(bt.name) && (bt.signingKey == null || bt.signingKey.isEmpty())) { bt.signingKey = e.id; try { q.save(); } catch (Throwable ignored) { } }
        }
        if (backup) { try { Keystores.backup(act, e); } catch (Throwable ignored) { } }
        return e;
    }

    /** Key details block for the result dialog. */
    static String resultText(BuildEngine.Result r) {
        if (r.keyName == null || r.keyName.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        if (r.keyDebug) sb.append("\n⚠ Signed with the debug key. Not for publishing: use Sign APK.");
        else sb.append("\n✓ Signed with ").append(r.keyName).append(" (release)");
        if (r.keySha256 != null && !r.keySha256.isEmpty()) sb.append("\nSHA-256 ").append(shortFp(r.keySha256));
        return sb.toString();
    }

    static File backupFile(IdeActivity act, String keyName) {
        for (Keystores.Entry e : Keystores.list(act)) if (e.name.equals(keyName)) { try { return Keystores.backup(act, e); } catch (Exception ignored) { } }
        return null;
    }

    static void copyDetails(IdeActivity act, String keyName) {
        for (Keystores.Entry e : Keystores.list(act)) if (e.name.equals(keyName)) {
            KeyTool.Info i = null;
            try { i = KeyTool.describe(e.path(act), e.storePass.toCharArray(), e.alias); } catch (Exception ignored) { }
            UI.copy(act, Res.s(R.string.app_key_details), Keystores.details(e, i));
            UI.toast(act, Res.s(R.string.key_details_copied_store_them_safely));
            return;
        }
        UI.toast(act, Res.s(R.string.key_not_found));
    }
}
