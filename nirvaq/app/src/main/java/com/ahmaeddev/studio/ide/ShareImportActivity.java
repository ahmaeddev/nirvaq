package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import java.io.File;

import com.ahmaeddev.studio.build.GitHelper;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Share import: what another app hands over, turned into something this project can build.
 *
 * <p>The screen is the receiving end of {@code ACTION_SEND} and {@code ACTION_VIEW}. A shared archive
 * is unpacked and read for the marks of a real Android project (a manifest, an app module, a
 * settings file), and only a folder that carries them is taken over as a project; anything else is
 * extracted to a folder and said plainly. A single shared file goes into the project the user picks:
 * a {@code .jar} or {@code .aar} lands in the library folder the build already reads, anything else
 * lands beside the sources. Shared text is saved as a file the user names. Nothing is invented: every
 * row states what was actually received.</p>
 */
public class ShareImportActivity extends SubActivity {

    /** How deep an unpacked archive is searched for a project root. */
    private static final int MAX_DEPTH = 4;

    private File staged;        // the copy of what was shared
    private String stagedName;
    private String sharedText;  // apps that share text instead of a file
    private File unpacked;      // where the archive was unpacked
    private File detectedRoot;  // the folder inside it that looks like a project
    private Project target;     // the project a single file is added to
    private boolean busy;

    @Override protected int contentLayout() { return R.layout.content_list; }
    @Override protected String screenTitle() { return "Share import"; }
    @Override protected String screenSubtitle() { return stagedName != null ? stagedName : "From another app"; }

    @Override
    protected void onReady() {
        target = ProjectRepo.get().find(Prefs.getS("lib_project", ""));
        if (target == null && !ProjectRepo.get().all().isEmpty()) target = ProjectRepo.get().all().get(0);
        receive();
    }

    // ---- what arrived -------------------------------------------------------------------

    /** Takes the incoming intent apart: a stream becomes a real file, text stays text. */
    private void receive() {
        Intent in = getIntent();
        Uri uri = null;
        if (in != null) {
            if (in.getParcelableExtra(Intent.EXTRA_STREAM) instanceof Uri) {
                uri = in.getParcelableExtra(Intent.EXTRA_STREAM);
            } else if (in.getClipData() != null && in.getClipData().getItemCount() > 0) {
                uri = in.getClipData().getItemAt(0).getUri();
            }
            if (in.hasExtra(Intent.EXTRA_TEXT)) sharedText = in.getStringExtra(Intent.EXTRA_TEXT);
        }
        if (uri == null) {
            if (sharedText != null) {
                draw();
                return;
            }
            message("Nothing was shared",
                    "Send a zip, a file, or a piece of text to NIRVAQ from the app that holds it, and this"
                            + " screen turns it into a project or a file. Coming here directly leaves nothing to read.");
            return;
        }

        File dir = new File(getCacheDir(), "share");
        com.ahmaeddev.studio.core.FileUtil.deleteRecursive(dir);
        try {
            staged = com.ahmaeddev.studio.core.FileUtil.copyFromUri(this, uri, dir);
        } catch (IOException e) {
            LogStore.w("ShareImport", "cannot copy " + uri + ": " + e);
            message("That file could not be read", String.valueOf(e.getMessage()));
            return;
        }
        stagedName = staged.getName();
        ((TextView) findViewById(R.id.subSub)).setText(stagedName);
        if (isZip(staged)) analyseZip();
        draw();
    }

    private void draw() {
        list.removeAllViews();
        if (staged == null && sharedText == null) return;

        label(list, "SHARED ITEM");
        if (staged != null) {
            String kind = isZip(staged) ? "zip archive" : com.ahmaeddev.studio.core.FileUtil.ext(staged) + " file";
            row(list, isZip(staged) ? R.drawable.ic_box : R.drawable.ic_file, 1, staged.getName(),
                    kind + " \u00B7 " + com.ahmaeddev.studio.core.FileUtil.human(staged.length()));
        } else {
            row(list, R.drawable.ic_note_add, 1, "Shared text",
                    sharedText.length() + " characters \u00B7 saved as a file you name");
        }

        if (isZip(staged)) zipSections(); else singleFileSections();
    }

