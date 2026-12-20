package com.ahmaeddev.studio.core;

import android.graphics.Typeface;
import android.widget.TextView;

import com.ahmaeddev.studio.App;
import com.ahmaeddev.studio.R;

/**
 * The app typeface: IBM Plex Sans Arabic, bundled in res/font.
 *
 * <p>It was drawn for Arabic and its Latin letters come from the same family, so one font covers
 * both scripts and mixed Arabic/English lines keep the same height and weight. SIL Open Font
 * License 1.1 — see THIRD_PARTY_NOTICES.md.</p>
 */
public final class Fonts {
    private Fonts() {}

    private static Typeface regular, medium, semibold, bold, mono;

    public static Typeface regular() {
        if (regular == null) regular = load(R.font.plex_regular, Typeface.NORMAL);
        return regular;
    }

    public static Typeface medium() {
        if (medium == null) medium = load(R.font.plex_medium, Typeface.NORMAL);
        return medium;
    }

    public static Typeface semibold() {
        if (semibold == null) semibold = load(R.font.plex_semibold, Typeface.NORMAL);
        return semibold;
    }

    public static Typeface bold() {
        if (bold == null) bold = load(R.font.plex_bold, Typeface.BOLD);
        return bold;
    }

    /** JetBrains Mono: code, logs and crash reports. */
    public static Typeface mono() {
        if (mono == null) mono = load(R.font.jetbrains_mono_regular, Typeface.NORMAL);
        return mono;
    }

    private static Typeface load(int res, int style) {
        try {
            Typeface t = App.strings().getResources().getFont(res);
            if (t != null) return t;
        } catch (Exception ignored) {
            // a broken/removed font must never crash the UI: fall back to the platform face
        }
        return Typeface.create("sans-serif", style);
    }

    /** Give a TextView the app font, keeping whatever weight it already asks for. */
    public static void apply(TextView v) {
        if (v == null) return;
        Typeface cur = v.getTypeface();
        boolean isBold = cur != null && cur.isBold();
        v.setTypeface(isBold ? bold() : regular());
    }
}
