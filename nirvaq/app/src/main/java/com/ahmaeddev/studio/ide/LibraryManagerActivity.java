package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.util.Locale;

public class LibraryManagerActivity extends SubActivity {

    // group:artifact, version, description, icon, default added
    private static final Object[][] LIBS = {
            {"androidx.core:core-ktx", "1.13.1", "Kotlin extensions for the platform", R.drawable.ide_ic_android, true},
            {"androidx.appcompat:appcompat", "1.7.0", "Backward compatible UI components", R.drawable.ic_widgets, true},
            {"com.google.android.material:material", "1.12.0", "Material Design components", R.drawable.ide_ic_palette, true},
            {"androidx.recyclerview:recyclerview", "1.3.2", "Efficient scrolling lists", R.drawable.ic_layers, false},
            {"androidx.constraintlayout:constraintlayout", "2.1.4", "Flexible layout manager", R.drawable.ic_dash, false},
            {"androidx.compose:compose-bom", "2024.09.00", "Jetpack Compose versions", R.drawable.ic_kotlin, false},
            {"androidx.room:room-runtime", "2.6.1", "SQLite object mapping", R.drawable.ic_box, false},
            {"androidx.lifecycle:lifecycle-viewmodel", "2.8.4", "Lifecycle aware state holders", R.drawable.ic_bolt, false},
            {"com.squareup.retrofit2:retrofit", "2.11.0", "Type-safe HTTP client", R.drawable.ic_cloud, false},
            {"com.squareup.okhttp3:okhttp", "4.12.0", "HTTP and HTTP/2 client", R.drawable.ic_link, false},
            {"io.coil-kt:coil", "2.7.0", "Image loading for Android", R.drawable.ide_ic_image, false},
            {"org.jetbrains.kotlinx:kotlinx-coroutines-android", "1.8.1", "Coroutines for Android", R.drawable.ide_ui_ic_code, false},
    };

    @Override protected int contentLayout() { return R.layout.content_list; }
    @Override protected String screenTitle() { return "Library Manager"; }
    @Override protected String screenSubtitle() { return "Dependencies for your projects"; }

    @Override
    protected void onReady() {
        LinearLayout slot = findViewById(R.id.headSlot);
        View head = LayoutInflater.from(this).inflate(R.layout.head_search, slot, false);
        slot.addView(head);
        EditText q = head.findViewById(R.id.headQuery);
        q.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) { build(e.toString()); }
        });
        build("");
    }

    private void build(String query) {
        list.removeAllViews();
        String q = query.trim().toLowerCase(Locale.ROOT);
        int shown = 0;
        for (int i = 0; i < LIBS.length; i++) {
            Object[] l = LIBS[i];
            String id = (String) l[0], ver = (String) l[1], desc = (String) l[2];
            if (!q.isEmpty() && !(id + " " + desc).toLowerCase(Locale.ROOT).contains(q)) continue;
            shown++;
            String name = id.substring(id.indexOf(':') + 1);
            View r = row(list, (Integer) l[3], i % 4, name, id.substring(0, id.indexOf(':')) + " \u00B7 " + ver);
            toggleRow(r, "lib_" + id, (Boolean) l[4], "Add", "Added", "Adding\u2026",
                    desc + " \u00B7 " + ver, "In dependencies \u00B7 " + ver, 1400);
        }
        if (shown == 0) {
            android.widget.TextView t = new android.widget.TextView(this);
            t.setText("No libraries found");
            t.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.text2));
            t.setTextSize(14);
            t.setPadding(0, Ui.dp(this, 48), 0, 0);
            t.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            list.addView(t);
        }
    }
}
