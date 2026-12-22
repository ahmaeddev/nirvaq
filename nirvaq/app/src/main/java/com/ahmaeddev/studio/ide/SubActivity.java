package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.appcompat.app.AppCompatActivity;

/** Shared shell for the secondary screens: top bar with back button, title and an optional action. */
public abstract class SubActivity extends AppCompatActivity {

    protected final Handler main = new Handler(Looper.getMainLooper());
    protected LinearLayout list;
    private SharedPreferences state;

    protected abstract int contentLayout();

    protected abstract String screenTitle();

    protected String screenSubtitle() {
        return null;
    }

    @DrawableRes
    protected int actionIcon() {
        return 0;
    }

    protected void onAction() {}

    protected abstract void onReady();

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        setContentView(R.layout.activity_sub);
        state = getSharedPreferences("nirvaq_state", MODE_PRIVATE);
        ((TextView) findViewById(R.id.subTitle)).setText(screenTitle());
        String sub = screenSubtitle();
        if (sub != null) {
            TextView t = findViewById(R.id.subSub);
            t.setText(sub);
            t.setVisibility(View.VISIBLE);
        }
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        int ai = actionIcon();
        if (ai != 0) {
            ImageButton b = findViewById(R.id.btnAction);
            b.setImageResource(ai);
            b.setVisibility(View.VISIBLE);
            b.setOnClickListener(v -> onAction());
            Ui.press(b, b, 0.88f);
        }
        ViewGroup content = findViewById(R.id.content);
        LayoutInflater.from(this).inflate(contentLayout(), content, true);
        list = findViewById(R.id.list);
        onReady();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ---- state ---------------------------------------------------------------------------

    protected boolean flag(String key, boolean def) {
        return state.getBoolean(key, def);
    }

    protected void setFlag(String key, boolean v) {
        state.edit().putBoolean(key, v).apply();
    }

    protected SharedPreferences prefs() {
        return state;
    }

    // ---- row helpers ---------------------------------------------------------------------

    protected void label(LinearLayout parent, String text) {
        View v = LayoutInflater.from(this).inflate(R.layout.item_section, parent, false);
        ((TextView) v.findViewById(R.id.label)).setText(text);
        v.findViewById(R.id.count).setVisibility(View.GONE);
        v.setPadding(Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 8));
        parent.addView(v);
    }

    protected View row(LinearLayout parent, @DrawableRes int icon, int colorIdx, String title, String sub) {
        View v = LayoutInflater.from(this).inflate(R.layout.item_row, parent, false);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        lp.bottomMargin = Ui.dp(this, 10);
        android.widget.ImageView tile = v.findViewById(R.id.rowTile);
        int col = Ui.TILE[colorIdx % Ui.TILE.length];
        tile.setImageResource(icon);
        tile.setColorFilter(col);
        tile.setBackground(Ui.round(Ui.alpha(col, 0.16f), 14, this));
        ((TextView) v.findViewById(R.id.rTitle)).setText(title);
        ((TextView) v.findViewById(R.id.rSub)).setText(sub);
        parent.addView(v);
        return v;
    }

    protected void pill(View row, String text, boolean primary) {
        TextView a = row.findViewById(R.id.rAction);
        a.setVisibility(View.VISIBLE);
        a.setText(text);
        a.setBackgroundResource(primary ? R.drawable.bg_pill : R.drawable.bg_pill_ghost);
        a.setTextColor(androidx.core.content.ContextCompat.getColor(this, primary ? R.color.accent : R.color.text2));
    }

    // ---- language and permissions --------------------------------------------------------

    /** English, left to right, on every device: the interface never mirrors. */
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(com.ahmaeddev.studio.core.Locales.wrap(base));
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] grants) {
        super.onRequestPermissionsResult(code, perms, grants);
        Perms.result(this, code);
    }

    @Override
    protected void onActivityResult(int code, int result, android.content.Intent data) {
        super.onActivityResult(code, result, data);
        Perms.result(this, code);
    }
}
