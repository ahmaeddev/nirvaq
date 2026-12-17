package com.ahmaeddev.studio.core;

import com.ahmaeddev.studio.App;

/**
 * Every string the user can read lives in res/values/strings.xml (and its translations).
 * Call sites ask this class for a string resource instead of holding a hard-coded literal.
 *
 * <p>The context used here is the application context wrapped with the language the user picked,
 * so the same call returns the right language from an Activity, a dialog, a service or a
 * background thread without having to pass a Context around.</p>
 */
public final class Res {
    private Res() {}

    public static String s(int id) {
        return App.strings().getString(id);
    }

    public static String s(int id, Object... args) {
        return App.strings().getString(id, args);
    }
}
