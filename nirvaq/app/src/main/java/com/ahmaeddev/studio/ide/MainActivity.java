package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewAnimationUtils;
import android.view.animation.AnimationUtils;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity implements HomeAdapter.Listener {

    private static final int M_TERMINAL = 1, M_SDK = 2, M_LIB = 3, M_DEVICE = 4, M_NOTIF = 5, M_LOGS = 99, M_THEME = 6, M_SETTINGS = 7;
    private static final int A_OPEN = 1, A_BUILD = 2, A_RENAME = 3, A_REMOVE = 4, A_SETTINGS = 5, A_AAR = 6, A_JAR = 7;

    private ProjectRepo repo;
    private HomeAdapter adapter;
    private RecyclerView list;
    private View searchBar;
    private EditText searchField;
    private ImageButton btnSearch, searchClear;
    private boolean searching;
    private String query = "";
    private boolean firstLoad = true;

    private final ActivityResultLauncher<Uri> pickFolder =
            registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), this::onFolderPicked);

    private final OnBackPressedCallback backCallback = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            closeSearch();
        }
    };

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        setContentView(R.layout.activity_main);
        repo = ProjectRepo.get();
        if (s == null && Prefs.getB("crashed_last", false)) {
            Prefs.b("crashed_last", false);
            getWindow().getDecorView().postDelayed(() -> Ui.snack(this, "The app closed unexpectedly last time", "View logs",
                    v -> startActivity(new Intent(this, LogsActivity.class))), 1200);
        }
        if (s == null) {
            getWindow().getDecorView().post(() -> Sheets.notice(this, "Experimental version",
                    "This is a test build of NIRVAQ IDE, not a stable release.\n\nFeatures can change or break, and project data may be lost between versions. "
                            + "Builds are simulated on this device for now, so keep a copy of anything important.", "I understand"));
        }

        list = findViewById(R.id.list);
        list.setLayoutManager(new LinearLayoutManager(this));
        if (!Prefs.reduceMotion()) list.setLayoutAnimation(AnimationUtils.loadLayoutAnimation(this, R.anim.layout_rise));
        adapter = new HomeAdapter(this);
        list.setAdapter(adapter);

        searchBar = findViewById(R.id.searchBar);
        searchField = findViewById(R.id.searchField);
        btnSearch = findViewById(R.id.btnSearch);
        searchClear = findViewById(R.id.searchClear);

        btnSearch.setOnClickListener(v -> openSearch());
        findViewById(R.id.searchBack).setOnClickListener(v -> closeSearch());
        searchClear.setOnClickListener(v -> searchField.setText(""));
        findViewById(R.id.btnMore).setOnClickListener(this::showTopMenu);
        Ui.press(btnSearch, btnSearch, 0.88f);
        Ui.press(findViewById(R.id.btnMore), findViewById(R.id.btnMore), 0.88f);

        searchField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable e) {
                query = e.toString();
                searchClear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                refresh();
            }
        });
        getOnBackPressedDispatcher().addCallback(this, backCallback);
        refresh();
    }

    @Override
    protected void onStart() {
        super.onStart();
        repo.setListener(this::refresh);
        refresh();
    }

    @Override
    protected void onStop() {
        repo.setListener(null);
        super.onStop();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String created = intent.getStringExtra("created");
        if (created != null) {
            refresh();
            Ui.snack(this, "Project \u201C" + created + "\u201D created");
        }
    }

    // ---- list ----------------------------------------------------------------------------

    private void refresh() {
        List<Project> all = repo.all();
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<Project> shown = new ArrayList<>();
        if (Prefs.sortByName()) {
            all = new ArrayList<>(all);
            java.util.Collections.sort(all, (x, y) -> x.name.compareToIgnoreCase(y.name));
        }
        for (Project p : all) {
            if (q.isEmpty() || p.name.toLowerCase(Locale.ROOT).contains(q)
                    || p.pkg.toLowerCase(Locale.ROOT).contains(q)) shown.add(p);
        }

        List<HomeAdapter.Row> rows = new ArrayList<>();
        if (!searching) {
            int n = all.size(), b = repo.buildingCount();
            String sub = n + (n == 1 ? " project" : " projects") + (b > 0 ? " \u00B7 " + b + " building" : "");
            rows.add(HomeAdapter.Row.header(sub));
        }
        if (shown.isEmpty()) {
            if (all.isEmpty()) {
                rows.add(HomeAdapter.Row.empty("No projects yet", "Create one to get started"));
            } else {
                rows.add(HomeAdapter.Row.empty("No projects found", "No results for \u201C" + query.trim() + "\u201D"));
            }
        } else {
            long today = ProjectRepo.startOfToday();
            List<Project> t = new ArrayList<>(), e = new ArrayList<>();
            if (!Prefs.groupByDate()) {
                for (Project p : shown) rows.add(HomeAdapter.Row.project(p));
            } else {
                for (Project p : shown) (p.opened >= today ? t : e).add(p);
            }
            if (!t.isEmpty()) {
                rows.add(HomeAdapter.Row.section("TODAY", t.size()));
                for (Project p : t) rows.add(HomeAdapter.Row.project(p));
            }
            if (!e.isEmpty()) {
                rows.add(HomeAdapter.Row.section("EARLIER", e.size()));
                for (Project p : e) rows.add(HomeAdapter.Row.project(p));
            }
        }
        adapter.submitList(rows);
        if (firstLoad) {
            firstLoad = false;
            if (!Prefs.reduceMotion()) list.scheduleLayoutAnimation();
        }
    }

    // ---- search --------------------------------------------------------------------------

    private void openSearch() {
        if (searching) return;
        searching = true;
        backCallback.setEnabled(true);
        refresh();
        int cx = btnSearch.getLeft() + btnSearch.getWidth() / 2;
        int cy = btnSearch.getTop() + btnSearch.getHeight() / 2;
        float end = (float) Math.hypot(searchBar.getWidth(), searchBar.getHeight());
        searchBar.setVisibility(View.VISIBLE);
        Animator a = ViewAnimationUtils.createCircularReveal(searchBar, cx, cy, 0f, end);
        a.setDuration(Prefs.reduceMotion() ? 0 : 320);
        a.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        a.start();
        searchField.requestFocus();
        searchField.post(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(searchField, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    private void closeSearch() {
        if (!searching) return;
        searching = false;
        backCallback.setEnabled(false);
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(searchField.getWindowToken(), 0);
        int cx = btnSearch.getLeft() + btnSearch.getWidth() / 2;
        int cy = btnSearch.getTop() + btnSearch.getHeight() / 2;
        float start = (float) Math.hypot(searchBar.getWidth(), searchBar.getHeight());
        Animator a = ViewAnimationUtils.createCircularReveal(searchBar, cx, cy, start, 0f);
        a.setDuration(260);
        a.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        a.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator an) {
                searchBar.setVisibility(View.INVISIBLE);
            }
        });
        a.start();
        searchField.setText("");
        searchField.clearFocus();
        refresh();
    }

    // ---- top menu ------------------------------------------------------------------------

    private void showTopMenu(View anchor) {
        List<Sheets.Item> items = Arrays.asList(
                new Sheets.Item(M_TERMINAL, R.drawable.ic_term, "Terminal"),
                new Sheets.Item(M_SDK, R.drawable.ic_android, "SDK Manager"),
                new Sheets.Item(M_LIB, R.drawable.ic_book, "Library Manager"),
                new Sheets.Item(M_DEVICE, R.drawable.ic_phone, "Device Manager"),
                new Sheets.Item(M_NOTIF, R.drawable.ic_bell, "Notifications"),
                new Sheets.Item(M_LOGS, R.drawable.ic_history, "Logs"),
                new Sheets.Item(M_SETTINGS, R.drawable.ic_set, "Settings"),
                new Sheets.Item(M_THEME, R.drawable.ic_theme, "Switch theme"));
        Sheets.popup(this, anchor, items, id -> {
            switch (id) {
                case M_SETTINGS:
                    startActivity(new Intent(this, SettingsActivity.class));
                    break;
                case M_THEME:
                    Ui.toggleTheme(this);
                    break;
                case M_TERMINAL:
                    startActivity(new Intent(this, TerminalActivity.class));
                    break;
                case M_SDK:
                    startActivity(new Intent(this, SdkManagerActivity.class));
                    break;
                case M_LIB:
                    startActivity(new Intent(this, LibraryManagerActivity.class));
                    break;
                case M_DEVICE:
                    startActivity(new Intent(this, DeviceManagerActivity.class));
                    break;
                case M_LOGS:
                    startActivity(new Intent(this, LogsActivity.class));
                    break;
                default:
                    startActivity(new Intent(this, NotificationsActivity.class));
                    break;
            }
        });
    }

    // ---- HomeAdapter.Listener ------------------------------------------------------------

    @Override
    public void onNew() {
        startActivity(new Intent(this, TemplatesActivity.class));
    }

    @Override
    public void onOpenFolder() {
        pickFolder.launch(null);
    }

    private void onFolderPicked(Uri uri) {
        if (uri == null) return;
        String seg = uri.getLastPathSegment() == null ? "Project" : uri.getLastPathSegment();
        String name = seg.substring(Math.max(seg.lastIndexOf('/'), seg.lastIndexOf(':')) + 1);
        if (name.isEmpty()) name = "Imported project";
        Project p = new Project();
        p.name = name;
        p.pkg = "imported." + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        p.location = uri.toString();
        p.tile = (int) (Math.random() * 4);
        p.glyph = "folder";
        repo.add(p);
        Ui.snack(this, "Opened \u201C" + name + "\u201D");
    }

    @Override
    public void onClone() {
        startActivity(new Intent(this, CloneActivity.class));
    }

    @Override
    public void onOpen(HomeAdapter.Row r) {
        if (r == null) return;
        Intent i = new Intent(this, EditorActivity.class);
        i.putExtra("project", r.id);
        startActivity(i);
    }

    @Override
    public void onMore(HomeAdapter.Row r) {
        if (r == null) return;
        final String id = r.id;
        List<Sheets.Item> items = Arrays.asList(
                new Sheets.Item(A_OPEN, R.drawable.ic_code, "Open in editor"),
                new Sheets.Item(A_BUILD, R.drawable.ic_build, "Build APK"),
                new Sheets.Item(A_AAR, R.drawable.ic_box, "Build library (AAR)"),
                new Sheets.Item(A_JAR, R.drawable.ic_layers, "Build library (JAR)"),
                new Sheets.Item(A_SETTINGS, R.drawable.ic_set, "Project settings"),
                new Sheets.Item(A_RENAME, R.drawable.ic_edit, "Rename"),
                new Sheets.Item(A_REMOVE, R.drawable.ic_trash, "Remove", true));
        Sheets.actions(this, r.name, r.pkg, items, action -> {
            Project p = repo.find(id);
            if (p == null) return;
            switch (action) {
                case A_OPEN:
                    onOpen(r);
                    break;
                case A_BUILD:
                case A_AAR:
                case A_JAR:
                    Intent bi = new Intent(this, BuildActivity.class);
                    bi.putExtra("project", id);
                    bi.putExtra("output", action == A_AAR ? "aar" : action == A_JAR ? "jar" : "apk");
                    startActivity(bi);
                    break;
                case A_SETTINGS:
                    Intent si = new Intent(this, ProjectSettingsActivity.class);
                    si.putExtra("project", id);
                    startActivity(si);
                    break;
                case A_RENAME:
                    Sheets.input(this, "Rename project", "Project name", p.name, "Save",
                            v -> v.isEmpty() ? "Name can\u2019t be empty" : null,
                            v -> repo.rename(id, v));
                    break;
                default:
                    final Project removed = p;
                    Runnable doRemove = () -> {
                        repo.remove(id);
                        Ui.snack(this, "Removed \u201C" + removed.name + "\u201D", "Undo", x -> repo.restore(removed));
                    };
                    if (Prefs.confirmRemove()) {
                        Sheets.confirm(this, "Remove \u201C" + removed.name + "\u201D?",
                                "It leaves your list and its editor files are deleted.", "Remove", true, doRemove);
                    } else {
                        doRemove.run();
                    }
                    break;
            }
        });
    }
}
