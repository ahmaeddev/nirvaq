package com.ahmaeddev.studio;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;

import com.ahmaeddev.studio.newui.Template;
import com.ahmaeddev.studio.newui.TemplateCatalog;

import java.io.InputStream;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Screen 2 of 3: the project config screen (mockup {@code #config}).
 *
 * <p>Everything the mockup's {@code create(t)} builds is inflated once from
 * {@code activity_project_config.xml}; this class binds the template-dependent parts (title,
 * subtitle, the Java segment for Compose templates, defaults) and reproduces the submit handler
 * including all five validation rules.</p>
 *
 * <p>On success the screen returns {@link #RESULT_OK} with the project settings as extras
 * ({@link #RESULT_NAME} and friends) and finishes, which is the mockup's
 * {@code show(null)} + {@code add(...)} hand-off. The caller decides how to persist and open
 * the project.</p>
 */
public class ProjectConfigActivity extends AppCompatActivity {

    public static final String EXTRA_TEMPLATE_ID = "com.ahmaeddev.studio.extra.template_id";
    public static final String EXTRA_TEMPLATE_INDEX = "com.ahmaeddev.studio.extra.template_index";

    /** Result extras - the mockup's {@code cfg} object plus the name/package/language. */
    public static final String RESULT_NAME = "name";
    public static final String RESULT_PACKAGE = "package";
    public static final String RESULT_LOCATION = "location";
    public static final String RESULT_MIN_SDK = "min_sdk";
    public static final String RESULT_TARGET_SDK = "target_sdk";
    public static final String RESULT_COMPILE_SDK = "compile_sdk";
    public static final String RESULT_VERSION_NAME = "version_name";
    public static final String RESULT_VERSION_CODE = "version_code";
    public static final String RESULT_KOTLIN_DSL = "kotlin_dsl";
    public static final String RESULT_GIT = "git";
    public static final String RESULT_LANGUAGE = "language";
    public static final String RESULT_TEMPLATE_ID = "template_id";
    /** The picked app icon, already centre-cropped to 192x192 (null when none). */
    public static final String RESULT_ICON = "icon";

    /** The mockup's SDK table: API level + Android version name. */
    private static final int[] SDK_API = {21, 23, 24, 26, 28, 29, 30, 31, 33, 34, 35, 36, 37};
    private static final String[] SDK_VERSION = {
            "5.0", "6.0", "7.0", "8.0", "9", "10", "11", "12", "13", "14", "15", "16", "17"
    };
    private static final int DEFAULT_MIN_SDK = 24;
    private static final int DEFAULT_TARGET_SDK = 36;
    private static final int DEFAULT_COMPILE_SDK = 36;

    /** {@code ^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$} - lower case, at least one dot. */
    private static final Pattern PACKAGE_PATTERN =
            Pattern.compile("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$");
    /** {@code ^[1-9]\d*$} - whole number, no leading zero, at least 1. */
    private static final Pattern VERSION_CODE_PATTERN = Pattern.compile("^[1-9]\\d*$");

    /** The centre-crop the mockup's canvas pipeline produces. */
    private static final int ICON_SIZE = 192;

    private NestedScrollView cBody;
    private TextView tvConfigTitle;
    private TextView tvConfigDesc;

    private FrameLayout pick;
    private ImageView ivPickIcon;
    private ImageView ivPickImage;
    private Button rm;
    private TextView eImg;

    private EditText nm;
    private EditText pk;
    private EditText loc;
    private TextView eNm;
    private TextView ePk;
    private TextView eLoc;

    private Spinner minSdk;
    private Spinner targetSdk;
    private Spinner compileSdk;
    private TextView eSdk;

    private EditText vn;
    private EditText vc;
    private TextView eVer;

    private Button segKotlin;
    private Button segJava;
    private View swKts;
    private View swGit;
    private SwitchCompat kts;
    private SwitchCompat git;

    private Template template;

    private Bitmap icon;
    private boolean javaSelected;
    /** Set once the user types in the package field - auto-fill stops permanently. */
    private boolean pkgTouched;
    private boolean settingPackage;

    private final ActivityResultLauncher<String> pickImage =
            registerForActivityResult(new ActivityResultContracts.GetContent(),
                    new ActivityResultCallback<Uri>() {
                        @Override public void onActivityResult(Uri uri) {
                            if (uri != null) onImageResult(uri);
                        }
                    });

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_project_config);
        styleBars();
        bindViews();
        setupSdkSpinners();
        setupFields();
        setupLanguage();
        setupSwitches();
        setupIconPicker();

        ImageButton back = findViewById(R.id.ibBack);
        if (back != null) back.setOnClickListener(v -> finish());

        View create = findViewById(R.id.create);
        if (create != null) create.setOnClickListener(v -> onCreateProjectClicked());

        template = resolveTemplate();
        bindTemplate(template);
    }

    // ------------------------------------------------------------------ binding

    private void bindViews() {
        cBody = findViewById(R.id.cBody);
        tvConfigTitle = findViewById(R.id.tvConfigTitle);
        tvConfigDesc = findViewById(R.id.tvConfigDesc);

        pick = findViewById(R.id.pick);
        ivPickIcon = findViewById(R.id.ivPickIcon);
        ivPickImage = findViewById(R.id.ivPickImage);
        rm = findViewById(R.id.rm);
        eImg = findViewById(R.id.eImg);

        nm = findViewById(R.id.nm);
        pk = findViewById(R.id.pk);
        loc = findViewById(R.id.loc);
        eNm = findViewById(R.id.eNm);
        ePk = findViewById(R.id.ePk);
        eLoc = findViewById(R.id.eLoc);

        minSdk = findViewById(R.id.min);
        targetSdk = findViewById(R.id.target);
        compileSdk = findViewById(R.id.compile);
        eSdk = findViewById(R.id.eSdk);

        vn = findViewById(R.id.vn);
        vc = findViewById(R.id.vc);
        eVer = findViewById(R.id.eVer);

        segKotlin = findViewById(R.id.segKotlin);
        segJava = findViewById(R.id.segJava);
        swKts = findViewById(R.id.swKts);
        swGit = findViewById(R.id.swGit);
        kts = findViewById(R.id.kts);
        git = findViewById(R.id.git);
    }

    private Template resolveTemplate() {
        Intent in = getIntent();
        if (in != null) {
            String id = in.getStringExtra(EXTRA_TEMPLATE_ID);
            if (id != null && !id.isEmpty()) return TemplateCatalog.byId(this, id);
            int index = in.getIntExtra(EXTRA_TEMPLATE_INDEX, -1);
            if (index >= 0) return TemplateCatalog.byPreview(this, index);
        }
        return TemplateCatalog.byId(this, null);
    }

    /** {@code create(t)}: title, subtitle, and the Compose-only differences. */
    private void bindTemplate(Template t) {
        if (t == null) return;
        if (tvConfigTitle != null) tvConfigTitle.setText(t.name);
        if (tvConfigDesc != null) tvConfigDesc.setText(t.desc);

        // Compose templates omit the Java segment entirely, leaving Kotlin as the only option.
        if (segJava != null) segJava.setVisibility(t.isCompose() ? View.GONE : View.VISIBLE);
        if (t.isCompose()) selectLanguage(segKotlin);

        setImg(null);
        if (cBody != null) cBody.scrollTo(0, 0);
    }

    // ------------------------------------------------------------------ SDK selects

    private void setupSdkSpinners() {
        String[] labels = new String[SDK_API.length];
        for (int i = 0; i < SDK_API.length; i++) {
            labels[i] = getString(R.string.ide_sdk_option, SDK_API[i], SDK_VERSION[i]);
        }
        ArrayAdapter<String> adapter =
                new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);

        applySdkAdapter(minSdk, adapter, DEFAULT_MIN_SDK);
        applySdkAdapter(targetSdk, adapter, DEFAULT_TARGET_SDK);
        applySdkAdapter(compileSdk, adapter, DEFAULT_COMPILE_SDK);
    }

    private void applySdkAdapter(Spinner spinner, ArrayAdapter<String> adapter,
                                 int defaultApi) {
        if (spinner == null) return;
        spinner.setAdapter(adapter);
        spinner.setSelection(indexOfApi(defaultApi));
    }

    private static int indexOfApi(int api) {
        for (int i = 0; i < SDK_API.length; i++) {
            if (SDK_API[i] == api) return i;
        }
        return 0;
    }

    private static int apiOf(Spinner spinner) {
        if (spinner == null) return 0;
        int pos = spinner.getSelectedItemPosition();
        if (pos < 0 || pos >= SDK_API.length) return 0;
        return SDK_API[pos];
    }

    // ------------------------------------------------------------------ fields

    private void setupFields() {
        if (nm != null) {
            nm.addTextChangedListener(new Watcher() {
                @Override public void afterTextChanged(Editable s) {
                    if (pkgTouched || pk == null) return;
                    settingPackage = true;
                    pk.setText(derivePackage(s == null ? "" : s.toString()));
                    settingPackage = false;
                }
            });
        }
        if (pk != null) {
            pk.addTextChangedListener(new Watcher() {
                @Override public void afterTextChanged(Editable s) {
                    if (!settingPackage) pkgTouched = true;
                }
            });
        }
    }

    /**
     * {@code 'com.example.' + name.toLowerCase().replace(/[^a-z0-9]/g,'').replace(/^[0-9]+/,'')},
     * falling back to {@code app}; an empty name clears the field.
     */
    static String derivePackage(String name) {
        String trimmed = name.trim();
        if (trimmed.isEmpty()) return "";
        String slug = trimmed.toLowerCase(Locale.US).replaceAll("[^a-z0-9]", "");
        slug = slug.replaceAll("^[0-9]+", "");
        if (slug.isEmpty()) slug = "app";
        return "com.example." + slug;
    }

    // ------------------------------------------------------------------ language segment

    private void setupLanguage() {
        if (segKotlin != null) segKotlin.setOnClickListener(v -> selectLanguage(segKotlin));
        if (segJava != null) segJava.setOnClickListener(v -> selectLanguage(segJava));
        selectLanguage(segKotlin);
    }

    /** {@code .seg .sel} swap: purely visual, the value is read back at submit. */
    private void selectLanguage(Button selected) {
        if (selected == null) return;
        javaSelected = selected == segJava;
        styleSegment(segKotlin, !javaSelected);
        styleSegment(segJava, javaSelected);
    }

    private void styleSegment(Button button, boolean selected) {
        if (button == null) return;
        button.setBackgroundResource(selected
                ? R.drawable.ide_bg_seg_selected
                : R.drawable.ide_bg_seg_unselected);
        int fg = ContextCompat.getColor(this,
                selected ? R.color.on_accent : R.color.ide_text2);
        button.setTextColor(fg);
        button.setCompoundDrawableTintList(ColorStateList.valueOf(fg));
    }

    // ------------------------------------------------------------------ switches

    private void setupSwitches() {
        if (swKts != null && kts != null) {
            swKts.setOnClickListener(v -> kts.setChecked(!kts.isChecked()));
        }
        if (swGit != null && git != null) {
            swGit.setOnClickListener(v -> git.setChecked(!git.isChecked()));
        }
    }

    // ------------------------------------------------------------------ icon picker

    private void setupIconPicker() {
        if (pick != null) {
            pick.setOnClickListener(v -> onPickIcon());
            pick.setClipToOutline(true);
        }
        if (rm != null) rm.setOnClickListener(v -> setImg(null));
    }

    private void onPickIcon() {
        try {
            pickImage.launch("image/*");
        } catch (Exception e) {
            showImageError();
        }
    }

    private void onImageResult(Uri uri) {
        Bitmap cropped = centerCropToPng(uri, ICON_SIZE);
        if (cropped == null) {
            showImageError();
            return;
        }
        setImg(cropped);
    }

    /**
     * The mockup's canvas pipeline: centre-square crop to 192x192 and re-encode as PNG.
     * Here the result stays a {@link Bitmap} in memory - a data URL is a web-only carrier.
     */
    private Bitmap centerCropToPng(Uri source, int size) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            InputStream first = getContentResolver().openInputStream(source);
            if (first == null) return null;
            try {
                BitmapFactory.decodeStream(first, null, bounds);
            } finally {
                first.close();
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            int sample = 1;
            int shortest = Math.min(bounds.outWidth, bounds.outHeight);
            while (shortest / (sample * 2) >= size) sample *= 2;

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            InputStream second = getContentResolver().openInputStream(source);
            if (second == null) return null;
            Bitmap decoded;
            try {
                decoded = BitmapFactory.decodeStream(second, null, options);
            } finally {
                second.close();
            }
            if (decoded == null) return null;

            int side = Math.min(decoded.getWidth(), decoded.getHeight());
            int left = (decoded.getWidth() - side) / 2;
            int top = (decoded.getHeight() - side) / 2;

            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            canvas.drawBitmap(decoded,
                    new Rect(left, top, left + side, top + side),
                    new Rect(0, 0, size, size),
                    paint);
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    /** {@code setImg(u)}: swaps the preview, toggles the dashed border and shows Remove image. */
    private void setImg(Bitmap bitmap) {
        icon = bitmap;
        if (eImg != null) {
            eImg.setText(null);
            eImg.setVisibility(View.GONE);
        }
        if (ivPickImage != null) {
            if (bitmap == null) {
                ivPickImage.setImageDrawable(null);
                ivPickImage.setVisibility(View.GONE);
            } else {
                ivPickImage.setImageBitmap(bitmap);
                ivPickImage.setVisibility(View.VISIBLE);
            }
        }
        if (ivPickIcon != null) {
            ivPickIcon.setVisibility(bitmap == null ? View.VISIBLE : View.GONE);
        }
        if (rm != null) rm.setVisibility(bitmap == null ? View.GONE : View.VISIBLE);
        if (pick != null) {
            pick.setBackgroundResource(bitmap == null
                    ? R.drawable.ide_bg_pick
                    : R.drawable.ide_bg_pick_solid);
        }
    }

    private void showImageError() {
        setImg(null);
        if (eImg != null) {
            eImg.setText(R.string.ide_err_image_unreadable);
            eImg.setVisibility(View.VISIBLE);
        }
    }

    // ------------------------------------------------------------------ submit

    private void onCreateProjectClicked() {
        View first = validate();
        if (first != null) {
            scrollToFirstError(first);
            return;
        }

        Intent out = new Intent();
        out.putExtra(RESULT_NAME, text(nm));
        out.putExtra(RESULT_PACKAGE, text(pk));
        out.putExtra(RESULT_LOCATION, text(loc));
        out.putExtra(RESULT_MIN_SDK, apiOf(minSdk));
        out.putExtra(RESULT_TARGET_SDK, apiOf(targetSdk));
        out.putExtra(RESULT_COMPILE_SDK, apiOf(compileSdk));
        out.putExtra(RESULT_VERSION_NAME, text(vn));
        out.putExtra(RESULT_VERSION_CODE, text(vc));
        out.putExtra(RESULT_KOTLIN_DSL, kts == null || kts.isChecked());
        out.putExtra(RESULT_GIT, git == null || git.isChecked());
        out.putExtra(RESULT_LANGUAGE, javaSelected ? "Java" : "Kotlin");
        out.putExtra(RESULT_TEMPLATE_ID, template == null ? "" : template.id);
        if (icon != null) out.putExtra(RESULT_ICON, icon);
        setResult(RESULT_OK, out);
        finish();
    }

    /**
     * All five checks run on every submit - no early return - and the first failing error slot
     * is returned so the caller can scroll to it.
     */
    private View validate() {
        View first = null;

        // 1. app name
        first = check(first, eNm, text(nm).isEmpty(), R.string.ide_err_app_name);
        // 2. package
        first = check(first, ePk, !PACKAGE_PATTERN.matcher(text(pk)).matches(),
                R.string.ide_err_package);
        // 3. save location
        first = check(first, eLoc, text(loc).isEmpty(), R.string.ide_err_location);
        // 4. SDK ordering: min > target wins over target > compile
        int minApi = apiOf(minSdk);
        int targetApi = apiOf(targetSdk);
        int compileApi = apiOf(compileSdk);
        boolean sdkBad = minApi > targetApi || targetApi > compileApi;
        first = check(first, eSdk, sdkBad, minApi > targetApi
                ? R.string.ide_err_sdk_min
                : R.string.ide_err_sdk_target);
        // 5. version name + code
        String versionName = text(vn);
        boolean versionBad = versionName.isEmpty()
                || !VERSION_CODE_PATTERN.matcher(text(vc)).matches();
        first = check(first, eVer, versionBad, versionName.isEmpty()
                ? R.string.ide_err_version_name
                : R.string.ide_err_version_code);

        return first;
    }

    /** Refreshes one error slot and remembers the first failing one. */
    private View check(View first, TextView slot, boolean bad, int message) {
        if (slot == null) return first;
        if (bad) {
            slot.setText(message);
            slot.setVisibility(View.VISIBLE);
            return first == null ? slot : first;
        }
        slot.setText(null);
        slot.setVisibility(View.INVISIBLE);
        return first;
    }

    /** {@code scrollIntoView({block:'center'})} - instant, not smooth. */
    private void scrollToFirstError(final View target) {
        if (cBody == null) return;
        cBody.post(new Runnable() {
            @Override public void run() {
                int[] targetLoc = new int[2];
                int[] bodyLoc = new int[2];
                target.getLocationInWindow(targetLoc);
                cBody.getLocationInWindow(bodyLoc);
                int y = targetLoc[1] - bodyLoc[1]
                        + target.getHeight() / 2
                        - cBody.getHeight() / 2;
                cBody.scrollTo(0, Math.max(0, y));
            }
        });
    }

    private static String text(EditText field) {
        return field == null ? "" : field.getText().toString().trim();
    }

    private void styleBars() {
        getWindow().setStatusBarColor(ContextCompat.getColor(this, R.color.ide_bg));
        getWindow().setNavigationBarColor(ContextCompat.getColor(this, R.color.ide_bg));
    }

    /** TextWatcher with the two callbacks nobody uses left empty. */
    private abstract static class Watcher implements TextWatcher {
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
    }
}
