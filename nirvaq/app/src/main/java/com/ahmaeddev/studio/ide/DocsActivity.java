package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.content.Intent;
import android.os.Bundle;
import android.text.method.LinkMovementMethod;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Docs: the documents a project carries, listed as they are and read in place.
 *
 * <p>The list is built from the project folder on disk, so a file added in the editor appears here
 * without a rescan, and the reader shows exactly the bytes of the file: Markdown documents are
 * rendered by {@link com.ahmaeddev.studio.core.Markdown}, everything else is shown as plain text.
 * A file that is not text is refused with a plain sentence instead of being pasted in as broken
 * characters, and the editor is one tap away for anything that needs changing.</p>
 */
public class DocsActivity extends SubActivity {

    /** Extensions this screen reads as a document. */
    private static final String[] DOC_EXT = {"md", "markdown", "mdown", "mkd", "txt", "rst", "adoc"};

    /** Folders that never hold documents worth reading and would only pad the list. */
    private static final String[] SKIP_DIRS = {".git", ".ahmaeddev", "build", ".gradle", "node_modules"};

    private Project p;

    /** The document being read, relative to the project root; null while the list is showing. */
    private String reading;

    @Override protected int contentLayout() { return R.layout.content_docs; }
    @Override protected String screenTitle() { return "Docs"; }
    @Override protected String screenSubtitle() { return p == null ? null : p.name; }

    @Override
    protected void onCreate(Bundle s) {
        String id = getIntent().getStringExtra("project");
        if (id == null || id.isEmpty()) id = Prefs.getS("lib_project", "");
        p = ProjectRepo.get().find(id);
        if (p == null && !ProjectRepo.get().all().isEmpty()) p = ProjectRepo.get().all().get(0);
        super.onCreate(s);
    }

    @Override
    protected void onReady() {
        if (p == null) {
            message("No project yet",
                    "Docs reads the documents of a project. Open or create one on the home screen first.");
            return;
        }
        browse();
    }

    /** Leaving the reader with the back gesture returns to the list, not out of the screen. */
    @Override
    public void onBackPressed() {
        if (reading != null) {
            browse();
            return;
        }
        super.onBackPressed();
    }

    // ---- the list -------------------------------------------------------------------------

    private void browse() {
        reading = null;
        findViewById(R.id.browseScroll).setVisibility(View.VISIBLE);
        findViewById(R.id.docScroll).setVisibility(View.GONE);
        setAction(0, null);
        ((TextView) findViewById(R.id.subTitle)).setText("Docs");
        list.removeAllViews();

        File root = ProjectFiles.root(this, p);
        if (root == null || !root.isDirectory()) {
            message("The project folder is gone",
                    "Docs reads " + (p.location == null ? "the project folder" : p.location)
                            + ", and that folder is no longer there.");
            return;
        }

        List<File> docs = documents(root);
        if (docs.isEmpty()) {
            message("No documents yet",
                    "A README.md, a notes.txt or any .md file written in the editor shows up in this list.");
        } else {
            label(list, "PROJECT DOCUMENTS \u00B7 " + docs.size());
            for (final File f : docs) {
                String rel = com.ahmaeddev.studio.core.FileUtil.relPath(root, f);
                View r = row(list, ProjectFiles.iconFor(f.getName()), ProjectFiles.colorFor(f.getName()),
                        rel, describe(f));
                pill(r, "Read", false);
                r.setOnClickListener(v -> open(rel));
            }
        }

        label(list, "READER");
        View editor = row(list, R.drawable.ic_edit, 0, "Open the code editor",
                "Edit these documents where the project writes them");
        editor.setOnClickListener(v -> openEditor(null));
    }

    /** What a document row says under its name: the kind of text, its size and when it changed. */
    private static String describe(File f) {
        String kind = isMarkdown(f) ? "Markdown" : "Plain text";
        return kind + " \u00B7 " + com.ahmaeddev.studio.core.FileUtil.human(f.length())
                + " \u00B7 " + ProjectRepo.relative(f.lastModified());
    }

    /** Every document in the project, in path order, skipping the folders that only hold build output. */
    private List<File> documents(File root) {
        List<File> out = new ArrayList<>();
        collect(root, out, 0);
        Collections.sort(out, (a, b) -> com.ahmaeddev.studio.core.FileUtil.relPath(root, a)
                .compareToIgnoreCase(com.ahmaeddev.studio.core.FileUtil.relPath(root, b)));
        return out;
    }

