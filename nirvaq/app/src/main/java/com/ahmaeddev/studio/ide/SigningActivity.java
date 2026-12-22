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
import java.util.List;

/**
 * The release signing of this app: the build type of the project, the keystore that signs a release
 * build, and the signature schemes that keystore's APK carries.
 *
 * <p>One screen and one store. A keystore lives in {@code build.Keystores} and is selected here;
 * the build reads the same selection, so the key shown as selected is the key that signs the APK,
 * and a debug build uses the built-in debug key instead.</p>
 */
public class SigningActivity extends SettingsBase {

    private static final int REQ_KEYSTORE = 41;
    private Project p;

    @Override protected String screenTitle() { return "Signing"; }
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

    /** The build type stored with this project, defaulting to what a new project starts with. */
    private static String buildType(Project p) {
        if (p.activeBuildType == null || p.activeBuildType.isEmpty()) return Prefs.defBuildType();
        return p.activeBuildType;
    }

    /** The key a release build uses right now. */
    private com.ahmaeddev.studio.build.Keystores.Entry active() {
        try {
            return com.ahmaeddev.studio.build.Keystores.active(this);
        } catch (Throwable t) {
            return null;
        }
    }

    private void build() {
        list.removeAllViews();
        label(list, "BUILD");
        LinearLayout c = card();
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
                buildType(p) + (p.activeFlavor == null || p.activeFlavor.isEmpty() ? "" : " · " + p.activeFlavor),
                false, () -> Sheets.info(this, "Variants", "Each project keeps its own build type and flavour, and"
                        + " every variant has its own configuration, its own output folder and its own build log."
                        + " A release variant is signed with the key selected below; a debug variant with the"
                        + " built-in debug key. This choice decides what the build screen assembles now, and"
                        + " Settings only decides what a brand new project starts with."));
        choice(c, R.drawable.ic_box, 1, "Package format", new String[]{"APK", "AAB (Play bundle)"},
                () -> "aab".equals(Prefs.getS("format", "apk")) ? 1 : 0, i -> Prefs.s("format", i == 1 ? "aab" : "apk"));

        label(list, "KEY THAT SIGNS A RELEASE BUILD");
        c = card();
        com.ahmaeddev.studio.build.Keystores.Entry on = active();
        action(c, R.drawable.ic_ok, 2, "Debug keystore",
                "Built in · used for debug builds, never asked for a release", false, () ->
                Sheets.info(this, "The debug keystore", "Debug builds are signed with a throw-away key (alias"
                        + " androiddebugkey) that this app creates by itself. An APK signed with it can be"
                        + " installed for testing but cannot be published."));
        List<com.ahmaeddev.studio.build.Keystores.Entry> keys = com.ahmaeddev.studio.build.Keystores.list(this);
        if (keys.isEmpty()) {
            action(c, R.drawable.ic_warn, 0, "No keystore yet",
                    "Create one below, or import the .p12 / .jks you already publish with", false, () ->
                    Sheets.info(this, "No keystore", "A release build needs a key. Create one here and keep a copy"
                            + " of the file and its passwords somewhere safe: without them you cannot ship an"
                            + " update to an app you already published."));
        }
        int col = 0;
        for (final com.ahmaeddev.studio.build.Keystores.Entry e : keys) {
            boolean selected = on != null && on.id.equals(e.id);
            action(c, R.drawable.ic_box, col++ % 4, e.name,
                    e.alias + (selected ? " · selected for release builds" : " · tap to select"), false, () -> {
                        com.ahmaeddev.studio.build.Keystores.setActive(this, e.id);
                        LogStore.i("Signing", "Release key for " + p.name + " set to " + e.name);
                        build();
                    });
        }
        if (on != null && !"debug".equals(on.id)) {
            action(c, R.drawable.ic_set, 1, "Key details", on.name + " · " + on.alias, false, this::details);
            action(c, R.drawable.ic_save, 0, "Export this keystore to Downloads",
                    "Writes the keystore and a PEM certificate you can keep", false, this::exportKey);
            action(c, R.drawable.ic_folder, 3, "Share this keystore", "Sends the file through another app", false, this::shareKey);
            action(c, R.drawable.ic_trash, 2, "Remove this keystore",
                    "Deletes this app's copy · your original file is not touched", true, () ->
                    Sheets.confirm(this, "Remove this keystore?",
                            "The copy of the keystore that this app holds, and its passwords, are deleted. Your"
                                    + " original file is not touched.", "Remove", true, () -> {
                                com.ahmaeddev.studio.build.Keystores.remove(this, on);
                                LogStore.i("Signing", "Keystore removed: " + on.name);
                                build();
                            }));
        }

