package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.build.NdkToolchain;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Net;

import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;

/** The C/C++ toolchain: what is installed, what its clang can target, and how to install it. */
public class NdkActivity extends SettingsBase {

    private TextView foot;

    @Override protected String screenTitle() { return "C/C++ toolchain"; }
    @Override protected String screenSubtitle() { return "The NDK that builds libproject.so"; }

    @Override
    protected void onReady() {
        build();
    }

    private void build() {
        list.removeAllViews();
        final NdkToolchain.Entry e = NdkToolchain.forDevice();
        final boolean installed = NdkToolchain.installed(this);

        label(list, "STATE");
        LinearLayout c = card();
        action(c, installed ? R.drawable.ic_ok : R.drawable.ic_warn, installed ? 2 : 3,
                "Toolchain", installed ? "installed \u00B7 clang is there"
                        : e == null ? "no prebuilt toolchain is published for this CPU"
                        : "not installed \u00B7 needs " + FileUtil.human(e.size), false, () ->
                Sheets.info(this, "C/C++ toolchain", stateText(e, installed)));
        if (e != null) {
            File home = NdkToolchain.home(this, e);
            action(c, R.drawable.ic_box, 1, e.label, e.id + " \u00B7 " + e.hostAbi + " host \u00B7 "
                    + FileUtil.human(e.size) + (installed ? " \u00B7 unpacked" : " \u00B7 not unpacked"), false, () ->
                    Sheets.info(this, e.label, "id: " + e.id + "\nhost abi: " + e.hostAbi
                            + "\nsize: " + FileUtil.human(e.size) + "\nurl:\n" + e.url
                            + "\n\nunpacked at:\n" + home));
        }

        label(list, "INSTALL");
        c = card();
        action(c, R.drawable.ic_cloud, 0, "Install the toolchain",
                e == null ? "Unavailable on this CPU" : "Downloads " + FileUtil.human(e.size)
                        + " and unpacks clang, ld and the sysroots", false, this::install);
        action(c, R.drawable.ic_trash, 1, "Remove the toolchain", "Deletes the unpacked NDK", e != null, () ->
                Sheets.confirm(this, "Remove the toolchain?",
                        "C and C++ sources will not build until it is installed again.", "Remove", true, () -> {
                            NdkToolchain.remove(this);
                            LogStore.i("NDK", "Toolchain removed");
                            build();
                        }));

        label(list, "TARGETS");
        c = card();
        final File root = e == null ? null : NdkToolchain.home(this, e);
        for (int i = 0; i < NdkToolchain.TARGET_ABIS.length; i++) {
            final String abi = NdkToolchain.TARGET_ABIS[i];
            final int col = i;
            action(c, R.drawable.ic_layers, col, abi, NdkToolchain.triple(abi), false, () -> {
                if (root == null) {
                    Ui.snack(this, "Install the toolchain first");
                    return;
                }
                File clang = NdkToolchain.clangFor(root, abi, 21);
                Sheets.info(this, "clang for " + abi, clang == null
                        ? "no compiler for this ABI inside the installed toolchain"
                        : clang.getAbsolutePath() + (clang.isFile() ? " \u00B7 " + FileUtil.human(clang.length()) : " \u00B7 missing"));
            });
        }

        label(list, "ALL ON THIS DEVICE");
        c = card();
        action(c, R.drawable.ic_phone, 2, android.os.Build.SUPPORTED_ABIS[0],
                "the CPU this build is running on", false, () -> {});

        foot = new TextView(this);
        foot.setText("Only the toolchain published for this phone's CPU can be unpacked here. The download"
                + " is checked against its recorded size, and a broken archive is refused.");
        foot.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.text2));
        foot.setTextSize(12);
        foot.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 16));
        list.addView(foot);
    }

    private String stateText(NdkToolchain.Entry e, boolean installed) {
        StringBuilder sb = new StringBuilder();
        sb.append("device abis: ").append(android.os.Build.SUPPORTED_ABIS[0]).append('\n');
        sb.append("installed: ").append(installed ? "yes" : "no").append('\n');
        if (e == null) {
            sb.append("published builds: ").append(NdkToolchain.ALL.length).append('\n');
            for (NdkToolchain.Entry x : NdkToolchain.ALL) sb.append("  ").append(x.id).append(" (").append(x.hostAbi).append(" host)\n");
            sb.append("\nNone of them runs on this CPU, so no toolchain can be installed on the device."
                    + " Gradle-free Kotlin, Java and resource builds are not affected; C and C++ sources need the"
                    + " .so files built elsewhere (a computer, or the Native libraries job on GitHub) and placed in"
                    + " app/src/main/jniLibs/<abi>/.");
            return sb.toString();
        }
        sb.append("id: ").append(e.id).append('\n');
        sb.append("label: ").append(e.label).append('\n');
        sb.append("home: ").append(NdkToolchain.home(this, e)).append('\n');
        sb.append("clang: ").append(NdkToolchain.clangBin(NdkToolchain.home(this, e))).append('\n');
        sb.append("sysroot: ").append(NdkToolchain.sysroot(NdkToolchain.home(this, e))).append('\n');
        sb.append("targets: ");
        for (int i = 0; i < NdkToolchain.TARGET_ABIS.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(NdkToolchain.TARGET_ABIS[i]);
        }
        return sb.toString();
    }

    private void install() {
        final NdkToolchain.Entry e = NdkToolchain.forDevice();
        if (e == null) {
            Sheets.info(this, "C/C++ cannot be installed here",
                    "This device is " + android.os.Build.SUPPORTED_ABIS[0] + ". Google publishes the NDK for"
                            + " x86_64 hosts, and since r31 for arm64, so there is no 32-bit host toolchain to run"
                            + " here; the community archive built for a 32-bit ARM host is packed with a 256 MiB"
                            + " dictionary, which neither decoder in this app can unpack on a 32-bit heap."
                            + "\n\nBuild the .so on a computer or with the repository's GitHub Actions job"
                            + " (Native libraries), then put it in app/src/main/jniLibs/<abi>/ and build here.");
            return;
        }
        Ui.snack(this, "Installing the toolchain\u2026 " + FileUtil.human(e.size));
        new Thread(() -> {
            try {
                NdkToolchain.install(this, e, new Net.Progress() {
                    @Override public void onBytes(long done, long total) {
                        final int pct = total > 0 ? (int) (done * 100 / total) : -1;
                        main.post(() -> {
                            if (foot != null) foot.setText("Downloading \u00B7 " + FileUtil.human(done)
                                    + (pct >= 0 ? " of " + FileUtil.human(total) + " \u00B7 " + pct + "%" : ""));
                        });
                    }
                });
                LogStore.i("NDK", "Toolchain installed (" + e.id + ")");
                main.post(() -> {
                    Ui.snack(this, "Toolchain installed");
                    build();
                });
            } catch (IOException | RuntimeException ex) {
                LogStore.w("NDK", "Install failed: " + ex.getMessage());
                final String msg = ex.getMessage();
                main.post(() -> {
                    Ui.snack(this, "Install failed: " + msg);
                    build();
                });
            }
        }).start();
    }
}
