package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Full-screen code editor: tabs, file tree, find and replace, undo/redo, auto indent and a status bar. */
public class EditorActivity extends AppCompatActivity {

    /** English, left to right, on every device: the interface never mirrors. */
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(com.ahmaeddev.studio.core.Locales.wrap(base));
    }

    private static final int M_SAVE = 1, M_FIND = 2, M_GOTO = 3, M_NEW = 4, M_SETTINGS = 5, M_SAVE_ONE = 6, M_AAR = 7, M_JAR = 8, M_ISSUES = 9, M_PROJ_FIND = 10, M_LIBS = 11, M_SIGN = 12, M_LOGS = 13, M_AI = 14;

    /** One undoable change: text[start, start+added) was text "removed" before. */
    private static final class Edit {
        int start;
        String removed, added;
        long time;

        Edit(int start, String removed, String added) {
            this.start = start;
            this.removed = removed;
            this.added = added;
            this.time = SystemClock.uptimeMillis();
        }
    }

    private static final class Doc {
        final String path;
        String saved;
        String text;
        int selStart, selEnd;
        boolean dirty;
        /** A file with no text to edit: it is shown as a hex preview and never written back. */
        boolean binary;
        final ArrayDeque<Edit> undo = new ArrayDeque<>();
        final ArrayDeque<Edit> redo = new ArrayDeque<>();

        Doc(String path, String text) {
            this.path = path;
            this.saved = text;
            this.text = text;
        }
    }

    private static final class Node {
        String name;
        String path;
        boolean dir;
        final TreeMap<String, Node> kids = new TreeMap<>();
    }

    private Project project;
    private EditorTheme theme;
    private final LinkedHashMap<String, Doc> docs = new LinkedHashMap<>();
    private Doc cur;
    private final Set<String> expanded = new HashSet<>();

    private CodeEditText code;
    private GutterView gutter;
    private android.widget.ScrollView scroll;
    private LinearLayout tabs, tree, findBar, replaceRow;
    private TextView binBar;
    private android.text.method.KeyListener codeKeys;
    private EditText2 findInput, replaceInput;
    private TextView findCount, findCase;
    private View filePanel, scrim;
    private TextView stPos, stLang, stInfo, stSaved, stIssues;
    private List<Diagnostics.Issue> issues = new ArrayList<>();
    private final Runnable diagRun = this::runDiagnostics;

    /** Marks an error location; kept apart from the find highlights. */
    private static final class ErrSpan extends BackgroundColorSpan {
        ErrSpan(int c) {
            super(c);
        }
    }
    private View stDot, btnUndoKey, btnRedoKey;

    private boolean applying;
    private boolean caseSensitive;
    private final List<int[]> matches = new ArrayList<>();
    private int matchIdx = -1;
    private int cursorFix = -1;
    private String pendRemoved = "";
    private int pendStart;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable hlRun = this::highlightNow;
    private final Runnable saveRun = this::saveCurrentQuiet;

    /** Alias kept short for the field declarations above. */
    private static class EditText2 {
        final android.widget.EditText v;

        EditText2(android.widget.EditText v) {
            this.v = v;
        }

        String s() {
            return v.getText().toString();
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        project = ProjectRepo.get().find(getIntent().getStringExtra("project"));
        if (project == null) {
            finish();
            return;
        }
        setContentView(R.layout.activity_editor);
        if (Prefs.keepAwake()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        ProjectRepo.get().touch(project.id);
        ProjectFiles.ensureSeed(this, project);
        theme = EditorTheme.current(this);

        code = findViewById(R.id.code);
        gutter = findViewById(R.id.gutter);
        scroll = findViewById(R.id.edScroll);
        tabs = findViewById(R.id.edTabs);
        tree = findViewById(R.id.treeList);
        findBar = findViewById(R.id.findBar);
        replaceRow = findViewById(R.id.replaceRow);
        findInput = new EditText2((android.widget.EditText) findViewById(R.id.findInput));
        replaceInput = new EditText2((android.widget.EditText) findViewById(R.id.replaceInput));
        findCount = findViewById(R.id.findCount);
        findCase = findViewById(R.id.findCase);
        filePanel = findViewById(R.id.filePanel);
        binBar = findViewById(R.id.binBar);
        codeKeys = code.getKeyListener();
        scrim = findViewById(R.id.scrim);
        stPos = findViewById(R.id.stPos);
        stLang = findViewById(R.id.stLang);
        stInfo = findViewById(R.id.stInfo);
        stSaved = findViewById(R.id.stSaved);
        stIssues = findViewById(R.id.stIssues);
        stIssues.setOnClickListener(v -> showIssues());
        stDot = findViewById(R.id.stDot);

        insetPanel();
        ((TextView) findViewById(R.id.edTitle)).setText(project.name);
        ((TextView) findViewById(R.id.edTitle)).setTypeface(Ui.font(this, 600));
        ((TextView) findViewById(R.id.edSub)).setText(project.pkg);
        ((TextView) findViewById(R.id.panelTitle)).setText(project.name);

        setupEditor();
        setupToolbar();
        setupFind();
        setupKeys();
        setupPanel();

        findViewById(R.id.keysScroll).setVisibility(Prefs.showKeys() ? View.VISIBLE : View.GONE);
        findViewById(R.id.statusBar).setVisibility(Prefs.showStatus() ? View.VISIBLE : View.GONE);

        List<String> files = ProjectFiles.list(this, project);
        String first = null;
        for (String f : files) if (ProjectFiles.baseName(f).startsWith("MainActivity")) first = f;
        if (first == null && !files.isEmpty()) first = files.get(0);
        for (String f : files) {
            String[] parts = f.split("/");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length - 1; i++) {
                sb.append(i > 0 ? "/" : "").append(parts[i]);
                expanded.add(sb.toString());
            }
        }
        String want = getIntent().getStringExtra("file");
        if (want != null && files.contains(want)) first = want;
        if (first != null) openFile(first); else updateStatus();
        final int goLine = getIntent().getIntExtra("line", 0);
        if (goLine > 0 && cur != null) {
            final int off = Diagnostics.offsetOfLine(code.getText().toString(), goLine - 1);
            code.requestFocus();
            code.setSelection(off);
            scrollToOffset(off);
        }
    }

    // ---- setup ---------------------------------------------------------------------------

    private void setupEditor() {
        int pad = Ui.dp(this, 12);
        scroll.setBackgroundColor(theme.bg);
        gutter.setBackgroundColor(theme.bg);
        code.setBackgroundColor(Color.TRANSPARENT);
        code.setTextColor(theme.fg);
        code.setHighlightColor(theme.selection);
        code.setTextSize(Prefs.editorFont());
        code.setLineSpacing(0f, Prefs.lineHeightMult());
        code.setHorizontallyScrolling(true);
        code.setPadding(Ui.dp(this, 4), pad, Ui.dp(this, 48), pad);
        code.setup(theme.line, theme.bracket, Prefs.highlightLine(), Prefs.matchBrackets(), gutter);
        gutter.bind(code, theme.gutter, theme.fg, Prefs.lineNumbers());
        if (!Prefs.lineNumbers()) gutter.getLayoutParams().width = Ui.dp(this, 8);
        code.setSelectionListener(this::updateStatus);
        code.setFilters(new InputFilter[]{this::filter});
        code.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                if (applying) return;
                pendStart = start;
                pendRemoved = s.subSequence(start, start + count).toString();
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (applying || cur == null || cur.binary) return;
                String added = s.subSequence(start, start + count).toString();
                recordEdit(pendStart, pendRemoved, added);
            }

            @Override
            public void afterTextChanged(Editable e) {
                if (applying || cur == null || cur.binary) return;
                if (cursorFix >= 0) {
                    int p = Math.min(cursorFix, e.length());
                    cursorFix = -1;
                    code.setSelection(p);
                }
                cur.dirty = !e.toString().equals(cur.saved);
                h.removeCallbacks(hlRun);
                h.postDelayed(hlRun, 120);
                h.removeCallbacks(diagRun);
                h.postDelayed(diagRun, 700);
                if (Prefs.autoSave()) {
                    h.removeCallbacks(saveRun);
                    h.postDelayed(saveRun, 1500);
                }
                if (findBar.getVisibility() == View.VISIBLE) refreshMatches(false);
                renderTabs();
                updateStatus();
            }
        });
    }

    /**
     * The file drawer used to run off the top of the screen and sit flush against a square
     * corner. It now keeps 12dp of its own, adds the system bars' insets to that, and is drawn
     * as a rounded card inside the scrim.
     */
    private void insetPanel() {
        final int pad = Ui.dp(this, 12);
        filePanel.setBackground(Ui.round(Ui.themeColor(this, R.color.surface), 18, this));
        filePanel.setClipToOutline(true);
        filePanel.setPadding(pad, pad, pad, pad);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(filePanel,
                new androidx.core.view.OnApplyWindowInsetsListener() {
                    @Override
                    public androidx.core.view.WindowInsetsCompat onApplyWindowInsets(android.view.View v,
                            androidx.core.view.WindowInsetsCompat w) {
                        androidx.core.graphics.Insets s =
                                w.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());
                        v.setPadding(pad, pad + s.top, pad, pad + s.bottom);
                        return w;
                    }
                });
    }

    private void setupToolbar() {
        findViewById(R.id.btnBack).setOnClickListener(v -> onBackPressed());
        findViewById(R.id.btnFiles).setOnClickListener(v -> togglePanel(true));
        findViewById(R.id.btnFind).setOnClickListener(v -> showFind(true));
        findViewById(R.id.btnRun).setOnClickListener(v -> run("apk"));
        findViewById(R.id.btnMore).setOnClickListener(v -> Sheets.popup(this, v, Arrays.asList(
                new Sheets.Item(M_SAVE_ONE, R.drawable.ic_save, "Save current file"),
                new Sheets.Item(M_SAVE, R.drawable.ic_save, "Save all"),
                new Sheets.Item(M_ISSUES, R.drawable.ic_warn, "Problems"),
                new Sheets.Item(M_FIND, R.drawable.ic_swap, "Find and replace"),
                new Sheets.Item(M_GOTO, R.drawable.ic_line, "Go to line"),
                new Sheets.Item(M_PROJ_FIND, R.drawable.ic_search, "Find in project"),
                new Sheets.Item(M_LIBS, R.drawable.ic_book, "Libraries"),
                new Sheets.Item(M_SIGN, R.drawable.ic_set, "Signing and build type"),
                new Sheets.Item(M_LOGS, R.drawable.ic_history, "Logs"),
                new Sheets.Item(M_AI, R.drawable.ic_bolt, "AI assistant"),
                new Sheets.Item(M_NEW, R.drawable.ic_note_add, "New file or folder"),
                new Sheets.Item(M_AAR, R.drawable.ic_box, "Build library (AAR)"),
                new Sheets.Item(M_JAR, R.drawable.ic_layers, "Build library (JAR)"),
                new Sheets.Item(M_SETTINGS, R.drawable.ic_set, "Settings")), id -> {
            if (id == M_SAVE_ONE) {
                if (cur != null) {
                    saveDoc(cur);
                    renderTabs();
                    updateStatus();
                    Ui.snack(this, "Saved " + ProjectFiles.baseName(cur.path));
                }
            } else if (id == M_ISSUES) {
                showIssues();
            } else if (id == M_PROJ_FIND) {
                findInProject();
            } else if (id == M_LIBS || id == M_SIGN) {
                saveAll(false);
                Intent si = new Intent(this, id == M_LIBS ? LibraryManagerActivity.class : SigningActivity.class);
                si.putExtra("project", project.id);
                startActivity(si);
            } else if (id == M_AI) {
                Intent ai = new Intent(this, com.ahmaeddev.studio.ai.AiChatActivity.class);
                ai.putExtra(com.ahmaeddev.studio.ai.AiChatActivity.EXTRA_PROJECT, project == null ? "" : project.id);
                ai.putExtra(com.ahmaeddev.studio.ai.AiChatActivity.EXTRA_FILE, cur == null ? "" : cur.path);
                startActivity(ai);
            } else if (id == M_LOGS) {
                startActivity(new Intent(this, LogsActivity.class));
            } else if (id == M_AAR || id == M_JAR) {
                run(id == M_AAR ? "aar" : "jar");
            } else if (id == M_SAVE) {
                saveAll(true);
            } else if (id == M_FIND) {
                showFind(true);
            } else if (id == M_GOTO) {
                gotoLine();
            } else if (id == M_NEW) {
                createMenu("");
            } else if (id == M_SETTINGS) {
                startActivity(new Intent(this, SettingsActivity.class));
            }
        }));
    }

    private void setupFind() {
        findInput.v.addTextChangedListener(new SimpleWatcher(() -> refreshMatches(true)));
        findViewById(R.id.findNext).setOnClickListener(v -> step(1));
        findViewById(R.id.findPrev).setOnClickListener(v -> step(-1));
        findViewById(R.id.findClose).setOnClickListener(v -> showFind(false));
        findCase.setOnClickListener(v -> {
            caseSensitive = !caseSensitive;
            findCase.setSelected(caseSensitive);
            findCase.setTextColor(caseSensitive ? Color.WHITE : Ui.themeColor(this, R.color.text2));
            refreshMatches(true);
        });
        findViewById(R.id.findReplaceToggle).setOnClickListener(v ->
                replaceRow.setVisibility(replaceRow.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        findViewById(R.id.btnReplace).setOnClickListener(v -> replaceCurrent());
        findViewById(R.id.btnReplaceAll).setOnClickListener(v -> replaceAll());
        findBar.setVisibility(View.GONE);
    }

    private void setupKeys() {
        LinearLayout keys = findViewById(R.id.edKeys);
        keys.addView(keyIcon(R.drawable.ic_undo, v -> undo()));
        btnUndoKey = keys.getChildAt(0);
        keys.addView(keyIcon(R.drawable.ic_redo, v -> redo()));
        btnRedoKey = keys.getChildAt(1);
        keys.addView(keyText("Tab", v -> insert(spaces(Prefs.tabWidth())), 54));
        keys.addView(keyText("//", v -> lineOp(0), 40));
        keys.addView(keyText("Dup", v -> lineOp(1), 46));
        keys.addView(keyText("Del", v -> lineOp(2), 44));
        keys.addView(keyText(">>", v -> lineOp(3), 40));
        keys.addView(keyText("<<", v -> lineOp(4), 40));
        String[] syms = {"{", "}", "(", ")", "[", "]", ";", ":", "=", "\"", "'", "<", ">", "/", "\\", ".", ",", "!", "?", "&", "|", "*", "+", "-", "_", "#", "$", "@", "%"};
        for (final String s : syms) keys.addView(keyText(s, v -> insert(s), 38));
    }

    private View keyText(String s, View.OnClickListener l, int widthDp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(15);
        t.setTypeface(Ui.mono(this, 500));
        t.setTextColor(Ui.themeColor(this, R.color.text));
        t.setBackground(Ui.round(Ui.themeColor(this, R.color.surface2), 10, this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, widthDp), Ui.dp(this, 36));
        lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
        t.setLayoutParams(lp);
        t.setOnClickListener(v -> {
            Ui.haptic(v);
            l.onClick(v);
        });
        return t;
    }

    private View keyIcon(int res, View.OnClickListener l) {
        ImageView i = new ImageView(this);
        i.setImageDrawable(Ui.icon(this, res, 18, Ui.themeColor(this, R.color.text)));
        i.setScaleType(ImageView.ScaleType.CENTER);
        i.setBackground(Ui.round(Ui.themeColor(this, R.color.surface2), 10, this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 36));
        lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
        i.setLayoutParams(lp);
        i.setContentDescription(res == R.drawable.ic_undo ? "Undo" : "Redo");
        i.setOnClickListener(v -> {
            Ui.haptic(v);
            l.onClick(v);
        });
        return i;
    }

    private void setupPanel() {
        scrim.setOnClickListener(v -> togglePanel(false));
        findViewById(R.id.btnClosePanel).setOnClickListener(v -> togglePanel(false));
        findViewById(R.id.btnNewFile).setOnClickListener(v -> createMenu(""));
    }

    // ---- input filter: auto indent and auto close ----------------------------------------

    private CharSequence filter(CharSequence src, int s, int e, Spanned dest, int ds, int de) {
        if (applying || e - s != 1) return null;
        char c = src.charAt(s);
        if (c == '\n' && Prefs.autoIndent()) {
            int ls = ds;
            while (ls > 0 && dest.charAt(ls - 1) != '\n') ls--;
            int ie = ls;
            while (ie < ds && (dest.charAt(ie) == ' ' || dest.charAt(ie) == '\t')) ie++;
            String indent = dest.subSequence(ls, ie).toString();
            char before = prevNonSpace(dest, ds);
            char next = de < dest.length() ? dest.charAt(de) : 0;
            boolean open = before == '{' || before == '(' || before == '[';
            String extra = open ? spaces(Prefs.tabWidth()) : "";
            if (open && next != 0 && (next == '}' || next == ')' || next == ']')) {
                cursorFix = ds + 1 + indent.length() + extra.length();
                return "\n" + indent + extra + "\n" + indent;
            }
            return "\n" + indent + extra;
        }
        if (!Prefs.autoClose() || ds != de) return null;
        char next = ds < dest.length() ? dest.charAt(ds) : 0;
        char prev = ds > 0 ? dest.charAt(ds - 1) : 0;
        if (c == ')' || c == ']' || c == '}' || c == '"' || c == '\'') {
            if (next == c) {
                cursorFix = ds + 1;
                return "";
            }
        }
        int o = "([{".indexOf(c);
        if (o >= 0 && (next == 0 || Character.isWhitespace(next) || ")]}".indexOf(next) >= 0)) {
            cursorFix = ds + 1;
            return "" + c + ")]}".charAt(o);
        }
        if ((c == '"' || c == '\'') && !Character.isLetterOrDigit(prev) && prev != c
                && (next == 0 || Character.isWhitespace(next) || ")]}".indexOf(next) >= 0)) {
            cursorFix = ds + 1;
            return "" + c + c;
        }
        return null;
    }

    private static char prevNonSpace(CharSequence t, int pos) {
        for (int i = pos - 1; i >= 0; i--) {
            char c = t.charAt(i);
            if (c == '\n') return 0;
            if (c != ' ' && c != '\t') return c;
        }
        return 0;
    }

    private static String spaces(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(' ');
        return sb.toString();
    }

    // ---- documents -----------------------------------------------------------------------

    private void openFile(String path) {
        togglePanel(false);
        if (cur != null) stashCurrent();
        Doc d = docs.get(path);
        if (d == null) {
            final boolean bin = ProjectFiles.isBinary(this, project, path);
            String body = bin ? ProjectFiles.hexPreview(this, project, path, 65536)
                    : ProjectFiles.read(this, project, path);
            d = new Doc(path, body);
            d.binary = bin;
            docs.put(path, d);
        }
        cur = d;
        applying = true;
        code.setText(d.text);
        applying = false;
        int len = code.length();
        code.setSelection(Math.min(d.selStart, len), Math.min(d.selEnd, len));
        highlightNow();
        renderTabs();
        renderTree();
        applyBinaryState();
        updateStatus();
        if (findBar.getVisibility() == View.VISIBLE) refreshMatches(false);
        scroll.scrollTo(0, 0);
    }

    /** A binary file gets a banner, a read-only editor and no diagnostics. */
    private void applyBinaryState() {
        boolean bin = cur != null && cur.binary;
        if (binBar != null) {
            binBar.setVisibility(bin ? View.VISIBLE : View.GONE);
            if (bin) {
                long size = ProjectFiles.sizeOf(this, project, cur.path);
                binBar.setText("Binary file · " + ProjectFiles.baseName(cur.path) + " · "
                        + com.ahmaeddev.studio.core.FileUtil.human(size)
                        + "\nNo text to edit. Showing a hex preview; the file is never written back.");
            }
        }
        if (code != null) code.setKeyListener(bin ? null : codeKeys);
        findBar.setVisibility(View.GONE);
        replaceRow.setVisibility(View.GONE);
    }

    private void stashCurrent() {
        cur.text = code.getText().toString();
        cur.selStart = code.getSelectionStart();
        cur.selEnd = code.getSelectionEnd();
    }

    private void closeTab(String path) {
        final Doc d = docs.get(path);
        if (d == null) return;
        if (d == cur) stashCurrent();
        if (d.dirty && !Prefs.autoSave()) {
            Sheets.actions(this, "Close " + ProjectFiles.baseName(path), "This file has unsaved changes", Arrays.asList(
                    new Sheets.Item(1, R.drawable.ic_save, "Save and close"),
                    new Sheets.Item(2, R.drawable.ic_trash, "Discard changes", true)), id -> {
                if (id == 1) saveDoc(d);
                removeTab(d);
            });
            return;
        }
        if (d.dirty) saveDoc(d);
        removeTab(d);
    }

    private void removeTab(Doc d) {
        List<String> order = new ArrayList<>(docs.keySet());
        int idx = order.indexOf(d.path);
        docs.remove(d.path);
        if (d == cur) {
            cur = null;
            if (docs.isEmpty()) {
                applying = true;
                code.setText("");
                applying = false;
                renderTabs();
                updateStatus();
            } else {
                order.remove(d.path);
                openFile(order.get(Math.max(0, Math.min(idx, order.size() - 1))));
            }
        } else {
            renderTabs();
        }
    }

    private void renderTabs() {
        tabs.removeAllViews();
        for (final Doc d : docs.values()) {
            View v = getLayoutInflater().inflate(R.layout.item_tab, tabs, false);
            boolean active = d == cur;
            v.setSelected(active);
            ImageView ic = v.findViewById(R.id.tabIcon);
            ic.setImageDrawable(Ui.icon(this, ProjectFiles.iconFor(d.path), 14,
                    active ? Color.WHITE : ProjectFiles.colorFor(d.path)));
            TextView n = v.findViewById(R.id.tabName);
            n.setText(ProjectFiles.baseName(d.path));
            n.setTextColor(active ? Color.WHITE : Ui.themeColor(this, R.color.text2));
            ImageView x = v.findViewById(R.id.tabX);
            x.setImageDrawable(Ui.icon(this, R.drawable.ic_close, 14, active ? Color.WHITE : Ui.themeColor(this, R.color.text2)));
            View dot = v.findViewById(R.id.tabDot);
            dot.setVisibility(d.dirty ? View.VISIBLE : View.GONE);
            x.setVisibility(d.dirty ? View.GONE : View.VISIBLE);
            v.findViewById(R.id.tabClose).setOnClickListener(c -> closeTab(d.path));
            v.setOnClickListener(c -> {
                if (d != cur) openFile(d.path);
            });
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
            lp.setMarginEnd(Ui.dp(this, 6));
            tabs.addView(v, lp);
        }
        View dummy = findViewById(R.id.edTabs);
        dummy.setVisibility(docs.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // ---- saving --------------------------------------------------------------------------

    private void saveDoc(Doc d) {
        if (d.binary) return; // a hex preview must never overwrite the file it previews
        String t = d == cur ? code.getText().toString() : d.text;
        if (Prefs.trimWhitespace()) {
            String trimmed = t.replaceAll("[ \\t]+(?=\\n|$)", "");
            if (!trimmed.equals(t)) {
                t = trimmed;
                if (d == cur) {
                    int sel = Math.min(code.getSelectionStart(), t.length());
                    applying = true;
                    code.setText(t);
                    applying = false;
                    code.setSelection(Math.min(sel, t.length()));
                    highlightNow();
                    d.undo.clear();
                    d.redo.clear();
                }
                d.text = t;
            }
        }
        if (ProjectFiles.write(this, project, d.path, t)) {
            LogStore.d("Editor", "Saved " + d.path);
            d.saved = t;
            d.dirty = false;
        } else {
            LogStore.e("Editor", "Could not save " + d.path);
        }
    }

    private void saveCurrentQuiet() {
        if (cur != null && cur.dirty) {
            saveDoc(cur);
            renderTabs();
            updateStatus();
        }
    }

    private void saveAll(boolean toast) {
        if (cur != null) stashCurrent();
        boolean any = false;
        for (Doc d : docs.values()) {
            if (d.dirty) {
                saveDoc(d);
                any = true;
            }
        }
        renderTabs();
        updateStatus();
        if (toast) Ui.snack(this, any ? "All files saved" : "Nothing to save");
    }

    private boolean anyDirty() {
        for (Doc d : docs.values()) {
            boolean dirty = d == cur ? !code.getText().toString().equals(d.saved) : d.dirty;
            if (dirty) return true;
        }
        return false;
    }

    private void run(String output) {
        saveAll(false);
        Intent i = new Intent(this, BuildActivity.class);
        i.putExtra("project", project.id);
        i.putExtra("output", output);
        startActivity(i);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (cur != null && Prefs.autoSave()) saveAll(false);
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (filePanel.getVisibility() == View.VISIBLE) {
            togglePanel(false);
        } else if (findBar.getVisibility() == View.VISIBLE) {
            showFind(false);
        } else if (cur != null && anyDirty() && !Prefs.autoSave()) {
            Sheets.actions(this, "Unsaved changes", "Save before leaving the editor?", Arrays.asList(
                    new Sheets.Item(1, R.drawable.ic_save, "Save and exit"),
                    new Sheets.Item(2, R.drawable.ic_trash, "Discard changes", true)), id -> {
                if (id == 1) saveAll(false);
                finish();
            });
        } else {
            if (cur != null) saveAll(false);
            super.onBackPressed();
        }
    }

    // ---- highlight -----------------------------------------------------------------------

    private void highlightNow() {
        h.removeCallbacks(hlRun);
        if (cur == null) return;
        h.removeCallbacks(diagRun);
        h.postDelayed(diagRun, 300);
        Editable e = code.getText();
        if (Prefs.highlight()) Highlighter.apply(e, theme, ProjectFiles.ext(cur.path)); else Highlighter.clear(e);
    }

    // ---- undo / redo ---------------------------------------------------------------------

    private void recordEdit(int start, String removed, String added) {
        Edit last = cur.undo.peekLast();
        long now = SystemClock.uptimeMillis();
        if (last != null && removed.isEmpty() && last.removed.isEmpty() && added.length() == 1 && added.charAt(0) != '\n'
                && now - last.time < 900 && last.start + last.added.length() == start && !last.added.endsWith(" ")) {
            last.added += added;
            last.time = now;
        } else {
            cur.undo.addLast(new Edit(start, removed, added));
            if (cur.undo.size() > 400) cur.undo.pollFirst();
        }
        cur.redo.clear();
    }

    private void undo() {
        if (cur == null || cur.undo.isEmpty()) {
            Ui.snack(this, "Nothing to undo");
            return;
        }
        Edit e = cur.undo.pollLast();
        swap(e.start, e.added.length(), e.removed);
        e.time = 0;
        cur.redo.addLast(e);
    }

    private void redo() {
        if (cur == null || cur.redo.isEmpty()) {
            Ui.snack(this, "Nothing to redo");
            return;
        }
        Edit e = cur.redo.pollLast();
        swap(e.start, e.removed.length(), e.added);
        e.time = 0;
        cur.undo.addLast(e);
    }

    private void swap(int start, int len, String with) {
        Editable t = code.getText();
        int s = Math.max(0, Math.min(start, t.length()));
        int en = Math.max(s, Math.min(s + len, t.length()));
        applying = true;
        t.replace(s, en, with);
        applying = false;
        code.setSelection(Math.min(s + with.length(), t.length()));
        cur.dirty = !t.toString().equals(cur.saved);
        highlightNow();
        if (findBar.getVisibility() == View.VISIBLE) refreshMatches(false);
        renderTabs();
        updateStatus();
    }

    /** 0 toggle comment, 1 duplicate, 2 delete, 3 indent, 4 outdent: applied to every selected line as one edit. */
    private void lineOp(int op) {
        if (cur == null) return;
        Editable t = code.getText();
        String all = t.toString();
        int a = Math.max(0, Math.min(code.getSelectionStart(), code.getSelectionEnd()));
        int b = Math.max(0, Math.max(code.getSelectionStart(), code.getSelectionEnd()));
        int ls = all.lastIndexOf('\n', a - 1) + 1;
        int le = b > a && b > 0 && all.charAt(b - 1) == '\n' ? b - 1 : b;
        int nl = all.indexOf('\n', le);
        int end = nl < 0 ? all.length() : nl;
        String block = all.substring(ls, end);
        String[] lines = block.split("\n", -1);
        String ext = ProjectFiles.ext(cur.path);
        boolean xml = ext.equals("xml"), prop = ext.equals("properties");
        String out;
        StringBuilder sb = new StringBuilder();
        if (op == 1) {
            out = block + "\n" + block;
        } else if (op == 2) {
            int from = ls, to = Math.min(all.length(), end + 1);
            if (end >= all.length() && from > 0) from--;
            t.replace(from, to, "");
            return;
        } else {
            boolean allCommented = true;
            for (String l : lines) {
                String tr = l.trim();
                if (tr.isEmpty()) continue;
                allCommented &= xml ? tr.startsWith("<!--") && tr.endsWith("-->") : tr.startsWith(prop ? "#" : "//");
            }
            for (int i = 0; i < lines.length; i++) {
                String l = lines[i];
                if (i > 0) sb.append('\n');
                if (op == 3) {
                    sb.append(l.isEmpty() ? l : spaces(Prefs.tabWidth()) + l);
                } else if (op == 4) {
                    int k = 0;
                    while (k < l.length() && k < Prefs.tabWidth() && l.charAt(k) == ' ') k++;
                    sb.append(l.substring(k));
                } else if (l.trim().isEmpty()) {
                    sb.append(l);
                } else {
                    int ind = 0;
                    while (ind < l.length() && (l.charAt(ind) == ' ' || l.charAt(ind) == '\t')) ind++;
                    String body = l.substring(ind);
                    String pre = l.substring(0, ind);
                    if (xml) body = allCommented ? body.substring(4, body.length() - 3).trim() : "<!-- " + body + " -->";
                    else {
                        String m = prop ? "#" : "//";
                        body = allCommented ? body.substring(m.length()).replaceFirst("^ ", "") : m + " " + body;
                    }
                    sb.append(pre).append(body);
                }
            }
            out = sb.toString();
        }
        t.replace(ls, end, out);
        code.setSelection(Math.min(ls, t.length()), Math.min(ls + out.length(), t.length()));
    }

    // ---- find in project -------------------------------------------------------------------

    private void findInProject() {
        Sheets.input(this, "Find in project", "text to search", findInput.s(), "Search", v -> v.trim().isEmpty() ? "Enter some text" : null, q -> {
            saveAll(false);
            final String needle = q.trim().toLowerCase(Locale.ROOT);
            final List<String[]> hits = new ArrayList<>();
            for (String f : ProjectFiles.list(this, project)) {
                String[] ls = ProjectFiles.read(this, project, f).split("\n", -1);
                for (int i = 0; i < ls.length && hits.size() < 15; i++) {
                    if (ls[i].toLowerCase(Locale.ROOT).contains(needle)) {
                        String sn = ls[i].trim();
                        hits.add(new String[]{f, String.valueOf(i + 1), sn.length() > 60 ? sn.substring(0, 60) + "\u2026" : sn});
                    }
                }
                if (hits.size() >= 15) break;
            }
            if (hits.isEmpty()) {
                Ui.snack(this, "No matches for \u201C" + q.trim() + "\u201D");
                return;
            }
            List<Sheets.Item> items = new ArrayList<>();
            for (int i = 0; i < hits.size(); i++) {
                String[] h = hits.get(i);
                items.add(new Sheets.Item(i, ProjectFiles.iconFor(h[0]), ProjectFiles.baseName(h[0]) + ":" + h[1] + "  " + h[2]));
            }
            Sheets.actions(this, "Matches", hits.size() + (hits.size() == 15 ? "+" : "") + " found", items, id -> {
                String[] h = hits.get(id);
                if (cur == null || !cur.path.equals(h[0])) openFile(h[0]);
                int off = Diagnostics.offsetOfLine(code.getText().toString(), Integer.parseInt(h[1]) - 1);
                code.requestFocus();
                code.setSelection(off);
                scrollToOffset(off);
            });
        });
    }

    private void insert(String s) {
        if (cur == null) return;
        Editable t = code.getText();
        int a = Math.min(code.getSelectionStart(), code.getSelectionEnd());
        int b = Math.max(code.getSelectionStart(), code.getSelectionEnd());
        if (a < 0) a = b = t.length();
        t.replace(a, b, s);
    }

    // ---- find and replace ----------------------------------------------------------------

    private void showFind(boolean show) {
        findBar.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            int a = code.getSelectionStart(), b = code.getSelectionEnd();
            if (b > a && b - a < 80 && cur != null) findInput.v.setText(code.getText().subSequence(a, b).toString());
            findInput.v.requestFocus();
            findInput.v.selectAll();
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(findInput.v, 0);
            refreshMatches(true);
        } else {
            clearMatchSpans();
            matches.clear();
            Sheets.hideKeyboard(findInput.v);
            code.requestFocus();
        }
    }

    private void clearMatchSpans() {
        Editable e = code.getText();
        for (BackgroundColorSpan s : e.getSpans(0, e.length(), BackgroundColorSpan.class)) if (!(s instanceof ErrSpan)) e.removeSpan(s);
    }

    private Pattern pattern() {
        String q = findInput.s();
        if (q.isEmpty()) return null;
        return Pattern.compile(Pattern.quote(q), caseSensitive ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    private void refreshMatches(boolean jump) {
        clearMatchSpans();
        matches.clear();
        matchIdx = -1;
        Pattern p = pattern();
        if (p != null && cur != null) {
            Editable e = code.getText();
            Matcher m = p.matcher(e);
            int caret = Math.max(0, code.getSelectionStart());
            while (m.find() && matches.size() < 5000) {
                matches.add(new int[]{m.start(), m.end()});
                if (matchIdx < 0 && m.start() >= caret) matchIdx = matches.size() - 1;
            }
            if (matchIdx < 0 && !matches.isEmpty()) matchIdx = 0;
            for (int i = 0; i < matches.size(); i++) paintMatch(i);
        }
        updateFindCount();
        if (jump && matchIdx >= 0) select(matchIdx);
    }

    private void paintMatch(int i) {
        int[] m = matches.get(i);
        Editable e = code.getText();
        for (BackgroundColorSpan s : e.getSpans(m[0], m[1], BackgroundColorSpan.class)) if (!(s instanceof ErrSpan)) e.removeSpan(s);
        e.setSpan(new BackgroundColorSpan(i == matchIdx ? theme.findCur : theme.find), m[0], m[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void updateFindCount() {
        if (findInput.s().isEmpty()) findCount.setText("");
        else if (matches.isEmpty()) findCount.setText("No results");
        else findCount.setText(String.format(Locale.US, "%d/%d", matchIdx + 1, matches.size()));
    }

    private void select(int idx) {
        int old = matchIdx;
        matchIdx = idx;
        if (old >= 0 && old < matches.size()) paintMatch(old);
        paintMatch(idx);
        int[] m = matches.get(idx);
        updateFindCount();
        scrollToOffset(m[0]);
    }

    private void step(int dir) {
        if (matches.isEmpty()) {
            Sheets.shake(findInput.v);
            return;
        }
        int n = matches.size();
        select(((matchIdx + dir) % n + n) % n);
    }

    private void replaceCurrent() {
        if (matches.isEmpty() || matchIdx < 0) return;
        int[] m = matches.get(matchIdx);
        code.getText().replace(m[0], m[1], replaceInput.s());
        code.setSelection(m[0] + replaceInput.s().length());
        refreshMatches(true);
    }

    private void replaceAll() {
        Pattern p = pattern();
        if (p == null || cur == null) return;
        String old = code.getText().toString();
        Matcher m = p.matcher(old);
        int count = 0;
        while (m.find()) count++;
        if (count == 0) {
            Sheets.shake(findInput.v);
            return;
        }
        String neu = p.matcher(old).replaceAll(Matcher.quoteReplacement(replaceInput.s()));
        clearMatchSpans();
        applying = true;
        code.getText().replace(0, old.length(), neu);
        applying = false;
        cur.undo.addLast(new Edit(0, old, neu));
        cur.redo.clear();
        cur.dirty = !neu.equals(cur.saved);
        highlightNow();
        refreshMatches(false);
        renderTabs();
        updateStatus();
        Ui.snack(this, "Replaced " + count + (count == 1 ? " match" : " matches"));
    }

    private void scrollToOffset(int off) {
        code.post(() -> {
            if (code.getLayout() == null) return;
            int line = code.getLayout().getLineForOffset(Math.min(off, code.length()));
            int y = code.getLayout().getLineTop(line) + code.getTotalPaddingTop();
            scroll.smoothScrollTo(0, Math.max(0, y - scroll.getHeight() / 3));
        });
    }

    private void gotoLine() {
        if (cur == null) return;
        final int total = Math.max(1, code.getLayout() != null ? code.getLayout().getLineCount() : 1);
        Sheets.input(this, "Go to line", "1 - " + total, "", "Go", v -> {
            try {
                int n = Integer.parseInt(v.trim());
                return n < 1 || n > total ? "Enter a number between 1 and " + total : null;
            } catch (NumberFormatException ex) {
                return "Enter a line number";
            }
        }, v -> {
            int n = Integer.parseInt(v.trim());
            int off = code.getLayout().getLineStart(n - 1);
            code.requestFocus();
            code.setSelection(off);
            scrollToOffset(off);
        });
    }

    // ---- diagnostics ---------------------------------------------------------------------

    private void runDiagnostics() {
        h.removeCallbacks(diagRun);
        if (cur != null && cur.binary) {
            issues = new ArrayList<>();
            updateIssueViews();
            return;
        }
        if (cur == null) {
            issues = new ArrayList<>();
            updateIssueViews();
            return;
        }
        Editable e = code.getText();
        for (ErrSpan s : e.getSpans(0, e.length(), ErrSpan.class)) e.removeSpan(s);
        issues = Diagnostics.check(cur.path, e.toString());
        for (Diagnostics.Issue is : issues) {
            int a = Math.min(is.offset, e.length());
            int b = Math.min(a + 1, e.length());
            if (b > a) e.setSpan(new ErrSpan(Ui.alpha(is.error ? 0xFFFF5C6C : 0xFFF2B26B, 0.45f)), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        updateIssueViews();
    }

    private void updateIssueViews() {
        Set<Integer> err = new HashSet<>(), warn = new HashSet<>();
        int errors = 0;
        for (Diagnostics.Issue is : issues) {
            if (is.error) {
                err.add(is.line);
                errors++;
            } else {
                warn.add(is.line);
            }
        }
        gutter.setMarks(err, warn);
        if (cur == null) {
            stIssues.setText("");
        } else if (cur.binary) {
            stIssues.setText("Binary \u00B7 hex preview");
            stIssues.setTextColor(Ui.themeColor(this, R.color.text2));
        } else if (issues.isEmpty()) {
            stIssues.setText("No problems");
            stIssues.setTextColor(Ui.themeColor(this, R.color.ok));
        } else {
            stIssues.setText(errors > 0 ? errors + (errors == 1 ? " error" : " errors") : issues.size() + " warnings");
            stIssues.setTextColor(Ui.themeColor(this, errors > 0 ? R.color.err : R.color.warn));
        }
    }

    private void showIssues() {
        if (cur == null) return;
        if (issues.isEmpty()) {
            Ui.snack(this, "No problems found in " + ProjectFiles.baseName(cur.path));
            return;
        }
        List<Sheets.Item> items = new ArrayList<>();
        for (int i = 0; i < issues.size() && i < 15; i++) {
            Diagnostics.Issue is = issues.get(i);
            items.add(new Sheets.Item(i, is.error ? R.drawable.ic_err : R.drawable.ic_warn,
                    "Line " + (is.line + 1) + ": " + is.message, is.error));
        }
        Sheets.actions(this, "Problems", ProjectFiles.baseName(cur.path), items, id -> {
            if (id < 0 || id >= issues.size()) return;
            int off = Math.min(issues.get(id).offset, code.length());
            code.requestFocus();
            code.setSelection(off);
            scrollToOffset(off);
        });
    }

    // ---- status --------------------------------------------------------------------------

    private void updateStatus() {
        if (btnUndoKey != null) {
            btnUndoKey.setAlpha(cur != null && !cur.undo.isEmpty() ? 1f : 0.4f);
            btnRedoKey.setAlpha(cur != null && !cur.redo.isEmpty() ? 1f : 0.4f);
        }
        if (cur == null) {
            stPos.setText("No file open");
            stLang.setText("");
            stSaved.setText("");
            return;
        }
        int sel = Math.max(0, code.getSelectionStart());
        int line = 0, col = sel;
        if (code.getLayout() != null && sel <= code.length()) {
            line = code.getLayout().getLineForOffset(sel);
            col = sel - code.getLayout().getLineStart(line);
        }
        stPos.setText(String.format(Locale.US, "Ln %d, Col %d", line + 1, col + 1));
        stLang.setText(cur.binary ? "Binary" : ProjectFiles.languageLabel(cur.path));
        stInfo.setText(cur.binary ? ProjectFiles.ext(cur.path).toUpperCase(java.util.Locale.ROOT)
                + "  \u00B7  read-only" : "UTF-8  \u00B7  LF");
        stSaved.setText(cur.dirty ? "Modified" : "Saved");
        int col2 = Ui.themeColor(this, cur.dirty ? R.color.warn : R.color.ok);
        stSaved.setTextColor(col2);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(col2);
        stDot.setBackground(g);
    }

    // ---- file tree -----------------------------------------------------------------------

    private void togglePanel(boolean open) {
        if (open == (filePanel.getVisibility() == View.VISIBLE)) return;
        Sheets.hideKeyboard(code);
        final float w = Ui.dp(this, 300);
        if (open) {
            renderTree();
            filePanel.setVisibility(View.VISIBLE);
            scrim.setVisibility(View.VISIBLE);
            if (Prefs.reduceMotion()) {
                filePanel.setTranslationX(0);
                scrim.setAlpha(1f);
            } else {
                filePanel.setTranslationX(-w);
                scrim.setAlpha(0f);
                filePanel.animate().translationX(0).setDuration(240).start();
                scrim.animate().alpha(1f).setDuration(240).start();
            }
        } else if (Prefs.reduceMotion()) {
            filePanel.setVisibility(View.GONE);
            scrim.setVisibility(View.GONE);
        } else {
            scrim.animate().alpha(0f).setDuration(200).withEndAction(() -> scrim.setVisibility(View.GONE)).start();
            filePanel.animate().translationX(-w).setDuration(200).withEndAction(() -> filePanel.setVisibility(View.GONE)).start();
        }
    }

    private Node buildTree() {
        Node root = new Node();
        root.dir = true;
        root.name = "";
        root.path = "";
        for (String f : ProjectFiles.list(this, project)) {
            Node n = root;
            String[] parts = f.split("/");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length; i++) {
                sb.append(i > 0 ? "/" : "").append(parts[i]);
                Node k = n.kids.get(parts[i]);
                if (k == null) {
                    k = new Node();
                    k.name = parts[i];
                    k.path = sb.toString();
                    k.dir = i < parts.length - 1;
                    n.kids.put(parts[i], k);
                }
                n = k;
            }
        }
        for (String d : ProjectFiles.listDirs(this, project)) {
            Node n = root;
            String[] parts = d.split("/");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length; i++) {
                sb.append(i > 0 ? "/" : "").append(parts[i]);
                Node k = n.kids.get(parts[i]);
                if (k == null) {
                    k = new Node();
                    k.name = parts[i];
                    k.path = sb.toString();
                    k.dir = true;
                    n.kids.put(parts[i], k);
                }
                n = k;
            }
        }
        return root;
    }

    private void renderTree() {
        tree.removeAllViews();
        Node root = buildTree();
        addNodes(root, 0);
    }

    private void addNodes(Node parent, int depth) {
        List<Node> dirs = new ArrayList<>(), files = new ArrayList<>();
        for (Node n : parent.kids.values()) (n.dir ? dirs : files).add(n);
        for (Node d : dirs) {
            String label = d.name;
            Node t = d;
            while (t.kids.size() == 1 && t.kids.values().iterator().next().dir) { // a/b/c shown as one row
                t = t.kids.values().iterator().next();
                label += "/" + t.name;
            }
            addRow(t, label, depth);
            if (expanded.contains(t.path)) addNodes(t, depth + 1);
        }
        for (Node f : files) addRow(f, f.name, depth);
    }

    private void addRow(final Node n, String label, int depth) {
        View v = getLayoutInflater().inflate(R.layout.item_tree, tree, false);
        v.findViewById(R.id.treeIndent).getLayoutParams().width = Ui.dp(this, 12 + depth * 14);
        ImageView chev = v.findViewById(R.id.treeChev);
        ImageView ic = v.findViewById(R.id.treeIcon);
        TextView name = v.findViewById(R.id.treeName);
        name.setText(label);
        boolean active = !n.dir && cur != null && cur.path.equals(n.path);
        name.setTextColor(Ui.themeColor(this, active ? R.color.accent : R.color.text));
        name.setTypeface(Ui.font(this, active ? 600 : 500));
        if (n.dir) {
            boolean open = expanded.contains(n.path);
            chev.setImageDrawable(Ui.icon(this, R.drawable.ic_right, 14, Ui.themeColor(this, R.color.text2)));
            chev.setRotation(open ? 90 : 0);
            ic.setImageDrawable(Ui.icon(this, open ? R.drawable.ic_folder_open : R.drawable.ic_folder, 18, 0xFF8FA3C4));
            v.setOnClickListener(c -> {
                if (!expanded.remove(n.path)) expanded.add(n.path);
                renderTree();
            });
            v.setOnLongClickListener(c -> {
                dirActions(n.path);
                return true;
            });
        } else {
            chev.setVisibility(View.INVISIBLE);
            ic.setImageDrawable(Ui.icon(this, ProjectFiles.iconFor(n.name), 18, ProjectFiles.colorFor(n.name)));
            v.setOnClickListener(c -> openFile(n.path));
            v.setOnLongClickListener(c -> {
                fileActions(n.path);
                return true;
            });
        }
        tree.addView(v);
    }

    private void fileActions(final String path) {
        Sheets.actions(this, ProjectFiles.baseName(path), path, Arrays.asList(
                new Sheets.Item(1, R.drawable.ic_edit, "Rename"),
                new Sheets.Item(4, R.drawable.ic_file, "Copy to\u2026"),
                new Sheets.Item(5, R.drawable.ic_right, "Move to\u2026"),
                new Sheets.Item(2, R.drawable.ic_link, "Copy path"),
                new Sheets.Item(3, R.drawable.ic_trash, "Delete", true)), id -> itemAction(id, path, false));
    }

    private void dirActions(final String path) {
        Sheets.actions(this, ProjectFiles.baseName(path), path, Arrays.asList(
                new Sheets.Item(6, R.drawable.ic_note_add, "New file here"),
                new Sheets.Item(7, R.drawable.ic_folder, "New folder here"),
                new Sheets.Item(1, R.drawable.ic_edit, "Rename"),
                new Sheets.Item(4, R.drawable.ic_file, "Copy folder to\u2026"),
                new Sheets.Item(5, R.drawable.ic_right, "Move folder to\u2026"),
                new Sheets.Item(2, R.drawable.ic_link, "Copy path"),
                new Sheets.Item(3, R.drawable.ic_trash, "Delete folder", true)), id -> itemAction(id, path, true));
    }

    private void itemAction(int id, final String path, final boolean dir) {
        if (id == 1) {
            Sheets.input(this, dir ? "Rename folder" : "Rename file", "path/name", path, "Rename",
                    v -> validateNew(v, path), v -> moveItem(path, v.trim(), "Renamed"));
        } else if (id == 4) {
            Sheets.input(this, "Copy to", "path/name", path, "Copy", v -> validateNew(v, path), v -> {
                if (cur != null) stashCurrent();
                saveAll(false);
                if (ProjectFiles.copy(this, project, path, v.trim())) {
                    revealPath(v.trim());
                    renderTree();
                    Ui.snack(this, "Copied");
                } else {
                    Ui.snack(this, "Could not copy here");
                }
            });
        } else if (id == 5) {
            Sheets.input(this, "Move to", "path/name", path, "Move", v -> validateNew(v, path), v -> moveItem(path, v.trim(), "Moved"));
        } else if (id == 2) {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("path", path));
            Ui.snack(this, "Path copied");
        } else if (id == 3) {
            Sheets.confirm(this, "Delete " + ProjectFiles.baseName(path) + "?",
                    dir ? "The folder and everything inside it will be removed. This cannot be undone." : "This cannot be undone.",
                    "Delete", true, () -> removeProjectItem(path, dir));
        } else if (id == 6) {
            newFile(path + "/");
        } else if (id == 7) {
            newFolder(path + "/");
        }
    }

    private void revealPath(String p) {
        String[] parts = p.split("/");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length - 1; i++) {
            sb.append(i > 0 ? "/" : "").append(parts[i]);
            expanded.add(sb.toString());
        }
    }

    private void createMenu(final String prefix) {
        Sheets.actions(this, "Create", "In " + (prefix.isEmpty() ? "project root" : prefix), Arrays.asList(
                new Sheets.Item(1, R.drawable.ic_note_add, "New file"),
                new Sheets.Item(2, R.drawable.ic_folder, "New folder"),
                new Sheets.Item(3, R.drawable.ic_minus, "Collapse all folders")), id -> {
            if (id == 1) {
                newFile(prefix);
            } else if (id == 2) {
                newFolder(prefix);
            } else {
                expanded.clear();
                renderTree();
            }
        });
    }

    private void newFolder(String prefix) {
        Sheets.input(this, "New folder", "path/folder", prefix, "Create", v -> validateNew(v, null), v -> {
            String p = v.trim();
            if (ProjectFiles.mkdir(this, project, p)) {
                revealPath(p + "/x");
                expanded.add(p);
                renderTree();
            } else {
                Ui.snack(this, "Could not create the folder");
            }
        });
    }

    /** Moves or renames a file or folder, closing any open tabs that live under it. */
    private void moveItem(String from, String to, String done) {
        if (cur != null) stashCurrent();
        saveAll(false);
        dropDocs(from);
        if (!ProjectFiles.rename(this, project, from, to)) {
            Ui.snack(this, "Could not move to that location");
            reopenSomething();
            return;
        }
        revealPath(to);
        if (docsCountAfterDrop == 0 || cur == null) {
            if (!ProjectFiles.isDir(this, project, to)) openFile(to);
            else reopenSomething();
        }
        renderTree();
        Ui.snack(this, done);
    }

    private void removeProjectItem(String path, boolean dir) {
        dropDocs(path);
        if (dir) ProjectFiles.deleteDir(this, project, path); else ProjectFiles.delete(this, project, path);
        reopenSomething();
        renderTree();
        Ui.snack(this, "Deleted " + ProjectFiles.baseName(path));
    }

    private int docsCountAfterDrop;

    /** Closes the tabs of a file or of every file inside a folder (already saved by the caller). */
    private void dropDocs(String prefix) {
        List<String> gone = new ArrayList<>();
        for (String p : docs.keySet()) if (p.equals(prefix) || p.startsWith(prefix + "/")) gone.add(p);
        for (String p : gone) {
            if (docs.get(p) == cur) cur = null;
            docs.remove(p);
        }
        docsCountAfterDrop = docs.size();
    }

    private void reopenSomething() {
        if (cur != null) {
            renderTabs();
            return;
        }
        if (docs.isEmpty()) {
            applying = true;
            code.setText("");
            applying = false;
            renderTabs();
            updateStatus();
            runDiagnostics();
        } else {
            openFile(docs.keySet().iterator().next());
        }
    }

    private String validateNew(String v, String self) {
        String s = v.trim();
        if (!ProjectFiles.validPath(s)) return "Use a relative path such as app/src/Notes.txt";
        if (!s.equals(self) && ProjectFiles.exists(this, project, s)) return "A file with this name already exists";
        return null;
    }

    private void newFile(String prefix) {
        Sheets.input(this, "New file", "path/name.ext", prefix, "Create", v -> validateNew(v, null), v -> {
            String p = v.trim();
            if (ProjectFiles.write(this, project, p, "")) {
                String[] parts = p.split("/");
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < parts.length - 1; i++) {
                    sb.append(i > 0 ? "/" : "").append(parts[i]);
                    expanded.add(sb.toString());
                }
                openFile(p);
            } else {
                Ui.snack(this, "Could not create the file");
            }
        });
    }

    /** TextWatcher that only reports "something changed". */
    private static final class SimpleWatcher implements TextWatcher {
        private final Runnable r;

        SimpleWatcher(Runnable r) {
            this.r = r;
        }

        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
        @Override public void afterTextChanged(Editable e) { r.run(); }
    }
}
