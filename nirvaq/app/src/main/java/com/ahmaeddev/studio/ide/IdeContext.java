package com.ahmaeddev.studio.ide;

import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.ahmaeddev.studio.IdeActivity;
import com.ahmaeddev.studio.ai.ChatPanel;
import com.ahmaeddev.studio.core.Project;
import com.ahmaeddev.studio.editor.CodeEditText;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Everything the editor's parts share.
 *
 * <p>IdeActivity is 2000 lines because six features each reach for the same handful of fields:
 * the open project, its root, the code view, the open file, the tab list and the views. A part
 * cannot move out while it needs four of those passed separately, so they live here once and a
 * part takes this one object instead.
 *
 * <p>This class holds state, not behaviour. Nothing here does work; the parts do. That keeps the
 * split honest: if a method ever needs to live here, it is a sign the boundary is wrong.
 *
 * <p>Migration is deliberately gradual. IdeActivity keeps its own fields for now and fills this
 * object in onCreate; parts move out one at a time and read from here. When the last part has
 * moved, the duplicate fields in IdeActivity are deleted.
 */
public final class IdeContext {

    /** The activity that owns the screen. Parts use it for findViewById, dialogs and intents. */
    public final IdeActivity host;

    /** The project currently open. Null until onCreate finishes resolving it. */
    public Project project;

    /** The project root directory, the base for every file path in the editor. */
    public File root;

    /** The code view. One instance for the whole screen; tabs swap its text. */
    public CodeEditText editor;

    /** The file shown in the editor right now, or null when the editor is empty. */
    public Object current;

    /** Every open tab, in the order shown. */
    public final List<Object> tabs = new ArrayList<>();

    /** Directory nodes the user has expanded in the file tree. */
    public final Set<String> expanded = new HashSet<>();

    /** Whether the search bar matches case. */
    public boolean matchCase;

    /** Whether the search bar treats the query as a regular expression. */
    public boolean useRegex;

    /** Whether the file explorer is showing. */
    public boolean explorerOpen;

    /** Whether a build is running; parts disable their actions while this is true. */
    public boolean buildRunning;

    /** The AI panel, or null before it is created. */
    public ChatPanel aiPanel;

    // ---------------------------------------------------------------- views
    // Bound once in IdeActivity.bindViews and read by the parts. Keeping them here means a part
    // never has to call findViewById, so it can be tested with plain fakes.

    public View explorer, scrim, mainColumn, findBar, emptyEditor, symbolScroll;
    public ImageView ivPreview;
    public LinearLayout tabsBar, symbolBar;
    public HorizontalScrollView tabsScroll;
    public TextView tvTitle, tvStatus, tvExplorerTitle;
    public ListView lvTree;
    public ImageView ibUndo, ibRedo, ibSave;
    public EditText etFind, etReplace;
    public TextView tvCase, tvRegex;
    public FrameLayout aiDrawer;
    public TextView aiTokens;

    public IdeContext(IdeActivity host) {
        this.host = host;
    }

    /** True when a file is open and the editor can act on it. */
    public boolean hasFile() {
        return current != null;
    }

    /** True when the open file is an image, which the code editor cannot show. */
    public boolean isImage() {
        if (root == null || current == null) return false;
        String name = String.valueOf(current);
        int dot = name.lastIndexOf('.');
        if (dot < 0) return false;
        String ext = name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
        return ext.equals("png") || ext.equals("jpg") || ext.equals("jpeg")
                || ext.equals("webp") || ext.equals("gif") || ext.equals("bmp");
    }
}
