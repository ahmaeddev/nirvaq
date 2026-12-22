package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.JvmManager;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Prefs;
import com.ahmaeddev.studio.jvm.JvmCatalog;
import com.ahmaeddev.studio.jvm.JvmPolicy;
import com.ahmaeddev.studio.jvm.JvmRuntime;

import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;

/** Installs the Java runtime that runs kotlinc, and reports whether it really starts. */
public class JvmRuntimeActivity extends SettingsBase {

    private TextView foot;

    @Override protected String screenTitle() { return "Kotlin runtime"; }
    @Override protected String screenSubtitle() { return "The JVM that compiles Kotlin on this device"; }

    @Override
    protected void onReady() {
        build();
    }

    private JvmPolicy.Status status() {
        return JvmManager.status(this);
    }

    private void build() {
        list.removeAllViews();
        final JvmCatalog.Entry e = JvmManager.entry();
        final JvmPolicy.Status st = status();

        label(list, "STATE");
        LinearLayout c = card();
        action(c, st.installed && st.selfTestOk != null && st.selfTestOk ? R.drawable.ic_ok : R.drawable.ic_warn,
                st.installed && st.selfTestOk != null && st.selfTestOk ? 2 : 3,
                st.label == null || st.label.isEmpty() ? "Java runtime" : st.label,
                st.installed ? (st.selfTestOk == null ? "installed \u00B7 not tested yet"
                        : st.selfTestOk ? "installed and starting" : "installed but not starting: " + st.problem)
                        : "not installed", false, () -> {
            String rtHome = e == null ? "" : JvmManager.home(this, e).getAbsolutePath();
            Sheets.info(this, "Kotlin runtime", statusText(e, st, JvmManager.installed(this), rtHome));
        });
        action(c, R.drawable.ic_layers, 1, "Runtime for this CPU",
                e == null ? "none published for " + android.os.Build.SUPPORTED_ABIS[0] : e.id + " \u00B7 " + e.abi
                        + " \u00B7 " + e.javaVersion + " \u00B7 " + FileUtil.human(e.size), false, () -> {
            if (e == null) {
                Ui.snack(this, "No Java runtime is published for this CPU");
                return;
            }
            Sheets.info(this, "Java runtime for this CPU",
                    "id: " + e.id + "\nabi: " + e.abi + "\nversion: " + e.javaVersion + "\nhas javac: " + e.hasJavac
                            + "\nsize: " + FileUtil.human(e.size) + "\nsource: " + e.source + "\n\nsha256:\n" + e.sha256
                            + "\n\nurl:\n" + e.url);
        });

        label(list, "INSTALL");
        c = card();
        action(c, R.drawable.ic_cloud, 0, "Install the Java runtime",
                e == null ? "Unavailable on this CPU" : "Downloads " + FileUtil.human(e.size)
                        + " and unpacks it into this app's storage", false, this::install);
        action(c, R.drawable.ic_ok, 1, "Test it",
                "Starts the JVM and asks it to compile a tiny file", false, this::test);
        action(c, R.drawable.ic_trash, 2, "Remove the runtime", "Deletes the unpacked Java runtime"
                + (e == null ? "" : " and frees about " + FileUtil.human(e.size)), true, () ->
                Sheets.confirm(this, "Remove the runtime?", "Kotlin files will not compile until it is installed again.",
                        "Remove", true, () -> {
                            JvmManager.remove(this);
                            LogStore.i("JVM", "Runtime removed");
                            build();
                        }));

        label(list, "BUILD");
        c = card();
        choice(c, R.drawable.ic_layers, 0, "Memory for the JVM", JvmManager.HEAP_LABELS,
                () -> Math.max(0, Math.min(JvmManager.HEAP_MB.length - 1, Prefs.num(this, Prefs.JVM_HEAP, 0))),
                i -> Prefs.put(this, Prefs.JVM_HEAP, i));
        final JvmPolicy.Mode mode = JvmManager.mode(this);
        choice(c, R.drawable.ic_bolt, 1, "How annotations are processed", JvmPolicy.LABELS,
                () -> mode.index(), i -> Prefs.put(this, Prefs.APT_RUNTIME, i));

        label(list, "MEMORY");
        c = card();
        action(c, R.drawable.ic_phone, 2, "Available memory",
                FileUtil.human(JvmManager.availMem(this)) + " free of " + FileUtil.human(JvmManager.totalMem(this)) + " in total",
                false, () -> {});

        foot = new TextView(this);
        foot.setText("The runtime is a real OpenJDK build for this phone's CPU. It is checked against its"
                + " sha256 while it unpacks, and nothing is sent anywhere.");
        foot.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.text2));
        foot.setTextSize(12);
        foot.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 16));
        list.addView(foot);
    }

    private String statusText(JvmCatalog.Entry e, JvmPolicy.Status st, JvmRuntime rt, String home) {
        StringBuilder sb = new StringBuilder();
        sb.append("state: ").append(st.installed ? "installed" : "not installed").append('\n');
        sb.append("label: ").append(st.label == null ? "?" : st.label).append('\n');
        sb.append("self test: ").append(st.selfTestOk == null ? "not run yet" : st.selfTestOk ? "passed" : "failed").append('\n');
        if (st.problem != null) sb.append("problem: ").append(st.problem).append('\n');
        sb.append("abis on this device: ").append(android.os.Build.SUPPORTED_ABIS[0]).append('\n');
        if (e != null) sb.append("expected: ").append(e.id).append(" (").append(e.javaVersion).append(")\n");
        sb.append("home: ").append(home).append('\n');
        if (rt != null) {
            sb.append("java: ").append(rt.java()).append('\n');
            sb.append("release: ").append(rt.releaseValue("JAVA_VERSION")).append('\n');
        } else {
            sb.append("the runtime folder is empty\n");
        }
        int idx = Math.max(0, Math.min(JvmManager.HEAP_MB.length - 1, Prefs.num(this, Prefs.JVM_HEAP, 0)));
        sb.append('\n').append(JvmPolicy.memoryHint(JvmManager.HEAP_MB[idx]));
        return sb.toString();
    }

    private void install() {
        if (JvmManager.entry() == null) {
            Ui.snack(this, "No Java runtime is published for this CPU");
            return;
        }
        Ui.snack(this, "Installing the Java runtime\u2026 this takes a while");
        new Thread(() -> {
            try {
                JvmManager.install(this, new JvmManager.Progress() {
                    @Override public void onStage(String stage, long done, long total) {
                        final int pct = total > 0 ? (int) (done * 100 / total) : -1;
                        main.post(() -> {
                            if (foot != null) foot.setText(stage + (pct >= 0 ? " \u00B7 " + pct + "%" : "\u2026"));
                        });
                    }
                });
                LogStore.i("JVM", "Runtime installed");
                main.post(() -> {
                    Ui.snack(this, "Java runtime installed");
                    build();
                });
            } catch (IOException ex) {
                LogStore.w("JVM", "Install failed: " + ex.getMessage());
                final String msg = ex.getMessage();
                main.post(() -> {
                    Ui.snack(this, "Install failed: " + msg);
                    build();
                });
            }
        }).start();
    }

    private void test() {
        Ui.snack(this, "Testing the runtime\u2026");
        new Thread(() -> {
            final String report;
            try {
                report = JvmManager.test(this);
            } catch (Throwable t) {
                main.post(() -> Ui.snack(this, "The test could not run: " + t.getMessage()));
                return;
            }
            main.post(() -> {
                Sheets.info(this, "Runtime self test", report);
                build();
            });
        }).start();
    }
}
