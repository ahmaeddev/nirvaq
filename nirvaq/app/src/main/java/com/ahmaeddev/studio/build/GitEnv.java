package com.ahmaeddev.studio.build;

import com.ahmaeddev.studio.ide.LogStore;

import org.eclipse.jgit.errors.ConfigInvalidException;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.SystemReader;

import java.io.File;
import java.io.IOException;

/**
 * JGit's view of the machine it is running on.
 *
 * <p>JGit asks the platform for a host name and for the user's identity. Everywhere else that is
 * {@code InetAddress.getLocalHost()}, and on Android that is a network call: run it on the main
 * thread and the process dies with</p>
 *
 * <pre>
 * android.os.NetworkOnMainThreadException
 *   at org.eclipse.jgit.util.SystemReader.getHostname(SystemReader.java:…)
 *   at org.eclipse.jgit.lib.UserConfig.getDefaultEmail(UserConfig.java:…)
 *   at org.eclipse.jgit.api.CommitCommand.call(CommitCommand.java:…)
 * </pre>
 *
 * <p>So this app installs its own reader: the host name is a constant, the "global" git config is a
 * file inside the app's own folder, and no lookup ever leaves the device. {@code user.name} and
 * {@code user.email} are written there (and into every repository this app creates), so JGit never
 * has to guess an identity either.</p>
 */
public final class GitEnv extends SystemReader {

    /** What {@code getHostname()} answers: never resolved, never a socket. */
    public static final String HOSTNAME = "nirvaq";

    private static volatile GitEnv instance;
    private static File home;
    private static String name = "ahmaeddev";
    private static String email = "ahmaeddev@users.noreply.github.com";

    public static final String DEFAULT_NAME = "ahmaeddev";
    public static final String DEFAULT_EMAIL = "ahmaeddev@users.noreply.github.com";

    private GitEnv() {
    }

    /** The folder the git identity files live in. Safe to call before {@link #install}. */
    private static File home() {
        if (home == null) {
            synchronized (GitEnv.class) {
                if (home == null) home = new File(System.getProperty("java.io.tmpdir", "."), "nirvaq-git");
            }
        }
        if (!home.isDirectory()) home.mkdirs();
        return home;
    }

    public static File userConfigFile() {
        return new File(home(), "gitconfig");
    }

    /**
     * Points JGit at this reader. Cheap, idempotent, no context and no disk read, so it can run from
     * a static initialiser: the crash it prevents happened before any screen could show a message.
     */
    public static synchronized void install() {
        if (instance != null) SystemReader.setInstance(instance);
    }

    /** Installs the reader and remembers who commits are from. */
    public static synchronized void configure(String userName, String userEmail) {
        name = userName == null || userName.trim().isEmpty() ? DEFAULT_NAME : userName.trim();
        email = userEmail == null || userEmail.trim().isEmpty() ? DEFAULT_EMAIL : userEmail.trim();
        if (instance == null) instance = new GitEnv();
        SystemReader.setInstance(instance);
    }

    /** Installs the reader with an app folder for its files and writes the identity there. */
    public static synchronized void configure(android.content.Context c, String userName, String userEmail) {
        if (c != null) {
            synchronized (GitEnv.class) {
                home = new File(c.getFilesDir(), "git");
            }
        }
        configure(userName, userEmail);
        writeIdentity();
    }

    public static String name() {
        return name;
    }

    public static String email() {
        return email;
    }

    /** Writes {@code user.name}/{@code user.email} into the app's own gitconfig. Never throws. */
    public static void writeIdentity() {
        try {
            FileBasedConfig cfg = new FileBasedConfig(userConfigFile(), FS.DETECTED);
            cfg.setString("user", null, "name", name);
            cfg.setString("user", null, "email", email);
            cfg.setBoolean("core", null, "filemode", false);
            cfg.setBoolean("core", null, "trustctime", false);
            cfg.save();
        } catch (IOException e) {
            LogStore.w("Git", "cannot write the git identity: " + e);
        }
    }

    // ---- SystemReader ------------------------------------------------------------------------

    /** A constant: the platform version calls {@code InetAddress.getLocalHost()} here. */
    @Override
    public String getHostname() {
        return HOSTNAME;
    }

    @Override
    public String getenv(String variable) {
        try {
            return System.getenv(variable);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public String getProperty(String key) {
        try {
            return System.getProperty(key);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public FileBasedConfig openUserConfig(Config parent, FS fs) {
        return new FileBasedConfig(parent, userConfigFile(), fs == null ? FS.DETECTED : fs);
    }

    /** No {@code /etc/gitconfig} on Android, and reading one would only add noise. */
    @Override
    public FileBasedConfig openSystemConfig(Config parent, FS fs) {
        return new FileBasedConfig(parent, new File(home(), "system-gitconfig"), fs == null ? FS.DETECTED : fs);
    }

    @Override
    public FileBasedConfig openJGitConfig(Config parent, FS fs) {
        return new FileBasedConfig(parent, new File(home(), "jgitconfig"), fs == null ? FS.DETECTED : fs);
    }

    @Override
    public long getCurrentTime() {
        return System.currentTimeMillis();
    }

    @Override
    public int getTimezone(long when) {
        return java.util.TimeZone.getDefault().getOffset(when) / 1000;
    }

    /** Reads the identity the way JGit would, for screens that want to show it. */
    public static String[] readIdentity() {
        try {
            File f = userConfigFile();
            if (!f.isFile()) return new String[]{name, email};
            FileBasedConfig cfg = new FileBasedConfig(f, FS.DETECTED);
            cfg.load();
            String n = cfg.getString("user", null, "name");
            String e = cfg.getString("user", null, "email");
            return new String[]{n == null ? name : n, e == null ? email : e};
        } catch (IOException | ConfigInvalidException e) {
            return new String[]{name, email};
        }
    }
}
