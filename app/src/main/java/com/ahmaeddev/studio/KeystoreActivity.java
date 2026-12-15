package com.ahmaeddev.studio;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import com.ahmaeddev.studio.build.KeyTool;
import com.ahmaeddev.studio.build.Keystores;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.FilePicker;
import com.ahmaeddev.studio.core.UI;
import com.ahmaeddev.studio.core.Res;
import com.ahmaeddev.studio.core.Fonts;

import java.io.File;
import java.util.List;

/** Create / import / export / choose the key used to sign built apps. */
public class KeystoreActivity extends BaseActivity {

    private LinearLayout list;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = UI.vbox(this);
        root.setBackgroundColor(UI.color(this, R.attr.bBg));
        root.setFitsSystemWindows(true);

        LinearLayout top = UI.hbox(this);
        top.setPaddingRelative(UI.dp(this, 6), 0, UI.dp(this, 12), 0);
        ImageButton back = new ImageButton(this, null, 0, R.style.BIconBtn);
        back.setImageResource(R.drawable.ic_arrow_back);
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(UI.dp(this, 48), UI.dp(this, 56)));
        TextView title = UI.label(this, Res.s(R.string.signing_keys), 20, false);
        title.setTypeface(Fonts.medium());
        top.addView(title);
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UI.dp(this, 56)));

        ScrollView sv = new ScrollView(this);
        LinearLayout body = UI.vbox(this);
        body.setPaddingRelative(UI.dp(this, 16), UI.dp(this, 4), UI.dp(this, 16), UI.dp(this, 32));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        body.addView(UI.label(this, Res.s(R.string.the_selected_key_signs_every_apk_app_builds_keep_your_own_ke), 12, true));
        TextView gen = UI.button(this, Res.s(R.string.generate_new_key), true);
        TextView imp = UI.button(this, Res.s(R.string.import_keystore_p12_jks_bks), false);
        body.addView(gen);
        body.addView(imp);
        list = UI.vbox(this);
        list.setPaddingRelative(0, UI.dp(this, 16), 0, 0);
        body.addView(list);
        setContentView(root);
        styleBars();
        gen.setOnClickListener(v -> generateDialog());
        imp.setOnClickListener(v -> importDialog());
        render();
    }

    private void render() {
        list.removeAllViews();
        String active = Keystores.activeId(this);
        try {
            addRow(Keystores.debug(this), active.equals(Keystores.DEBUG_ID) || Keystores.list(this).isEmpty() && active.equals(Keystores.DEBUG_ID), true);
        } catch (Exception e) {
            list.addView(UI.label(this, Res.s(R.string.debug_key_error_arg_1, e.getMessage()), 12, true));
        }
        List<Keystores.Entry> all = Keystores.list(this);
        for (Keystores.Entry e : all) addRow(e, e.id.equals(active), false);
    }

    private void addRow(final Keystores.Entry e, boolean selected, final boolean isDebug) {
        LinearLayout r = UI.hbox(this);
        r.setBackgroundResource(R.drawable.bg_card);
        r.setPaddingRelative(UI.dp(this, 14), UI.dp(this, 12), UI.dp(this, 14), UI.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UI.dp(this, 8);
        r.setLayoutParams(lp);
        LinearLayout col = UI.vbox(this);
        col.addView(UI.label(this, e.name, 15, false));
        col.addView(UI.label(this, Res.s(R.string.alias_arg_1_arg_2, e.alias, (isDebug ? "  •  auto-generated" : "")), 12, true));
        r.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (selected) {
            TextView t = UI.label(this, Res.s(R.string.active), 11, false);
            t.setTextColor(UI.color(this, R.attr.bAccent));
            r.addView(t);
        }
        r.setOnClickListener(v -> { Keystores.setActive(this, e.id); render(); UI.toast(this, Res.s(R.string.arg_1_is_now_the_signing_key, e.name)); });
        r.setOnLongClickListener(v -> { rowMenu(e, isDebug, v); return true; });
        list.addView(r);
    }

    private void rowMenu(final Keystores.Entry e, boolean isDebug, View anchor) {
        com.ahmaeddev.studio.core.MenuSheet m = new com.ahmaeddev.studio.core.MenuSheet(this)
                .header(e.name)
                .add(0, R.drawable.mi_check, Res.s(R.string.use_this_key))
                .add(1, R.drawable.mi_info, Res.s(R.string.details))
                .add(2, R.drawable.mi_download, Res.s(R.string.export));
        if (!isDebug) m.divider().danger(3, R.drawable.ic_delete, Res.s(R.string.delete));
        m.show(anchor, new com.ahmaeddev.studio.core.MenuSheet.Pick() {
            @Override public void on(int id) {
                switch (id) {
                    case 0: Keystores.setActive(KeystoreActivity.this, e.id); render(); break;
                    case 1: details(e); break;
                    case 2:
                        try { Keystores.export(KeystoreActivity.this, e);
                              UI.toastLong(KeystoreActivity.this, Res.s(R.string.exported_to_arg_1, Keystores.exportDir().getAbsolutePath())); }
                        catch (Exception ex) { UI.toast(KeystoreActivity.this, ex.getMessage()); }
                        break;
                    case 3:
                        UI.dialog(KeystoreActivity.this).setTitle(Res.s(R.string.delete_key))
                                .setMessage(Res.s(R.string.apps_signed_with_it_can_no_longer_be_updated_unless_you_keep))
                                .setNegativeButton(Res.s(R.string.cancel), null)
                                .setPositiveButton(Res.s(R.string.delete), (dd, ww) -> { Keystores.remove(KeystoreActivity.this, e); render(); }).show();
                        break;
                }
            }
        });
    }

    private void details(Keystores.Entry e) {
        try {
            KeyTool.Info i = KeyTool.describe(e.path(this), e.storePass.toCharArray(), e.alias);
            String s = "Alias: " + i.alias + "\nType: " + i.type + "\nOwner: " + i.owner + "\nValid: " + i.validFrom + " → " + i.validTo
                    + "\n\nSHA-1:\n" + i.sha1 + "\n\nSHA-256:\n" + i.sha256;
            AlertDialog d = UI.message(this, e.name, s);
            TextView m = d.findViewById(android.R.id.message);
            if (m != null) m.setTextIsSelectable(true);
        } catch (Exception ex) {
            UI.message(this, Res.s(R.string.cannot_read_key), String.valueOf(ex.getMessage()));
        }
    }

    // ------------------------------------------------------------------ generate

    private LinearLayout labeled(String label, View v) {
        LinearLayout l = UI.vbox(this);
        TextView t = UI.label(this, label, 12, true);
        t.setPaddingRelative(0, UI.dp(this, 10), 0, 0);
        l.addView(t);
        l.addView(v);
        return l;
    }

    private void generateDialog() {
        ScrollView sv = new ScrollView(this);
        LinearLayout f = UI.vbox(this);
        f.setPaddingRelative(UI.dp(this, 20), UI.dp(this, 4), UI.dp(this, 20), UI.dp(this, 8));
        sv.addView(f);
        final EditText name = UI.input(this, Res.s(R.string.my_release_key), "My release key");
        final EditText alias = UI.input(this, Res.s(R.string.alias_2), "key0");
        final EditText pass = UI.input(this, Res.s(R.string.password_min_6_chars), "");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        final EditText cn = UI.input(this, Res.s(R.string.your_name_or_app_name), "");
        final EditText ou = UI.input(this, Res.s(R.string.organizational_unit), "");
        final EditText o = UI.input(this, Res.s(R.string.organization), "");
        final EditText city = UI.input(this, Res.s(R.string.city), "");
        final EditText st = UI.input(this, Res.s(R.string.state_region), "");
        final EditText c = UI.input(this, Res.s(R.string.country_code_e_g_bd), "");
        final EditText years = UI.numberInput(this, Res.s(R.string.validity_years), 30);
        final Spinner size = new Spinner(this);
        size.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, new String[]{Res.s(R.string.n_2048_bit), Res.s(R.string.n_4096_bit)}));
        f.addView(labeled(Res.s(R.string.key_name), name));
        f.addView(labeled(Res.s(R.string.alias), alias));
        f.addView(labeled(Res.s(R.string.password_keystore_key), pass));
        f.addView(labeled(Res.s(R.string.common_name_cn), cn));
        f.addView(labeled(Res.s(R.string.organizational_unit_ou), ou));
        f.addView(labeled(Res.s(R.string.organization_o), o));
        f.addView(labeled(Res.s(R.string.city_l), city));
        f.addView(labeled(Res.s(R.string.state_st), st));
        f.addView(labeled(Res.s(R.string.country_code_c), c));
        f.addView(labeled(Res.s(R.string.validity_in_years), years));
        f.addView(labeled(Res.s(R.string.rsa_key_size), size));
        final AlertDialog dlg = UI.dialog(this).setTitle(Res.s(R.string.generate_signing_key)).setView(sv)
                .setPositiveButton(Res.s(R.string.generate), null).setNegativeButton(Res.s(R.string.cancel), null).create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final String pw = pass.getText().toString();
            if (pw.length() < 6) { pass.setError("At least 6 characters"); return; }
            final String al = alias.getText().toString().trim().isEmpty() ? "key0" : alias.getText().toString().trim();
            final String nm = name.getText().toString().trim().isEmpty() ? al : name.getText().toString().trim();
            String cc = c.getText().toString().trim().toUpperCase();
            if (!cc.isEmpty() && cc.length() != 2) { c.setError("2 letters"); return; }
            int yr;
            try { yr = Integer.parseInt(years.getText().toString().trim()); } catch (Exception e) { yr = 30; }
            final int yrs = Math.max(1, Math.min(100, yr));
            final int bits = size.getSelectedItemPosition() == 1 ? 4096 : 2048;
            final String ccf = cc;
            final String cnv = cn.getText().toString(), ouv = ou.getText().toString(), ov = o.getText().toString(),
                    lv = city.getText().toString(), sv2 = st.getText().toString();
            dlg.dismiss();
            UI.toast(this, Res.s(R.string.generating_key));
            new Thread(() -> {
                String msg;
                try {
                    File f2 = FileUtil.unique(new File(Keystores.dir(this), nm.replaceAll("[^A-Za-z0-9._-]", "_") + ".p12"));
                    KeyTool.generate(f2, al, pw.toCharArray(), pw.toCharArray(), cnv.isEmpty() ? nm : cnv, ouv, ov, lv, sv2, ccf, yrs, bits);
                    Keystores.Entry e = Keystores.add(this, nm, f2, al, pw, pw);
                    Keystores.setActive(this, e.id);
                    msg = "Key created and selected: " + nm;
                } catch (Exception ex) { msg = "Failed: " + ex.getMessage(); }
                final String m = msg;
                runOnUiThread(() -> { UI.toastLong(this, m); render(); });
            }).start();
        });
    }

    // ------------------------------------------------------------------ import

    private void importDialog() {
        FilePicker.pickFile(this, "Select keystore file", android.os.Environment.getExternalStorageDirectory(),
                new String[]{"p12", "pfx", "jks", "keystore", "bks", "ks"}, src -> {
                    LinearLayout f = UI.vbox(this);
                    f.setPaddingRelative(UI.dp(this, 20), UI.dp(this, 4), UI.dp(this, 20), 0);
                    final EditText name = UI.input(this, Res.s(R.string.key_name), src.getName());
                    final EditText alias = UI.input(this, Res.s(R.string.alias_leave_empty_to_auto_detect), "");
                    final EditText sp = UI.input(this, Res.s(R.string.keystore_password), "");
                    sp.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
                    final EditText kp = UI.input(this, Res.s(R.string.key_password_empty_same), "");
                    kp.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
                    f.addView(name); f.addView(alias); f.addView(sp); f.addView(kp);
                    final AlertDialog dlg = UI.dialog(this).setTitle(Res.s(R.string.import_keystore)).setView(f)
                            .setPositiveButton(Res.s(R.string.import_1), null).setNegativeButton(Res.s(R.string.cancel), null).create();
                    dlg.show();
                    dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                        String spw = sp.getText().toString();
                        String kpw = kp.getText().toString().isEmpty() ? spw : kp.getText().toString();
                        try {
                            KeyTool.Info i = KeyTool.describe(src, spw.toCharArray(), alias.getText().toString().trim());
                            File dst = FileUtil.unique(new File(Keystores.dir(this), src.getName()));
                            FileUtil.copyFile(src, dst);
                            Keystores.Entry e = Keystores.add(this, name.getText().toString().trim().isEmpty() ? src.getName() : name.getText().toString().trim(),
                                    dst, i.alias, spw, kpw);
                            Keystores.setActive(this, e.id);
                            dlg.dismiss();
                            render();
                            UI.toast(this, Res.s(R.string.imported_and_selected));
                        } catch (Exception ex) {
                            UI.toastLong(this, Res.s(R.string.cannot_open_keystore_arg_1, ex.getMessage()));
                        }
                    });
                });
    }
}
