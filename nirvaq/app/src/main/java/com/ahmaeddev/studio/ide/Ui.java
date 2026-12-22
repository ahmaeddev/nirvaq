package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.google.android.material.snackbar.Snackbar;

/** Small shared helpers: units, colours, fonts, press animation, toast, theme. */
public final class Ui {
    private Ui() {}

    /** Tile and badge colours (same as the HTML design). */
    public static final int[] TILE = {0xFF4AA3EA, 0xFFA283E6, 0xFF4CC38A, 0xFFF0A05A};
    public static final int[] BADGE = {0xFF4D8DFF, 0xFF4CC38A, 0xFFA283E6, 0xFFF0A05A};

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static int alpha(int color, float a) {
        return (color & 0x00FFFFFF) | (Math.round(255 * a) << 24);
    }

    public static Typeface font(Context c, int weight) {
        int res = weight >= 700 ? R.font.inter_bold
                : weight >= 600 ? R.font.inter_semibold
                : weight >= 500 ? R.font.inter_medium : R.font.inter_regular;
        Typeface t = ResourcesCompat.getFont(c, res);
        return t != null ? t : Typeface.DEFAULT;
    }

    public static GradientDrawable round(int color, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    /** A vector icon sized in dp and tinted. */
    public static Drawable icon(Context c, @DrawableRes int res, float sizeDp, int tint) {
        Drawable d = ContextCompat.getDrawable(c, res);
        if (d == null) return null;
        d = d.mutate();
        int s = dp(c, sizeDp);
        d.setBounds(0, 0, s, s);
        d.setTint(tint);
        return d;
    }

    /** Compound drawable at the start of a TextView. */
    public static void startIcon(TextView tv, @DrawableRes int res, float sizeDp, int tint) {
        tv.setCompoundDrawablesRelative(icon(tv.getContext(), res, sizeDp, tint), null, null, null);
    }

    public static int themeColor(Context c, int colorRes) {
        return ContextCompat.getColor(c, colorRes);
    }

    /**
     * Press feedback: the target shrinks while the trigger is held and springs back on release.
     * The touch event is not consumed, so clicks keep working.
     */
    @SuppressWarnings("ClickableViewAccessibility")
    public static void press(View trigger, final View target, final float scale) {
        trigger.setOnTouchListener((v, e) -> {
            if (Prefs.reduceMotion()) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    target.animate().cancel();
                    target.animate().scaleX(scale).scaleY(scale).setDuration(120).setInterpolator(null).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    target.animate().scaleX(1f).scaleY(1f).setDuration(260)
                            .setInterpolator(new OvershootInterpolator(2.2f)).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    public static Snackbar snack(Activity a, String msg) {
        return snack(a, msg, null, null);
    }

    public static Snackbar snack(Activity a, String msg, String action, View.OnClickListener onAction) {
        View root = a.findViewById(android.R.id.content);
        Snackbar sb = Snackbar.make(root, msg, Snackbar.LENGTH_LONG);
        View v = sb.getView();
        v.setBackground(round(themeColor(a, R.color.toast_bg), 14, a));
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) lp).setMargins(dp(a, 16), 0, dp(a, 16), dp(a, 16));
        }
        sb.setTextColor(themeColor(a, R.color.toast_fg));
        sb.setActionTextColor(Color.parseColor("#7FA8FF"));
        if (action != null) sb.setAction(action, onAction);
        sb.show();
        return sb;
    }

    // ---- theme ---------------------------------------------------------------------------

    public static void applySavedTheme(Context c) {
        AppCompatDelegate.setDefaultNightMode(Prefs.nightMode());
    }

    public static boolean isDark(Context c) {
        int m = c.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return m == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    /** Quick light/dark switch from the menu. */
    public static void toggleTheme(Context c) {
        Prefs.s("theme", isDark(c) ? "light" : "dark");
        AppCompatDelegate.setDefaultNightMode(Prefs.nightMode());
    }

    /** JetBrains Mono for code, packages and the terminal. */
    public static Typeface mono(Context c, int weight) {
        int res = weight >= 700 ? R.font.jbmono_bold : weight >= 500 ? R.font.jbmono_medium : R.font.jbmono_regular;
        Typeface t = ResourcesCompat.getFont(c, res);
        return t != null ? t : Typeface.MONOSPACE;
    }

    /** Short vibration tick for key presses when haptics are enabled. */
    public static void haptic(View v) {
        if (Prefs.haptics()) v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
    }
}
