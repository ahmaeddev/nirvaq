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

import androidx.annotation.DrawableRes;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.List;

/** Bottom sheets (per-project actions, text input) and the animated top-bar popup menu. */
public final class Sheets {
    private Sheets() {}

    public static class Item {
        final int id;
        @DrawableRes final int icon;
        final String text;
        final boolean danger;

        public Item(int id, @DrawableRes int icon, String text, boolean danger) {
            this.id = id;
            this.icon = icon;
            this.text = text;
            this.danger = danger;
        }

        public Item(int id, @DrawableRes int icon, String text) {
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
                input.setBackgroundResource(R.drawable.bg_input);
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

    public interface OnIndex {
        void pick(int index);
    }

    /** Single choice sheet; the current value shows a check mark. */
    public static void choice(Activity a, String title, String[] labels, int selected, OnIndex cb) {
        View v = base(a, title, null);
        LinearLayout body = v.findViewById(R.id.sheetBody);
        final BottomSheetDialog d = newDialog(a, v, false);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            View r = LayoutInflater.from(a).inflate(R.layout.item_choice_row, body, false);
            TextView t = r.findViewById(R.id.chText);
            t.setText(labels[i]);
            if (i == selected) {
                t.setTextColor(ContextCompat.getColor(a, R.color.accent));
                r.findViewById(R.id.chCheck).setVisibility(View.VISIBLE);
            }
            r.setOnClickListener(x -> {
                d.dismiss();
                cb.pick(idx);
            });
            body.addView(r);
        }
        d.show();
    }

    /** Confirmation sheet with Cancel and a (possibly destructive) primary button. */
    public static void confirm(Activity a, String title, String message, String okLabel, boolean danger, Runnable ok) {
        View v = base(a, title, null);
        LinearLayout body = v.findViewById(R.id.sheetBody);
        final BottomSheetDialog d = newDialog(a, v, false);
        TextView m = new TextView(a);
        m.setText(message);
        m.setTextSize(14);
        m.setTextColor(ContextCompat.getColor(a, R.color.text2));
        m.setLineSpacing(Ui.dp(a, 2), 1f);
        body.addView(m);
        LinearLayout btns = new LinearLayout(a);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, Ui.dp(a, 48), 1f);
        TextView cancel = button(a, "Cancel", R.drawable.bg_btn_ghost, R.color.text);
        TextView go = button(a, okLabel, R.drawable.bg_btn_primary, R.color.white);
        if (danger) go.setBackground(Ui.round(ContextCompat.getColor(a, R.color.err), 12, a));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(0, Ui.dp(a, 48), 1f);
        gl.setMarginStart(Ui.dp(a, 12));
        btns.addView(cancel, bl);
        btns.addView(go, gl);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = Ui.dp(a, 20);
        body.addView(btns, bp);
        cancel.setOnClickListener(x -> d.dismiss());
        go.setOnClickListener(x -> {
            d.dismiss();
            ok.run();
        });
        d.show();
    }

    /** Single-button notice sheet; it cannot be swiped away by accident before reading. */
    public static void notice(Activity a, String title, String message, String button) {
        View v = base(a, title, null);
        LinearLayout body = v.findViewById(R.id.sheetBody);
        final BottomSheetDialog d = newDialog(a, v, false);
        TextView m = new TextView(a);
        m.setText(message);
        m.setTextSize(14);
        m.setTextColor(ContextCompat.getColor(a, R.color.text2));
        m.setLineSpacing(Ui.dp(a, 3), 1f);
        body.addView(m);
        TextView go = button(a, button, R.drawable.bg_btn_primary, R.color.white);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 48));
        gl.topMargin = Ui.dp(a, 20);
        body.addView(go, gl);
        go.setOnClickListener(x -> d.dismiss());
        d.show();
    }

    /** Read-only information sheet. */
    public static void info(Activity a, String title, String text) {
        View v = base(a, title, null);
        LinearLayout body = v.findViewById(R.id.sheetBody);
        final BottomSheetDialog d = newDialog(a, v, false);
        TextView m = new TextView(a);
        m.setText(text);
        m.setTextSize(14);
        m.setTextColor(ContextCompat.getColor(a, R.color.text2));
        m.setLineSpacing(Ui.dp(a, 3), 1f);
        body.addView(m);
        d.show();
    }

    private static TextView button(Activity a, String text, int bg, int color) {
        TextView t = new TextView(a);
        t.setText(text);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(15);
        t.setTypeface(Ui.font(a, 600));
        t.setTextColor(ContextCompat.getColor(a, color));
        t.setBackgroundResource(bg);
        return t;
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

    /** Small menu that grows out of the anchor's top-right corner, inside the safe area. */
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

        // A popup is a window of its own: the system insets the activity, not this. Without reading
        // the insets here the last rows land under the navigation bar on a phone with a gesture
        // bar, and the menu runs off the side under a cutout in landscape.
        int insetTop = 0, insetBottom = 0, insetRight = 0;
        android.view.WindowInsets wi = anchor.getRootWindowInsets();
        if (wi != null) {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                insetTop = wi.getInsets(android.view.WindowInsets.Type.statusBars()).top;
                android.graphics.Insets nav = wi.getInsets(android.view.WindowInsets.Type.navigationBars());
                insetBottom = nav.bottom;
                insetRight = nav.right;
                android.graphics.Insets cut = wi.getInsets(android.view.WindowInsets.Type.displayCutout());
                insetTop = Math.max(insetTop, cut.top);
                insetRight = Math.max(insetRight, cut.right);
            } else {
                insetTop = wi.getSystemWindowInsetTop();
                insetBottom = Math.max(wi.getSystemWindowInsetBottom(), wi.getStableInsetBottom());
                insetRight = Math.max(wi.getSystemWindowInsetRight(), wi.getStableInsetRight());
            }
        }

        int[] onScreen = new int[2];
        anchor.getLocationOnScreen(onScreen);
        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        int margin = Ui.dp(a, 8);
        int gap = Ui.dp(a, 4);
        int belowAnchor = onScreen[1] + anchor.getHeight();
        int availH = Math.max(Ui.dp(a, 96), dm.heightPixels - belowAnchor - insetBottom - margin * 2);
        int availW = Math.max(Ui.dp(a, 160), dm.widthPixels - insetRight - margin * 2);
        // the drop-down point is below the anchor, so this only ever moves the menu down: it never
        // slides one under the status bar
        int belowStatusBar = Math.max(0, insetTop - belowAnchor + gap);

        root.measure(View.MeasureSpec.makeMeasureSpec(availW, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(availH, View.MeasureSpec.AT_MOST));
        pw.setWidth(Math.min(root.getMeasuredWidth(), availW));
        pw.setHeight(Math.min(root.getMeasuredHeight(), availH));

        int pad = Ui.dp(a, 12);
        root.setPivotX(pw.getWidth() - pad);
        root.setPivotY(pad);
        root.setScaleX(0.85f);
        root.setScaleY(0.85f);
        root.setAlpha(0f);
        pw.showAsDropDown(anchor, Ui.dp(a, 8), -gap + belowStatusBar, Gravity.END);
        root.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(180)
                .setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)).start();
    }
}
