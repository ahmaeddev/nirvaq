package com.ahmaeddev.studio;

import android.app.AlertDialog;
import android.widget.ImageButton;
import android.widget.FrameLayout;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import com.ahmaeddev.studio.build.BuildEngine;
import com.ahmaeddev.studio.assist.Refactor;
import com.ahmaeddev.studio.assist.ResourceIndex;
import com.ahmaeddev.studio.build.Catalog;
import com.ahmaeddev.studio.build.GitHelper;
import com.ahmaeddev.studio.build.SourceIndex;
import com.ahmaeddev.studio.core.FormDialog;
import com.ahmaeddev.studio.core.ModuleCfg;
import com.ahmaeddev.studio.editor.CompletionPopup;
import com.ahmaeddev.studio.build.ImportIndex;
import com.ahmaeddev.studio.build.Toolchain;
import com.ahmaeddev.studio.core.GalleryPicker;
import com.ahmaeddev.studio.core.Variant;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.FilePicker;
import com.ahmaeddev.studio.core.IconUtil;
import com.ahmaeddev.studio.core.Installer;
import com.ahmaeddev.studio.core.Prefs;
import com.ahmaeddev.studio.core.Project;
import com.ahmaeddev.studio.core.ProjectStore;
import com.ahmaeddev.studio.core.Templates;
import com.ahmaeddev.studio.core.MenuSheet;
import com.ahmaeddev.studio.core.Locales;
import com.ahmaeddev.studio.core.UI;
import com.ahmaeddev.studio.editor.CodeEditText;
import com.ahmaeddev.studio.editor.EditorScheme;
import com.ahmaeddev.studio.editor.Highlighter;
import com.ahmaeddev.studio.editor.Linter;
import com.ahmaeddev.studio.core.Res;
import com.ahmaeddev.studio.core.Fonts;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class IdeActivity extends BaseActivity {

    // ------------------------------------------------------------------ model

    private static final class OpenFile {
        File file;
        String text;
        long stamp;                 // lastModified ^ length when we last read/wrote the file
        boolean dirty;
        boolean image;
        String lang = "text";
        int selStart, selEnd, scrollY, scrollX;
        CodeEditText.UndoStack undo = new CodeEditText.UndoStack();
    }

    private static final class Node {
        final File file;
        final int depth;
        Node(File f, int d) { file = f; depth = d; }
    }

    /** Shared state for the parts that are being moved out one at a time. */
    private com.ahmaeddev.studio.ide.IdeContext ctx;

    private Project project;
    private File root;
    private CodeEditText editor;
    private View explorer, scrim, mainColumn, findBar, emptyEditor, symbolScroll;
    private ImageView ivPreview;
    private LinearLayout tabsBar, symbolBar;
    private HorizontalScrollView tabsScroll;
    private TextView tvTitle, tvStatus, tvExplorerTitle;
    private ListView lvTree;
    private ImageView ibUndo, ibRedo, ibSave;
    private EditText etFind, etReplace;
    private TextView tvCase, tvRegex;
    private boolean matchCase, useRegex;

    private final List<OpenFile> tabs = new ArrayList<>();

    // AhmaedDev AI
    private FrameLayout aiDrawer;
    private com.ahmaeddev.studio.ai.ChatPanel aiPanel;
    private TextView aiTokens;
    private android.animation.ObjectAnimator aiPulse;
    private boolean aiOpen, aiLoopBuilding, aiHandled;
    private int aiFixRound;
    private BuildEngine.Result aiLastResult;
    /** File work runs here, never on the UI thread: a 3 MB read froze the editor. */
    private final java.util.concurrent.ExecutorService io =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    /** Runs on the UI thread when a background read finishes. */
    private void postUi(Runnable r) { runOnUiThread(r); }
    private OpenFile current;
    /** The file whose bytes are in the editor right now. Null when the editor shows nothing. */
    private File editorFile;
    /** True while a tab is being loaded, so the load is not mistaken for a user edit. */
    private boolean loading;
    private final List<Node> nodes = new ArrayList<>();
    private final Set<String> expanded = new HashSet<>();
    private BaseAdapter treeAdapter;
    private boolean explorerOpen;
    private boolean buildRunning;
    private interface IconCb { void onIcon(Bitmap b); }
    private IconCb pendingIcon;
    private static final int REQ_GALLERY = 301;
    private static final int REQ_PREVIEW = 302;
    private View ibPreview;
    private String lintMessage = "";
    private final Map<String, Map<Integer, String>> buildErrors = new HashMap<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autoSave = new Runnable() { @Override public void run() { if (current != null && current.dirty) saveTab(current, false); } };

    // ------------------------------------------------------------------ lifecycle

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String r = getIntent().getStringExtra("root");
        final String openPath = getIntent().getStringExtra("open");
        final int openLine = getIntent().getIntExtra("line", 0);
        if (r == null) { finish(); return; }
        root = new File(r);
        project = Project.load(root);
        setContentView(R.layout.activity_ide);
        styleBars();
        bindViews();
        ctx = new com.ahmaeddev.studio.ide.IdeContext(this);
        ctx.root = root;
        ctx.project = project;
        ctx.editor = editor;
        ctx.tabsBar = tabsBar;
        setupExplorer();
        setupEditor();
        setupSymbolBar();
        setupFindBar();
        setupTopBar();
        // the editor is ready now; opening before setContentView touched a null content frame
        openFromIntent(openPath, openLine);
        applyEditorPrefs();
        rebuildTree();
        updateTitle();
        tvExplorerTitle.setText(project.name);
        ProjectStore.touch(project);
        File main = new File(project.javaRoot(), project.packagePath() + "/MainActivity.java");
        if (main.isFile()) openFile(main);
        else refreshAll();
    }

    @Override protected void onResume() {
        super.onResume();
        fileWatch.removeCallbacks(fileWatchTask);
        fileWatch.postDelayed(fileWatchTask, 2500);
        if (aiPanel != null && aiOpen) aiPanel.onResume();
        if (editor != null) applyEditorPrefs();
        if (root != null) {
            Project fresh = Project.load(root);
            project = fresh;
            updateTitle();
            BuildRunner.attach(this, project);
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String r = intent.getStringExtra("root");
        setIntent(intent);
        if (r != null && root != null && !r.equals(root.getAbsolutePath())) recreate();   // notification for another project
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(autoSave);
        if (aiPulse != null) aiPulse.cancel();
        if (aiPanel != null) aiPanel.detach();
        super.onDestroy();
    }

    @Override protected void onPause() {
        handler.removeCallbacks(autoSave);
        // the writes themselves are already flushed by saveAll below; keep the count honest
        super.onPause();
        fileWatch.removeCallbacks(fileWatchTask);
        saveAll(false);
        if (aiPanel != null) aiPanel.onPause();
        BuildRunner.detach(this);
    }

    private void updateTitle() {
        Variant v = project.activeVariant();
        boolean plain = project.flavors.isEmpty() && v.buildType.equals("debug");
        tvTitle.setText(plain ? project.name : project.name + "  •  " + v.name);
    }

    @Override public void onBackPressed() {
        if (aiOpen) { closeAi(); return; }
        if (explorerOpen) { closeExplorer(); return; }
        if (findBar.getVisibility() == View.VISIBLE) { findBar.setVisibility(View.GONE); return; }
        saveAll(false);
        super.onBackPressed();
    }

    private void bindViews() {
        editor = findViewById(R.id.editor);
        explorer = findViewById(R.id.explorer);
        scrim = findViewById(R.id.scrim);
        mainColumn = findViewById(R.id.mainColumn);
        findBar = findViewById(R.id.findBar);
        emptyEditor = findViewById(R.id.emptyEditor);
        ivPreview = findViewById(R.id.ivPreview);
        tabsBar = findViewById(R.id.tabsBar);
        tabsScroll = findViewById(R.id.tabsScroll);
        symbolBar = findViewById(R.id.symbolBar);
        symbolScroll = findViewById(R.id.symbolScroll);
        tvTitle = findViewById(R.id.tvTitle);
        tvStatus = findViewById(R.id.tvStatus);
        tvExplorerTitle = findViewById(R.id.tvExplorerTitle);
        lvTree = findViewById(R.id.lvTree);
        ibUndo = findViewById(R.id.ibUndo);
        ibRedo = findViewById(R.id.ibRedo);
        ibSave = findViewById(R.id.ibSave);
        ibPreview = findViewById(R.id.ibPreview);
        etFind = findViewById(R.id.etFind);
        etReplace = findViewById(R.id.etReplace);
        tvCase = findViewById(R.id.tvCase);
        tvRegex = findViewById(R.id.tvRegex);
    }

    // ------------------------------------------------------------------ top bar

    private void setupTopBar() {
        findViewById(R.id.ibMenu).setOnClickListener(v -> { if (explorerOpen) closeExplorer(); else openExplorer(); });
        findViewById(R.id.ibRun).setOnClickListener(v -> runBuild());
        findViewById(R.id.ibAi).setOnClickListener(v -> { if (aiOpen) closeAi(); else openAi(); });
        ibPreview.setOnClickListener(v -> previewCurrent());
        ibUndo.setOnClickListener(v -> { editor.undo(); refreshButtons(); });
        ibRedo.setOnClickListener(v -> { editor.redo(); refreshButtons(); });
        ibSave.setOnClickListener(v -> { saveAll(true); });
        findViewById(R.id.ibSearch).setOnClickListener(v -> { if (current != null && !current.image) showFind(); });
        findViewById(R.id.ibMore).setOnClickListener(v -> showMoreMenu(v));
    }

    private void refreshButtons() {
        boolean hasText = current != null && !current.image;
        ibUndo.setAlpha(hasText && editor.canUndo() ? 1f : 0.35f);
        ibRedo.setAlpha(hasText && editor.canRedo() ? 1f : 0.35f);
        boolean anyDirty = false;
        for (OpenFile t : tabs) if (t.dirty) anyDirty = true;
        ibSave.setAlpha(anyDirty ? 1f : 0.35f);
        ibPreview.setVisibility(previewKind(current).isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void showMoreMenu(View anchor) {
        MenuSheet ms = new MenuSheet(this)
                .header(Res.s(R.string.menu_edit))
                .add(0, R.drawable.mi_search, Res.s(R.string.find_replace))
                .add(1, R.drawable.mi_goto, Res.s(R.string.go_to_line))
                .add(30, R.drawable.mi_goto, Res.s(R.string.go_to_definition))
                .add(31, R.drawable.mi_search, Res.s(R.string.find_usages))
                .add(32, R.drawable.mi_bolt, Res.s(R.string.generate_code))
                .add(35, R.drawable.ic_plugin_tpl, Res.s(R.string.insert_snippet))
                .add(2, R.drawable.mi_format, Res.s(R.string.format_code))
                .add(3, R.drawable.mi_save, Res.s(R.string.save_all))
                .add(4, R.drawable.mi_x_square, Res.s(R.string.close_all_files))
                .divider().header(Res.s(R.string.menu_refactor))
                .add(5, R.drawable.mi_rename, Res.s(R.string.rename_symbol))
                .add(6, R.drawable.mi_extract, Res.s(R.string.extract_method))
                .add(7, R.drawable.mi_list, Res.s(R.string.organize_imports))
                .divider().header(Res.s(R.string.menu_build))
                .add(8, R.drawable.mi_layers, Res.s(R.string.build_variants))
                .add(9, R.drawable.mi_boxes, Res.s(R.string.modules))
                .add(10, R.drawable.mi_package, Res.s(R.string.libraries))
                .add(11, R.drawable.mi_scan, Res.s(R.string.detect_libraries))
                .add(27, R.drawable.mi_bolt, Res.s(R.string.annotation_processors))
                .add(12, R.drawable.mi_shield, Res.s(R.string.proguard_rules))
                .add(26, R.drawable.mi_key, Res.s(R.string.sign_apk_release))
                .add(13, R.drawable.mi_archive, Res.s(R.string.export_aab_bundle))
                .add(38, R.drawable.mi_package, Res.s(R.string.export_jar))
                .add(39, R.drawable.mi_package, Res.s(R.string.export_aar))
                .add(14, R.drawable.mi_terminal, Res.s(R.string.logcat))
                .divider().header(Res.s(R.string.menu_project))
                .add(15, R.drawable.mi_sliders, Res.s(R.string.project_settings))
                .add(37, R.drawable.mi_terminal, Res.s(R.string.terminal))
                .add(16, R.drawable.mi_image, Res.s(R.string.app_icon))
                .add(17, R.drawable.mi_key, Res.s(R.string.signing_keys))
                .divider().header(Res.s(R.string.menu_git))
                .add(18, R.drawable.mi_checklist, Res.s(R.string.status))
                .add(19, R.drawable.mi_commit, Res.s(R.string.commit))
                .add(20, R.drawable.mi_download, Res.s(R.string.pull))
                .add(21, R.drawable.mi_upload, Res.s(R.string.push))
                .add(33, R.drawable.mi_layers, Res.s(R.string.branches))
                .add(34, R.drawable.mi_list, Res.s(R.string.diff))
                .divider().header(Res.s(R.string.menu_tools))
                .add(22, R.drawable.mi_broom, Res.s(R.string.clean_project_2))
                .add(23, R.drawable.mi_file_text, Res.s(R.string.last_build_log))
                .add(24, R.drawable.mi_phone, Res.s(R.string.install_built_apk))
                .add(25, R.drawable.mi_gear, Res.s(R.string.settings));
        ms.show(anchor, id -> {
            switch (id) {
                case 0: showFind(); break;
                case 1: gotoLineDialog(); break;
                case 2: if (current != null && !current.image) { editor.formatDocument(); } break;
                case 3: saveAll(true); break;
                case 4: closeAllTabs(); break;
                case 5: renameSymbol(); break;
                case 6: extractMethodAction(); break;
                case 7: organizeImportsAction(); break;
                case 30: goToDefinition(); break;
                case 31: findUsagesAction(); break;
                case 32: generateCode(); break;
                case 35: insertSnippet(); break;
                case 33: branchesDialog(); break;
                case 34: diffDialog(); break;
                case 8: openScreen(VariantsActivity.class); break;
                case 9: openScreen(ModulesActivity.class); break;
                case 38: buildLibrary("jar"); break;
                case 39: buildLibrary("aar"); break;
                case 37: {
                    android.content.Intent ti = new android.content.Intent(this, TerminalActivity.class);
                    ti.putExtra("root", project.root.getAbsolutePath());
                    startActivity(ti);
                    break;
                }
                case 36: {
                    android.content.Intent pi = new android.content.Intent(this, ProjectSettingsActivity.class);
                    pi.putExtra("root", project.root.getAbsolutePath());
                    startActivity(pi);
                    break;
                }
                case 10: openScreen(LibrariesActivity.class); break;
                case 11: saveAll(false); LibraryDetectDialog.show(this, project, null); break;
                case 12: openScreen(ProguardActivity.class); break;
                case 27: openScreen(AptActivity.class); break;
                case 13: saveAll(false); SignDialog.show(this, project, true); break;
                case 26: saveAll(false); SignDialog.show(this, project, false); break;
                case 14: openLogcat(); break;
                case 15: projectSettings(); break;
                case 16: changeIcon(); break;
                case 17: startActivity(new Intent(this, KeystoreActivity.class)); break;
                case 18: gitStatus(); break;
                case 19: gitCommit(); break;
                case 20: gitPull(); break;
                case 21: gitPush(); break;
                case 22: cleanProject(); break;
                case 23: showBuildLog(); break;
                case 24: installBuilt(); break;
                case 25: startActivity(new Intent(this, SettingsActivity.class)); break;
            }
        });
    }

    private void openScreen(Class<?> c) {
        saveAll(false);
        Intent i = new Intent(this, c);
        i.putExtra("root", root.getAbsolutePath());
        startActivity(i);
    }

    // ------------------------------------------------------------------ editor setup

    private void setupEditor() {
        editor.setListener(new CodeEditText.Listener() {
            @Override public void onContentChanged() {
                if (loading) return;   // a programmatic load is not an edit
                if (current != null) {
                    if (!current.dirty) { current.dirty = true; refreshTabs(); }
                    if (Prefs.bool(IdeActivity.this, Prefs.AUTO_SAVE, true)) {
                        handler.removeCallbacks(autoSave);
                        handler.postDelayed(autoSave, 1800);
                    }
                }
                refreshButtons();
            }
            @Override public void onCaretMoved(int line, int col) { updateStatus(line, col); }
            @Override public void onLint(List<Linter.Problem> problems) {
                lintMessage = problems.isEmpty() ? "" : "Line " + problems.get(0).line + ": " + problems.get(0).message;
                updateStatus(editor.currentLine(), editor.currentCol());
            }
        });
        editor.setZoomListener(sp -> Prefs.put(this, Prefs.FONT_SIZE, sp));
        final CompletionPopup popup = new CompletionPopup(this, editor, c -> editor.acceptCompletion(c));
        editor.setCompleter((text, caret, force, cb) -> {
            if (current == null || current.image) return;
            CompletionEngine.request(this, project, current.file, text, caret, force, items -> cb.onResult(items));
        }, popup);
    }

    private void updateStatus(int line, int col) {
        if (current == null) { tvStatus.setText(""); return; }
        String s = "Ln " + line + ", Col " + col + "  •  " + Highlighter.langLabel(current.lang) + "  •  UTF-8";
        String err = editor.errorAtCaret();
        if (err != null) s += "  •  " + err;
        else if (!lintMessage.isEmpty()) s += "  •  " + lintMessage;
        tvStatus.setText(s);
        tvStatus.setTextColor(UI.color(this, (err != null || !lintMessage.isEmpty()) ? R.attr.bError : R.attr.bTextDim));
    }

    private void applyEditorPrefs() {
        int si = Prefs.num(this, Prefs.SCHEME, -1);
        EditorScheme sc = EditorScheme.get(si < 0 ? (dark ? 1 : 0) : si);
        editor.applyScheme(sc);
        float size = Prefs.flt(this, Prefs.FONT_SIZE, 12f);
        editor.configure(Prefs.bool(this, Prefs.LINE_NUMBERS, true), Prefs.bool(this, Prefs.HL_LINE, true),
                Prefs.bool(this, Prefs.AUTO_INDENT, true), Prefs.bool(this, Prefs.AUTO_CLOSE, true),
                Prefs.num(this, Prefs.TAB_SIZE, 4), Prefs.bool(this, Prefs.USE_SPACES, true),
                Prefs.bool(this, Prefs.WORD_WRAP, false), Prefs.bool(this, Prefs.LIVE_LINT, true), size);
        int fam = Prefs.num(this, Prefs.FONT_FAMILY, 0);
        Typeface tf = Typeface.MONOSPACE;
        if (fam == 1) tf = Typeface.create("sans-serif-monospace", Typeface.NORMAL);
        else if (fam == 2) tf = Typeface.create("serif-monospace", Typeface.NORMAL);
        else if (fam == 3) {
            try { tf = Typeface.createFromFile(Prefs.str(this, Prefs.FONT_PATH, "")); } catch (Exception ignored) { }
        }
        editor.setTypeface(tf);
        symbolScroll.setVisibility(Prefs.bool(this, Prefs.SYMBOL_BAR, true) ? View.VISIBLE : View.GONE);
        editor.setCompletionEnabled(Prefs.bool(this, Prefs.COMPLETION, true));
        if (current != null && !current.image) editor.rehighlight();
        refreshTree();
    }

    // ------------------------------------------------------------------ symbol bar

    private void setupSymbolBar() {
        String[] keys = {"⌁", "TAB", "←", "→", "{", "}", "(", ")", "[", "]", ";", "=", "\"", "'", "<", ">", "/", ":", ".", ",", "_",
                "!", "&", "|", "+", "-", "*", "#", "@", "$", "?", "%", "\\"};
        for (final String k : keys) {
            TextView t = new TextView(this);
            t.setText(k);
            t.setTextSize(14);
            t.setTypeface(Fonts.mono());
            t.setGravity(Gravity.CENTER);
            boolean special = k.equals("TAB") || k.equals("⌁");
            t.setTextColor(UI.color(this, special ? R.attr.bAccent : R.attr.bText));
            t.setBackgroundResource(R.drawable.bg_key);
            int w = k.length() > 1 ? UI.dp(this, 50) : UI.dp(this, 36);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, UI.dp(this, 34));
            lp.setMargins(UI.dp(this, 3), UI.dp(this, 3), UI.dp(this, 3), UI.dp(this, 3));
            t.setLayoutParams(lp);
            t.setOnClickListener(v -> {
                if (current == null || current.image) return;
                if (k.equals("⌁")) editor.triggerCompletion(true);
                else if (k.equals("TAB")) editor.insertTab();
                else if (k.equals("←")) editor.setSelection(Math.max(0, editor.getSelectionStart() - 1));
                else if (k.equals("→")) editor.setSelection(Math.min(editor.length(), editor.getSelectionEnd() + 1));
                else editor.insertAtCursor(k);
            });
            symbolBar.addView(t);
        }
    }

    // ------------------------------------------------------------------ find / replace

    private void setupFindBar() {
        tvCase.setOnClickListener(v -> { matchCase = !matchCase; tvCase.setAlpha(matchCase ? 1f : 0.45f); });
        tvRegex.setOnClickListener(v -> { useRegex = !useRegex; tvRegex.setAlpha(useRegex ? 1f : 0.45f); });
        tvCase.setAlpha(0.45f);
        tvRegex.setAlpha(0.45f);
        findViewById(R.id.ibFindNext).setOnClickListener(v -> doFind(true));
        findViewById(R.id.ibFindPrev).setOnClickListener(v -> doFind(false));
        findViewById(R.id.ibFindClose).setOnClickListener(v -> findBar.setVisibility(View.GONE));
        etFind.setOnEditorActionListener((tv, id, ev) -> { doFind(true); return true; });
        findViewById(R.id.btnReplace).setOnClickListener(v -> {
            if (current == null || current.image) return;
            int n = editor.replaceCurrent(etFind.getText().toString(), etReplace.getText().toString(), matchCase, useRegex);
            if (n < 0) UI.toast(this, Res.s(R.string.invalid_pattern));
        });
        findViewById(R.id.btnReplaceAll).setOnClickListener(v -> {
            if (current == null || current.image) return;
            int n = editor.replaceAllMatches(etFind.getText().toString(), etReplace.getText().toString(), matchCase, useRegex);
            UI.toast(this, n < 0 ? "Invalid pattern" : n + " replaced");
        });
    }

    private void showFind() {
        findBar.setVisibility(View.VISIBLE);
        etFind.requestFocus();
    }

    private void doFind(boolean fwd) {
        if (current == null || current.image) return;
        int n = editor.find(etFind.getText().toString(), fwd, matchCase, useRegex);
        if (n < 0) UI.toast(this, Res.s(R.string.invalid_pattern));
        else if (n == 0) UI.toast(this, Res.s(R.string.no_matches));
        else UI.toast(this, n + (n == 1 ? " match" : " matches"));
    }

    private void gotoLineDialog() {
        if (current == null || current.image) return;
        final EditText e = UI.input(this, Res.s(R.string.line_number), "");
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        UI.dialog(this).setTitle(Res.s(R.string.go_to_line)).setView(pad(e)).setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.go), (d, w) -> {
                    try { editor.gotoLine(Integer.parseInt(e.getText().toString().trim())); } catch (Exception ignored) { }
                }).show();
    }

    // ------------------------------------------------------------------ explorer


    /**
     * Distance to push a drawer off screen on its own side. The file explorer sits at the start
     * (left in LTR, right in RTL), the AI drawer at the end, so the sign has to follow the
     * layout direction instead of being a fixed negative number.
     */
    private float closedOffset(View drawer, boolean atEnd) {
        float w = drawer.getWidth() + UI.dp(this, 8);
        boolean rtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        boolean rightSide = atEnd != rtl;
        return rightSide ? w : -w;
    }

    private void setupExplorer() {
        explorer.post(() -> explorer.setTranslationX(closedOffset(explorer, false)));
        scrim.setOnClickListener(v -> { if (aiOpen) closeAi(); else closeExplorer(); });
        treeAdapter = new BaseAdapter() {
            @Override public int getCount() { return nodes.size(); }
            @Override public Object getItem(int i) { return nodes.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) {
                if (v == null) v = LayoutInflater.from(IdeActivity.this).inflate(R.layout.item_node, parent, false);
                Node n = nodes.get(i);
                v.setPaddingRelative(UI.dp(IdeActivity.this, 6 + n.depth * 14), 0, UI.dp(IdeActivity.this, 10), 0);
                ImageView arrow = v.findViewById(R.id.ivArrow);
                ImageView icon = v.findViewById(R.id.ivNodeIcon);
                TextView name = v.findViewById(R.id.tvNodeName);
                name.setText(n.file.getName());
                boolean dir = n.file.isDirectory();
                if (dir) {
                    arrow.setVisibility(View.VISIBLE);
                    arrow.setImageResource(expanded.contains(n.file.getAbsolutePath()) ? R.drawable.ic_chevron_down : R.drawable.ic_chevron_right);
                    arrow.setScaleX(Locales.isRtl(IdeActivity.this) ? -1f : 1f);   // a collapsed folder points into the tree
                    icon.setImageResource(R.drawable.ic_folder);
                    icon.setColorFilter(UI.color(IdeActivity.this, R.attr.bAccent));
                } else {
                    arrow.setVisibility(View.INVISIBLE);
                    // the file-type icons are drawn in their language colours: never tint them
                    icon.setImageResource(iconFor(n.file));
                    icon.setColorFilter(null);
                }
                boolean isCurrent = current != null && current.file.equals(n.file);
                name.setTextColor(UI.color(IdeActivity.this, isCurrent ? R.attr.bAccent : R.attr.bText));
                return v;
            }
        };
        lvTree.setAdapter(treeAdapter);
        lvTree.setOnItemClickListener((p, v, pos, id) -> {
            File f = nodes.get(pos).file;
            if (f.isDirectory()) {
                String k = f.getAbsolutePath();
                if (!expanded.remove(k)) expanded.add(k);
                rebuildTree();
            } else {
                openFile(f);
                closeExplorer();
            }
        });
        lvTree.setOnItemLongClickListener((p, v, pos, id) -> { nodeMenu(nodes.get(pos).file, v); return true; });
        findViewById(R.id.ibNewItem).setOnClickListener(v -> createDialog(root, v));
        findViewById(R.id.ibImportItem).setOnClickListener(v -> importDialog(root));
        findViewById(R.id.ibRefreshTree).setOnClickListener(v -> { project.detectLayout(); rebuildTree(); });
    }

    private int iconFor(File f) {
        return com.ahmaeddev.studio.core.FileIcons.of(f);
    }

    private void openExplorer() {
        explorerOpen = true;
        explorer.setVisibility(View.VISIBLE);
        scrim.setVisibility(View.VISIBLE);
        scrim.setAlpha(0f);
        scrim.animate().alpha(1f).setDuration(180).start();
        explorer.animate().translationX(0).setDuration(200).start();
        if (Build.VERSION.SDK_INT >= 31) {
            mainColumn.setRenderEffect(RenderEffect.createBlurEffect(14f, 14f, Shader.TileMode.CLAMP));
        }
        hideKeyboard();
    }

    private void closeExplorer() {
        explorerOpen = false;
        scrim.animate().alpha(0f).setDuration(160).withEndAction(() -> scrim.setVisibility(View.GONE)).start();
        explorer.animate().translationX(closedOffset(explorer, false)).setDuration(180).start();
        if (Build.VERSION.SDK_INT >= 31) mainColumn.setRenderEffect(null);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(editor.getWindowToken(), 0);
    }

    private void refreshTree() { if (treeAdapter != null) treeAdapter.notifyDataSetChanged(); }

    private void rebuildTree() {
        // the walk touches the disk for every folder; keep the UI thread free
        final File base = root;
        io.execute(() -> {
            final List<Node> built = new ArrayList<>();
            addChildrenInto(built, base, 0);
            postUi(() -> {
                if (isFinishing() || isDestroyed()) return;
                nodes.clear();
                nodes.addAll(built);
                treeAdapter.notifyDataSetChanged();
            });
        });
    }

    /** Same walk as addChildren, but into a list that is not read by the UI yet. */
    private void addChildrenInto(List<Node> out, File dir, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        boolean hidden = Prefs.bool(this, Prefs.SHOW_HIDDEN, false);
        List<File> list = new ArrayList<>();
        for (File k : kids) {
            if (!hidden && k.getName().startsWith(".")) continue;
            list.add(k);
        }
        java.util.Collections.sort(list, (a, b) -> {
            if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });
        for (File k : list) {
            out.add(new Node(k, depth));
            if (k.isDirectory() && expanded.contains(k.getAbsolutePath())) addChildrenInto(out, k, depth + 1);
        }
    }

    private void addChildren(File dir, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        boolean hidden = Prefs.bool(this, Prefs.SHOW_HIDDEN, false);
        List<File> list = new ArrayList<>();
        for (File k : kids) {
            if (!hidden && k.getName().startsWith(".")) continue;
            list.add(k);
        }
        Collections.sort(list, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                return a.getName().toLowerCase(Locale.ROOT).compareTo(b.getName().toLowerCase(Locale.ROOT));
            }
        });
        for (File k : list) {
            nodes.add(new Node(k, depth));
            if (k.isDirectory() && expanded.contains(k.getAbsolutePath())) addChildren(k, depth + 1);
        }
    }

    // ------------------------------------------------------------------ file / folder actions

    private void nodeMenu(final File f, View anchor) {
        com.ahmaeddev.studio.core.MenuSheet m = new com.ahmaeddev.studio.core.MenuSheet(this).header(f.getName());
        if (f.isDirectory()) {
            m.add(0, R.drawable.mi_file_text, Res.s(R.string.new_file))
             .add(1, R.drawable.mi_folder, Res.s(R.string.new_folder))
             .add(2, R.drawable.ic_import, Res.s(R.string.import_file_folder_here));
        } else {
            m.add(3, R.drawable.ic_file, Res.s(R.string.open));
        }
        m.divider()
         .add(4, R.drawable.mi_rename, Res.s(R.string.rename))
         .add(5, R.drawable.mi_copy, Res.s(R.string.duplicate))
         .add(6, R.drawable.mi_move, Res.s(R.string.move_change_path))
         .add(7, R.drawable.mi_download, Res.s(R.string.export_copy_to));
        if (f.isDirectory()) m.add(8, R.drawable.mi_download, Res.s(R.string.export_as_zip));
        if (f.getName().endsWith(".apk")) {
            m.add(9, R.drawable.ic_android, Res.s(R.string.install))
             .add(10, R.drawable.ic_share, Res.s(R.string.share));
        }
        m.divider()
         .add(11, R.drawable.ic_copy, Res.s(R.string.copy_path))
         .add(12, R.drawable.mi_info, Res.s(R.string.properties))
         .danger(13, R.drawable.ic_delete, Res.s(R.string.delete))
         .show(anchor, new com.ahmaeddev.studio.core.MenuSheet.Pick() {
             @Override public void on(int id) {
                 switch (id) {
                     case 0: createDialogKind(f, false); break;
                     case 1: createDialogKind(f, true); break;
                     case 2: importDialog(f); break;
                     case 3: openFile(f); closeExplorer(); break;
                     case 4: renameDialog(f); break;
                     case 5: duplicate(f); break;
                     case 6: moveDialog(f); break;
                     case 7: exportCopy(f); break;
                     case 8: exportZip(f); break;
                     case 9: Installer.install(IdeActivity.this, f); break;
                     case 10: Installer.share(IdeActivity.this, f); break;
                     case 11: UI.copy(IdeActivity.this, Res.s(R.string.path), f.getAbsolutePath());
                              UI.toast(IdeActivity.this, Res.s(R.string.path_copied)); break;
                     case 12: properties(f); break;
                     case 13: deleteDialog(f); break;
                 }
             }
         });
    }

    private View pad(View v) {
        LinearLayout l = UI.vbox(this);
        l.setPaddingRelative(UI.dp(this, 20), UI.dp(this, 4), UI.dp(this, 20), 0);
        l.addView(v);
        return l;
    }

    private void createDialog(final File dir) {
        createDialog(dir, null);
    }

    /** With an anchor the menu hangs from that button instead of the middle of the screen. */
    private void createDialog(final File dir, final View anchor) {
        new com.ahmaeddev.studio.core.MenuSheet(this)
                .header(Res.s(R.string.create))
                .add(0, R.drawable.mi_file_text, Res.s(R.string.new_file))
                .add(1, R.drawable.mi_folder, Res.s(R.string.new_folder))
                .show(anchor == null ? findViewById(android.R.id.content) : anchor,
                        new com.ahmaeddev.studio.core.MenuSheet.Pick() {
                            @Override public void on(int w) { createDialogKind(dir, w == 1); }
                        });
    }

    private void createDialogKind(final File dir, final boolean folder) {
        final EditText e = UI.input(this, folder ? "folder name" : "File name (e.g. Utils.java)", "");
        UI.dialog(this).setTitle(folder ? "New folder" : "New file").setMessage(Res.s(R.string.in_arg_1, FileUtil.relPath(root, dir).replaceAll("^$", "/")))
                .setView(pad(e)).setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.create), (d, w) -> {
                    String n = e.getText().toString().trim();
                    if (n.isEmpty() || n.contains("/")) { UI.toast(this, Res.s(R.string.invalid_name)); return; }
                    File f = new File(dir, n);
                    if (f.exists()) { UI.toast(this, Res.s(R.string.already_exists)); return; }
                    try {
                        if (folder) f.mkdirs();
                        else FileUtil.writeText(f, defaultContent(f));
                        expanded.add(dir.getAbsolutePath());
                        rebuildTree();
                        if (!folder) { openFile(f); closeExplorer(); }
                    } catch (Exception ex) { UI.toast(this, Res.s(R.string.failed_arg_1, ex.getMessage())); }
                }).show();
    }

    private String defaultContent(File f) {
        String n = f.getName();
        if (n.endsWith(".java")) {
            String cls = n.substring(0, n.length() - 5);
            String pkg = "";
            File jr = project.javaRoot();
            if (FileUtil.isInside(jr, f)) {
                String rel = FileUtil.relPath(jr, f.getParentFile());
                pkg = rel.replace('/', '.');
            }
            return Templates.defaultJava(pkg, cls);
        }
        if (n.endsWith(".xml")) {
            File p = f.getParentFile();
            if (p != null && p.getName().startsWith("layout")) return Templates.defaultLayout();
            return Templates.defaultXml();
        }
        if (n.endsWith(".kt")) {
            String cls = n.substring(0, n.length() - 3);
            return "package " + pkgOf(f) + "\n\nclass " + cls + " {\n\n}\n";
        }
        if (n.endsWith(".dart")) {
            String cls = n.substring(0, n.length() - 5);
            return "// " + cls + ".dart\n"
                    + "// Dart is edited and highlighted here; it is not compiled on the device\n"
                    + "// (there is no Dart SDK for Android hosts).\n\n"
                    + "class " + cls + " {\n"
                    + "  final String name;\n\n"
                    + "  " + cls + "(this.name);\n\n"
                    + "  String describe() => 'Hello from ' + name;\n}\n";
        }
        if (n.endsWith(".cpp") || n.endsWith(".cc") || n.endsWith(".cxx")) {
            String base = n.substring(0, n.lastIndexOf('.'));
            return "#include <jni.h>\n#include <string>\n\n"
                    + "// Built by the NDK step; the .so lands in jniLibs/<abi>/.\n"
                    + "extern \"C\" JNIEXPORT jstring JNICALL\n"
                    + "Java_" + pkgOf(f).replace('.', '_') + "_" + base + "_hello(JNIEnv *env, jobject) {\n"
                    + "    std::string s = \"hello from C++\";\n"
                    + "    return env->NewStringUTF(s.c_str());\n"
                    + "}\n";
        }
        if (n.endsWith(".h") || n.endsWith(".hpp")) {
            String guard = n.toUpperCase().replace('.', '_').replace('-', '_');
            return "#ifndef " + guard + "\n#define " + guard + "\n\n\n\n#endif\n";
        }
        if (n.endsWith(".py")) {
            return "def main():\n    print(\"hello\")\n\n\nif __name__ == \"__main__\":\n    main()\n";
        }
        if (n.endsWith(".js") || n.endsWith(".ts")) {
            return "export function hello(name) {\n  return `hello ${name}`;\n}\n";
        }
        if (n.endsWith(".json")) return "{\n  \"key\": \"value\"\n}\n";
        if (n.endsWith(".md")) return "# " + n.substring(0, n.length() - 3) + "\n\n";
        return "";
    }

    /** The java package of a file, or "" when it sits outside the sources. */
    private String pkgOf(File f) {
        try {
            File jr = project.javaRoot();
            if (jr != null && FileUtil.isInside(jr, f) && f.getParentFile() != null) {
                return FileUtil.relPath(jr, f.getParentFile()).replace('/', '.');
            }
        } catch (Exception ignored) {
        }
        return project.packageName == null ? "" : project.packageName;
    }

    private void importDialog(final File dir) {
        new com.ahmaeddev.studio.core.MenuSheet(this)
                        .header(Res.s(R.string.import_1))
                        .add(0, R.drawable.ic_file, Res.s(R.string.import_file))
                        .add(1, R.drawable.mi_folder, Res.s(R.string.import_folder))
                        .show(findViewById(android.R.id.content), new com.ahmaeddev.studio.core.MenuSheet.Pick() {
                            @Override public void on(int w) {
                                if (w == 0) FilePicker.pickFile(IdeActivity.this, "Select a file", android.os.Environment.getExternalStorageDirectory(), null, src -> copyIn(src, dir));
                                else FilePicker.pickFolder(IdeActivity.this, "Select a folder", android.os.Environment.getExternalStorageDirectory(), src -> copyIn(src, dir));
                            }
                        });
    }

    private void copyIn(final File src, final File dir) {
        new Thread(() -> {
            String msg;
            try {
                File dst = FileUtil.unique(new File(dir, src.getName()));
                FileUtil.copy(src, dst);
                msg = "Imported " + dst.getName();
            } catch (Exception e) { msg = "Import failed: " + e.getMessage(); }
            final String m = msg;
            runOnUiThread(() -> { expanded.add(dir.getAbsolutePath()); rebuildTree(); UI.toast(this, m); });
        }).start();
    }

    private void renameDialog(final File f) {
        final EditText e = UI.input(this, Res.s(R.string.new_name), f.getName());
        UI.dialog(this).setTitle(Res.s(R.string.rename)).setView(pad(e)).setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.rename), (d, w) -> {
                    String n = e.getText().toString().trim();
                    if (n.isEmpty() || n.contains("/")) { UI.toast(this, Res.s(R.string.invalid_name)); return; }
                    File dst = new File(f.getParentFile(), n);
                    if (dst.exists()) { UI.toast(this, Res.s(R.string.already_exists)); return; }
                    saveAll(false);
                    if (!f.renameTo(dst)) { UI.toast(this, Res.s(R.string.rename_failed)); return; }
                    retarget(f, dst);
                    rebuildTree();
                }).show();
    }

    /** Keep open tabs pointing at moved/renamed files. */
    private void retarget(File from, File to) {
        for (OpenFile t : tabs) {
            if (t.file.equals(from)) t.file = to;
            else if (FileUtil.isInside(from, t.file)) t.file = new File(to, FileUtil.relPath(from, t.file));
            t.lang = Highlighter.langFor(t.file.getName());
        }
        refreshTabs();
        if (current != null) editor.load(editor.getText().toString(), current.lang);
            if (current != null && !current.image) editorFile = current.file;
    }

    private void duplicate(final File f) {
        new Thread(() -> {
            try { FileUtil.copy(f, FileUtil.unique(new File(f.getParentFile(), f.getName()))); } catch (Exception ignored) { }
            runOnUiThread(this::rebuildTree);
        }).start();
    }

    private void moveDialog(final File f) {
        FilePicker.pickFolder(this, "Move to folder…", root, dest -> {
            if (f.isDirectory() && FileUtil.isInside(f, dest)) { UI.toast(this, Res.s(R.string.cannot_move_a_folder_into_itself)); return; }
            File dst = new File(dest, f.getName());
            if (dst.exists()) { UI.toast(this, Res.s(R.string.target_already_has_that_name)); return; }
            saveAll(false);
            try {
                FileUtil.move(f, dst);
                retarget(f, dst);
                rebuildTree();
            } catch (Exception e) { UI.toast(this, Res.s(R.string.move_failed_arg_1, e.getMessage())); }
        });
    }

    private void exportCopy(final File f) {
        FilePicker.pickFolder(this, "Export to…", android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), dest -> {
            saveAll(false);
            new Thread(() -> {
                String m;
                try {
                    File dst = FileUtil.unique(new File(dest, f.getName()));
                    FileUtil.copy(f, dst);
                    m = "Exported: " + dst.getAbsolutePath();
                } catch (Exception e) { m = "Export failed: " + e.getMessage(); }
                final String mm = m;
                runOnUiThread(() -> UI.toastLong(this, mm));
            }).start();
        });
    }

    private void exportZip(final File dir) {
        FilePicker.pickFolder(this, "Save ZIP to…", android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), dest -> {
            saveAll(false);
            new Thread(() -> {
                String m;
                try {
                    File z = FileUtil.unique(new File(dest, dir.getName() + ".zip"));
                    FileUtil.zipDir(dir, z, true);
                    m = "Saved: " + z.getAbsolutePath();
                } catch (Exception e) { m = "Failed: " + e.getMessage(); }
                final String mm = m;
                runOnUiThread(() -> UI.toastLong(this, mm));
            }).start();
        });
    }

    private void properties(File f) {
        String s = "Path: " + f.getAbsolutePath() + "\nType: " + (f.isDirectory() ? "Folder" : FileUtil.ext(f).toUpperCase(Locale.ROOT) + " file")
                + "\nSize: " + FileUtil.human(FileUtil.sizeOf(f))
                + "\nModified: " + new java.util.Date(f.lastModified())
                + "\nReadable: " + f.canRead() + "   Writable: " + f.canWrite();
        UI.message(this, f.getName(), s);
    }

    private void deleteDialog(final File f) {
        Runnable go = () -> {
            for (OpenFile t : new ArrayList<>(tabs)) if (t.file.equals(f) || FileUtil.isInside(f, t.file)) closeTab(t, true);
            new Thread(() -> {
                FileUtil.deleteRecursive(f);
                runOnUiThread(this::rebuildTree);
            }).start();
        };
        if (!Prefs.bool(this, Prefs.CONFIRM_DELETE, true)) { go.run(); return; }
        UI.dialog(this).setTitle(Res.s(R.string.delete_arg_1, (f.isDirectory() ? "folder" : "file")))
                .setMessage(f.getName()).setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.delete), (d, w) -> go.run()).show();
    }

    // ------------------------------------------------------------------ tabs / files

    private void openFile(File f) {
        if (!f.isFile()) return;
        for (OpenFile t : tabs) if (t.file.equals(f)) { switchTo(t); return; }
        OpenFile t = new OpenFile();
        t.file = f;
        t.lang = Highlighter.langFor(f.getName());
        if (FileUtil.isImage(f)) {
            t.image = true;
            tabs.add(t);
            switchTo(t);
            return;
        }
        if (f.length() > 3L * 1024 * 1024) { UI.toast(this, Res.s(R.string.file_too_large_to_edit_arg_1, FileUtil.human(f.length()))); return; }
        // the read and the binary probe touch the disk; do them off the UI thread
        io.execute(() -> {
            final String text;
            final boolean binary;
            try {
                binary = FileUtil.isBinaryExt(f) || FileUtil.looksBinary(f);
                text = binary ? null : FileUtil.readText(f);
            } catch (Exception e) {
                ui(() -> UI.toast(this, Res.s(R.string.cannot_read_arg_1, e.getMessage())));
                return;
            }
            postUi(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (binary) { UI.toast(this, Res.s(R.string.binary_file_cannot_be_edited)); return; }
                t.text = text;
                t.stamp = stampOf(f);
                tabs.add(t);
                switchTo(t);
            });
        });
    }

    private static long stampOf(File f) {
        return f == null ? 0 : (f.lastModified() * 31L) ^ f.length();
    }

    private final android.os.Handler fileWatch = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable fileWatchTask = new Runnable() {
        @Override public void run() {
            checkOpenFileChanged();
            fileWatch.postDelayed(this, 2500);
        }
    };

    /** The file on disk changed while it was open: reload it, or warn if the editor has edits. */
    private void checkOpenFileChanged() {
        OpenFile t = current;
        if (t == null || t.image || t.file == null || !t.file.isFile()) return;
        long now = stampOf(t.file);
        if (t.stamp == 0) { t.stamp = now; return; }
        if (now == t.stamp) return;
        t.stamp = now;
        try {
            String disk = FileUtil.readText(t.file);
            String shown = editor.getText().toString();
            if (disk.equals(shown)) { t.text = disk; t.dirty = false; return; }
            if (!t.dirty) {
                int sel = editor.getSelectionStart();
                t.text = disk;
                editor.load(disk, t.lang);
                editor.setSelection(Math.max(0, Math.min(sel, disk.length())));
                UI.toast(this, Res.s(R.string.file_reloaded_from_disk));
            } else {
                UI.toastLong(this, Res.s(R.string.file_changed_on_disk));
            }
            refreshTree();
        } catch (Exception ignored) {
        }
    }

    private void storeCurrentState() {
        if (current == null || current.image) return;
        // the editor may still hold the previous tab's text; storing it would poison this tab
        if (editorFile == null || !editorFile.equals(current.file)) return;
        current.text = editor.getText().toString();
        current.selStart = editor.getSelectionStart();
        current.selEnd = editor.getSelectionEnd();
        current.scrollY = editor.getScrollY();
        current.scrollX = editor.getScrollX();
    }

    private void switchTo(OpenFile t) {
        editor.dismissCompletion();
        if (current != null && current != t) storeCurrentState();
        current = t;
        editorFile = null;
        if (t.image) {
            editor.setVisibility(View.INVISIBLE);
            emptyEditor.setVisibility(View.GONE);
            ivPreview.setVisibility(View.VISIBLE);
            ivPreview.setImageDrawable(null);
            final File imgFile = t.file;
            io.execute(() -> {
                final Bitmap bm = IconUtil.loadFile(imgFile);
                postUi(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (current != t) return;                 // the user moved on
                    ivPreview.setImageBitmap(bm);
                    if (bm != null) tvStatus.setText(Res.s(R.string.arg_1_arg_2_arg_3, imgFile.getName(),
                            "  •  " + bm.getWidth() + "×" + bm.getHeight(), FileUtil.human(imgFile.length())));
                });
            });
            tvStatus.setText(Res.s(R.string.arg_1_arg_2_arg_3, t.file.getName(), "", FileUtil.human(t.file.length())));
        } else {
            ivPreview.setVisibility(View.GONE);
            emptyEditor.setVisibility(View.GONE);
            editor.setVisibility(View.VISIBLE);
            lintMessage = "";
            loading = true;
            editor.load(t.text == null ? "" : t.text, t.lang);
            loading = false;
            editorFile = t.file;
            editor.setUndoStack(t.undo);
            editor.setErrors(errorsFor(t.file));
            final OpenFile tt = t;
            editor.post(() -> {
                int len = editor.length();
                editor.setSelection(Math.min(tt.selStart, len), Math.min(tt.selEnd, len));
                editor.scrollTo(tt.scrollX, tt.scrollY);
                updateStatus(editor.currentLine(), editor.currentCol());
            });
        }
        refreshAll();
    }

    private Map<Integer, String> errorsFor(File f) {
        Map<Integer, String> m = buildErrors.get(f.getAbsolutePath());
        return m == null ? new HashMap<Integer, String>() : m;
    }

    private void refreshAll() {
        refreshTabs();
        refreshButtons();
        refreshTree();
        if (current == null) {
            editor.setVisibility(View.INVISIBLE);
            ivPreview.setVisibility(View.GONE);
            emptyEditor.setVisibility(View.VISIBLE);
            tvStatus.setText("");
        }
    }

    private void refreshTabs() {
        tabsBar.removeAllViews();
        for (final OpenFile t : tabs) {
            LinearLayout tab = UI.hbox(this);
            boolean active = t == current;
            tab.setBackgroundResource(active ? R.drawable.bg_tab_active : R.drawable.bg_tab);
            tab.setPaddingRelative(UI.dp(this, 10), 0, UI.dp(this, 4), 0);
            TextView name = new TextView(this);
            name.setText(t.file.getName() + (t.dirty ? " •" : ""));
            name.setTextSize(12);
            name.setSingleLine(true);
            name.setTextColor(UI.color(this, active ? R.attr.bText : R.attr.bTextDim));
            tab.addView(name);
            ImageView x = new ImageView(this);
            x.setImageResource(R.drawable.ic_close);
            x.setColorFilter(UI.color(this, R.attr.bTextDim));
            x.setPaddingRelative(UI.dp(this, 6), UI.dp(this, 6), UI.dp(this, 6), UI.dp(this, 6));
            tab.addView(x, new LinearLayout.LayoutParams(UI.dp(this, 26), UI.dp(this, 26)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UI.dp(this, 28));
            lp.setMargins(UI.dp(this, 3), 0, UI.dp(this, 3), 0);
            tab.setLayoutParams(lp);
            tab.setOnClickListener(v -> switchTo(t));
            x.setOnClickListener(v -> closeTab(t, false));
            android.widget.ImageView ticon = new android.widget.ImageView(this);
            ticon.setImageResource(com.ahmaeddev.studio.core.FileIcons.of(t.file));
            ticon.setContentDescription(t.file.getName());
            tab.addView(ticon, new LinearLayout.LayoutParams(UI.dp(this, 16), UI.dp(this, 16)));
            tabsBar.addView(tab);
            if (active) tabsScroll.post(() -> tabsScroll.smoothScrollTo(Math.max(0, tab.getLeft() - UI.dp(this, 40)), 0));
        }
    }

    private void closeTab(final OpenFile t, boolean discard) {
        if (!discard && t.dirty) {
            if (Prefs.bool(this, Prefs.AUTO_SAVE, true)) { saveTab(t, false); }
            else {
                UI.dialog(this).setTitle(Res.s(R.string.unsaved_changes)).setMessage(t.file.getName())
                        .setPositiveButton(Res.s(R.string.save), (d, w) -> { saveTab(t, false); removeTab(t); })
                        .setNegativeButton(Res.s(R.string.discard), (d, w) -> removeTab(t))
                        .setNeutralButton(Res.s(R.string.cancel), null).show();
                return;
            }
        }
        removeTab(t);
    }

    private void removeTab(OpenFile t) {
        int idx = tabs.indexOf(t);
        tabs.remove(t);
        if (current == t) {
            current = null;
            if (!tabs.isEmpty()) switchTo(tabs.get(Math.max(0, Math.min(idx, tabs.size() - 1))));
            else refreshAll();
        } else refreshAll();
    }

    private void closeAllTabs() {
        editorFile = null;
        saveAll(false);
        tabs.clear();
        current = null;
        refreshAll();
    }


    // ------------------------------------------------------------------ AhmaedDev AI

    private void ensureAi() {
        if (aiPanel != null) return;
        aiDrawer = findViewById(R.id.aiDrawer);
        int w = Math.min(UI.dp(this, 390), (int) (getResources().getDisplayMetrics().widthPixels * 0.94f));
        aiDrawer.getLayoutParams().width = w;
        aiDrawer.setClipToOutline(true);
        aiPanel = new com.ahmaeddev.studio.ai.ChatPanel(this, new com.ahmaeddev.studio.ai.ChatPanel.Host() {
            @Override public File projectRoot() { return root; }
            @Override public boolean ideMode() { return true; }
            @Override public String currentFile() {
                return current != null && !current.image && FileUtil.isInside(root, current.file) ? FileUtil.relPath(root, current.file) : null;
            }
            @Override public String selection() {
                if (current == null || current.image) return "";
                int a = Math.min(editor.getSelectionStart(), editor.getSelectionEnd()), b = Math.max(editor.getSelectionStart(), editor.getSelectionEnd());
                return a >= 0 && b > a && b - a <= 20000 ? editor.getText().subSequence(a, b).toString() : "";
            }
            @Override public List<String> openFiles() {
                List<String> out = new ArrayList<>();
                for (OpenFile t : tabs) if (!t.image && FileUtil.isInside(root, t.file)) out.add(FileUtil.relPath(root, t.file));
                return out;
            }
            @Override public String lintInfo() { return lintMessage; }
            @Override public void insertAtCaret(String text) { if (current != null && !current.image) editor.insertAtCursor(text); }
            @Override public void saveAll() { IdeActivity.this.saveAll(false); }
            @Override public void filesChanged(List<String> rel) { aiFilesChanged(rel); }
            @Override public void runBuild() { IdeActivity.this.runBuild(); }
            @Override public void fixFinished(boolean applied) { aiFixFinished(applied); }
            @Override public void usageChanged() { if (aiPanel != null) com.ahmaeddev.studio.ai.TokenBadge.set(aiTokens, aiPanel.totalTokens()); }
            @Override public void chatChanged(com.ahmaeddev.studio.ai.Chat c) { if (aiPanel != null) com.ahmaeddev.studio.ai.TokenBadge.set(aiTokens, aiPanel.totalTokens()); }
            @Override public void busyChanged(boolean busy) { aiBusyPulse(busy); }
        });
        // header: title, history, new chat, close
        LinearLayout col = UI.vbox(this);
        col.setFitsSystemWindows(true);
        LinearLayout head = UI.hbox(this);
        head.setPaddingRelative(UI.dp(this, 16), UI.dp(this, 6), UI.dp(this, 4), UI.dp(this, 2));
        TextView t = UI.label(this, Res.s(R.string.ahmaeddev_ai), 16.5f, false);
        t.setTypeface(Fonts.medium());
        UI.tintIcon(this, t, R.drawable.ic_ai, R.attr.bAccent, 20);
        head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageButton hist = new ImageButton(this, null, 0, R.style.BIconBtn);
        hist.setImageResource(R.drawable.ic_chat);
        hist.setOnClickListener(v -> aiHistory());
        head.addView(hist, new LinearLayout.LayoutParams(UI.dp(this, 42), UI.dp(this, 46)));
        aiTokens = com.ahmaeddev.studio.ai.TokenBadge.create(this, v -> aiPanel.showUsage());
        LinearLayout.LayoutParams tbl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbl.rightMargin = UI.dp(this, 2);
        head.addView(aiTokens, tbl);
        ImageButton neu = new ImageButton(this, null, 0, R.style.BIconBtn);
        neu.setImageResource(R.drawable.ic_edit);
        neu.setOnClickListener(v -> aiPanel.newChat(root.getPath()));
        head.addView(neu, new LinearLayout.LayoutParams(UI.dp(this, 42), UI.dp(this, 46)));
        ImageButton more = new ImageButton(this, null, 0, R.style.BIconBtn);
        more.setImageResource(R.drawable.ic_more);
        more.setOnClickListener(v -> aiMore(v));
        head.addView(more, new LinearLayout.LayoutParams(UI.dp(this, 42), UI.dp(this, 46)));
        col.addView(head);
        col.addView(aiPanel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        aiDrawer.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        aiDrawer.setTranslationX(closedOffset(aiDrawer, true));
        // continue the latest chat of this project
        for (com.ahmaeddev.studio.ai.Chat c : com.ahmaeddev.studio.ai.Ai.chats(this).loadAll()) {
            if (c.projectRoot.equals(root.getPath())) { aiPanel.openChat(c); break; }
        }
        com.ahmaeddev.studio.ai.TokenBadge.set(aiTokens, aiPanel.totalTokens());
    }

    /** The AI icon in the top bar breathes while a reply is being written, also when the panel is closed. */
    private void aiBusyPulse(boolean busy) {
        ImageButton b = findViewById(R.id.ibAi);
        if (b == null) return;
        if (busy) {
            if (aiPulse == null) {
                aiPulse = android.animation.ObjectAnimator.ofFloat(b, View.ALPHA, 1f, 0.35f);
                aiPulse.setDuration(700);
                aiPulse.setRepeatCount(android.animation.ObjectAnimator.INFINITE);
                aiPulse.setRepeatMode(android.animation.ObjectAnimator.REVERSE);
            }
            if (!aiPulse.isRunning()) aiPulse.start();
        } else if (aiPulse != null) {
            aiPulse.cancel();
            b.setAlpha(1f);
        }
    }

    private void openAi() {
        ensureAi();
        if (explorerOpen) closeExplorer();
        aiOpen = true;
        aiPanel.setVisible(true);
        saveAll(false);
        aiDrawer.setVisibility(View.VISIBLE);
        scrim.setVisibility(View.VISIBLE);
        scrim.setAlpha(0f);
        scrim.animate().alpha(1f).setDuration(180).start();
        aiDrawer.animate().translationX(0).setDuration(200).start();
        hideKeyboard();
    }

    private void closeAi() {
        if (aiDrawer == null) return;
        aiOpen = false;
        if (aiPanel != null) aiPanel.setVisible(false);
        scrim.animate().alpha(0f).setDuration(160).withEndAction(() -> scrim.setVisibility(View.GONE)).start();
        aiDrawer.animate().translationX(closedOffset(aiDrawer, true)).setDuration(180).start();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && aiPanel != null) imm.hideSoftInputFromWindow(aiPanel.getWindowToken(), 0);
    }

    private void aiHistory() {
        final List<com.ahmaeddev.studio.ai.Chat> mine = new ArrayList<>();
        for (com.ahmaeddev.studio.ai.Chat c : com.ahmaeddev.studio.ai.Ai.chats(this).loadAll()) if (c.projectRoot.equals(root.getPath())) mine.add(c);
        if (mine.isEmpty()) { UI.toast(this, Res.s(R.string.no_earlier_chats_for_this_project)); return; }
        String[] names = new String[mine.size()];
        for (int i = 0; i < names.length; i++) names[i] = (mine.get(i).pinned ? "📌 " : "") + mine.get(i).title;
        com.ahmaeddev.studio.core.MenuSheet cm = new com.ahmaeddev.studio.core.MenuSheet(this)
                .header(Res.s(R.string.chats_of_arg_1, project.name));
        for (int i = 0; i < mine.size(); i++) cm.add(i, R.drawable.ic_ai, names[i]);
        cm.divider().add(9000, R.drawable.ic_add, Res.s(R.string.all_chats));
        cm.show(findViewById(android.R.id.content), new com.ahmaeddev.studio.core.MenuSheet.Pick() {
            @Override public void on(int w) {
                if (w == 9000) startActivity(new Intent(IdeActivity.this, com.ahmaeddev.studio.ai.AiChatActivity.class)
                        .putExtra(com.ahmaeddev.studio.ai.AiChatActivity.EXTRA_PROJECT, root.getPath()));
                else aiPanel.openChat(mine.get(w));
            }
        });
    }

    private void aiMore(View anchor) {
        new MenuSheet(this)
                .add(1, R.drawable.mi_expand, Res.s(R.string.open_in_full_screen))
                .add(2, R.drawable.mi_copy, Res.s(R.string.copy_chat))
                .add(4, R.drawable.mi_stats, Res.s(R.string.token_usage))
                .divider()
                .add(3, R.drawable.mi_server, Res.s(R.string.ai_providers_keys))
                .show(anchor, id -> {
                    if (id == 1) {
                        startActivity(new Intent(this, com.ahmaeddev.studio.ai.AiChatActivity.class)
                                .putExtra(com.ahmaeddev.studio.ai.AiChatActivity.EXTRA_CHAT, aiPanel.chat().id)
                                .putExtra(com.ahmaeddev.studio.ai.AiChatActivity.EXTRA_PROJECT, root.getPath()));
                    } else if (id == 2) { UI.copy(this, Res.s(R.string.chat), aiPanel.chat().toMarkdown()); UI.toast(this, Res.s(R.string.copied)); }
                    else if (id == 4) aiPanel.showUsage();
                    else startActivity(new Intent(this, com.ahmaeddev.studio.ai.AiProvidersActivity.class));
                });
    }

    /** The AI wrote, changed, moved or deleted files: refresh tabs, tree, errors and project settings. */
    private void aiFilesChanged(List<String> rel) {
        if (current != null && !current.image) { current.selStart = editor.getSelectionStart(); current.selEnd = editor.getSelectionEnd(); current.scrollY = editor.getScrollY(); }
        OpenFile toShow = null;
        for (OpenFile t : new ArrayList<>(tabs)) {
            if (t.image || !FileUtil.isInside(root, t.file)) continue;
            String r = FileUtil.relPath(root, t.file);
            if (!rel.contains(r)) continue;
            buildErrors.remove(t.file.getAbsolutePath());
            if (!t.file.isFile()) { removeTab(t); continue; }
            try {
                t.text = FileUtil.readText(t.file);
                t.dirty = false;
                t.undo = new CodeEditText.UndoStack();
                if (t == current) toShow = t;
            } catch (Exception ignored) { }
        }
        project = Project.load(root);
        rebuildTree();
        if (toShow != null) switchTo(toShow);
        else refreshAll();
    }

    /** Starts "AhmaedDev AI Fix" for a failed build: the errors and a master prompt go to the AI chat. */
    void startAiFix(BuildEngine.Result r) {
        ensureAi();
        openAi();
        aiLastResult = r;
        aiFixRound = 1;
        aiPanel.startFix(r.errorText, aiDiags(r), 1);
    }

    private List<String[]> aiDiags(BuildEngine.Result r) {
        List<String[]> out = new ArrayList<>();
        for (BuildEngine.Diag d : r.diags) if (d.error) out.add(new String[]{d.file, String.valueOf(d.line), d.message});
        return out;
    }

    private void aiFixFinished(boolean applied) {
        int max = Prefs.num(this, Prefs.AI_FIXLOOPS, 3);
        if (!applied) { aiFixRound = 0; aiLoopBuilding = false; return; }
        if (Prefs.bool(this, Prefs.AI_AUTOBUILD, true) && aiFixRound > 0 && aiFixRound <= Math.max(1, max)) {
            aiLoopBuilding = true;
            aiPanel.note("🔨 Building again to check the fix (round " + aiFixRound + ")…");
            runBuild();
        } else aiFixRound = 0;
    }

    private void aiOnBuildFinished(BuildEngine.Result r) {
        if (!aiLoopBuilding) return;
        aiLoopBuilding = false;
        if (r.cancelled) { aiFixRound = 0; return; }
        int max = Math.max(1, Prefs.num(this, Prefs.AI_FIXLOOPS, 3));
        if (r.success) {
            aiPanel.note("✅ Build succeeded after " + aiFixRound + " fix round" + (aiFixRound == 1 ? "" : "s") + ".");
            aiFixRound = 0;
            return;
        }
        if (aiFixRound < max) {
            aiFixRound++;
            aiHandled = true;
            final BuildEngine.Result rr = r;
            final int round = aiFixRound;
            aiPanel.post(() -> aiPanel.startFix(rr.errorText, aiDiags(rr), round));
        } else {
            aiPanel.note("⚠ Still failing after " + max + " AI fix rounds. Review the errors, or tell the AI what to try next.");
            aiFixRound = 0;
        }
    }

    // ------------------------------------------------------------------ saving

    private void saveTab(OpenFile t, boolean toast) {
        if (t.image) return;
        try {
            String text;
        if (t == current) {
            if (editorFile == null || !editorFile.equals(t.file)) { switchTo(t); return; }
            text = editor.getText().toString();
            t.text = text;
        } else {
            text = t.text;
        }
            if (text == null) return;
            if (t == current) t.text = text;
            FileUtil.writeText(t.file, text);
            t.dirty = false;
            t.stamp = stampOf(t.file);
            if (toast) UI.toast(this, Res.s(R.string.saved_arg_1, t.file.getName()));
        } catch (Exception e) {
            UI.toast(this, Res.s(R.string.save_failed_arg_1, e.getMessage()));
        }
        refreshTabs();
        refreshButtons();
    }

    private void saveAll(boolean toast) {
        boolean any = false;
        for (OpenFile t : tabs) if (t.dirty) { saveTab(t, false); any = true; }
        if (toast) UI.toast(this, any ? "All files saved" : "Nothing to save");
    }

    // ------------------------------------------------------------------ build

    void runBuild() { runBuild(false); }

    /** Builds the project as a library instead of an app. */
    private void buildLibrary(String kind) {
        BuildEngine.Options o = new BuildEngine.Options();
        o.variant = project.activeVariant();
        o.library = kind;
        BuildManager.get().start(this, project, o);
    }

    private void runBuild(boolean aab) {
        if (BuildManager.get().isRunning()) { BuildRunner.attach(this, project); return; }
        saveAll(false);
        hideKeyboard();
        project = Project.load(root);
        BuildEngine.Options opt = new BuildEngine.Options();
        opt.variant = project.activeVariant();
        opt.aab = aab;
        if (aab && opt.variant.debuggable) UI.toastLong(this, Res.s(R.string.tip_export_the_bundle_from_a_release_variant_build_variants));
        BuildRunner.start(this, project, opt);
    }

    /** Sign APK / Export AAB: release variant, real key (generated when missing), optional R8 and version bump. */
    void runSignedBuild(final boolean aab, final String keyChoice, final boolean r8, final boolean bump, final boolean backup) {
        if (BuildManager.get().isRunning()) { BuildRunner.attach(this, project); return; }
        saveAll(false);
        hideKeyboard();
        final Project p0 = Project.load(root);
        UI.toast(this, Res.s(R.string.preparing_signing_key));
        new Thread(new Runnable() {
            @Override public void run() {
                String err = null;
                com.ahmaeddev.studio.build.Keystores.Entry key = null;
                try {
                    key = SignDialog.resolveKey(IdeActivity.this, p0, p0.releaseVariant(), keyChoice, backup);
                    if (bump) { Project q = Project.load(root); q.versionCode++; q.save(); }
                } catch (Throwable e) { err = String.valueOf(e.getMessage()); }
                final String ferr = err;
                final String kid = key == null ? "" : key.id;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (ferr != null) { UI.toastLong(IdeActivity.this, Res.s(R.string.could_not_prepare_the_key_arg_1, ferr)); return; }
                        project = Project.load(root);
                        BuildEngine.Options opt = new BuildEngine.Options();
                        opt.variant = project.releaseVariant();
                        opt.aab = aab;
                        opt.signKeyId = kid;
                        opt.forceMinify = r8;
                        BuildRunner.start(IdeActivity.this, project, opt);
                    }
                });
            }
        }, "sign-prepare").start();
    }

    /** Called when a build (possibly finished while the app was in the background) delivers its result. */
    void onBuildFinished(BuildEngine.Result r) {
        buildErrors.clear();
        if (!r.success) {
            for (BuildEngine.Diag d : r.diags) {
                if (!d.error || d.file == null || d.line <= 0) continue;
                Map<Integer, String> m = buildErrors.get(d.file);
                if (m == null) { m = new HashMap<>(); buildErrors.put(d.file, m); }
                if (!m.containsKey(d.line)) m.put(d.line, d.message);
            }
        }
        if (current != null && !current.image) editor.setErrors(errorsFor(current.file));
        project = Project.load(root);
        rebuildTree();
        aiOnBuildFinished(r);
    }

    /** True once when the AI fix loop took over a failed build (the error dialog is then skipped). */
    boolean consumeAiHandled() { boolean h = aiHandled; aiHandled = false; return h; }

    /** Opens a file and puts the caret on a line (used by the error list). */
    // ------------------------------------------------------------------ git: branches and diff

    private void branchesDialog() {
        final File root = project.root;
        String cur;
        List<String> list;
        try {
            cur = com.ahmaeddev.studio.build.GitHelper.currentBranch(root);
            list = com.ahmaeddev.studio.build.GitHelper.branches(root);
        } catch (Exception e) {
            UI.toast(this, String.valueOf(e.getMessage()));
            return;
        }
        com.ahmaeddev.studio.core.MenuSheet m = new com.ahmaeddev.studio.core.MenuSheet(this)
                .header(Res.s(R.string.branches_current_arg_1, cur));
        for (int i = 0; i < list.size(); i++)
            m.add(i, R.drawable.mi_commit, list.get(i), list.get(i).equals(cur) ? Res.s(R.string.current) : "");
        m.divider().add(900, R.drawable.ic_add, Res.s(R.string.new_branch));
        final List<String> names = list;
        m.show(findViewById(android.R.id.content), new com.ahmaeddev.studio.core.MenuSheet.Pick() {
            @Override public void on(int id) {
                if (id == 900) { newBranchDialog(); return; }
                if (id < 0 || id >= names.size()) return;
                final String name = names.get(id);
                if (name.equals(com.ahmaeddev.studio.build.GitHelper.currentBranch(root))) return;
                UI.dialog(IdeActivity.this).setTitle(Res.s(R.string.switch_to_arg_1, name))
                        .setMessage(Res.s(R.string.switch_branch_hint))
                        .setNegativeButton(Res.s(R.string.cancel), null)
                        .setPositiveButton(Res.s(R.string.merge), (d, w) -> gitRun(() -> com.ahmaeddev.studio.build.GitHelper.merge(root, name)))
                        .setNeutralButton(Res.s(R.string.checkout), (d, w) -> gitRun(() -> com.ahmaeddev.studio.build.GitHelper.checkout(root, name)))
                        .show();
            }
        });
    }

    private void newBranchDialog() {
        final android.widget.EditText in = UI.input(this, Res.s(R.string.branch_name), "");
        UI.dialog(this).setTitle(Res.s(R.string.new_branch)).setView(pad(in))
                .setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.create), (d, w) -> {
                    String name = in.getText().toString().trim();
                    if (name.isEmpty()) return;
                    gitRun(() -> com.ahmaeddev.studio.build.GitHelper.createBranch(project.root, name, true));
                }).show();
    }

    private void diffDialog() {
        new Thread(() -> {
            String text;
            try {
                text = com.ahmaeddev.studio.build.GitHelper.diff(project.root);
            } catch (Exception e) {
                text = String.valueOf(e.getMessage());
            }
            final String out = text == null || text.trim().isEmpty() ? Res.s(R.string.no_changes) : text;
            runOnUiThread(() -> {
                android.widget.TextView tv = new android.widget.TextView(IdeActivity.this);
                tv.setText(out);
                tv.setTypeface(Fonts.mono());
                tv.setTextSize(11);
                tv.setTextIsSelectable(true);
                tv.setTextColor(UI.color(IdeActivity.this, R.attr.bText));
                tv.setPaddingRelative(UI.dp(IdeActivity.this, 12), UI.dp(IdeActivity.this, 10),
                        UI.dp(IdeActivity.this, 12), UI.dp(IdeActivity.this, 10));
                android.widget.ScrollView sv = new android.widget.ScrollView(IdeActivity.this);
                sv.addView(tv);
                UI.dialog(IdeActivity.this).setTitle(Res.s(R.string.diff)).setView(sv)
                        .setPositiveButton(Res.s(R.string.copy_all), (d, w) -> UI.copy(IdeActivity.this, Res.s(R.string.diff), out))
                        .setNegativeButton(Res.s(R.string.close), null).show();
            });
        }).start();
    }

    /** Runs a git command off the UI thread and reports the result. */
    private void gitRun(final GitCall call) {
        new Thread(() -> {
            String msg;
            try { msg = call.run(); }
            catch (Exception e) { msg = String.valueOf(e.getMessage()); }
            final String m = msg;
            runOnUiThread(() -> { UI.toastLong(IdeActivity.this, m); refreshTree(); });
        }).start();
    }

    private interface GitCall { String run() throws Exception; }

    // ------------------------------------------------------------------ navigation + code generation

    /** The identifier under the caret, or the selected text. */
    private String symbolUnderCaret() {
        int a = editor.getSelectionStart(), b = editor.getSelectionEnd();
        if (b > a) return editor.getText().subSequence(a, b).toString().trim();
        return com.ahmaeddev.studio.assist.Navigator.wordAt(editor.getText(), a);
    }

    private void goToDefinition() {
        final String word = symbolUnderCaret();
        if (word.isEmpty()) { UI.toast(this, Res.s(R.string.put_the_caret_on_a_name)); return; }
        List<com.ahmaeddev.studio.assist.Navigator.Hit> hits =
                com.ahmaeddev.studio.assist.Navigator.definitions(project.javaDirs,
                        java.util.Collections.singletonList(project.resDir), word);
        if (hits.isEmpty()) { UI.toast(this, Res.s(R.string.no_definition_found_for_arg_1, word)); return; }
        if (hits.size() == 1) {
            com.ahmaeddev.studio.assist.Navigator.Hit h = hits.get(0);
            openFileAt(h.file.getAbsolutePath(), h.line);
            return;
        }
        showHits(Res.s(R.string.go_to_definition), hits);
    }

    private void findUsagesAction() {
        final String word = symbolUnderCaret();
        if (word.isEmpty()) { UI.toast(this, Res.s(R.string.put_the_caret_on_a_name)); return; }
        List<com.ahmaeddev.studio.assist.Navigator.Hit> hits =
                com.ahmaeddev.studio.assist.Navigator.usages(project.javaDirs, word);
        if (hits.isEmpty()) { UI.toast(this, Res.s(R.string.no_usages_found_for_arg_1, word)); return; }
        showHits(Res.s(R.string.usages_of_arg_1, word), hits);
    }

    private void showHits(String title, final List<com.ahmaeddev.studio.assist.Navigator.Hit> hits) {
        com.ahmaeddev.studio.core.MenuSheet m = new com.ahmaeddev.studio.core.MenuSheet(this).header(title);
        int max = Math.min(hits.size(), 40);
        for (int i = 0; i < max; i++) {
            com.ahmaeddev.studio.assist.Navigator.Hit h = hits.get(i);
            String sub = FileUtil.relPath(project.root, h.file) + " : " + h.line;
            m.add(i, R.drawable.mi_goto, h.text.length() > 48 ? h.text.substring(0, 48) + "…" : h.text, sub);
        }
        m.show(findViewById(android.R.id.content), new com.ahmaeddev.studio.core.MenuSheet.Pick() {
            @Override public void on(int id) {
                if (id < 0 || id >= hits.size()) return;
                com.ahmaeddev.studio.assist.Navigator.Hit h = hits.get(id);
                openFileAt(h.file.getAbsolutePath(), h.line);
            }
        });
    }

    /** Code snippets contributed by enabled plugins. */
    private void insertSnippet() {
        final java.util.List<com.ahmaeddev.studio.plugins.Plugins.Snippet> sn =
                com.ahmaeddev.studio.plugins.Plugins.snippets(this);
        if (sn.isEmpty()) { UI.toast(this, Res.s(R.string.no_snippets)); return; }
        com.ahmaeddev.studio.core.MenuSheet m = new com.ahmaeddev.studio.core.MenuSheet(this)
                .header(Res.s(R.string.insert_snippet));
        for (int i = 0; i < sn.size(); i++)
            m.add(i, R.drawable.ic_plugin_tpl, sn.get(i).name, Res.s(R.string.from_plugin_arg_1, sn.get(i).plugin));
        m.show(findViewById(android.R.id.content), id -> {
            if (id < 0 || id >= sn.size()) return;
            editor.insertAtCursor(sn.get(id).code);
        });
    }

    private void generateCode() {
        if (current == null || current.image) return;
        final String text = editor.getText().toString();
        final List<com.ahmaeddev.studio.assist.CodeGen.Field> fs = com.ahmaeddev.studio.assist.CodeGen.fields(text);
        if (fs.isEmpty()) { UI.toast(this, Res.s(R.string.no_fields_to_generate_from)); return; }
        final String cls = com.ahmaeddev.studio.assist.CodeGen.className(text,
                current == null ? "Main" : current.file.getName().replace(".java", ""));
        new com.ahmaeddev.studio.core.MenuSheet(this)
                .header(Res.s(R.string.generate_code))
                .add(0, R.drawable.mi_list, Res.s(R.string.getters), Res.s(R.string.arg_1_members, fs.size()))
                .add(1, R.drawable.mi_edit, Res.s(R.string.setters), Res.s(R.string.arg_1_members, fs.size()))
                .add(2, R.drawable.mi_bolt, Res.s(R.string.constructor), cls)
                .add(3, R.drawable.mi_boxes, Res.s(R.string.all_three))
                .show(findViewById(android.R.id.content), new com.ahmaeddev.studio.core.MenuSheet.Pick() {
                    @Override public void on(int id) {
                        StringBuilder block = new StringBuilder();
                        if (id == 0 || id == 3) block.append(com.ahmaeddev.studio.assist.CodeGen.getters(fs));
                        if (id == 1 || id == 3) block.append(com.ahmaeddev.studio.assist.CodeGen.setters(fs));
                        if (id == 2 || id == 3) block.append(com.ahmaeddev.studio.assist.CodeGen.constructor(fs, cls));
                        String out = com.ahmaeddev.studio.assist.CodeGen.insert(editor.getText().toString(), block.toString());
                        editor.load(out, current == null ? "java" : current.lang);
                        if (current != null) current.dirty = true;
                        UI.toast(IdeActivity.this, Res.s(R.string.generated_arg_1, fs.size()));
                    }
                });
    }

    /** When the activity is started from a stack frame, open that file once the editor exists. */
    private void openFromIntent(final String path, final int line) {
        if (path == null) return;
        findViewById(android.R.id.content).postDelayed(new Runnable() {
            @Override public void run() { openFileAt(path, line); }
        }, 260);
    }

    void openFileAt(String path, int line) {
        File f = new File(path);
        if (!f.isFile()) return;
        openFile(f);
        final int ln = line;
        if (ln > 0) editor.postDelayed(() -> editor.gotoLine(ln), 150);
        if (explorerOpen) closeExplorer();
    }

    /** "Fix" button of a missing-import error: pick the class and add the import line. */
    void fixMissingImport(final String path, final String simple) {
        final List<String> cands = new ArrayList<>();
        if (simple.equals("R")) cands.add(project.packageName + ".R");
        List<File> dirs = new ArrayList<>(project.javaDirs);
        cands.addAll(ImportIndex.candidates(Toolchain.androidJar(this), simple, dirs));
        if (cands.isEmpty()) { UI.toast(this, Res.s(R.string.no_class_named_arg_1_found_add_the_library_in_libraries_or_c, simple)); return; }
        if (cands.size() == 1) { applyImport(path, cands.get(0)); return; }
        UI.dialog(this).setTitle(Res.s(R.string.import_arg_1, simple)).setItems(cands.toArray(new String[0]), (d, w) -> applyImport(path, cands.get(w))).show();
    }

    private void applyImport(String path, String fqcn) {
        File f = new File(path);
        try {
            OpenFile open = null;
            for (OpenFile t : tabs) if (t.file.equals(f)) open = t;
            if (open != null && open == current && !open.image) {
                String old = editor.getText().toString();
                String neu = ImportIndex.addImport(old, fqcn);
                if (!neu.equals(old)) editor.replaceAll(neu);
            } else if (open != null && open.text != null) {
                open.text = ImportIndex.addImport(open.text, fqcn);
                open.dirty = true;
                saveTab(open, false);
            } else {
                FileUtil.writeText(f, ImportIndex.addImport(FileUtil.readText(f), fqcn));
            }
            UI.toast(this, Res.s(R.string.added_import_arg_1, fqcn));
        } catch (Exception e) {
            UI.toast(this, Res.s(R.string.could_not_add_import_arg_1, e.getMessage()));
        }
    }

    // ------------------------------------------------------------------ project actions

    private void openLibraries() {
        saveAll(false);
        Intent i = new Intent(this, LibrariesActivity.class);
        i.putExtra("root", root.getAbsolutePath());
        startActivity(i);
    }

    private Spinner sdkSpinner(int value) {
        String[] names = new String[14];
        for (int i = 0; i < names.length; i++) names[i] = String.valueOf(21 + i);
        Spinner s = new Spinner(this);
        s.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
        s.setSelection(Math.max(0, Math.min(13, value - 21)));
        return s;
    }

    private void projectSettings() {
        LinearLayout form = UI.vbox(this);
        form.setPaddingRelative(UI.dp(this, 20), UI.dp(this, 4), UI.dp(this, 20), 0);
        final EditText appName = UI.input(this, Res.s(R.string.app_name_2), project.appName);
        final EditText vName = UI.input(this, Res.s(R.string.version_name), project.versionName);
        final EditText vCode = UI.numberInput(this, Res.s(R.string.version_code), project.versionCode);
        final Spinner min = sdkSpinner(project.minSdk);
        final Spinner tgt = sdkSpinner(project.targetSdk);
        form.addView(UI.label(this, Res.s(R.string.package_arg_1_edit_androidmanifest_xml_to_change, project.packageName), 11, true));
        form.addView(UI.label(this, Res.s(R.string.app_name), 12, true));
        form.addView(appName);
        LinearLayout r1 = UI.hbox(this);
        LinearLayout c1 = UI.vbox(this); c1.addView(UI.label(this, Res.s(R.string.version_name), 12, true)); c1.addView(vName);
        LinearLayout c2 = UI.vbox(this); c2.addView(UI.label(this, Res.s(R.string.version_code), 12, true)); c2.addView(vCode);
        r1.addView(c1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r1.addView(c2, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        form.addView(r1);
        LinearLayout r2 = UI.hbox(this);
        LinearLayout c3 = UI.vbox(this); c3.addView(UI.label(this, Res.s(R.string.min_sdk), 12, true)); c3.addView(min);
        LinearLayout c4 = UI.vbox(this); c4.addView(UI.label(this, Res.s(R.string.target_sdk), 12, true)); c4.addView(tgt);
        r2.addView(c3, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r2.addView(c4, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r2.setPaddingRelative(0, UI.dp(this, 10), 0, 0);
        form.addView(r2);
        UI.dialog(this).setTitle(Res.s(R.string.project_settings)).setView(form).setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.save), (d, w) -> {
                    saveAll(false);
                    String an = appName.getText().toString().trim();
                    if (!an.isEmpty() && !an.equals(project.appName)) updateAppName(an);
                    project.appName = an.isEmpty() ? project.appName : an;
                    project.versionName = vName.getText().toString().trim().isEmpty() ? "1.0" : vName.getText().toString().trim();
                    try { project.versionCode = Integer.parseInt(vCode.getText().toString().trim()); } catch (Exception ignored) { }
                    project.minSdk = 21 + min.getSelectedItemPosition();
                    project.targetSdk = Math.max(project.minSdk, 21 + tgt.getSelectedItemPosition());
                    try { project.save(); UI.toast(this, Res.s(R.string.project_settings_saved)); } catch (Exception e) { UI.toast(this, e.getMessage()); }
                }).show();
    }

    private void updateAppName(String an) {
        File sx = new File(project.resDir, "values/strings.xml");
        try {
            if (sx.isFile()) {
                String t = FileUtil.readText(sx);
                String esc = an.replace("&", "&amp;").replace("<", "&lt;").replace("'", "\\'");
                String n = t.replaceFirst("(<string\\s+name=\"app_name\"[^>]*>)[^<]*(</string>)", "$1" + java.util.regex.Matcher.quoteReplacement(esc) + "$2");
                if (!n.equals(t)) {
                    FileUtil.writeText(sx, n);
                    for (OpenFile o : tabs) if (o.file.equals(sx)) { o.text = n; if (o == current) editor.load(n, o.lang); }
                }
            }
        } catch (Exception ignored) { }
    }

    private void changeIcon() {
        final Bitmap[] bm = {IconUtil.loadDefault(this)};
        LinearLayout box = UI.vbox(this);
        box.setPaddingRelative(UI.dp(this, 20), UI.dp(this, 8), UI.dp(this, 20), 0);
        final ImageView prev = new ImageView(this);
        box.addView(prev, new LinearLayout.LayoutParams(UI.dp(this, 96), UI.dp(this, 96)));
        final TextView lbl = UI.label(this, "", 12, true);
        box.addView(lbl);
        final SeekBar sb = new SeekBar(this);
        sb.setMax(50);
        sb.setProgress(project.iconRadius);
        box.addView(sb);
        final Runnable upd = () -> {
            lbl.setText(Res.s(R.string.corner_radius_arg_1, sb.getProgress()));
            prev.setImageBitmap(IconUtil.rounded(bm[0], 192, sb.getProgress()));
        };
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) { upd.run(); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        upd.run();
        TextView gal = UI.button(this, Res.s(R.string.pick_from_gallery), true);
        TextView pick = UI.button(this, Res.s(R.string.choose_from_files), false);
        TextView def = UI.button(this, Res.s(R.string.use_app_icon), false);
        box.addView(gal);
        box.addView(pick);
        box.addView(def);
        gal.setOnClickListener(v -> {
            pendingIcon = bmp -> { bm[0] = bmp; upd.run(); };
            GalleryPicker.pick(this, REQ_GALLERY);
        });
        pick.setOnClickListener(v -> FilePicker.pickFile(this, "Choose icon image", android.os.Environment.getExternalStorageDirectory(),
                new String[]{"png", "jpg", "jpeg", "webp"}, f -> {
                    Bitmap b2 = IconUtil.loadFile(f);
                    if (b2 != null) { bm[0] = b2; upd.run(); }
                }));
        def.setOnClickListener(v -> { bm[0] = IconUtil.loadDefault(this); upd.run(); });
        UI.dialog(this).setTitle(Res.s(R.string.app_icon)).setView(box).setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.apply), (d, w) -> {
                    try {
                        IconUtil.writeProjectIcon(bm[0], project.resDir, project.workDir(), sb.getProgress());
                        project.iconRadius = sb.getProgress();
                        project.save();
                        rebuildTree();
                        UI.toast(this, Res.s(R.string.icon_updated));
                    } catch (Exception e) { UI.toast(this, Res.s(R.string.failed_arg_1, e.getMessage())); }
                }).show();
    }

    // ------------------------------------------------------------------ preview / logcat / library fix

    private String previewKind(OpenFile t) {
        if (t == null || t.image) return "";
        String n = t.file.getName().toLowerCase();
        if (n.endsWith(".md") || n.endsWith(".markdown")) return "md";
        if (n.endsWith(".html") || n.endsWith(".htm")) return "html";
        File par = t.file.getParentFile();
        if (n.endsWith(".xml") && par != null && (par.getName().equals("layout") || par.getName().startsWith("layout-"))) return "layout";
        return "";
    }

    private void previewCurrent() {
        if (current == null) return;
        String kind = previewKind(current);
        if (kind.isEmpty()) return;
        saveAll(false);
        if (kind.equals("layout")) {
            Intent i = new Intent(this, PreviewActivity.class);
            i.putExtra("root", root.getAbsolutePath());
            String n = current.file.getName();
            i.putExtra("layout", n.substring(0, n.length() - 4));
            startActivityForResult(i, REQ_PREVIEW);
        } else {
            Intent i = new Intent(this, DocPreviewActivity.class);
            i.putExtra("path", current.file.getAbsolutePath());
            startActivity(i);
        }
    }

    private void openLogcat() {
        Intent i = new Intent(this, LogcatActivity.class);
        i.putExtra("package", project.activeVariant().applicationId);
        startActivity(i);
    }

    /** "Fix" button of an unresolved-import error: add the library that provides the package. */
    void addLibraryFix(Catalog.Lib lib) {
        for (String c : lib.coords) {
            String[] cp = c.split(":");
            boolean has = false;
            for (String d : project.dependencies) { String[] dp = d.split(":"); if (dp.length >= 2 && dp[0].equals(cp[0]) && dp[1].equals(cp[1])) has = true; }
            if (!has) project.dependencies.add(c);
        }
        try { project.save(); } catch (Exception e) { UI.toast(this, e.getMessage()); }
        UI.toast(this, Res.s(R.string.added_arg_1_run_again_after_the_download, lib.name));
        DownloadDialog.run(this, project.dependencies, null);
    }

    // ------------------------------------------------------------------ refactoring

    private List<File> allJavaFiles() {
        List<File> dirs = new ArrayList<>(project.javaDirs);
        for (ModuleCfg m : project.orderedModules()) dirs.addAll(m.javaDirs);
        Variant v = project.activeVariant();
        for (File d : new File[]{v.flavorDir, v.typeDir}) if (d != null) dirs.add(new File(d, "java"));
        List<File> out = new ArrayList<>();
        for (File d : dirs) out.addAll(FileUtil.listFiles(d, ".java"));
        return out;
    }

    private List<File> resDirsAll() {
        List<File> out = new ArrayList<>();
        if (project.resDir != null) out.add(project.resDir);
        for (ModuleCfg m : project.orderedModules()) if (m.resDir != null) out.add(m.resDir);
        Variant v = project.activeVariant();
        for (File d : new File[]{v.flavorDir, v.typeDir}) if (d != null) out.add(new File(d, "res"));
        return out;
    }

    private List<File> allXmlFiles() {
        List<File> out = new ArrayList<>();
        for (File r : resDirsAll()) out.addAll(FileUtil.listFiles(r, ".xml"));
        if (project.manifestFile != null && project.manifestFile.isFile()) out.add(project.manifestFile);
        for (ModuleCfg m : project.orderedModules()) if (m.manifestFile != null && m.manifestFile.isFile()) out.add(m.manifestFile);
        return out;
    }

    private void organizeImportsAction() {
        if (current == null || current.image || !current.lang.equals("java")) { UI.toast(this, Res.s(R.string.open_a_java_file_first)); return; }
        String old = editor.getText().toString();
        String neu = Refactor.organizeImports(old);
        if (neu.equals(old)) UI.toast(this, Res.s(R.string.imports_are_already_tidy));
        else { editor.replaceAll(neu); UI.toast(this, Res.s(R.string.imports_organized)); }
    }

    private void extractMethodAction() {
        if (current == null || current.image || !current.lang.equals("java")) { UI.toast(this, Res.s(R.string.open_a_java_file_and_select_the_statements_to_extract)); return; }
        final int a = Math.min(editor.getSelectionStart(), editor.getSelectionEnd()), b = Math.max(editor.getSelectionStart(), editor.getSelectionEnd());
        if (a == b) { UI.toast(this, Res.s(R.string.select_the_statements_you_want_to_move_into_a_new_method_fir)); return; }
        new FormDialog(this, "Extract method").text("name", "Method name", "extracted")
                .note("The selected statements move into a new private method. Variables they use become parameters.")
                .show("Extract", values -> {
                    Refactor.Result r = Refactor.extractMethod(editor.getText().toString(), a, b, String.valueOf(values.get("name")));
                    if (r.error != null) return r.error;
                    editor.replaceAll(r.text);
                    editor.setSelection(Math.min(r.callOffset, editor.length()));
                    return null;
                });
    }

    private void renameSymbol() {
        if (current == null || current.image) return;
        final String text = editor.getText().toString();
        final int caret = editor.getSelectionStart();
        final String res = Refactor.resourceAt(text, caret);
        final String id = Refactor.identifierAt(text, caret);
        if (id == null && res == null) { UI.toast(this, Res.s(R.string.put_the_caret_on_a_name_first)); return; }
        final boolean isRes = res != null;
        final String type = isRes ? res.split(":")[0] : "";
        final String oldName = isRes ? res.split(":")[1] : id;
        final boolean isClass = !isRes && current.lang.equals("java") && SourceIndex.parse(text).types.contains(oldName);
        FormDialog f = new FormDialog(this, "Rename " + (isRes ? "R." + type + "." : "") + oldName).text("name", "New name", oldName);
        if (!isRes && !isClass) f.choice("scope", "Where", new String[]{Res.s(R.string.this_file_only), Res.s(R.string.whole_project)}, 0);
        f.note(isRes ? "Renames the resource in Java, layouts and values (and its file for layouts / drawables)."
                : isClass ? "Renames the class, its file, layout tags and the manifest."
                : "You can review every match on the next screen.");
        f.show("Next", values -> {
            String nn = String.valueOf(values.get("name"));
            if (nn.equals(oldName)) return "Choose a different name";
            if (isRes ? !nn.matches("[A-Za-z_][A-Za-z0-9_]*") : !Refactor.validIdentifier(nn)) return "'" + nn + "' is not a valid name";
            boolean whole = isRes || isClass || ((Integer) values.get("scope")) == 1;
            planRename(oldName, nn, isRes, type, isClass, whole);
            return null;
        });
    }

    private void planRename(final String oldName, final String newName, boolean isRes, String type, boolean isClass, boolean whole) {
        saveAll(false);
        List<Refactor.Occ> occs;
        final List<File[]> fileRenames = new ArrayList<>();
        if (isRes) {
            occs = Refactor.resourceOccurrences(allJavaFiles(), allXmlFiles(), type, oldName);
            fileRenames.addAll(Refactor.resourceFileRenames(resDirsAll(), type, oldName, newName));
        } else if (isClass) {
            occs = new ArrayList<>(Refactor.javaOccurrences(allJavaFiles(), oldName));
            occs.addAll(Refactor.xmlClassOccurrences(allXmlFiles(), oldName));
            if (current.file.getName().equals(oldName + ".java")) fileRenames.add(new File[]{current.file, new File(current.file.getParentFile(), newName + ".java")});
        } else {
            occs = Refactor.javaOccurrences(whole ? allJavaFiles() : java.util.Collections.singletonList(current.file), oldName);
        }
        if (occs.isEmpty() && fileRenames.isEmpty()) { UI.toast(this, Res.s(R.string.no_matches_found)); return; }
        final List<Refactor.Occ> list = occs;
        LinearLayout box = UI.vbox(this);
        box.setPaddingRelative(UI.dp(this, 16), UI.dp(this, 4), UI.dp(this, 16), UI.dp(this, 4));
        box.addView(UI.label(this, Res.s(R.string.arg_1_match_arg_2_untick_any_you_want_to_keep_arg_3, list.size(), (list.size() == 1 ? "" : "es"), (fileRenames.isEmpty() ? "" : "\nFile: " + fileRenames.get(0)[0].getName() + " -> " + fileRenames.get(0)[1].getName())), 12, true));
        int shown = 0;
        for (final Refactor.Occ o : list) {
            if (shown++ >= 200) break;
            android.widget.CheckBox cb = new android.widget.CheckBox(this);
            cb.setChecked(true);
            cb.setText(FileUtil.relPath(root, o.file) + ":" + o.line + "\n" + UI.ellipsize(o.lineText, 70));
            cb.setTextSize(12);
            cb.setTextColor(UI.color(this, R.attr.bText));
            cb.setOnCheckedChangeListener((v, c) -> o.enabled = c);
            box.addView(cb);
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        UI.dialog(this).setTitle(Res.s(R.string.rename_to_arg_1, newName)).setView(sv).setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.rename), (d, w) -> applyRename(list, newName, fileRenames)).show();
    }

    private void applyRename(List<Refactor.Occ> occs, String newName, List<File[]> fileRenames) {
        try {
            java.util.Set<File> changed = Refactor.apply(occs, newName);
            for (File[] fr : fileRenames) {
                FileUtil.move(fr[0], fr[1]);
                retarget(fr[0], fr[1]);
            }
            for (OpenFile t : tabs) {
                if (t.image) continue;
                if (changed.contains(t.file) && !t.dirty) {   // reload from disk only when there is nothing unsaved
                    t.text = FileUtil.readText(t.file);
                    t.dirty = false;
                    t.undo = new CodeEditText.UndoStack();
                }
            }
            if (current != null && !current.image) switchTo(current);
            rebuildTree();
            UI.toast(this, Res.s(R.string.renamed_to_arg_1, newName));
        } catch (Exception e) {
            UI.toast(this, Res.s(R.string.rename_failed_arg_1, e.getMessage()));
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_PREVIEW && res == RESULT_OK && data != null) {
            String layout = data.getStringExtra("layout");
            int line = data.getIntExtra("line", -1);
            if (layout != null) {
                for (File r : resDirsAll()) {
                    File[] dirs = r.listFiles();
                    if (dirs == null) continue;
                    for (File d : dirs) {
                        File f = new File(d, layout + ".xml");
                        if (d.getName().startsWith("layout") && f.isFile()) { openFileAt(f.getAbsolutePath(), line); return; }
                    }
                }
            }
        }
        onActivityResultIcon(req, res, data);
    }

    private void onActivityResultIcon(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_GALLERY && res == RESULT_OK && data != null && data.getData() != null && pendingIcon != null) {
            Bitmap b = GalleryPicker.decode(this, data.getData(), 1024);
            if (b == null) UI.toast(this, Res.s(R.string.cannot_read_that_image));
            else pendingIcon.onIcon(b);
        }
    }

    private void cleanProject() {
        UI.dialog(this).setTitle(Res.s(R.string.clean_project)).setMessage(Res.s(R.string.deletes_intermediate_build_files_and_the_built_apk))
                .setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.clean), (d, w) -> {
                    FileUtil.deleteRecursive(project.workDir());
                    project.apkFile().delete();
                    FileUtil.deleteRecursive(new File(project.root, "outputs"));
                    buildErrors.clear();
                    if (current != null && !current.image) editor.setErrors(null);
                    rebuildTree();
                    UI.toast(this, Res.s(R.string.project_cleaned));
                }).show();
    }

    private void showBuildLog() {
        File log = project.buildLog();
        if (!log.isFile()) { UI.toast(this, Res.s(R.string.no_build_log_yet)); return; }
        try {
            final String t = FileUtil.readText(log);
            TextView tv = new TextView(this);
            tv.setText(t.length() > 60000 ? t.substring(t.length() - 60000) : t);
            tv.setTypeface(Typeface.MONOSPACE);
            tv.setTextSize(10);
            tv.setTextIsSelectable(true);
            tv.setTextColor(UI.color(this, R.attr.bText));
            tv.setPaddingRelative(UI.dp(this, 16), UI.dp(this, 8), UI.dp(this, 16), UI.dp(this, 8));
            android.widget.ScrollView sv = new android.widget.ScrollView(this);
            sv.addView(tv);
            UI.dialog(this).setTitle(Res.s(R.string.last_build_log)).setView(sv)
                    .setPositiveButton(Res.s(R.string.close), null)
                    .setNeutralButton(Res.s(R.string.copy), (d, w) -> { UI.copy(this, Res.s(R.string.build_log), t); UI.toast(this, Res.s(R.string.copied)); }).show();
        } catch (Exception e) { UI.toast(this, e.getMessage()); }
    }

    private void installBuilt() {
        File apk = project.apkFile();
        if (!apk.isFile()) { UI.toast(this, Res.s(R.string.build_the_project_first)); return; }
        Installer.install(this, apk);
    }

    // ------------------------------------------------------------------ git

    private void gitTask(final String title, final GitJob job) {
        if (!GitHelper.isRepo(root) && !title.equals("Git init")) {
            UI.message(this, Res.s(R.string.not_a_git_repository), Res.s(R.string.this_project_has_no_git_folder_clone_a_repository_from_the_h));
            return;
        }
        saveAll(false);
        LinearLayout l = UI.hbox(this);
        l.setPaddingRelative(UI.dp(this, 24), UI.dp(this, 20), UI.dp(this, 24), UI.dp(this, 20));
        l.addView(new ProgressBar(this), new LinearLayout.LayoutParams(UI.dp(this, 36), UI.dp(this, 36)));
        TextView t = UI.label(this, title + "…", 15, false);
        t.setPaddingRelative(UI.dp(this, 16), 0, 0, 0);
        l.addView(t);
        final AlertDialog wait = UI.dialog(this).setView(l).setCancelable(false).create();
        wait.show();
        new Thread(() -> {
            String res;
            try { res = job.run(); } catch (Throwable e) { res = "Failed: " + e.getMessage(); }
            final String out = res;
            runOnUiThread(() -> { wait.dismiss(); rebuildTree(); UI.message(this, title, out); });
        }).start();
    }

    private interface GitJob { String run() throws Exception; }

    private void gitStatus() { gitTask("Git status", () -> GitHelper.status(root)); }

    private void gitCommit() {
        if (!GitHelper.isRepo(root)) { gitTask("Git commit", () -> ""); return; }
        final EditText e = UI.input(this, Res.s(R.string.commit_message), "Update from AhmaedDev Studio");
        UI.dialog(this).setTitle(Res.s(R.string.commit_all_changes)).setView(pad(e)).setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.commit), (d, w) -> gitTask("Git commit", () -> GitHelper.commit(root,
                        e.getText().toString().trim().isEmpty() ? "Update" : e.getText().toString().trim(),
                        Prefs.str(this, Prefs.GIT_NAME, ""), Prefs.str(this, Prefs.GIT_EMAIL, "")))).show();
    }

    private void gitPull() {
        gitTask("Git pull", () -> GitHelper.pull(root, Prefs.str(this, Prefs.GIT_USER, ""), Prefs.str(this, Prefs.GIT_TOKEN, "")));
    }

    private void gitPush() {
        gitTask("Git push", () -> GitHelper.push(root, Prefs.str(this, Prefs.GIT_USER, ""), Prefs.str(this, Prefs.GIT_TOKEN, "")));
    }
}
