package com.ahmaeddev.studio;

import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.ahmaeddev.studio.newui.Template;
import com.ahmaeddev.studio.newui.TemplateAdapter;
import com.ahmaeddev.studio.newui.TemplateCatalog;

/**
 * Screen 1 of 3: the template gallery (mockup {@code #gallery}).
 *
 * <pre>
 * .sh      back arrow | "New project" + "Choose a template" | download icon
 * .tsearch "Search templates"
 * .chips   All | Views | Compose
 * .grid    2 columns of eight template cards (3 columns from 600dp wide)
 * </pre>
 *
 * <p>Tapping a card opens {@link ProjectConfigActivity} with that template. Back closes the
 * screen, which is the mockup's {@code show(null)} -> home.</p>
 *
 * <p>Launched from the home screen's "+" action; nothing else is needed to host it.</p>
 */
public class NewProjectActivity extends AppCompatActivity {

    /** 12dp gap between cards, per the mockup's {@code .grid{gap:12px}}. */
    private static final int GRID_GAP_DP = 12;

    private TemplateAdapter adapter;
    private EditText etTemplateSearch;
    private TextView tvNoTemplates;
    private Button chipAll;
    private Button chipViews;
    private Button chipCompose;

    private String category = TemplateCatalog.CAT_ALL;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_new_project);
        styleBars();

        etTemplateSearch = findViewById(R.id.etTemplateSearch);
        tvNoTemplates = findViewById(R.id.tvNoTemplates);
        chipAll = findViewById(R.id.chipAll);
        chipViews = findViewById(R.id.chipViews);
        chipCompose = findViewById(R.id.chipCompose);

        ImageButton back = findViewById(R.id.ibBack);
        if (back != null) back.setOnClickListener(v -> finish());

        ImageButton importZip = findViewById(R.id.ibImport);
        if (importZip != null) {
            // data-do="import": the mockup closes the gallery first (show(null)) and then opens
            // the import form over the home screen, so the gallery's own job here is to leave.
            importZip.setOnClickListener(v -> finish());
        }

        RecyclerView grid = findViewById(R.id.rvTemplates);
        if (grid != null) {
            boolean wide = getResources().getConfiguration().screenWidthDp >= 600;
            grid.setLayoutManager(new GridLayoutManager(this, wide ? 3 : 2));
            grid.addItemDecoration(new GridGap(dp(GRID_GAP_DP)));
            grid.setHasFixedSize(false);
            adapter = new TemplateAdapter(TemplateCatalog.all(this), this::openConfig);
            grid.setAdapter(adapter);
        }

        if (etTemplateSearch != null) {
            etTemplateSearch.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void afterTextChanged(Editable s) { filter(); }
            });
        }

        if (chipAll != null) chipAll.setOnClickListener(v -> selectCategory(TemplateCatalog.CAT_ALL));
        if (chipViews != null) chipViews.setOnClickListener(v -> selectCategory(TemplateCatalog.CAT_VIEWS));
        if (chipCompose != null) chipCompose.setOnClickListener(v -> selectCategory(TemplateCatalog.CAT_COMPOSE));

        // acts['new'] resets the screen before showing it: empty query, category "all".
        selectCategory(TemplateCatalog.CAT_ALL);
        filter();
    }

    /** Card tap -> {@code create(T[i])}: the config screen for this template. */
    private void openConfig(Template template) {
        Intent intent = new Intent(this, ProjectConfigActivity.class);
        intent.putExtra(ProjectConfigActivity.EXTRA_TEMPLATE_ID, template.id);
        intent.putExtra(ProjectConfigActivity.EXTRA_TEMPLATE_INDEX, template.preview);
        startActivity(intent);
    }

    /** Only one chip is ever selected - there is no "both" state. */
    private void selectCategory(String cat) {
        category = cat;
        styleChip(chipAll, TemplateCatalog.CAT_ALL.equals(cat));
        styleChip(chipViews, TemplateCatalog.CAT_VIEWS.equals(cat));
        styleChip(chipCompose, TemplateCatalog.CAT_COMPOSE.equals(cat));
    }

    private void styleChip(Button chip, boolean selected) {
        if (chip == null) return;
        chip.setBackgroundResource(selected
                ? R.drawable.ide_bg_chip_selected
                : R.drawable.ide_bg_chip);
        chip.setTextColor(ContextCompat.getColor(this,
                selected ? R.color.on_accent : R.color.ide_text2));
    }

    /** {@code gfilter()} - recompute the grid and toggle "No templates found". */
    private void filter() {
        String q = etTemplateSearch == null ? "" : etTemplateSearch.getText().toString();
        if (adapter != null) adapter.setFilter(category, q);
        boolean none = adapter == null || adapter.visibleCount() == 0;
        if (tvNoTemplates != null) {
            tvNoTemplates.setVisibility(none ? View.VISIBLE : View.GONE);
        }
    }

    private void styleBars() {
        getWindow().setStatusBarColor(ContextCompat.getColor(this, R.color.ide_bg));
        getWindow().setNavigationBarColor(ContextCompat.getColor(this, R.color.ide_bg));
    }

    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    /**
     * The mockup's 12px grid gap. Cards keep flush outer edges: the last column gets no right
     * gap, so the only spacing is between cards.
     */
    private static final class GridGap extends RecyclerView.ItemDecoration {

        private final int gap;

        GridGap(int gap) {
            this.gap = gap;
        }

        @Override public void getItemOffsets(Rect out, View view,
                                             RecyclerView parent,
                                             RecyclerView.State state) {
            int spanIndex = 0;
            int spanCount = 1;
            RecyclerView.LayoutParams lp =
                    (RecyclerView.LayoutParams) view.getLayoutParams();
            if (lp instanceof GridLayoutManager.LayoutParams) {
                spanIndex = ((GridLayoutManager.LayoutParams) lp).getSpanIndex();
            }
            RecyclerView.LayoutManager lm = parent.getLayoutManager();
            if (lm instanceof GridLayoutManager) {
                spanCount = ((GridLayoutManager) lm).getSpanCount();
            }
            out.left = 0;
            out.right = spanIndex == spanCount - 1 ? 0 : gap;
            out.top = 0;
            out.bottom = gap;
        }
    }
}
