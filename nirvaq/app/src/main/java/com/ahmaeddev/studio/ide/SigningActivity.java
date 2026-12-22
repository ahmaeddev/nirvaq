package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.content.Intent;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.widget.LinearLayout;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** Build type, package format and release signing of one project. */
public class SigningActivity extends SettingsBase {

    private static final int REQ_KEYSTORE = 41;
    private Project p;

    @Override protected String screenTitle() { return "Signing and build type"; }
    @Override protected String screenSubtitle() { return p != null ? p.name : null; }

    @Override
    protected void onCreate(android.os.Bundle s) {
        p = ProjectRepo.get().find(getIntent().getStringExtra("project"));
        super.onCreate(s);
    }

    @Override
    protected void onReady() {
        if (p == null) {
            finish();
            return;
        }
        build();
    }

    private void build() {
        list.removeAllViews();
        label(list, "BUILD");
        LinearLayout c = card();
        choice(c, R.drawable.ic_build, 0, "Build type", new String[]{"Debug", "Release"}, () -> Prefs.release() ? 1 : 0,
                i -> {
                    Prefs.s("variant", i == 1 ? "release" : "debug");
                    build();
                });
        choice(c, R.drawable.ic_box, 1, "Package format", new String[]{"APK", "AAB (Play bundle)"},
                () -> "aab".equals(Prefs.packageFormat()) ? 1 : 0, i -> Prefs.s("format", i == 1 ? "aab" : "apk"));

        label(list, "DEBUG SIGNING");
        c = card();
        action(c, R.drawable.ic_ok, 2, "Debug keystore", "Generated automatically \u00B7 used for debug builds", false, () ->
                Sheets.info(this, "Debug keystore", "Debug builds are signed with a throw-away key (alias androiddebugkey). "
                        + "Apps signed this way can be installed for testing but cannot be published."));

        label(list, "RELEASE SIGNING");
        c = card();
        String name = Signing.storeName(p);
        action(c, R.drawable.ic_folder, 0, "Keystore file", name.isEmpty() ? "Not set \u00B7 tap to choose a .p12, .pfx, .bks or .jks file" : name, false, this::pickStore);
        action(c, R.drawable.ic_tag, 1, "Key alias", Signing.alias(p).isEmpty() ? "Not set" : Signing.alias(p), false, () ->
                Sheets.input(this, "Key alias", "alias", Signing.alias(p), "Save", v -> v.trim().isEmpty() ? "Enter the alias" : null, v -> {
                    Signing.setAlias(p, v.trim());
                    build();
                }));
        secret(c, 2, "Store password", Signing.storePass(p), v -> Signing.setStorePass(p, v));
        secret(c, 3, "Key password", Signing.keyPass(p), v -> Signing.setKeyPass(p, v));

        label(list, "SIGNATURE SCHEMES");
        c = card();
        String[] names = {"v1 (JAR signature)", "v2 (APK signature)", "v3 (key rotation)", "v4 (incremental install)"};
        for (int i = 1; i <= 4; i++) {
            final int v = i;
            sw(c, R.drawable.ic_check, i - 1, names[i - 1], null, () -> Signing.scheme(p, v), on -> Signing.setScheme(p, v, on));
        }

        label(list, "CHECK");
        c = card();
        action(c, R.drawable.ic_ok, 2, "Verify keystore", "Opens the keystore and reads the certificate", false, this::verify);
        if (!name.isEmpty()) action(c, R.drawable.ic_trash, 3, "Remove keystore", "Deletes the copy stored in this app", true, () ->
                Sheets.confirm(this, "Remove keystore?", "The app\u2019s copy of the keystore and its passwords are deleted. Your original file is not touched.", "Remove", true, () -> {
                    Signing.clear(this, p);
                    LogStore.i("Signing", "Keystore removed for " + p.name);
                    build();
                }));
        label(list, "NOTE");
        c = card();
        action(c, R.drawable.ic_warn, 3, "Passwords are stored in this app", "They stay in private app storage and are never sent anywhere", false, () -> {});
    }

    private void secret(LinearLayout c, int col, String title, String value, java.util.function.Consumer<String> set) {
        action(c, R.drawable.ic_set, col, title, value.isEmpty() ? "Not set" : "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022", false, () ->
                Sheets.input(this, title, "password", "", "Save", v -> null, v -> {
                    set.accept(v);
                    build();
                }));
    }

    private void pickStore() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_KEYSTORE);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_KEYSTORE || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        String display = "keystore";
        try (Cursor cur = getContentResolver().query(uri, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int ix = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (ix >= 0) display = cur.getString(ix);
            }
        } catch (Exception ignored) {
            // keep the generic name
        }
        File dir = new File(getFilesDir(), "keystores");
        dir.mkdirs();
        String fileName = p.id + ".keystore";
        try (InputStream in = getContentResolver().openInputStream(uri); FileOutputStream out = new FileOutputStream(new File(dir, fileName))) {
            if (in == null) throw new java.io.IOException("Could not open the file");
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } catch (Exception e) {
            LogStore.e("Signing", "Keystore import failed", e);
            Ui.snack(this, "Could not read that file");
            return;
        }
        Signing.setStore(p, fileName, display);
        LogStore.i("Signing", "Keystore imported for " + p.name + ": " + display);
        build();
    }

    private void verify() {
        try {
            Signing.Info i = Signing.verify(this, p);
            Sheets.info(this, i.expired ? "Keystore expired" : "Keystore is valid",
                    "Type: " + i.type + "\nAlias: " + Signing.alias(p) + "\nCertificate: " + i.subject + "\nValid until: " + i.expires
                            + "\nSchemes: " + Signing.schemes(p));
            LogStore.i("Signing", "Keystore verified for " + p.name);
        } catch (Exception e) {
            LogStore.w("Signing", "Verification failed: " + e.getMessage());
            Sheets.info(this, "Verification failed", String.valueOf(e.getMessage()));
        }
    }
}
