package com.ahmaeddev.studio.core;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;

import java.util.Locale;

/**
 * The app's language: the list offered in Settings, the saved choice, and the wrapper that puts
 * the chosen Locale on a Context (which also flips the whole UI to right-to-left for Arabic).
 *
 * <p>Android keeps one Configuration per Context, so every entry point (Application and every
 * Activity) calls {@link #wrap(Context)} in {@code attachBaseContext}. Changing the language
 * restarts the task, which is the only reliable way to re-layout screens that were already built.</p>
 */
public final class Locales {
    private Locales() {}

    /** Prefs key: "" = follow the device, otherwise a BCP-47 tag such as "ar". */
    public static final String KEY = "app_language";

    /**
     * tag, name shown in the picker (in its own language), English name used for the translation pass.
     * "" is the "follow the device" entry.
     */
    public static final String[][] ALL = {
            {"",    "System default", "System default"},
            {"en",  "English",        "English"},
            {"ar",  "العربية",         "Arabic"},
            {"fr",  "Français",       "French"},
            {"es",  "Español",        "Spanish"},
            {"zh",  "中文（简体）",      "Chinese (Simplified)"},
    };

    public static String tag(Context c) {
        String t = Prefs.str(c, KEY, "");
        for (String[] row : ALL) if (row[0].equals(t)) return t;
        return "";
    }

    public static int index(Context c) {
        String t = tag(c);
        for (int i = 0; i < ALL.length; i++) if (ALL[i][0].equals(t)) return i;
        return 0;
    }

    /** The Locale in force: the user's pick, or the device's own locale when following the system. */
    public static Locale current(Context c) {
        String t = tag(c);
        if (t.isEmpty()) {
            if (Build.VERSION.SDK_INT >= 24) {
                LocaleList l = LocaleList.getDefault();
                if (l.size() > 0) return l.get(0);
            }
            return Locale.getDefault();
        }
        return Locale.forLanguageTag(t);
    }

    /** Names for the picker: "System default" is translated, every other entry is an endonym. */
    public static String[] labels(Context c) {
        String[] out = new String[ALL.length];
        for (int i = 0; i < ALL.length; i++) {
            out[i] = i == 0 ? Res.s(com.ahmaeddev.studio.R.string.system_default) : ALL[i][1];
        }
        return out;
    }

    /** 0 = follow the language, 1 = always LTR, 2 = always RTL. */
    public static final String[] DIRECTION_KEYS = {"auto", "ltr", "rtl"};

    /**
     * Default is LTR on purpose: switching the language to Arabic then only changes the words,
     * it does not mirror the interface. RTL stays available as a choice in Settings.
     */
    public static int direction(Context c) {
        int d = Prefs.num(c, Prefs.DIRECTION, 1);
        return d < 0 || d > 2 ? 0 : d;
    }

    /**
     * Wrap a Context so its resources resolve in the chosen language, and lay out in the chosen
     * direction. Direction is its own setting: an English interface can be right-to-left, and an
     * Arabic one can stay left-to-right.
     */
    public static Context wrap(Context base) {
        if (base == null) return null;
        String t = tag(base);
        Locale locale = t.isEmpty() ? null : Locale.forLanguageTag(t);
        Locale system;
        if (Build.VERSION.SDK_INT >= 24) {
            LocaleList l = LocaleList.getDefault();
            system = l.size() > 0 ? l.get(0) : Locale.getDefault();
        } else {
            system = Locale.getDefault();
        }
        Locale effective = locale != null ? locale : system;
        if (locale != null) Locale.setDefault(locale);

        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        if (locale != null) {
            if (Build.VERSION.SDK_INT >= 24) cfg.setLocales(new LocaleList(locale));
            else cfg.locale = locale;
        }
        int dir = direction(base);
        if (dir == 1) cfg.setLayoutDirection(Locale.US);                 // force LTR
        else if (dir == 2) cfg.setLayoutDirection(Locale.forLanguageTag("ar")); // force RTL
        else cfg.setLayoutDirection(effective);
        return base.createConfigurationContext(cfg);
    }

    /** Save the direction and restart, the same way a language change does. */
    public static void applyDirection(Activity a, int index) {
        Prefs.put(a, Prefs.DIRECTION, Math.max(0, Math.min(2, index)));
        restart(a);
    }

    /** Save a picker index and restart the app so every screen is rebuilt in the new language. */
    public static void apply(Activity a, int index) {
        int i = Math.max(0, Math.min(ALL.length - 1, index));
        Prefs.put(a, KEY, ALL[i][0]);
        restart(a);
    }

    /** Relaunch the task so every screen is rebuilt with the new language or direction. */
    public static void restart(Activity a) {
        Intent intent = new Intent(a, com.ahmaeddev.studio.ide.MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        a.startActivity(intent);
        a.finishAffinity();
    }

    public static boolean isRtl(Context c) {
        int dir = direction(c);
        if (dir == 1) return false;
        if (dir == 2) return true;
        return isRtl(current(c));
    }

    public static boolean isRtl(Locale l) {
        if (l == null) return false;
        if (Build.VERSION.SDK_INT >= 17) {
            return android.text.TextUtils.getLayoutDirectionFromLocale(l)
                    == android.view.View.LAYOUT_DIRECTION_RTL;
        }
        return "ar".equals(l.getLanguage()) || "fa".equals(l.getLanguage())
                || "ur".equals(l.getLanguage()) || "he".equals(l.getLanguage());
    }
}
