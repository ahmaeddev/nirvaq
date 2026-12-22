package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.widget.EditText;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

public class TemplatesActivity extends AppCompatActivity {

    /** English, left to right, on every device: the interface never mirrors. */
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(com.ahmaeddev.studio.core.Locales.wrap(base));
    }

    private TemplateAdapter adapter;
    private RecyclerView list;
    private View none, chipAll, chipViews, chipCompose;
    private String category = "all";
    private String query = "";
    private boolean first = true;

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        setContentView(R.layout.activity_templates);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        none = findViewById(R.id.tplNone);
        chipAll = findViewById(R.id.chipAll);
        chipViews = findViewById(R.id.chipViews);
        chipCompose = findViewById(R.id.chipCompose);

        list = findViewById(R.id.tplList);
        list.setLayoutManager(new GridLayoutManager(this, getResources().getInteger(R.integer.tpl_cols)));
        list.setLayoutAnimation(AnimationUtils.loadLayoutAnimation(this, R.anim.layout_rise));
        adapter = new TemplateAdapter(t -> {
            Intent i = new Intent(this, CreateProjectActivity.class);
            i.putExtra("template", t.id);
            startActivity(i);
        });
        list.setAdapter(adapter);

        chipAll.setOnClickListener(v -> setCategory("all"));
        chipViews.setOnClickListener(v -> setCategory("views"));
        chipCompose.setOnClickListener(v -> setCategory("compose"));

        EditText q = findViewById(R.id.tplSearch);
        q.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable e) {
                query = e.toString();
                apply();
            }
        });
        setCategory("all");
    }

    private void setCategory(String c) {
        category = c;
        chipAll.setSelected("all".equals(c));
        chipViews.setSelected("views".equals(c));
        chipCompose.setSelected("compose".equals(c));
        apply();
    }

    private void apply() {
        java.util.List<Template> l = TemplateCatalog.filter(category, query);
        adapter.submitList(l);
        none.setVisibility(l.isEmpty() ? View.VISIBLE : View.GONE);
        if (first) {
            first = false;
            list.scheduleLayoutAnimation();
        }
    }
}
