package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.List;

/** Bottom sheets (per-project actions, text input) and the animated top-bar popup menu. */
public final class Sheets {
    private Sheets() {}

    public static class Item {
        final int id;
        final int icon;
        final String text;
        final boolean danger;

        public Item(int id, int icon, String text, boolean danger) {
            this.id = id;
            this.icon = icon;
            this.text = text;
            this.danger = danger;
        }

        public Item(int id, int icon, String text) {
            this(id, icon, text, false);
        }
    }

    public interface OnPick {
        void pick(int id);
    }

    public interface OnText {
        void text(String value);
    }

    public interface Validator {
        /** @return an error message, or null when the value is fine. */
        String check(String value);
    }

    private static View row(Context c, ViewGroup parent, Item it) {
        View v = LayoutInflater.from(c).inflate(R.layout.item_sheet_row, parent, false);
        int tint = ContextCompat.getColor(c, it.danger ? R.color.err : R.color.text2);
        ImageView icon = v.findViewById(R.id.rowIcon);
        icon.setImageResource(it.icon);
        icon.setColorFilter(tint);
        TextView t = v.findViewById(R.id.rowText);
        t.setText(it.text);
        t.setTextColor(ContextCompat.getColor(c, it.danger ? R.color.err : R.color.text));
        return v;
    }

    private static BottomSheetDialog newDialog(Activity a, View content, boolean keyboard) {
        BottomSheetDialog d = new BottomSheetDialog(a);
        d.setContentView(content);
        if (keyboard) {
            d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        d.setOnShowListener(x -> {
            FrameLayout b = d.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (b != null) {
                b.setBackgroundColor(Color.TRANSPARENT);
                BottomSheetBehavior<FrameLayout> bh = BottomSheetBehavior.from(b);
                bh.setSkipCollapsed(true);
                bh.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
        });
        return d;
    }

    private static View base(Activity a, String title, String sub) {
        View v = LayoutInflater.from(a).inflate(R.layout.sheet_base, null);
        ((TextView) v.findViewById(R.id.sheetTitle)).setText(title);
        TextView s = v.findViewById(R.id.sheetSub);
        if (sub != null) {
            s.setText(sub);
            s.setVisibility(View.VISIBLE);
        }
        return v;
    }

    /** Action sheet with icon rows. */
    public static void actions(Activity a, String title, String sub, List<Item> items, OnPick cb) {
        View v = base(a, title, sub);
        LinearLayout body = v.findViewById(R.id.sheetBody);
        final BottomSheetDialog d = newDialog(a, v, false);
        for (Item it : items) {
            View r = row(a, body, it);
            r.setOnClickListener(x -> {
                d.dismiss();
                cb.pick(it.id);
            });
            body.addView(r);
        }
        d.show();
    }

    /** One-line text input sheet with validation. */
    public static void input(Activity a, String title, String hint, String initial, String okLabel,
                             Validator validator, OnText cb) {
        View v = base(a, title, null);
        LinearLayout body = v.findViewById(R.id.sheetBody);
        View form = LayoutInflater.from(a).inflate(R.layout.sheet_input, body, false);
        body.addView(form);
        final EditText input = form.findViewById(R.id.siInput);
        final TextView err = form.findViewById(R.id.siError);
        input.setHint(hint);
        input.setText(initial);
        input.setSelection(input.getText().length());
        ((TextView) form.findViewById(R.id.siOk)).setText(okLabel);
        final BottomSheetDialog d = newDialog(a, v, true);

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                err.setVisibility(View.GONE);
                input.setBackgroundResource(R.drawable.ide_bg_input);
            }
        });

        Runnable submit = () -> {
            String val = input.getText().toString().trim();
            String e = validator == null ? null : validator.check(val);
            if (e != null) {
                err.setText(e);
                err.setVisibility(View.VISIBLE);
                input.setBackgroundResource(R.drawable.bg_input_error);
                shake(input);
                return;
            }
            hideKeyboard(input);
            d.dismiss();
            cb.text(val);
        };
        form.findViewById(R.id.siOk).setOnClickListener(x -> submit.run());
        form.findViewById(R.id.siCancel).setOnClickListener(x -> {
            hideKeyboard(input);
            d.dismiss();
        });
        input.setOnEditorActionListener((tv, action, ev) -> {
            if (action == EditorInfo.IME_ACTION_DONE) {
                submit.run();
                return true;
            }
            return false;
        });
        d.show();
        input.requestFocus();
    }

    static void shake(View v) {
        float d = Ui.dp(v.getContext(), 6);
        v.animate().cancel();
        android.animation.ObjectAnimator.ofFloat(v, View.TRANSLATION_X, 0, -d, d, -d * 0.7f, d * 0.7f, 0)
                .setDuration(320).start();
    }

    static void hideKeyboard(View v) {
        InputMethodManager imm = (InputMethodManager) v.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    /** Small menu that grows out of the anchor's top-right corner. */
    public static void popup(Activity a, View anchor, List<Item> items, OnPick cb) {
        View root = LayoutInflater.from(a).inflate(R.layout.popup_menu, null);
        LinearLayout body = root.findViewById(R.id.popupBody);
        final PopupWindow pw = new PopupWindow(root, ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        pw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        pw.setOutsideTouchable(true);
        for (Item it : items) {
            View r = row(a, body, it);
            r.setOnClickListener(x -> {
                pw.dismiss();
                cb.pick(it.id);
            });
            body.addView(r);
        }
        root.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int pad = Ui.dp(a, 12);
        root.setPivotX(root.getMeasuredWidth() - pad);
        root.setPivotY(pad);
        root.setScaleX(0.85f);
        root.setScaleY(0.85f);
        root.setAlpha(0f);
        pw.showAsDropDown(anchor, Ui.dp(a, 8), -Ui.dp(a, 4), Gravity.END);
        root.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(180)
                .setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)).start();
    }
}
