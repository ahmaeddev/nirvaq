package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Grouped settings rows (switch, choice, text, action) used by Settings and Project settings. */
public abstract class SettingsBase extends SubActivity {

    @Override
    protected int contentLayout() {
        return R.layout.content_list;
    }

    protected LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.bg_card);
        c.setClipToOutline(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 4);
        list.addView(c, lp);
        return c;
    }

    private View base(LinearLayout card, @DrawableRes int icon, int colorIdx, String title, String sub) {
        if (card.getChildCount() > 0) {
            View d = new View(this);
            d.setBackgroundColor(ContextCompat.getColor(this, R.color.line));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMarginStart(Ui.dp(this, 58));
            card.addView(d, lp);
        }
        View v = LayoutInflater.from(this).inflate(R.layout.item_setting, card, false);
        ImageView ic = v.findViewById(R.id.setIcon);
        int col = Ui.TILE[colorIdx % Ui.TILE.length];
        ic.setImageResource(icon);
        ic.setColorFilter(col);
        ic.setBackground(Ui.round(Ui.alpha(col, 0.16f), 10, this));
        ((TextView) v.findViewById(R.id.setTitle)).setText(title);
        if (sub != null) {
            TextView s = v.findViewById(R.id.setSub);
            s.setText(sub);
            s.setVisibility(View.VISIBLE);
        }
        card.addView(v);
        return v;
    }

    /** A plain row whose icon carries the colour of the thing it stands for (a language, a file kind). */
    protected View rowTinted(LinearLayout card, @DrawableRes int icon, int color, String title, String sub) {
        View v = base(card, icon, 0, title, sub);
        ImageView ic = v.findViewById(R.id.setIcon);
        ic.setImageResource(icon);
        ic.setColorFilter(color);
        ic.setBackground(Ui.round(Ui.alpha(color, 0.16f), 10, this));
        return v;
    }

    protected void sw(LinearLayout card, int icon, int c, String title, String sub, BooleanSupplier get,
                      Consumer<Boolean> set) {
        View v = base(card, icon, c, title, sub);
        SwitchCompat s = v.findViewById(R.id.setSwitch);
        s.setVisibility(View.VISIBLE);
        s.setChecked(get.getAsBoolean());
        v.setOnClickListener(x -> {
            boolean n = !s.isChecked();
            s.setChecked(n);
            set.accept(n);
        });
    }

    protected void choice(LinearLayout card, int icon, int c, String title, String[] labels, IntSupplier get,
                          IntConsumer set) {
        View v = base(card, icon, c, title, null);
        TextView val = v.findViewById(R.id.setValue);
        val.setVisibility(View.VISIBLE);
        v.findViewById(R.id.setChev).setVisibility(View.VISIBLE);
        val.setText(labels[Math.max(0, Math.min(labels.length - 1, get.getAsInt()))]);
        v.setOnClickListener(x -> Sheets.choice(this, title, labels, get.getAsInt(), i -> {
            set.accept(i);
            val.setText(labels[i]);
        }));
    }

    protected void text(LinearLayout card, int icon, int c, String title, String hint, Supplier<String> get,
                        Consumer<String> set, Sheets.Validator validator) {
        View v = base(card, icon, c, title, null);
        TextView val = v.findViewById(R.id.setValue);
        val.setVisibility(View.VISIBLE);
        v.findViewById(R.id.setChev).setVisibility(View.VISIBLE);
        Runnable paint = () -> {
            String t = get.get();
            val.setText(t == null || t.isEmpty() ? "Not set" : t);
        };
        paint.run();
        v.setOnClickListener(x -> Sheets.input(this, title, hint, get.get(), "Save", validator, t -> {
            set.accept(t);
            paint.run();
        }));
    }

    protected void action(LinearLayout card, int icon, int c, String title, String sub, boolean danger, Runnable run) {
        View v = base(card, icon, c, title, sub);
        if (danger) {
            ((TextView) v.findViewById(R.id.setTitle)).setTextColor(ContextCompat.getColor(this, R.color.err));
            ImageView ic = v.findViewById(R.id.setIcon);
            int err = ContextCompat.getColor(this, R.color.err);
            ic.setColorFilter(err);
            ic.setBackground(Ui.round(Ui.alpha(err, 0.14f), 10, this));
        } else {
            v.findViewById(R.id.setChev).setVisibility(View.VISIBLE);
        }
        v.setOnClickListener(x -> run.run());
    }
}