    private void collect(File dir, List<File> out, int depth) {
        if (depth > 8) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory()) {
                if (skip(f.getName())) continue;
                collect(f, out, depth + 1);
            } else if (isDocument(f.getName())) {
                out.add(f);
            }
        }
    }

    private static boolean skip(String name) {
        for (String s : SKIP_DIRS) if (s.equalsIgnoreCase(name)) return true;
        return false;
    }

    /** A file this screen reads: a text extension, or a bare README/LICENSE style document. */
    private static boolean isDocument(String name) {
        if (name.startsWith(".")) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        for (String e : DOC_EXT) if (lower.endsWith("." + e)) return true;
        return lower.equals("readme") || lower.equals("license") || lower.equals("licence")
                || lower.equals("changelog") || lower.equals("contributing");
    }

    private static boolean isMarkdown(File f) {
        String lower = f.getName().toLowerCase(Locale.ROOT);
        return lower.endsWith(".md") || lower.endsWith(".markdown") || lower.endsWith(".mdown")
                || lower.endsWith(".mkd");
    }

    // ---- the reader -----------------------------------------------------------------------

    private void open(final String rel) {
        File f = new File(ProjectFiles.root(this, p), rel);
        if (!f.isFile()) {
            Sheets.info(this, "That document is gone", rel + " is no longer in the project folder.");
            return;
        }
        if (com.ahmaeddev.studio.core.FileUtil.isBinaryExt(f)
                || com.ahmaeddev.studio.core.FileUtil.looksBinary(f)) {
            Sheets.info(this, "This file is not text",
                    rel + " holds binary data, so there is no document to read here.\n\nThe code editor"
                            + " shows such a file as hex bytes instead.");
            return;
        }
        final String text;
        try {
            text = com.ahmaeddev.studio.core.FileUtil.readText(f);
        } catch (IOException e) {
            Sheets.info(this, "Could not read that document", String.valueOf(e.getMessage()));
            LogStore.w("Docs", "cannot read " + rel + ": " + e);
            return;
        }

        reading = rel;
        findViewById(R.id.browseScroll).setVisibility(View.GONE);
        findViewById(R.id.docScroll).setVisibility(View.VISIBLE);
        ((TextView) findViewById(R.id.subTitle)).setText(ProjectFiles.baseName(rel));

        int lines = text.isEmpty() ? 0 : text.split("\n", -1).length;
        ((TextView) findViewById(R.id.docHead)).setText(rel + " \u00B7 "
                + (isMarkdown(f) ? "Markdown" : "Plain text") + " \u00B7 "
                + com.ahmaeddev.studio.core.FileUtil.human(f.length()) + " \u00B7 " + lines + " lines");

        TextView body = findViewById(R.id.docText);
        if (isMarkdown(f)) {
            body.setText(com.ahmaeddev.studio.core.Markdown.render(text, com.ahmaeddev.studio.core.Markdown.of(this)));
            body.setMovementMethod(LinkMovementMethod.getInstance());
            body.setTypeface(Ui.font(this, 0));
            if (text.length() > com.ahmaeddev.studio.core.Markdown.MAX_SOURCE) {
                ((TextView) findViewById(R.id.docHead)).setText(rel + " \u00B7 Markdown \u00B7 shown up to "
                        + com.ahmaeddev.studio.core.Markdown.MAX_SOURCE + " characters of "
                        + text.length());
            }
        } else {
            body.setText(text.isEmpty() ? "(this document is empty)" : text);
            body.setTypeface(Ui.mono(this, 1));
            body.setTextIsSelectable(true);
            body.setMovementMethod(null);
        }
        ((ScrollView) findViewById(R.id.docScroll)).scrollTo(0, 0);
        setAction(R.drawable.ic_edit, () -> openEditor(rel));
        LogStore.i("Docs", "Opened " + rel + " in " + p.name);
    }

    /** The code editor, on the document being read when there is one. */
    private void openEditor(String rel) {
        Intent i = new Intent(this, EditorActivity.class);
        i.putExtra("project", p.id);
        if (rel != null) i.putExtra("file", rel);
        startActivity(i);
    }

    // ---- small pieces ---------------------------------------------------------------------

    /** Shows or hides the top bar action, so the button never stands there doing nothing. */
    private void setAction(int icon, final Runnable run) {
        ImageButton b = findViewById(R.id.btnAction);
        if (icon == 0) {
            b.setVisibility(View.GONE);
            b.setOnClickListener(null);
            return;
        }
        b.setImageResource(icon);
        b.setVisibility(View.VISIBLE);
        b.setOnClickListener(v -> run.run());
        Ui.press(b, b, 0.88f);
    }

    /** Why this list is empty, said in one line instead of leaving the screen blank. */
    private void message(String title, String body) {
        row(list, R.drawable.ic_book, 1, title, body);
    }
}
