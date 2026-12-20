package com.ahmaeddev.studio;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import com.ahmaeddev.studio.build.GitHelper;
import com.ahmaeddev.studio.build.ManifestMerger;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Fonts;
import com.ahmaeddev.studio.core.GalleryPicker;
import com.ahmaeddev.studio.core.FilePicker;
import com.ahmaeddev.studio.core.IconUtil;
import com.ahmaeddev.studio.core.Perm;
import com.ahmaeddev.studio.core.Prefs;
import com.ahmaeddev.studio.core.Project;
import com.ahmaeddev.studio.core.ProjectEditor;
import com.ahmaeddev.studio.core.ProjectStore;
import com.ahmaeddev.studio.core.Templates;
import com.ahmaeddev.studio.core.UI;
import com.ahmaeddev.studio.core.MenuSheet;
import com.ahmaeddev.studio.core.Res;

import java.io.File;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.regex.Pattern;

public class MainActivity extends BaseActivity {

    private static final int REQ_STORAGE = 11;

    private androidx.recyclerview.widget.RecyclerView lv;
    private ProjectListAdapter adapter;      // two view types: section header + project row
    private View emptyView;
    private View topBar;
    private View actionRow;
    private View searchBar;
    private android.widget.EditText etSearch;
    private final List<Project> projects = new ArrayList<>();
    private final List<Project> allProjects = new ArrayList<>();
    private AlertDialog permDialog;
    private static final int REQ_GALLERY = 301;
    private interface IconCb { void onIcon(Bitmap b); }
    private IconCb pendingIcon;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        styleBars();
        if (b == null) CrashHandler.checkLastRun(this);
        lv = findViewById(R.id.lvProjects);
        emptyView = findViewById(R.id.emptyView);
        topBar = findViewById(R.id.topBar);
        actionRow = findViewById(R.id.actionRow);
        searchBar = findViewById(R.id.searchBar);
        etSearch = findViewById(R.id.etSearch);

