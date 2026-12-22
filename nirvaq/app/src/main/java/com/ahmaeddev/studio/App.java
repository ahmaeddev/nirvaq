package com.ahmaeddev.studio;

import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;

import com.ahmaeddev.studio.core.Legacy;
import com.ahmaeddev.studio.core.Locales;

public class App extends Application {

    private static App instance;
    /** Application context already wrapped with the language the user picked. */
    private Context localized;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(Locales.wrap(base));
        // as early as possible, so a crash during start-up is caught too
        CrashHandler.install(this);
        localized = getBaseContext();
    }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        localized = Locales.wrap(this);
        // the crash screen's process stays minimal: whatever crashed here must not crash it again
        if (CrashHandler.isCrashProcess()) return;
        // JGit looks for a home directory (for its config); apps have none.
        System.setProperty("user.home", getFilesDir().getAbsolutePath());
        System.setProperty("user.name", "ahmaeddev");
        // projects created before the rename stay reachable
        Legacy.migrate();
        // the new UI (com.ahmaeddev.studio.ide) boots its own singletons here
        com.ahmaeddev.studio.ide.Prefs.init(this);
        com.ahmaeddev.studio.ide.LogStore.init(this);
        com.ahmaeddev.studio.ide.Ui.applySavedTheme(this);
        com.ahmaeddev.studio.ide.ProjectRepo.init(this);
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        localized = Locales.wrap(this);
    }

    /** The context every string is read from — see {@link com.ahmaeddev.studio.core.Res}. */
    public static Context strings() {
        if (instance == null) {
            throw new IllegalStateException("App.strings() used before Application.onCreate()");
        }
        if (instance.localized == null) instance.localized = Locales.wrap(instance);
        return instance.localized;
    }
}
