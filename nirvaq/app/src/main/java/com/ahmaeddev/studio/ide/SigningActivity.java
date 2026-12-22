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

    /** The build type stored with this project, defaulting to the app-wide preference. */
    private static String buildType(Project p) {
        if (p.activeBuildType == null || p.activeBuildType.isEmpty())
            return Prefs.release() ? "release" : "debug";
        return p.activeBuildType;
    }

    private com.ahmaeddev.studio.build.Keystores.Entry autoKey;

    private void generateKey() {
        try {
            com.ahmaeddev.studio.build.Keystores.Entry e = com.ahmaeddev.studio.build.Keystores.generateAuto(this, p.name);
            com.ahmaeddev.studio.build.Keystores.setActive(this, e.id);
            LogStore.i("Signing", "Release key generated for " + p.name + ": " + e.alias);
            Ui.snack(this, "Key generated and selected");
            build();
        } catch (Throwable t) {
            Sheets.info(this, "The key could not be created", String.valueOf(t.getMessage()));
        }
    }

    private void exportKey() {
        try {
            com.ahmaeddev.studio.build.Keystores.Entry e = com.ahmaeddev.studio.build.Keystores.active(this);
            com.ahmaeddev.studio.build.Keystores.export(this, e);
            File dir = com.ahmaeddev.studio.build.Keystores.backup(this, e).getParentFile();
            Sheets.info(this, "Key exported", "The keystore and its certificate are in:\n" + dir
                    + "\n\nKeep a copy somewhere safe. Without the key and its passwords you cannot ship an"
                    + " update to an app you already published.");
        } catch (Throwable t) {
            Sheets.info(this, "The key could not be exported", String.valueOf(t.getMessage()));
        }
    }

    private void build() {
        list.removeAllViews();
        autoKey = com.ahmaeddev.studio.build.Keystores.findAuto(this, p.name);
        label(list, "BUILD");
        LinearLayout c = card();
        // stored with the project, so two projects can assemble different build types
        choice(c, R.drawable.ic_build, 0, "Build type for this project", new String[]{"Debug", "Release"},
                () -> "release".equals(buildType(p)) ? 1 : 0,
                i -> {
                    p.activeBuildType = i == 1 ? "release" : "debug";
                    if (i == 0) p.activeFlavor = "";
                    ProjectRepo.get().update(p);
                    LogStore.i("Signing", "Build type for " + p.name + " set to " + p.activeBuildType);
                    build();
                });
        action(c, R.drawable.ic_build, 3, "This project assembles",
                buildType(p) + (p.activeFlavor == null || p.activeFlavor.isEmpty() ? "" : " · " + p.activeFlavor), false, () ->
                Sheets.info(this, "Build type", "Stored with this project. The build screen assembles exactly this"
                        + " variant, and its signing follows it: a release variant is signed with the key chosen"
                        + " below, a debug variant with the built-in debug key.\nSettings only decides what a brand"
                        + " new project starts with."));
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
        action(c, R.drawable.ic_set, 1, "Generate a release key for this project",
                autoKey == null ? "Creates a key under this app's storage and selects it" : "Already created: " + autoKey.alias,
                false, this::generateKey);
        action(c, R.drawable.ic_save, 0, "Export the active key to Downloads",
                "Writes the keystore and a PEM certificate you can keep", false, this::exportKey);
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
