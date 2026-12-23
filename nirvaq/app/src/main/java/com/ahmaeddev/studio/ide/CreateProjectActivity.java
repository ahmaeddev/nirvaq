package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;

import com.ahmaeddev.studio.build.GitHelper;
import com.ahmaeddev.studio.core.Locales;
import com.ahmaeddev.studio.core.Perm;

import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public class CreateProjectActivity extends AppCompatActivity {

    /** English, left to right, on every device: the interface never mirrors. */
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Locales.wrap(base));
    }

    static final int[] API = {21, 23, 24, 26, 28, 29, 30, 31, 33, 34, 35, 36, 37};
    static final String[] VER = {"5.0", "6.0", "7.0", "8.0", "9", "10", "11", "12", "13", "14", "15", "16", "17"};
    static final String[] NAME = {"Lollipop", "Marshmallow", "Nougat", "Oreo", "Pie",
            "Android 10", "Android 11", "Android 12", "Android 13", "Android 14", "Android 15",
            "Android 16", "Android 17"};

    private static final Pattern PKG = Pattern.compile("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$");

    private Template template;
    private ScrollView scroll;
    private EditText appName, pkg, location, verName, verCode;
    private ImageView iconPreview;
    private View btnIconReset, langKotlin, langJava, javaLogo;
    private TextView javaNote, sdkHint;
    private LinearLayout sdkRow, summaryRow;
    private Spinner spTarget, spCompile;
    private SwitchCompat swKts, swVb, swGit;
    private View rowVb;

    private int minIdx = 2, targetIdx = 11, compileIdx = 11;
    private boolean kotlin = true;
    private boolean pkgDirty = false, autoSetting = false, permAsked = false;
    private Bitmap iconBmp;

    private final ActivityResultLauncher<String> pickImage =
            registerForActivityResult(new ActivityResultContracts.GetContent(), this::onImage);

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        setContentView(R.layout.activity_create);
        template = TemplateCatalog.byId(getIntent().getStringExtra("template"));
        minIdx = Prefs.defMinIdx();
        targetIdx = Prefs.defTargetIdx();
        compileIdx = targetIdx;

        scroll = findViewById(R.id.scroll);
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        ((TextView) findViewById(R.id.tplName)).setText(template.name + " \u00B7 " + template.tag);

        head(R.id.headProject, "Project", R.drawable.ic_box);
        head(R.id.headSdk, "Android SDK", R.drawable.ic_android);
        head(R.id.headVersion, "Version", R.drawable.ic_tag);
        head(R.id.headLang, "Language", R.drawable.ic_code);
        head(R.id.headBuild, "Build options", R.drawable.ic_set);

        bindProject();
        bindSdk();
        bindVersion();
        bindLanguage();
        bindOptions();

        View create = findViewById(R.id.btnCreate);
        create.setOnClickListener(v -> create());
        Ui.press(create, create, 0.97f);
        updateSummary();
    }

    private void head(int id, String title, int icon) {
        View h = findViewById(id);
        ((TextView) h.findViewById(R.id.headTitle)).setText(title);
        ((ImageView) h.findViewById(R.id.headIcon)).setImageResource(icon);
    }

    // ---- sections ------------------------------------------------------------------------

    private void bindProject() {
        appName = findViewById(R.id.appName);
        pkg = findViewById(R.id.pkg);
        location = findViewById(R.id.location);
        iconPreview = findViewById(R.id.iconPreview);
        btnIconReset = findViewById(R.id.btnIconReset);

        location.setText(Prefs.location());
        pkg.setText(autoPackage(""));

        watch(appName, R.id.err_appName);
        watch(pkg, R.id.err_pkg);
        watch(location, R.id.err_location);

        appName.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void afterTextChanged(Editable e) {
                if (!pkgDirty) {
                    autoSetting = true;
                    pkg.setText(autoPackage(e.toString()));
                    autoSetting = false;
                }
                updateSummary();
            }
        });
        pkg.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void afterTextChanged(Editable e) {
                if (!autoSetting) pkgDirty = true;
            }
        });

        View.OnClickListener pick = v -> pickImage.launch("image/*");
        findViewById(R.id.btnIcon).setOnClickListener(pick);
        findViewById(R.id.iconBox).setOnClickListener(pick);
        Ui.press(findViewById(R.id.iconBox), findViewById(R.id.iconBox), 0.94f);
        btnIconReset.setOnClickListener(v -> {
            iconBmp = null;
            iconPreview.setImageResource(R.drawable.ic_launcher_fg);
            iconPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
            btnIconReset.setVisibility(View.GONE);
        });
    }

    private static String autoPackage(String name) {
        String s = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (s.isEmpty()) s = "myapplication";
        if (Character.isDigit(s.charAt(0))) s = "app" + s;
        return Prefs.pkgPrefix() + "." + s;
    }

    private void onImage(Uri uri) {
        if (uri == null) return;
        Bitmap b = Icons.decode(this, uri);
        if (b == null) {
            Ui.snack(this, "Couldn\u2019t read that image");
            return;
        }
        iconBmp = b;
        iconPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iconPreview.setImageBitmap(b);
        btnIconReset.setVisibility(View.VISIBLE);
    }

    private void bindSdk() {
        head(R.id.rowTarget, R.id.rsBadge, "Target SDK", "Newest Android version you test on", R.drawable.ic_bolt, 0);
        head(R.id.rowCompile, R.id.rsBadge, "Compile SDK", "API level used to compile", R.drawable.ic_build, 1);
        sdkRow = findViewById(R.id.sdkRow);
        sdkHint = findViewById(R.id.sdkHint);
        LayoutInflater in = LayoutInflater.from(this);
        for (int i = 0; i < API.length; i++) {
            final int idx = i;
            View t = in.inflate(R.layout.item_sdk_tile, sdkRow, false);
            ((TextView) t.findViewById(R.id.sdkVer)).setText(VER[i]);
            ((TextView) t.findViewById(R.id.sdkName)).setText(i < 5 ? NAME[i] : "Android");
            ((TextView) t.findViewById(R.id.sdkApi)).setText("API " + API[i]);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) t.getLayoutParams();
            lp.setMarginEnd(Ui.dp(this, 10));
            t.setOnClickListener(v -> {
                minIdx = idx;
                markTiles();
                updateSummary();
                clearSdkError();
            });
            Ui.press(t, t, 0.94f);
            sdkRow.addView(t);
        }
        markTiles();

        spTarget = spinner(R.id.rowTarget, targetIdx, i -> {
            targetIdx = i;
            updateSummary();
            clearSdkError();
        });
        spCompile = spinner(R.id.rowCompile, compileIdx, i -> {
            compileIdx = i;
            updateSummary();
            clearSdkError();
        });
    }

    private void markTiles() {
        for (int i = 0; i < sdkRow.getChildCount(); i++) sdkRow.getChildAt(i).setSelected(i == minIdx);
        sdkHint.setText("Runs on Android " + VER[minIdx] + " and newer (API " + API[minIdx] + "+)");
    }

    private interface IntCb {
        void on(int i);
    }

    private void head(int rowId, int badgeId, String label, String hint, int icon, int colorIdx) {
        View r = findViewById(rowId);
        ((TextView) r.findViewById(R.id.rsLabel)).setText(label);
        ((TextView) r.findViewById(R.id.rsHint)).setText(hint);
        ImageView b = r.findViewById(badgeId);
        int col = Ui.BADGE[colorIdx];
        b.setImageResource(icon);
        b.setColorFilter(col);
        b.setBackground(Ui.round(Ui.alpha(col, 0.16f), 10, this));
    }

    private Spinner spinner(int rowId, int selected, IntCb cb) {
        Spinner sp = findViewById(rowId).findViewById(R.id.rsSpinner);
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < API.length; i++) labels.add("API " + API[i] + " \u2014 Android " + VER[i]);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, R.layout.spinner_item, labels);
        ad.setDropDownViewResource(R.layout.spinner_dropdown);
        sp.setAdapter(ad);
        sp.setSelection(selected, false);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                cb.on(pos);
            }

            @Override
            public void onNothingSelected(AdapterView<?> p) {}
        });
        return sp;
    }

    private void bindVersion() {
        verName = findViewById(R.id.verName);
        verCode = findViewById(R.id.verCode);
        verName.setText("1.0.0");
        verCode.setText("1");
        watch(verName, R.id.err_verName);
        watch(verCode, R.id.err_verCode);
        TextWatcher w = new SimpleWatcher() {
            @Override
            public void afterTextChanged(Editable e) {
                updateSummary();
            }
        };
        verName.addTextChangedListener(w);
        verCode.addTextChangedListener(w);
        findViewById(R.id.codeMinus).setOnClickListener(v -> stepCode(-1));
        findViewById(R.id.codePlus).setOnClickListener(v -> stepCode(1));
    }

    private void stepCode(int d) {
        int cur = parseCode();
        if (cur < 0) cur = 1;
        int next = Math.max(1, cur + d);
        verCode.setText(String.valueOf(next));
        verCode.setSelection(verCode.getText().length());
    }

    private int parseCode() {
        try {
            return Integer.parseInt(verCode.getText().toString().trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void bindLanguage() {
        langKotlin = findViewById(R.id.langKotlin);
        langJava = findViewById(R.id.langJava);
        javaLogo = findViewById(R.id.javaLogo);
        javaNote = findViewById(R.id.javaNote);
        langKotlin.setOnClickListener(v -> setLanguage(true));
        langJava.setOnClickListener(v -> {
            if (!template.isCompose()) setLanguage(false);
        });
        Ui.press(langKotlin, langKotlin, 0.96f);
        Ui.press(langJava, langJava, 0.96f);
        if (template.isCompose()) {
            langJava.setEnabled(false);
            langJava.setAlpha(0.45f);
            javaNote.setText("Not available with Compose");
        }
        setLanguage(Prefs.defKotlin() || template.isCompose());
    }

    private void setLanguage(boolean k) {
        kotlin = k;
        langKotlin.setSelected(k);
        langJava.setSelected(!k);
        updateSummary();
    }

    private void bindOptions() {
        View kts = findViewById(R.id.rowKts), vb = findViewById(R.id.rowVb), git = findViewById(R.id.rowGit);
        rowVb = vb;
        swKts = option(kts, "Kotlin DSL", "Use build.gradle.kts files", R.drawable.ic_kotlin, Prefs.defKts());
        swVb = option(vb, "View Binding", "Type-safe access to XML views", R.drawable.ic_layers, Prefs.defViewBinding());
        swGit = option(git, "Git repository", "Initialise a repository and first commit", R.drawable.ic_git, Prefs.defGit());
        if (template.isCompose()) {
            swVb.setChecked(false);
            rowVb.setVisibility(View.GONE);
        }
    }

    private SwitchCompat option(View row, String title, String desc, int icon, boolean on) {
        ((TextView) row.findViewById(R.id.rwTitle)).setText(title);
        ((TextView) row.findViewById(R.id.rwDesc)).setText(desc);
        ((ImageView) row.findViewById(R.id.rwIcon)).setImageResource(icon);
        SwitchCompat sw = row.findViewById(R.id.rwSwitch);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener((b, c) -> updateSummary());
        row.setOnClickListener(v -> sw.toggle());
        return sw;
    }

    // ---- summary -------------------------------------------------------------------------

    private void updateSummary() {
        if (summaryRow == null) summaryRow = findViewById(R.id.summaryRow);
        if (swGit == null) return; // still binding
        summaryRow.removeAllViews();
        String n = appName.getText().toString().trim();
        add(n.isEmpty() ? "Untitled" : n, true);
        add(kotlin ? "Kotlin" : "Java", false);
        add("Min " + API[minIdx], false);
        add("Target " + API[targetIdx], false);
        add("v" + verName.getText().toString().trim() + " (" + verCode.getText().toString().trim() + ")", false);
        if (swKts.isChecked()) add("Kotlin DSL", false);
        if (swVb.isChecked() && rowVb.getVisibility() == View.VISIBLE) add("View Binding", false);
        if (swGit.isChecked()) add("Git", false);
    }

    private void add(String text, boolean strong) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12);
        t.setTypeface(Ui.font(this, strong ? 600 : 500));
        t.setTextColor(ContextCompat.getColor(this, strong ? R.color.text : R.color.text2));
        t.setBackgroundResource(R.drawable.bg_chip);
        int h = Ui.dp(this, 10), v = Ui.dp(this, 6);
        t.setPadding(h, v, h, v);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(Ui.dp(this, 6));
        summaryRow.addView(t, lp);
    }

    // ---- validation ----------------------------------------------------------------------

    private abstract static class SimpleWatcher implements TextWatcher {
        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
    }

    private void watch(final EditText f, final int errId) {
        f.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void afterTextChanged(Editable e) {
                f.setBackgroundResource(R.drawable.bg_input);
                findViewById(errId).setVisibility(View.GONE);
            }
        });
    }

    private View firstError;

    private void error(EditText f, int errId, String msg) {
        f.setBackgroundResource(R.drawable.bg_input_error);
        TextView e = findViewById(errId);
        e.setText(msg);
        e.setVisibility(View.VISIBLE);
        e.setAlpha(0f);
        e.animate().alpha(1f).setDuration(180).start();
        Sheets.shake(f);
        if (firstError == null) firstError = f;
    }

    private void clearSdkError() {
        findViewById(R.id.err_sdk).setVisibility(View.GONE);
    }

    private boolean validate() {
        firstError = null;
        boolean ok = true;

        if (appName.getText().toString().trim().isEmpty()) {
            error(appName, R.id.err_appName, "Enter an app name");
            ok = false;
        }
        String pk = pkg.getText().toString().trim();
        if (!PKG.matcher(pk).matches()) {
            error(pkg, R.id.err_pkg, "Use lowercase segments like com.example.app");
            ok = false;
        }
        if (location.getText().toString().trim().isEmpty()) {
            error(location, R.id.err_location, "Choose where to save the project");
            ok = false;
        }
        TextView sdkErr = findViewById(R.id.err_sdk);
        if (API[minIdx] > API[targetIdx]) {
            sdkErr.setText("Minimum SDK can\u2019t be higher than the target SDK");
        } else if (API[targetIdx] > API[compileIdx]) {
            sdkErr.setText("Target SDK can\u2019t be higher than the compile SDK");
        } else {
            sdkErr.setText("");
        }
        if (sdkErr.getText().length() > 0) {
            sdkErr.setVisibility(View.VISIBLE);
            if (firstError == null) firstError = sdkErr;
            ok = false;
        }
        if (verName.getText().toString().trim().isEmpty()) {
            error(verName, R.id.err_verName, "Enter a version name");
            ok = false;
        }
        if (parseCode() < 1) {
            error(verCode, R.id.err_verCode, "Version code must be a whole number, 1 or more");
            ok = false;
        }
        if (!ok && firstError != null) {
            firstError.requestRectangleOnScreen(new Rect(0, 0, firstError.getWidth(), firstError.getHeight()), false);
        }
        return ok;
    }

    // ---- create --------------------------------------------------------------------------

    private void create() {
        if (!validate()) return;
        String name = appName.getText().toString().trim();

        // The project is written to the location on screen, so the app has to be able to write there.
        final String dirBase = location.getText().toString().trim();
        final File dir = new File(dirBase);
        if (!Perm.files(this) && !Perm.writable(dir.isDirectory() ? dir : dir.getParentFile())) {
            if (permAsked) {
                Sheets.info(this, "Storage access needed",
                        "The project cannot be written to " + dirBase + " without file access.");
                return;
            }
            permAsked = true;
            Sheets.confirm(this, "Storage access needed",
                    "Projects are written to " + dirBase + ", which is outside the app's own folder.\n\nOn the next"
                            + " screen allow \u201cAll files access\u201d for NIRVAQ IDE so the engine can create and build"
                            + " the project folder.", "Allow", false, () -> Perms.ask(this, this::create));
            return;
        }

        Project p = new Project();
        p.id = ProjectRepo.newId();
        p.name = name;
        p.pkg = pkg.getText().toString().trim();
        p.language = kotlin ? "Kotlin" : "Java";
        p.git = swGit.isChecked();
        p.branch = p.git ? "main" : "";
        p.status = Project.READY;
        p.opened = System.currentTimeMillis();
        p.tile = Math.abs(name.hashCode()) % Ui.TILE.length;
        p.glyph = template.glyph;
        p.templateId = template.id;
        p.minSdk = API[minIdx];
        p.targetSdk = API[targetIdx];
        p.compileSdk = API[compileIdx];
        p.versionName = verName.getText().toString().trim();
        p.versionCode = parseCode();
        String base = location.getText().toString().trim();
        p.location = base + (base.endsWith("/") ? "" : "/") + name.replace(' ', '_');
        p.kts = swKts.isChecked();
        p.viewBinding = swVb.isChecked() && !template.isCompose();
        if (iconBmp != null) {
            p.hasIcon = true;
            p.iconStamp = System.currentTimeMillis();
            Icons.save(this, p.id, iconBmp);
        }
        ProjectRepo.get().add(p);

        if (p.git) {
            // A real repository, written here: JGit creates .git and records the first commit.
            // JGit must not run on the main thread: it asks the platform for a host name (a network
            // call, NetworkOnMainThreadException) and it writes files. So the whole thing runs on a
            // worker, and whatever it throws comes back as a message on the next screen.
            final File root = Engine.root(this, p);
            final Project proj = p;
            Ui.snack(this, "Creating the repository");
            new Thread(() -> {
                String branch = "main";
                String err = null;
                try {
                    branch = GitHelper.init(root, "main");
                    GitHelper.commit(root, "Initial commit", Prefs.commitName(), Prefs.commitEmail());
                } catch (Throwable t) {
                    LogStore.e("Git", "init failed", t);
                    branch = "";
                    err = GitHelper.describe(t)
                            + "\n\nThe project itself was created; you can initialise the repository from"
                            + " Project settings.";
                }
                final String b = branch, e2 = err;
                runOnUiThread(() -> {
                    if (e2 == null) {
                        proj.branch = b;
                    } else {
                        proj.git = false;
                        proj.branch = "";
                    }
                    ProjectRepo.get().update(proj);
                    Intent i = new Intent(this, MainActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    i.putExtra("created", proj.name);
                    if (e2 != null) i.putExtra("gitError", e2);
                    startActivity(i);
                    finish();
                });
            }, "git-init").start();
            return;
        }

        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("created", name);
        startActivity(i);
        finish();
    }

}