    // ---- a shared archive ----------------------------------------------------------------

    private final List<String> facts = new ArrayList<>();

    /** Unpacks the archive and reads it, recording one line per real finding. */
    private void analyseZip() {
        facts.clear();
        unpacked = new File(getCacheDir(), "share-unpacked");
        com.ahmaeddev.studio.core.FileUtil.deleteRecursive(unpacked);
        try {
            com.ahmaeddev.studio.core.FileUtil.unzip(staged, unpacked);
        } catch (IOException e) {
            LogStore.w("ShareImport", "cannot unpack " + stagedName + ": " + e);
            facts.add("The archive could not be unpacked: " + e.getMessage());
            unpacked = null;
            return;
        }
        String[] kids = unpacked.list();
        if (kids == null || kids.length == 0) {
            facts.add("The archive is empty");
            return;
        }
        detectedRoot = findProjectRoot(unpacked, 0);
        if (detectedRoot == null) {
            facts.add(kids.length + " entries, none of them a project root");
            return;
        }
        countFolder(detectedRoot);
    }

    /** A folder that carries the marks of an Android project, or null when nothing does. */
    private File findProjectRoot(File dir, int depth) {
        if (depth > MAX_DEPTH) return null;
        File manifest = new File(dir, "AndroidManifest.xml");
        File srcMain = new File(new File(new File(dir, "app"), "src"), "main");
        if (manifest.isFile() || srcMain.isDirectory()) return dir;
        File settings = new File(dir, "settings.gradle");
        boolean isProjectFolder = settings.isFile() || new File(dir, "settings.gradle.kts").isFile()
                || (new File(dir, "build.gradle").isFile() && new File(dir, "app").isDirectory());
        if (isProjectFolder) return dir;
        File[] kids = dir.listFiles();
        if (kids == null) return null;
        // an archive usually wraps everything in one folder; go down through that one first
        for (File f : kids) {
            if (!f.isDirectory()) continue;
            File found = findProjectRoot(f, depth + 1);
            if (found != null) return found;
        }
        return null;
    }