        // the list: grouped by day, newest first, "Today" / "Earlier" - the mockup's render()
        adapter = new ProjectListAdapter(this);
        adapter.setListener(new ProjectListAdapter.Listener() {
            @Override public void onProjectOpen(Project p) { openProject(p); }
            @Override public void onProjectMore(Project p, View anchor) { projectMenu(p, anchor); }
        });
        lv.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(this));
        lv.setAdapter(adapter);

        findViewById(R.id.fabNew).setOnClickListener(v -> createMenu());
        if (android.os.Build.VERSION.SDK_INT >= 33 && !Prefs.bool(this, "asked_notif", false)) {
            Prefs.put(this, "asked_notif", true);
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 12);
        }
        findViewById(R.id.btnNewEmpty).setOnClickListener(v -> newProjectDialog());
        // The hamburger is app-level navigation only; creation lives on the + FAB.
        findViewById(R.id.ibMenu).setOnClickListener(v -> appMenu());
        findViewById(R.id.ibSearchToggle).setOnClickListener(v -> {
            View bar = findViewById(R.id.searchBar);
            boolean show = bar.getVisibility() != View.VISIBLE;
            bar.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) findViewById(R.id.etSearch).requestFocus();
        });
        setupSearch();
    }


    /** Live filter over the loaded projects - the mockup's filter(). */
    private void setupSearch() {
        etSearch = findViewById(R.id.etSearch);
        if (etSearch == null) return;
        etSearch.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) {
                adapter.setQuery(c == null ? "" : c.toString());
                updateEmpty();
            }
            @Override public void afterTextChanged(android.text.Editable e) { }
        });
    }

    private void updateEmpty() {
        if (emptyView != null) emptyView.setVisibility(adapter.isEmpty() ? View.VISIBLE : View.GONE);
    }

    /** The mockup's search(on): the action row folds away and the field slides in. */
    private void openSearch(final boolean on) {
        searchBar = findViewById(R.id.searchBar);
        actionRow = findViewById(R.id.actionRow);
        etSearch = findViewById(R.id.etSearch);
        if (searchBar == null) return;
        if (on) {
            searchBar.setVisibility(View.VISIBLE);
            if (actionRow != null) actionRow.setVisibility(View.GONE);
            searchBar.setAlpha(0f);
            searchBar.setTranslationX(UI.dp(this, 16));
            searchBar.animate().alpha(1f).translationX(0f).setDuration(280)
                    .setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f))
                    .start();
            etSearch.postDelayed(new Runnable() {
                @Override public void run() { etSearch.requestFocus(); showKeyboard(etSearch); }
            }, 60);
        } else {
            etSearch.setText("");
            etSearch.clearFocus();
            hideKeyboard();
            adapter.setQuery("");
            updateEmpty();
            searchBar.animate().alpha(0f).translationX(UI.dp(this, 16)).setDuration(200)
                    .withEndAction(new Runnable() {
                        @Override public void run() { searchBar.setVisibility(View.GONE); }
                    }).start();
            if (actionRow != null) actionRow.setVisibility(View.VISIBLE);
        }
    }

    private void showKeyboard(View v) {
        android.view.inputmethod.InputMethodManager im =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.showSoftInput(v, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
    }

    private void hideKeyboard() {
        android.view.inputmethod.InputMethodManager im =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(getWindow().getDecorView().getWindowToken(), 0);
    }

    /** Telegram channel shown in the trial strip and in the first-run note. */
    private static final String TELEGRAM = "https://t.me/Ahmaed_dev1";


    private void openTelegram() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(TELEGRAM)));
        } catch (Exception e) {
            UI.copy(this, Res.s(R.string.support_telegram), TELEGRAM);
            UI.toast(this, Res.s(R.string.no_browser_found_link_copied));
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (!Perm.hasStorage(this)) {
            showPermissionDialog();
        } else {
            if (permDialog != null) { permDialog.dismiss(); permDialog = null; }
            Project.baseDir().mkdirs();
            reload();
        }
    }

    private void showPermissionDialog() {
        if (permDialog != null && permDialog.isShowing()) return;
        permDialog = UI.dialog(this).setTitle(Res.s(R.string.storage_access_needed))
                .setMessage(Res.s(R.string.app_saves_your_projects_and_built_apks_in_storage_emulated_0))
                .setCancelable(false)
                .setPositiveButton(Res.s(R.string.allow), null)
                .create();
        permDialog.show();
        permDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Perm.requestStorage(MainActivity.this, REQ_STORAGE); }
        });
    }

    @Override protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_GALLERY && res == RESULT_OK && data != null && data.getData() != null && pendingIcon != null) {
            Bitmap b = GalleryPicker.decode(this, data.getData(), 1024);
            if (b == null) UI.toast(this, Res.s(R.string.cannot_read_that_image));
            else pendingIcon.onIcon(b);
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (Perm.hasStorage(this)) onResume();
    }

    private void reload() {
        new Thread(new Runnable() {
            @Override public void run() {
                final List<Project> list = ProjectStore.list();
                ui(new Runnable() {
                    @Override public void run() {
                        allProjects.clear();
                        allProjects.addAll(list);
                        projects.clear();
                        projects.addAll(list);
                        adapter.submit(allProjects);
                        updateEmpty();
                                                emptyView.setVisibility(projects.isEmpty() ? View.VISIBLE : View.GONE);
                    }
                });
            }
        }).start();
    }

    private void openProject(Project p) {
        Intent i = new Intent(this, IdeActivity.class);
        i.putExtra("root", p.root.getAbsolutePath());
        startActivity(i);
    }

    // ------------------------------------------------------------------ FAB menu (creation only)

    /**
     * The + button: creation actions only. Anything that is not "put a project on this screen"
     * belongs in the hamburger menu (appMenu), never here.
     */
    private void createMenu() {
        new MenuSheet(this)
                .add(0, R.drawable.ic_add, Res.s(R.string.new_project), Res.s(R.string.new_project_hint))
                .add(1, R.drawable.ic_import, Res.s(R.string.import_project), Res.s(R.string.import_project_hint))
                .add(5, R.drawable.mi_archive, Res.s(R.string.import_archive), Res.s(R.string.import_archive_hint))
                .add(2, R.drawable.ic_git, Res.s(R.string.clone_repository), Res.s(R.string.clone_repository_hint))
                .show(findViewById(R.id.fabNew), id -> {
                    if (id == 0) newProjectDialog();
                    else if (id == 1) importProject();
                    else if (id == 5) importZip();
                    else if (id == 2) cloneDialog();
                });
    }

    // ------------------------------------------------------------------ Hamburger menu (app level)

    /**
     * The top-bar hamburger: app-level destinations only — Settings, Store, About, support.
     * Anchored on the hamburger itself so the sheet opens where the user tapped.
     * The only home for Settings: it is deliberately not in the bottom bar.
     */
    private void appMenu() {
        new MenuSheet(this)
                .add(0, R.drawable.ic_settings, Res.s(R.string.settings))
                .add(1, R.drawable.ic_web, Res.s(R.string.nav_store), Res.s(R.string.explore_projects_hint))
                .add(2, R.drawable.mi_info, Res.s(R.string.about))
                .divider()
                .add(3, R.drawable.ic_telegram, Res.s(R.string.support_telegram))
                .show(findViewById(R.id.ibMenu), id -> {
                    if (id == 0) startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                    else if (id == 1) startActivity(new Intent(MainActivity.this, com.ahmaeddev.studio.store.StoreActivity.class));
                    else if (id == 2) aboutDialog();
                    else openTelegram();
                });
    }

    /** About: there is no AboutActivity in this project, so it is a dialog over the current screen. */
    private void aboutDialog() {
        String pkg = getPackageName();
        String version;
        try {
            version = getPackageManager().getPackageInfo(pkg, 0).versionName;
        } catch (Exception e) {
            version = "1.0";
        }
        UI.dialog(this)
                .setTitle(Res.s(R.string.about))
                .setMessage(pkg + "  " + version + "\n\n" + Res.s(R.string.support_telegram) + ":\n" + TELEGRAM)
                .setPositiveButton(Res.s(R.string.support_telegram), (d, w) -> openTelegram())
                .setNegativeButton(Res.s(R.string.close), null)
                .show();
    }


    // ------------------------------------------------------------------ New project

    private Spinner spinner(String[] items, int sel) {
        Spinner s = new Spinner(this);
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items);
        s.setAdapter(a);
        s.setSelection(sel);
        return s;
    }

    private LinearLayout field(String label, View input) {
        LinearLayout l = UI.vbox(this);
        TextView t = UI.label(this, label, 11, true);
        t.setPadding(0, UI.dp(this, 16), 0, UI.dp(this, 6));
        l.addView(t);
        l.addView(input);
        return l;
    }

    private void newProjectDialog() { projectDialog(null); }

    /** The same form creates a project (edit == null) or edits an existing one. */
    /** Template contributed by an enabled plugin, chosen in the new-project dialog. */
    private com.ahmaeddev.studio.plugins.Plugins.Template pendingPluginTemplate;

    private void projectDialog(final Project edit) {
        final boolean editing = edit != null;
        final Templates.Options o = new Templates.Options();
        o.minSdk = editing ? edit.minSdk : Prefs.num(this, Prefs.DEF_MIN_SDK, 21);
        o.targetSdk = editing ? edit.targetSdk : Prefs.num(this, Prefs.DEF_TARGET_SDK, 34);
        o.iconRadius = editing ? edit.iconRadius : Prefs.num(this, Prefs.DEF_RADIUS, 22);
        final String prefix = Prefs.str(this, Prefs.PKG_PREFIX, "com.example");
        final Bitmap[] iconBmp = {editing ? IconUtil.loadProjectIcon(this, edit.resDir, edit.workDir()) : IconUtil.loadDefault(this)};
        final boolean[] customIcon = {false};

        ScrollView sv = new ScrollView(this);
        LinearLayout form = UI.vbox(this);
        form.setPaddingRelative(UI.dp(this, 20), UI.dp(this, 6), UI.dp(this, 20), UI.dp(this, 14));
        sv.addView(form);

        final EditText name = UI.input(this, Res.s(R.string.my_app), editing ? edit.name : "");
        final EditText appName = UI.input(this, Res.s(R.string.app_name_shown_on_the_launcher), editing ? edit.appName : "");
        final EditText pkg = UI.input(this, prefix + ".myapp", editing ? edit.packageName : prefix + ".myapp");
        form.addView(field(Res.s(R.string.project_name), name));
        form.addView(field(Res.s(R.string.app_name), appName));
        form.addView(field(Res.s(R.string.package_id), pkg));
        final boolean[] touched = {editing, editing};   // when editing, never auto-fill the other fields
        appName.addTextChangedListener(new SimpleWatcher() {
            @Override public void after(String s) { if (appName.hasFocus()) touched[0] = true; }
        });
        pkg.addTextChangedListener(new SimpleWatcher() {
            @Override public void after(String s) { if (pkg.hasFocus()) touched[1] = true; }
        });
        name.addTextChangedListener(new SimpleWatcher() {
            @Override public void after(String s) {
                if (!touched[0]) appName.setText(s);
                if (!touched[1]) {
                    String id = s.toLowerCase().replaceAll("[^a-z0-9]", "");
                    if (id.isEmpty() || Character.isDigit(id.charAt(0))) id = "app" + id;
                    pkg.setText(prefix + "." + id);
                }
            }
        });

        // icon
        LinearLayout iconRow = UI.hbox(this);
        iconRow.setPaddingRelative(0, UI.dp(this, 14), 0, 0);
        final ImageView preview = new ImageView(this);
        iconRow.addView(preview, new LinearLayout.LayoutParams(UI.dp(this, 64), UI.dp(this, 64)));
        LinearLayout iconCol = UI.vbox(this);
        iconCol.setPaddingRelative(UI.dp(this, 14), 0, 0, 0);
        final TextView radiusLabel = UI.label(this, "", 12, true);
        final SeekBar radius = new SeekBar(this);
        radius.setMax(50);
        radius.setProgress(o.iconRadius);
        iconCol.addView(UI.label(this, Res.s(editing ? R.string.app_icon : R.string.app_icon_default), 12, true));
        iconCol.addView(radiusLabel);
        iconCol.addView(radius, new LinearLayout.LayoutParams(UI.dp(this, 190), ViewGroup.LayoutParams.WRAP_CONTENT));
        iconRow.addView(iconCol);
        form.addView(iconRow);
        final Runnable updatePreview = new Runnable() {
            @Override public void run() {
                radiusLabel.setText(Res.s(R.string.icon_corner_radius_arg_1, radius.getProgress()));
                preview.setImageBitmap(IconUtil.rounded(iconBmp[0], 128, radius.getProgress()));
            }
        };
        radius.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) { updatePreview.run(); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        updatePreview.run();
        TextView gallery = UI.button(this, Res.s(R.string.pick_icon_from_gallery), true);
        form.addView(gallery);
        gallery.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                pendingIcon = new IconCb() {
                    @Override public void onIcon(Bitmap b) {
                        iconBmp[0] = b;
                        customIcon[0] = true;
                        updatePreview.run();
                    }
                };
                GalleryPicker.pick(MainActivity.this, REQ_GALLERY);
            }
        });
        LinearLayout iconBtns = UI.hbox(this);
        TextView pick = UI.button(this, Res.s(R.string.choose_from_files_2), false);
        TextView reset = UI.button(this, Res.s(R.string.use_default), false);
        iconBtns.addView(pick, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        iconBtns.addView(reset, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        form.addView(iconBtns);
        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                FilePicker.pickFile(MainActivity.this, "Choose icon image", android.os.Environment.getExternalStorageDirectory(),
                        new String[]{"png", "jpg", "jpeg", "webp"}, new FilePicker.Callback() {
                            @Override public void onPicked(File f) {
                                Bitmap bm = IconUtil.loadFile(f);
                                if (bm == null) { UI.toast(MainActivity.this, Res.s(R.string.cannot_read_image)); return; }
                                iconBmp[0] = bm;
                                customIcon[0] = true;
                                updatePreview.run();
                            }
                        });
            }
        });
        reset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                iconBmp[0] = IconUtil.loadDefault(MainActivity.this);
                customIcon[0] = editing;      // when editing, "Use default" is a real change
                updatePreview.run();
            }
        });

        // sdk
        // imported projects can use levels outside 21..34, so the list grows to include theirs
        final int sdkBase = Math.min(21, Math.min(o.minSdk, o.targetSdk));
        final int sdkTop = Math.max(34, Math.max(o.minSdk, o.targetSdk));
        final String[] sdkNames = new String[sdkTop - sdkBase + 1];
        for (int i = 0; i < sdkNames.length; i++) sdkNames[i] = String.valueOf(sdkBase + i);
        final Spinner minS = spinner(sdkNames, Math.max(0, Math.min(sdkNames.length - 1, o.minSdk - sdkBase)));
        final Spinner tgtS = spinner(sdkNames, Math.max(0, Math.min(sdkNames.length - 1, o.targetSdk - sdkBase)));
        LinearLayout sdkRow = UI.hbox(this);
        sdkRow.addView(field(Res.s(R.string.min_sdk), minS), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        sdkRow.addView(field(Res.s(R.string.target_sdk), tgtS), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        form.addView(sdkRow);
        form.addView(UI.label(this, Res.s(R.string.compile_api_34_set_automatically), 11, true));

        final int[] tplIndex = {0};
        final View[] tplCards = new View[Templates.NAMES.length];
        LinearLayout tplRow = UI.hbox(this);
        tplRow.setPaddingRelative(0, UI.dp(this, 4), 0, UI.dp(this, 4));
        final int[] tplIcons = {R.drawable.tpl_empty, R.drawable.tpl_counter, R.drawable.tpl_web, R.drawable.tpl_appcompat};
        final String[] tplNames = {Res.s(R.string.tpl_empty_name), Res.s(R.string.tpl_counter_name),
                Res.s(R.string.tpl_web_name), Res.s(R.string.tpl_appcompat_name)};
        final String[] tplHints = {Res.s(R.string.tpl_empty_hint), Res.s(R.string.tpl_counter_hint),
                Res.s(R.string.tpl_web_hint), Res.s(R.string.tpl_appcompat_hint)};
        for (int i = 0; i < tplNames.length; i++) {
            LinearLayout card = UI.vbox(this);
            card.setBackgroundResource(i == 0 ? R.drawable.bg_tpl_card_on : R.drawable.bg_tpl_card);
            card.setPaddingRelative(UI.dp(this, 6), UI.dp(this, 6), UI.dp(this, 6), UI.dp(this, 6));
            android.widget.ImageView img = new android.widget.ImageView(this);
            img.setImageResource(tplIcons[Math.min(i, tplIcons.length - 1)]);
            img.setAdjustViewBounds(true);
            img.setContentDescription(tplNames[i]);
            card.addView(img, new LinearLayout.LayoutParams(UI.dp(this, 104), UI.dp(this, 130)));
            TextView label = UI.label(this, tplNames[i], 12, false);
            label.setTypeface(Fonts.medium());
            label.setGravity(android.view.Gravity.START);
            label.setMaxLines(1);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setPaddingRelative(UI.dp(this, 2), UI.dp(this, 8), UI.dp(this, 2), 0);
            card.addView(label, new LinearLayout.LayoutParams(UI.dp(this, 104), ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView hint = UI.label(this, tplHints[i], 10.5f, true);
            hint.setMaxLines(2);
            hint.setPaddingRelative(UI.dp(this, 2), UI.dp(this, 3), UI.dp(this, 2), UI.dp(this, 2));
            card.addView(hint, new LinearLayout.LayoutParams(UI.dp(this, 104), ViewGroup.LayoutParams.WRAP_CONTENT));
            final int idx = i;
            card.setOnClickListener(v -> {
                tplIndex[0] = idx;
                pendingPluginTemplate = null;
                for (int k = 0; k < tplCards.length; k++) {
                    if (tplCards[k] == null) continue;
                    boolean on = k == idx;
                    tplCards[k].setBackgroundResource(on ? R.drawable.bg_tpl_card_on : R.drawable.bg_tpl_card);
                    ViewGroup g = (ViewGroup) tplCards[k];
                    for (int c = 1; c < g.getChildCount(); c++) g.getChildAt(c).setAlpha(on ? 1f : 0.7f);
                }
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMarginEnd(UI.dp(this, 10));
            tplCards[i] = card;
            tplRow.addView(card, clp);
        }
        final java.util.List<com.ahmaeddev.studio.plugins.Plugins.Template> pluginTpls =
                com.ahmaeddev.studio.plugins.Plugins.templates(this);
        pendingPluginTemplate = null;
        for (int i = 0; i < pluginTpls.size(); i++) {
            final com.ahmaeddev.studio.plugins.Plugins.Template tpl = pluginTpls.get(i);
            LinearLayout card = UI.vbox(this);
            card.setBackgroundResource(R.drawable.bg_tpl_card);
            card.setPaddingRelative(UI.dp(this, 6), UI.dp(this, 6), UI.dp(this, 6), UI.dp(this, 6));
            android.widget.ImageView img = new android.widget.ImageView(this);
            img.setImageResource(R.drawable.ic_plugin_tpl);
            img.setContentDescription(tpl.name);
            card.addView(img, new LinearLayout.LayoutParams(UI.dp(this, 104), UI.dp(this, 130)));
            TextView label = UI.label(this, tpl.name, 12, false);
            label.setTypeface(Fonts.medium());
            label.setMaxLines(1);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setPaddingRelative(UI.dp(this, 2), UI.dp(this, 8), UI.dp(this, 2), 0);
            card.addView(label, new LinearLayout.LayoutParams(UI.dp(this, 104), ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView hint = UI.label(this, Res.s(R.string.from_plugin_arg_1, tpl.plugin), 10.5f, true);
            hint.setMaxLines(2);
            hint.setPaddingRelative(UI.dp(this, 2), UI.dp(this, 3), UI.dp(this, 2), UI.dp(this, 2));
            card.addView(hint, new LinearLayout.LayoutParams(UI.dp(this, 104), ViewGroup.LayoutParams.WRAP_CONTENT));
            card.setOnClickListener(v -> {
                pendingPluginTemplate = tpl;
                tplIndex[0] = -1;
                for (int k = 0; k < tplCards.length; k++) {
                    if (tplCards[k] == null) continue;
                    tplCards[k].setBackgroundResource(R.drawable.bg_tpl_card);
                    ViewGroup g = (ViewGroup) tplCards[k];
                    for (int c = 1; c < g.getChildCount(); c++) g.getChildAt(c).setAlpha(0.7f);
                }
                card.setBackgroundResource(R.drawable.bg_tpl_card_on);
                label.setAlpha(1f);
                hint.setAlpha(1f);
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMarginEnd(UI.dp(this, 10));
            tplRow.addView(card, clp);
        }

        android.widget.HorizontalScrollView tplScroll = new android.widget.HorizontalScrollView(this);
        tplScroll.setHorizontalScrollBarEnabled(false);
        tplScroll.addView(tplRow);
        final Spinner tpl = spinner(Templates.NAMES, 0);   // kept for the selected index only
        final Spinner lang = spinner(Templates.LANGUAGES, 0);
        final String[] themeNames = {Res.s(R.string.theme_light), Res.s(R.string.theme_dark), Res.s(R.string.theme_light_nobar)};
        final String[] orientNames = {Res.s(R.string.orient_unspecified), Res.s(R.string.orient_portrait), Res.s(R.string.orient_landscape)};
        final Spinner theme = spinner(themeNames, 0);
        final Spinner orient = spinner(orientNames, 0);
        if (!editing) {       // template, language, theme and orientation only apply when a project is created
            form.addView(field(Res.s(R.string.template), tplScroll));
            form.addView(field(Res.s(R.string.language_label), lang));
            LinearLayout row2 = UI.hbox(this);
            row2.addView(field(Res.s(R.string.theme), theme), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row2.addView(field(Res.s(R.string.orientation), orient), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            form.addView(row2);
        }
        LinearLayout row3 = UI.hbox(this);
        final EditText vName = UI.input(this, "1.0", editing ? edit.versionName : "1.0");
        final EditText vCode = UI.numberInput(this, "1", editing ? edit.versionCode : 1);
        row3.addView(field(Res.s(R.string.version_name), vName), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row3.addView(field(Res.s(R.string.version_code), vCode), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        form.addView(row3);
        final Switch internet = new Switch(this);
        internet.setText(Res.s(R.string.internet_permission));
        internet.setTextColor(UI.color(this, R.attr.bText));
        internet.setPaddingRelative(0, UI.dp(this, 14), 0, UI.dp(this, 6));
        if (editing) internet.setChecked(ProjectEditor.hasInternet(edit.manifestFile));
        form.addView(internet);
        if (editing) form.addView(UI.label(this, Res.s(R.string.changing_the_package_id_moves_your_source_folders_and_rewrit), 11, true));

        final AlertDialog dlg = UI.dialog(this).setTitle(Res.s(editing ? R.string.edit_project : R.string.new_project)).setView(sv)
                .setPositiveButton(Res.s(editing ? R.string.save : R.string.create), null).setNegativeButton(Res.s(R.string.cancel), null).create();
        dlg.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String pn = name.getText().toString().trim();
                String an = appName.getText().toString().trim();
                String pk = pkg.getText().toString().trim();
                if (pn.isEmpty()) { name.setError("Required"); return; }
                if (an.isEmpty()) an = pn;
                if (!Pattern.matches("[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+", pk)) {
                    pkg.setError("Use a valid id like com.example.app"); return;
                }
                o.projectName = pn;
                o.appName = an;
                o.packageName = pk;
                o.minSdk = sdkBase + minS.getSelectedItemPosition();
                o.targetSdk = Math.max(o.minSdk, sdkBase + tgtS.getSelectedItemPosition());
                o.template = tplIndex[0];
                o.language = lang.getSelectedItemPosition();
                o.theme = theme.getSelectedItemPosition();
                o.orientation = orient.getSelectedItemPosition();
                o.versionName = vName.getText().toString().trim().isEmpty() ? "1.0" : vName.getText().toString().trim();
                try { o.versionCode = Integer.parseInt(vCode.getText().toString().trim()); } catch (Exception e) { o.versionCode = 1; }
                o.internet = internet.isChecked();
                o.iconRadius = radius.getProgress();
                o.icon = iconBmp[0];
                if (editing) {
                    boolean iconChanged = customIcon[0] || o.iconRadius != edit.iconRadius;
                    dlg.dismiss();
                    applyProjectEdit(edit, o, iconChanged);
                    return;
                }
                dlg.dismiss();
                createProject(o);
            }
        });
    }

    /** Applies the edit form to an existing project (off the UI thread; a package change touches many files). */
    private void applyProjectEdit(final Project p, final Templates.Options o, final boolean iconChanged) {
        final File parent = p.root.getParentFile();
        final String newFolder = ProjectEditor.newFolderName(p.root.getName(), o.projectName);
        final File newRoot = newFolder == null ? p.root : new File(parent, newFolder);
        if (newFolder != null && newRoot.exists()) { UI.toast(this, "A project named \"" + newFolder + "\" already exists"); return; }
        final AlertDialog wait = busy("Saving changes…");
        new Thread(new Runnable() {
            @Override public void run() {
                String problem = null;
                String done = "Project updated";
                try {
                    p.detectLayout();
                    boolean wipeCache = false;
                    String oldPkg = ManifestMerger.packageOf(p.manifestFile);
                    if (oldPkg.isEmpty()) oldPkg = p.packageName;
                    if (!o.packageName.equals(oldPkg)) {
                        ProjectEditor.PackageResult r = ProjectEditor.changePackage(p.moduleDir(), p.srcRoot, p.javaDirs, oldPkg, o.packageName);
                        done = "Package changed in " + r.filesRewritten + " file" + (r.filesRewritten == 1 ? "" : "s");
                        wipeCache = true;
                    }
                    p.packageName = o.packageName;
                    if (!ProjectEditor.setAppName(p.resDir, o.appName)) done += " (app name string not found, edit the label in the manifest)";
                    p.appName = o.appName;
                    p.versionName = o.versionName;
                    p.versionCode = o.versionCode;
                    p.minSdk = o.minSdk;
                    p.targetSdk = o.targetSdk;
                    ProjectEditor.syncGradle(p.moduleDir(), p.minSdk, p.targetSdk, p.versionCode, p.versionName);
                    ProjectEditor.setInternet(p.manifestFile, o.internet);
                    if (iconChanged && o.icon != null) {
                        IconUtil.writeProjectIcon(o.icon, p.resDir, p.workDir(), o.iconRadius);
                        p.iconRadius = o.iconRadius;
                    }
                    if (newFolder != null) wipeCache = true;
                    if (wipeCache) ProjectEditor.clearBuildCache(p.workDir());
                    p.save();
                    if (newFolder != null && !p.root.renameTo(newRoot)) {
                        problem = "Your changes were saved, but the folder could not be renamed to \"" + newFolder + "\".";
                    }
                } catch (Exception e) {
                    problem = "Could not save: " + e.getMessage();
                }
                final String msg = problem;
                final String ok = done;
                ui(new Runnable() {
                    @Override public void run() {
                        wait.dismiss();
                        reload();
                        if (msg != null) UI.message(MainActivity.this, Res.s(R.string.edit_project), msg); else UI.toast(MainActivity.this, ok);
                    }
                });
            }
        }).start();
    }

    private void createProject(final Templates.Options o) {
        final AlertDialog wait = busy("Creating project…");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final Project p = Templates.create(MainActivity.this, o);
                    if (pendingPluginTemplate != null) {
                        com.ahmaeddev.studio.plugins.Plugins.applyTemplate(p, pendingPluginTemplate, o.packageName);
                        pendingPluginTemplate = null;
                    }
                    ui(new Runnable() { @Override public void run() { wait.dismiss(); openProject(p); } });
                } catch (final Exception e) {
                    ui(new Runnable() { @Override public void run() { wait.dismiss(); UI.message(MainActivity.this, Res.s(R.string.could_not_create_project), String.valueOf(e)); } });
                }
            }
        }).start();
    }

    // ------------------------------------------------------------------ Import

    private void importProject() {
        FilePicker.pickFolder(this, "Select a project folder", android.os.Environment.getExternalStorageDirectory(),
                new FilePicker.Callback() {
                    @Override public void onPicked(final File dir) {
                        final File base = Project.baseDir();
                        if (dir.getParentFile() != null && dir.getParentFile().equals(base)) { openProject(Project.load(dir)); return; }
                        if (FileUtil.isInside(base, dir) && !dir.equals(base)) { openProject(Project.load(dir)); return; }
                        final EditText nm = UI.input(MainActivity.this, Res.s(R.string.project_name), dir.getName());
                        UI.dialog(MainActivity.this).setTitle(Res.s(R.string.import_project))
                                .setMessage(Res.s(R.string.the_folder_will_be_copied_to_arg_1, base.getAbsolutePath()))
                                .setView(wrap(nm))
                                .setNegativeButton(Res.s(R.string.cancel), null)
                                .setPositiveButton(Res.s(R.string.import_1), new android.content.DialogInterface.OnClickListener() {
                                    @Override public void onClick(android.content.DialogInterface d, int w) {
                                        doImport(dir, nm.getText().toString());
                                    }
                                }).show();
                    }
                });
    }

    /** Import an archive: .zip, .caproj, or any zip that contains a project folder. */
    private void importZip() {
        FilePicker.pickFile(this, Res.s(R.string.import_archive), android.os.Environment.getExternalStorageDirectory(),
                new String[]{"zip", "caproj", "apk"}, new FilePicker.Callback() {
                    @Override public void onPicked(final File file) {
                        final AlertDialog wait = busy(Res.s(R.string.importing));
                        new Thread(new Runnable() {
                            @Override public void run() {
                                try {
                                    File tmp = new File(getCacheDir(), "unzip-" + System.currentTimeMillis());
                                    tmp.mkdirs();
                                    FileUtil.unzip(file, tmp);
                                    File proj = findProjectRoot(tmp);
                                    if (proj == null) throw new java.io.IOException(Res.s(R.string.no_project_in_archive));
                                    String name = proj.getName().isEmpty() ? file.getName().replaceAll("\\.[^.]+$", "") : proj.getName();
                                    final File src = proj;
                                    final String nm = name;
                                    ui(new Runnable() { @Override public void run() {
                                        wait.dismiss();
                                        final EditText e = UI.input(MainActivity.this, Res.s(R.string.project_name), nm);
                                        UI.dialog(MainActivity.this).setTitle(Res.s(R.string.import_project))
                                                .setView(wrap(e))
                                                .setNegativeButton(Res.s(R.string.cancel), null)
                                                .setPositiveButton(Res.s(R.string.import_1), (d, w) ->
                                                        doImport(src, e.getText().toString().trim()))
                                                .show();
                                    }});
                                } catch (final Exception ex) {
                                    ui(new Runnable() { @Override public void run() {
                                        wait.dismiss();
                                        UI.message(MainActivity.this, Res.s(R.string.import_failed), String.valueOf(ex.getMessage()));
                                    }});
                                }
                            }
                        }).start();
                    }
                });
    }

    /** The folder inside an extracted archive that actually is the project. */
    private static File findProjectRoot(File dir) {
        File[] kids = dir.listFiles();
        if (kids == null) return null;
        for (File k : kids) {
            if (k.isFile() && (k.getName().equals("AndroidManifest.xml") || k.getName().equals("settings.gradle")
                    || k.getName().equals("settings.gradle.kts") || k.getName().equals("build.gradle"))) return dir;
        }
        for (File k : kids) {
            if (!k.isDirectory()) continue;
            File found = findProjectRoot(k);
            if (found != null) return found;
        }
        return null;
    }

    private void doImport(final File src, final String name) {
        final AlertDialog wait = busy("Importing…");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    File dst = ProjectStore.uniqueRoot(name.isEmpty() ? src.getName() : name);
                    FileUtil.copy(src, dst);
                    final Project p = Project.load(dst);
                    ui(new Runnable() { @Override public void run() { wait.dismiss(); openProject(p); } });
                } catch (final Exception e) {
                    ui(new Runnable() { @Override public void run() { wait.dismiss(); UI.message(MainActivity.this, Res.s(R.string.import_failed), String.valueOf(e)); } });
                }
            }
        }).start();
    }

    // ------------------------------------------------------------------ Clone

    private void cloneDialog() {
        LinearLayout form = UI.vbox(this);
        form.setPaddingRelative(UI.dp(this, 20), UI.dp(this, 4), UI.dp(this, 20), 0);
        final EditText url = UI.input(this, Res.s(R.string.https_github_com_user_repo_git), "");
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        final EditText dir = UI.input(this, Res.s(R.string.project_directory_name), "");
        final EditText branch = UI.input(this, Res.s(R.string.branch_optional), "");
        final boolean[] edited = {false};
        dir.addTextChangedListener(new SimpleWatcher() {
            @Override public void after(String s) { if (dir.hasFocus()) edited[0] = true; }
        });
        url.addTextChangedListener(new SimpleWatcher() {
            @Override public void after(String s) { if (!edited[0]) dir.setText(s.trim().isEmpty() ? "" : GitHelper.repoName(s)); }
        });
        form.addView(field(Res.s(R.string.repository_url), url));
        form.addView(field(Res.s(R.string.directory_name), dir));
        form.addView(field(Res.s(R.string.branch), branch));
        form.addView(UI.label(this, Res.s(R.string.private_repo_add_your_username_and_token_in_settings_git), 11, true));

        final AlertDialog dlg = UI.dialog(this).setTitle(Res.s(R.string.clone_repository)).setView(form)
                .setPositiveButton(Res.s(R.string.clone), null).setNegativeButton(Res.s(R.string.cancel), null).create();
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String u = url.getText().toString().trim();
                if (u.isEmpty()) { url.setError("Required"); return; }
                String n = dir.getText().toString().trim();
                if (n.isEmpty()) n = GitHelper.repoName(u);
                dlg.dismiss();
                doClone(u, n, branch.getText().toString());
            }
        });
    }

    private void doClone(final String url, String name, final String branch) {
        final File target = ProjectStore.uniqueRoot(name);
        final AlertDialog wait = busy("Cloning " + GitHelper.repoName(url) + "…");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    GitHelper.clone(url, target, branch, Prefs.str(MainActivity.this, Prefs.GIT_USER, ""),
                            Prefs.str(MainActivity.this, Prefs.GIT_TOKEN, ""));
                    final Project p = Project.load(target);
                    ui(new Runnable() { @Override public void run() { wait.dismiss(); openProject(p); } });
                } catch (final Throwable e) {
                    FileUtil.deleteRecursive(target);
                    ui(new Runnable() { @Override public void run() { wait.dismiss(); UI.message(MainActivity.this, Res.s(R.string.clone_failed), String.valueOf(e.getMessage())); } });
                }
            }
        }).start();
    }

    // ------------------------------------------------------------------ project menu

    private void projectMenu(final Project p, final View anchor) {
        new com.ahmaeddev.studio.core.MenuSheet(this)
                .header(p.name)
                .add(0, R.drawable.mi_folder_open, Res.s(R.string.open))
                .add(1, R.drawable.mi_edit, Res.s(R.string.edit_project))
                .add(2, R.drawable.mi_rename, Res.s(R.string.rename))
                .add(3, R.drawable.mi_copy, Res.s(R.string.duplicate))
                .divider()
                .add(4, R.drawable.mi_download, Res.s(R.string.export_as_zip))
                .add(5, R.drawable.mi_info, Res.s(R.string.project_info))
                .divider()
                .danger(6, R.drawable.ic_delete, Res.s(R.string.delete))
                .show(anchor, new com.ahmaeddev.studio.core.MenuSheet.Pick() {
                    @Override public void on(int id) {
                        switch (id) {
                            case 0: openProject(p); break;
                            case 1: projectDialog(p); break;
                            case 2: renameProject(p); break;
                            case 3: duplicateProject(p); break;
                            case 4: exportProject(p); break;
                            case 5: infoProject(p); break;
                            case 6: deleteProject(p); break;
                        }
                    }
                });
    }

    private void renameProject(final Project p) {
        final EditText e = UI.input(this, Res.s(R.string.project_name), p.name);
        UI.dialog(this).setTitle(Res.s(R.string.rename_project)).setView(wrap(e)).setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.rename), new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        String n = Project.sanitize(e.getText().toString());
                        File dst = new File(Project.baseDir(), n);
                        if (dst.exists()) { UI.toast(MainActivity.this, Res.s(R.string.a_project_with_that_name_exists)); return; }
                        if (!p.root.renameTo(dst)) { UI.toast(MainActivity.this, Res.s(R.string.rename_failed)); return; }
                        reload();
                    }
                }).show();
    }

    private void duplicateProject(final Project p) {
        final AlertDialog wait = busy("Duplicating…");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    FileUtil.copy(p.root, ProjectStore.uniqueRoot(p.name + "_copy"));
                } catch (Exception ignored) { }
                ui(new Runnable() { @Override public void run() { wait.dismiss(); reload(); } });
            }
        }).start();
    }

    private void exportProject(final Project p) {
        FilePicker.pickFolder(this, "Export ZIP to…", android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
                new FilePicker.Callback() {
                    @Override public void onPicked(final File dest) {
                        final AlertDialog wait = busy("Creating ZIP…");
                        new Thread(new Runnable() {
                            @Override public void run() {
                                String msg;
                                try {
                                    File z = FileUtil.unique(new File(dest, p.name + ".zip"));
                                    FileUtil.zipDir(p.root, z, false);
                                    msg = "Saved: " + z.getAbsolutePath();
                                } catch (Exception e) { msg = "Export failed: " + e.getMessage(); }
                                final String m = msg;
                                ui(new Runnable() { @Override public void run() { wait.dismiss(); UI.toastLong(MainActivity.this, m); } });
                            }
                        }).start();
                    }
                });
    }

    private void infoProject(Project p) {
        String s = "Path: " + p.root.getAbsolutePath()
                + "\nApp name: " + p.appName
                + "\nPackage: " + p.packageName
                + "\nVersion: " + p.versionName + " (" + p.versionCode + ")"
                + "\nMin / Target SDK: " + p.minSdk + " / " + p.targetSdk
                + "\nLibraries: " + p.dependencies.size()
                + "\nSize: " + FileUtil.human(FileUtil.sizeOf(p.root))
                + "\nAPK: " + (p.apkFile().isFile() ? FileUtil.human(p.apkFile().length()) : "not built yet");
        UI.message(this, p.name, s);
    }

    private void deleteProject(final Project p) {
        UI.dialog(this).setTitle(Res.s(R.string.delete_project))
                .setMessage("\"" + p.name + "\" and all of its files will be permanently deleted.")
                .setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.delete), new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        new Thread(new Runnable() {
                            @Override public void run() {
                                FileUtil.deleteRecursive(p.root);
                                ui(new Runnable() { @Override public void run() { reload(); } });
                            }
                        }).start();
                    }
                }).show();
    }

    // ------------------------------------------------------------------ helpers

    private View wrap(View v) {
        LinearLayout l = UI.vbox(this);
        l.setPaddingRelative(UI.dp(this, 20), UI.dp(this, 4), UI.dp(this, 20), 0);
        l.addView(v);
        return l;
    }

    private AlertDialog busy(String msg) {
        LinearLayout l = UI.hbox(this);
        l.setPaddingRelative(UI.dp(this, 24), UI.dp(this, 20), UI.dp(this, 24), UI.dp(this, 20));
        l.addView(new ProgressBar(this), new LinearLayout.LayoutParams(UI.dp(this, 36), UI.dp(this, 36)));
        TextView t = UI.label(this, msg, 15, false);
        t.setPaddingRelative(UI.dp(this, 16), 0, 0, 0);
        l.addView(t);
        AlertDialog d = UI.dialog(this).setView(l).setCancelable(false).create();
        d.show();
        return d;
    }

    abstract static class SimpleWatcher implements TextWatcher {
        abstract void after(String s);
        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void afterTextChanged(Editable e) { after(e.toString()); }
    }
}