        label(list, "CREATE OR IMPORT");
        c = card();
        action(c, R.drawable.ic_set, 1, "Create a new keystore",
                "File name, store password, key password, alias, validity and CN", false, this::createKey);
        action(c, R.drawable.ic_folder, 0, "Import an existing keystore",
                "Pick a .p12, .pfx, .bks or .jks file and enter its passwords", false, this::importKey);

        label(list, "SIGNATURE SCHEMES");
        c = card();
        sw(c, R.drawable.ic_check, 0, "v1 (JAR signature)", "Needed by installers below API 24",
                () -> com.ahmaeddev.studio.core.Prefs.signV1(this), v -> com.ahmaeddev.studio.core.Prefs.put(this, com.ahmaeddev.studio.core.Prefs.SIGN_V1, v));
        sw(c, R.drawable.ic_check, 1, "v2 (APK signature)", "The signature inside the archive",
                () -> com.ahmaeddev.studio.core.Prefs.signV2(this), v -> com.ahmaeddev.studio.core.Prefs.put(this, com.ahmaeddev.studio.core.Prefs.SIGN_V2, v));
        sw(c, R.drawable.ic_layers, 2, "v3 (key rotation)", "Lets a later version change the key",
                () -> com.ahmaeddev.studio.core.Prefs.signV3(this), v -> com.ahmaeddev.studio.core.Prefs.put(this, com.ahmaeddev.studio.core.Prefs.SIGN_V3, v));
        sw(c, R.drawable.ic_cloud, 3, "v4 (incremental install)", "Writes a .idsig file beside the APK · needs v2 or v3",
                () -> com.ahmaeddev.studio.core.Prefs.signV4Wanted(this), v -> com.ahmaeddev.studio.core.Prefs.put(this, com.ahmaeddev.studio.core.Prefs.SIGN_V4, v));
        action(c, R.drawable.ic_ok, 2, "Schemes applied to a release build",
                schemesText(), false, () -> Sheets.info(this, "Signature schemes",
                "Every APK signed here carries the schemes that are on:\n• v1 is the JAR signature, the only one"
                        + " an installer below API 24 understands\n• v2 is the signature inside the archive,"
                        + " checked without unpacking it\n• v3 also proves a key rotation\n• v4 does not live in"
                        + " the APK: it is the detached .idsig file written next to it, which is what an"
                        + " incremental install checks the parts it did not download against\nv4 needs v2 or v3,"
                        + " so asking for v4 alone gives an ordinary v2/v3 signature.\n\nCurrently: " + schemesText()));
        if (com.ahmaeddev.studio.core.Prefs.signV4Wanted(this) && !com.ahmaeddev.studio.core.Prefs.signV4(this)) {
            action(c, R.drawable.ic_warn, 3, "v4 is asked for but cannot be used",
                    "Turn on v2 or v3 as well", false, () ->
                    Sheets.info(this, "v4 needs v2 or v3", "A v4 signature is a proof about an APK that is already"
                            + " signed with v2 or v3, so apksig refuses v4 on its own. Turn one of them on and v4"
                            + " takes effect."));
        }
    }


    /** "v1 v2 v3 v4": the schemes a release build signed here carries right now. */
    private String schemesText() {
        com.ahmaeddev.studio.build.Signer.Schemes s = new com.ahmaeddev.studio.build.Signer.Schemes();
        s.v1 = com.ahmaeddev.studio.core.Prefs.signV1(this);
        s.v2 = com.ahmaeddev.studio.core.Prefs.signV2(this);
        s.v3 = com.ahmaeddev.studio.core.Prefs.signV3(this);
        s.v4 = com.ahmaeddev.studio.core.Prefs.signV4(this);
        return s.text();
    }

    private void details() {
        com.ahmaeddev.studio.build.Keystores.Entry e = active();
        if (e == null || "debug".equals(e.id)) return;
        try {
            com.ahmaeddev.studio.build.KeyTool.Info i = com.ahmaeddev.studio.build.KeyTool.describe(
                    e.path(this), e.storePass.toCharArray(), e.alias);
            Sheets.info(this, e.name, "Alias: " + i.alias + "\nType: " + i.type + "\nOwner: " + i.owner
                    + "\nValid from: " + i.validFrom + "\nValid until: " + i.validTo
                    + "\nSHA-256: " + i.sha256 + "\n\nRelease builds sign with these schemes: " + schemesText());
        } catch (Throwable t) {
            Sheets.info(this, "The key could not be read", String.valueOf(t.getMessage()) + "\n\nCheck the store"
                    + " password and the alias. A JKS file can be converted with: keytool -importkeystore"
                    + " -deststoretype pkcs12");
        }
    }

    private void exportKey() {
        com.ahmaeddev.studio.build.Keystores.Entry e = active();
        if (e == null || "debug".equals(e.id)) return;
        try {
            com.ahmaeddev.studio.build.Keystores.export(this, e);
            File dir = com.ahmaeddev.studio.build.Keystores.backup(this, e).getParentFile();
            Sheets.info(this, "Key exported", "The keystore and its certificate are in:\n" + dir
                    + "\n\nKeep a copy somewhere safe. Without the key and its passwords you cannot ship an update"
                    + " to an app you already published.");
        } catch (Throwable t) {
            Sheets.info(this, "The key could not be exported", String.valueOf(t.getMessage()));
        }
    }

    private void shareKey() {
        com.ahmaeddev.studio.build.Keystores.Entry e = active();
        if (e == null || "debug".equals(e.id)) return;
        try {
            com.ahmaeddev.studio.core.Installer.share(this, com.ahmaeddev.studio.build.Keystores.backup(this, e));
        } catch (Throwable t) {
            Sheets.info(this, "The key could not be shared", String.valueOf(t.getMessage()));
        }
    }

    // ---- creating and importing -----------------------------------------------------------

    private void ask(String title, String hint, String save, Sheets.Validator check, Sheets.OnText next) {
        Sheets.input(this, title, hint, "", save, check, next);
    }

    private static int years(String v) {
        try { return Integer.parseInt(v.trim()); } catch (NumberFormatException e) { return 0; }
    }

    /** A file name a keystore can be written to: no separators, and an extension keytool produces. */
    private static String nameProblem(String v) {
        String s = v == null ? "" : v.trim();
        if (s.isEmpty()) return "Enter a name for the keystore file";
        if (s.contains("/") || s.contains("\\")) return "A plain file name, without a folder";
        String low = s.toLowerCase(java.util.Locale.ROOT);
        if (!(low.endsWith(".p12") || low.endsWith(".pfx") || low.endsWith(".jks") || low.endsWith(".bks") || low.endsWith(".keystore")))
            return "Ends with .p12, .pfx, .jks, .bks or .keystore";
        return null;
    }

    /** Creates a keystore with the parameters the user chooses, and selects it for release builds. */
    private void createKey() {
        ask("Keystore file name", "release.p12", "Next", SigningActivity::nameProblem, name ->
        ask("Store password", "at least 6 characters", "Next",
                v -> v.length() >= 6 ? null : "Use at least 6 characters", sp ->
        ask("Key password", "empty uses the store password", "Next", v -> null, kp ->
        ask("Key alias", "release", "Next", v -> v.trim().isEmpty() ? "Enter an alias for this key" : null, alias ->
        ask("Certificate name (CN)", "AhmaedDev", "Next", v -> v.trim().isEmpty() ? "Enter a name for the certificate" : null, cn ->
        ask("Valid for how many years", "25", "Create",
                v -> years(v) >= 1 && years(v) <= 100 ? null : "A whole number of years, 1 to 100", y -> {
                    File out = new File(com.ahmaeddev.studio.build.Keystores.dir(this), name.trim());
                    try {
                        com.ahmaeddev.studio.build.KeyTool.generate(out, alias.trim(), sp.toCharArray(),
                                (kp.isEmpty() ? sp : kp).toCharArray(), cn.trim(), "", cn.trim(), "", "", "",
                                years(y), 2048);
                        com.ahmaeddev.studio.build.Keystores.Entry e = com.ahmaeddev.studio.build.Keystores.add(
                                this, out.getName(), out, alias.trim(), sp, kp.isEmpty() ? sp : kp);
                        com.ahmaeddev.studio.build.Keystores.setActive(this, e.id);
                        LogStore.i("Signing", "Keystore created for " + p.name + ": " + e.name + " (" + e.alias + ")");
                        Ui.snack(this, "Keystore created and selected");
                        build();
                    } catch (Throwable t) {
                        out.delete();   // a half-written keystore must not look like a usable one
                        Sheets.info(this, "The keystore could not be created", String.valueOf(t.getMessage()));
                    }
                }))))));
    }

    private void importKey() {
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
        String display = "keystore.p12";
        try (Cursor cur = getContentResolver().query(uri, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int ix = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (ix >= 0 && cur.getString(ix) != null) display = cur.getString(ix);
            }
        } catch (Exception ignored) {
            // the generic name stands
        }
        File dir = com.ahmaeddev.studio.build.Keystores.dir(this);
        dir.mkdirs();
        File out = new File(dir, freeName(dir, display));
        try (InputStream in = getContentResolver().openInputStream(uri); FileOutputStream os = new FileOutputStream(out)) {
            if (in == null) throw new java.io.IOException("Could not open the file");
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
        } catch (Exception e) {
            out.delete();
            LogStore.e("Signing", "Keystore import failed", e);
            Ui.snack(this, "Could not read that file");
            return;
        }
        importParams(out, display);
    }

    /** Asks for the alias and the passwords of an imported file, then records it. */
    private void importParams(final File out, final String display) {
        ask("Alias inside " + display, "release", "Next", v -> v.trim().isEmpty() ? "Enter the alias of the key" : null, alias ->
        ask("Store password", "the password of the keystore file", "Next", v -> v.isEmpty() ? "Enter the store password" : null, sp ->
        ask("Key password", "empty uses the store password", "Import", v -> null, kp -> {
            try {
                com.ahmaeddev.studio.build.Keystores.Entry e = com.ahmaeddev.studio.build.Keystores.add(
                        this, display, out, alias.trim(), sp, kp.isEmpty() ? sp : kp);
                com.ahmaeddev.studio.build.Keystores.setActive(this, e.id);
                LogStore.i("Signing", "Keystore imported for " + p.name + ": " + display);
                Ui.snack(this, "Keystore imported and selected");
                build();
            } catch (Throwable t) {
                Sheets.info(this, "The keystore could not be recorded", String.valueOf(t.getMessage()));
            }
        })));
    }

    /** A name in this folder that nothing else uses, so an import cannot overwrite another key. */
    private static String freeName(File dir, String wanted) {
        String clean = wanted == null || wanted.trim().isEmpty() ? "keystore.p12" : wanted.trim().replaceAll("[^\\w.\\-]", "_");
        String base = clean, ext = "";
        int dot = clean.lastIndexOf('.');
        if (dot > 0) {
            base = clean.substring(0, dot);
            ext = clean.substring(dot);
        }
        File f = new File(dir, clean);
        int i = 1;
        while (f.exists()) f = new File(dir, base + "-" + i++ + ext);
        return f.getName();
    }
}