    /** One line per thing the folder really holds, so the row above it is not a guess. */
    private void countFolder(File root) {
        int java = 0, kotlin = 0, res = 0, so = 0, gradle = 0;
        List<File> all = new ArrayList<>();
        com.ahmaeddev.studio.core.FileUtil.walk(root, all);
        for (File f : all) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (n.endsWith(".java")) java++;
            else if (n.endsWith(".kt") || n.endsWith(".kts")) kotlin++;
            else if (n.endsWith(".so")) so++;
            else if (n.endsWith(".gradle") || n.endsWith(".gradle.kts")) gradle++;
            else if (n.endsWith(".xml") && f.getAbsolutePath().contains("/res/")) res++;
        }
        File manifest = new File(root, "AndroidManifest.xml");
        if (!manifest.isFile()) {
            File appManifest = new File(new File(new File(root, "app"), "src"), "main");
            manifest = new File(appManifest, "AndroidManifest.xml");
        }
        facts.add(manifest.isFile()
                ? "manifest \u00B7 " + packageOf(manifest)
                : "no AndroidManifest.xml found");
        if (java + kotlin > 0) facts.add((java + kotlin) + " source files (" + java + " java, " + kotlin + " kotlin)");
        if (res > 0) facts.add(res + " resource files");
        if (so > 0) facts.add(so + " native libraries");
        if (gradle > 0) facts.add(gradle + " gradle files");
        facts.add(all.size() + " files in " + com.ahmaeddev.studio.core.FileUtil.human(
                com.ahmaeddev.studio.core.FileUtil.sizeOf(root)));
    }

    /** The package a manifest declares, read from the file itself. */
    private static String packageOf(File manifest) {
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("package=\"([^\"]+)\"")
                    .matcher(com.ahmaeddev.studio.core.FileUtil.readText(manifest));
            if (m.find()) return m.group(1);
        } catch (Exception ignored) {
            // an unreadable or unusual manifest still has its own row: say what is true
        }
        return "package not declared";
    }

    private void zipSections() {
        label(list, "WHAT THE ARCHIVE HOLDS");
        if (facts.isEmpty()) facts.add("Nothing readable");
        StringBuilder joined = new StringBuilder();
        for (String f : facts) {
            if (joined.length() > 0) joined.append(" \u00B7 ");
            joined.append(f);
        }
        View box = row(list, R.drawable.ic_box, detectedRoot == null ? 3 : 2, stagedName, joined.toString());
        box.setOnClickListener(null);

        label(list, "IMPORT");
        if (unpacked == null) {
            message("Try another archive", "This archive could not be opened, so there is nothing to import.");
            return;
        }
        if (detectedRoot != null) {
            View r = row(list, R.drawable.ic_import, 0, "Import it as a project",
                    "Copied to " + com.ahmaeddev.studio.core.Project.baseDir().getName() + " and adopted by the engine");
            pill(r, "Import", true);
            r.setOnClickListener(v -> needStorage(() -> importProject(detectedRoot)));
        }
        View ex = row(list, R.drawable.ic_folder_open, 1, "Extract the files to a folder",
                "Everything in the archive is written out, without turning it into a project");
        pill(ex, "Extract", false);
        ex.setOnClickListener(v -> needStorage(this::extract));
    }

    // ---- a shared single file ------------------------------------------------------------

    private void singleFileSections() {
        label(list, "WHERE IT GOES");
        final com.ahmaeddev.studio.core.Project ep = target == null ? null : Engine.project(this, target);
        View t = row(list, R.drawable.ic_folder, 0,
                target == null ? "Choose a project" : target.name,
                target == null ? "The file is added to the project you pick"
                        : (ep != null && isLibrary(staged.getName())
                                ? "Goes to " + com.ahmaeddev.studio.build.LocalLibs.dir(ep).getName()
                                        + ", the library folder the build reads"
                                : "Goes beside the sources of this project"));
        t.setOnClickListener(v -> pickProject());

        label(list, "ADD IT");
        if (target == null) {
            message("Pick a project first", "Any file this screen adds has to land in a project, so choose one above.");
            return;
        }
        if (staged != null) {
            final String name = staged.getName();
            final boolean lib = isLibrary(name);
            View r = row(list, R.drawable.ic_import, 0,
                    lib ? "Add the library" : "Add the file",
                    "Written into " + (lib && ep != null
                            ? com.ahmaeddev.studio.build.LocalLibs.dir(ep).getAbsolutePath()
                            : ProjectFiles.root(this, target).getAbsolutePath()));
            pill(r, "Add", true);
            r.setOnClickListener(v -> addFile());
        } else {
            View r = row(list, R.drawable.ic_note_add, 0, "Save the shared text as a file",
                    "Into " + ProjectFiles.root(this, target).getAbsolutePath());
            pill(r, "Save", true);
            r.setOnClickListener(v -> askTextName());
        }
        label(list, "PROJECTS");
        for (Project p : ProjectRepo.get().all()) {
            View r = row(list, R.drawable.ic_android, p == target ? 2 : 1, p.name,
                    p.location == null ? p.pkg : p.location);
            if (p != target) r.setOnClickListener(v -> {
                target = p;
                draw();
            });
        }
    }

    // ---- the work ---------------------------------------------------------------------


    /** Writing outside the app needs the storage grant, and asks for it once, when it is missing. */
    private void needStorage(Runnable then) {
        File dir = com.ahmaeddev.studio.core.Project.baseDir();
        if (com.ahmaeddev.studio.core.Perm.writable(dir) && com.ahmaeddev.studio.core.Perm.files(this)) {
            then.run();
            return;
        }
        Perms.ask(this, then);
    }

    private void pickProject() {
        List<Project> all = ProjectRepo.get().all();
        if (all.isEmpty()) {
            message("No project yet", "Create a project on the home screen first, then share the file to this screen.");
            return;
        }
        String[] labels = new String[all.size()];
        for (int i = 0; i < all.size(); i++) labels[i] = all.get(i).name;
        int at = target == null ? -1 : all.indexOf(target);
        Sheets.choice(this, "Add the file to", labels, at, i -> {
            target = all.get(i);
            draw();
        });
    }

    /** Turns the unpacked folder into a project the engine builds: the same adopt path the app uses. */
    private void importProject(File source) {
        if (busy) {
            Ui.snack(this, "Something else is already running");
            return;
        }
        File base = com.ahmaeddev.studio.core.Project.baseDir();
        File into = com.ahmaeddev.studio.core.FileUtil.unique(
                new File(base, com.ahmaeddev.studio.core.Project.sanitize(source.getName())));
        busy = true;
        Ui.snack(this, "Importing \u2026");
        final File[] moved = {null};
        final String[] error = {null};
        new Thread(() -> {
            try {
                base.mkdirs();
                if (source.getAbsolutePath().startsWith(unpacked.getAbsolutePath())) {
                    com.ahmaeddev.studio.core.FileUtil.move(source, into);
                } else {
                    com.ahmaeddev.studio.core.FileUtil.copy(source, into);
                }
                moved[0] = into;
            } catch (Exception e) {
                error[0] = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            main.post(() -> {
                busy = false;
                if (error[0] != null) {
                    LogStore.w("ShareImport", "cannot import " + stagedName + ": " + error[0]);
                    Sheets.info(this, "Could not import the project", error[0]);
                    return;
                }
                openAsProject(moved[0], true);
            });
        }).start();
    }

    /** Registers the folder as a project of this app and opens it in the editor. */
    private void openAsProject(final File dir, boolean open) {
        if (!dir.isDirectory()) {
            Sheets.info(this, "The folder is gone", dir.getAbsolutePath() + " is no longer there.");
            return;
        }
        Project p = ProjectRepo.get().findByPath(dir.getAbsolutePath());
        if (p == null) {
            p = new Project();
            p.id = ProjectRepo.newId();
            p.name = dir.getName();
            p.pkg = packageNameIn(dir);
            p.location = dir.getAbsolutePath();
            p.tile = Math.abs(p.name.hashCode() % Ui.TILE.length);
            p.glyph = "folder";
            p.git = GitHelper.isRepo(dir);
            if (p.git) p.branch = GitHelper.currentBranch(dir);
            ProjectRepo.get().add(p);
        }
        LogStore.i("ShareImport", "Imported " + dir.getName() + " from " + stagedName);
        Ui.snack(this, "Imported \u201C" + p.name + "\u201D");
        if (!open) return;
        Intent i = new Intent(this, EditorActivity.class);
        i.putExtra("project", p.id);
        startActivity(i);
        finish();
    }

    /** The package a project folder declares, or a name derived from the folder. */
    private static String packageNameIn(File dir) {
        File manifest = new File(dir, "AndroidManifest.xml");
        if (!manifest.isFile()) manifest = new File(new File(new File(dir, "app"), "src"), "main/AndroidManifest.xml");
        if (manifest.isFile()) {
            String pkg = packageOf(manifest);
            if (!pkg.equals("package not declared")) return pkg;
        }
        String name = dir.getName().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (name.isEmpty() || name.startsWith("1") || name.startsWith("2") || name.startsWith("3")
                || name.startsWith("4") || name.startsWith("5") || name.startsWith("6")
                || name.startsWith("7") || name.startsWith("8") || name.startsWith("9")) {
            name = "app" + name;
        }
        return "imported." + name;
    }

    /** Writes every entry of the archive into a folder of its own, project or not. */
    private void extract() {
        File base = com.ahmaeddev.studio.core.Project.baseDir();
        String wanted = staged.getName();
        int dot = wanted.lastIndexOf('.');
        if (dot > 0) wanted = wanted.substring(0, dot);
        File into = com.ahmaeddev.studio.core.FileUtil.unique(
                new File(base, com.ahmaeddev.studio.core.Project.sanitize(wanted)));
        Ui.snack(this, "Extracting \u2026");
        try {
            base.mkdirs();
            com.ahmaeddev.studio.core.FileUtil.copy(unpacked, into);
        } catch (Exception e) {
            LogStore.w("ShareImport", "cannot extract " + stagedName + ": " + e);
            Sheets.info(this, "Could not extract the archive", String.valueOf(e.getMessage()));
            return;
        }
        LogStore.i("ShareImport", "Extracted " + stagedName + " to " + into);
        File root = findProjectRoot(into, 0);
        if (root != null) {
            Sheets.confirm(this, "Open it as a project?",
                    into.getAbsolutePath() + " holds an Android project. Open it in the editor now?",
                    "Open", false, () -> openAsProject(root, true));
        } else {
            Sheets.info(this, "Extracted", "The files are in " + into.getAbsolutePath()
                    + ".\n\nNo Android project was found inside, so nothing was registered.");
        }
        draw();
    }

    /** A single shared file: libraries go to the library folder, everything else beside the sources. */
    private void addFile() {
        final File root = ProjectFiles.root(this, target);
        if (root == null || !root.isDirectory()) {
            Sheets.info(this, "The project folder is gone", "That project no longer has a folder on disk.");
            return;
        }
        final boolean lib = isLibrary(staged.getName());
        com.ahmaeddev.studio.core.Project ep = Engine.project(this, target);
        if (lib && ep == null) {
            Sheets.info(this, "The project folder is gone", "That project no longer has a folder on disk.");
            return;
        }
        try {
            File out = lib
                    ? com.ahmaeddev.studio.build.LocalLibs.importFile(ep, staged)
                    : com.ahmaeddev.studio.core.FileUtil.unique(new File(root, staged.getName()));
            if (!lib) com.ahmaeddev.studio.core.FileUtil.copy(staged, out);
            LogStore.i("ShareImport", "Added " + out.getName() + " to " + target.name);
            Ui.snack(this, "Added " + out.getName() + " to " + target.name);
            finish();
        } catch (Exception e) {
            LogStore.w("ShareImport", "cannot add " + stagedName + ": " + e);
            Sheets.info(this, "Could not add that file", String.valueOf(e.getMessage()));
        }
    }

    private void askTextName() {
        Sheets.input(this, "File name", "notes.md", "shared-text.txt", "Save",
                v -> v.trim().isEmpty() ? "Give the file a name" : null, name -> {
                    if (!ProjectFiles.write(this, target, name.trim(), sharedText)) {
                        Sheets.info(this, "Could not write that file", name.trim() + " could not be written.");
                        return;
                    }
                    LogStore.i("ShareImport", "Saved shared text as " + name.trim() + " in " + target.name);
                    Ui.snack(this, "Saved " + name.trim());
                    Intent i = new Intent(this, EditorActivity.class);
                    i.putExtra("project", target.id);
                    i.putExtra("file", name.trim());
                    startActivity(i);
                    finish();
                });
    }

    // ---- small pieces ---------------------------------------------------------------------

    private static boolean isZip(File f) {
        if (f == null || !f.isFile()) return false;
        byte[] head = new byte[4];
        try (FileInputStream in = new FileInputStream(f)) {
            if (in.read(head) != 4) return false;
        } catch (IOException e) {
            return false;
        }
        int b0 = head[0] & 0xFF, b1 = head[1] & 0xFF, b2 = head[2] & 0xFF, b3 = head[3] & 0xFF;
        if (b0 != 0x50 || b1 != 0x4B) return false;                     // "PK"
        return (b2 == 0x03 && b3 == 0x04) || (b2 == 0x05 && b3 == 0x06) || (b2 == 0x07 && b3 == 0x08);
    }

    private static boolean isLibrary(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".jar") || n.endsWith(".aar");
    }

    /** Why this list is empty, said in one line instead of leaving the screen blank. */
    private void message(String title, String body) {
        label(list, "SHARE IMPORT");
        View v = row(list, R.drawable.ic_import, 3, title, body);
        v.setOnClickListener(null);
    }
}
