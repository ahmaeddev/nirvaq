package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import androidx.core.content.ContextCompat;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

public class SdkManagerActivity extends SubActivity {

    private static final String[] SIZES = {"62 MB", "63 MB", "65 MB", "68 MB", "70 MB", "74 MB", "78 MB", "82 MB",
            "86 MB", "92 MB", "96 MB", "101 MB", "104 MB"};
    private View tabA, tabB;
    private boolean platforms = true;

    @Override protected int contentLayout() { return R.layout.content_list; }
    @Override protected String screenTitle() { return "SDK Manager"; }
    @Override protected String screenSubtitle() { return "Platforms and command-line tools"; }

    @Override
    protected void onReady() {
        LinearLayout slot = findViewById(R.id.headSlot);
        View tabs = LayoutInflater.from(this).inflate(R.layout.head_tabs, slot, false);
        slot.addView(tabs);
        tabA = tabs.findViewById(R.id.tabA);
        tabB = tabs.findViewById(R.id.tabB);
        ((android.widget.TextView) tabA).setText("SDK Platforms");
        ((android.widget.TextView) tabB).setText("SDK Tools");
        tabA.setOnClickListener(v -> show(true));
        tabB.setOnClickListener(v -> show(false));
        show(true);
    }

    private void show(boolean p) {
        platforms = p;
        tabA.setSelected(p);
        tabB.setSelected(!p);
        list.removeAllViews();
        if (p) {
            label(list, "PLATFORM");
            item("SDK Platform 34", "compile stubs every project compiles against",
                    com.ahmaeddev.studio.build.Toolchain.androidJar(this), "", R.drawable.ic_android);
            item("Core lambda stubs", "desugaring support for lambdas and default methods",
                    com.ahmaeddev.studio.build.Toolchain.lambdaStubs(this), "", R.drawable.ic_layers);
            item("Annotation API", "jsr269 api used while processing annotations",
                    com.ahmaeddev.studio.build.Toolchain.jsr269Api(this), "", R.drawable.ic_code);
        } else {
            label(list, "BUILD TOOLS");
            item("aapt2", "compiles and links resources",
                    com.ahmaeddev.studio.build.Toolchain.aapt2(this),
                    com.ahmaeddev.studio.build.Toolchain.aapt2Version(this), R.drawable.ic_build);
            item("aidl", "Android interface definition language compiler",
                    com.ahmaeddev.studio.build.Toolchain.aidl(this), "", R.drawable.ic_code);
            item("zipalign", "aligns uncompressed data inside an APK",
                    com.ahmaeddev.studio.build.Toolchain.zipalign(this), "", R.drawable.ic_box);
            item("dexdump", "reads dex files, used while checking a build",
                    com.ahmaeddev.studio.build.Toolchain.dexdump(this), "", R.drawable.ic_term);
            label(list, "COMPILERS");
            item("ECJ", "Java compiler (ecj-jvm.jar)",
                    com.ahmaeddev.studio.build.Toolchain.ecjJar(this), "", R.drawable.ic_code);
            item("Studio JVM host", "runs the compiler in its own process (ahmaeddev-jvmhost.jar)",
                    com.ahmaeddev.studio.build.Toolchain.jvmHostJar(this), "", R.drawable.ic_layers);
            label(list, "TERMINAL");
            item("busybox", "the shell the terminal screen runs in",
                    new java.io.File(getApplicationInfo().nativeLibraryDir, "libbusybox.so"), "", R.drawable.ic_term);
            item("proot", "jail used to enter a Debian rootfs",
                    new java.io.File(getApplicationInfo().nativeLibraryDir, "libproot.so"), "", R.drawable.ic_term);
        }
        TextView foot = new TextView(this);
        foot.setText(com.ahmaeddev.studio.build.Toolchain.status(this));
        foot.setTextColor(ContextCompat.getColor(this, R.color.text2));
        foot.setTextSize(12);
        foot.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 16));
        list.addView(foot);
    }

    /** One row per real file: its path, its size, and an unpack action when it is not there yet. */
    private void item(String title, String desc, java.io.File f, String extra, int icon) {
        final boolean ready = f != null && f.isFile();
        String state = ready ? "installed \u00B7 " + com.ahmaeddev.studio.core.FileUtil.human(f.length())
                : "not unpacked yet";
        if (ready && extra != null && !extra.isEmpty()) state = extra + " \u00B7 " + state;
        View r = row(list, icon, ready ? 2 : 3, title, desc + " \u00B7 " + state);
        r.setOnClickListener(v -> {
            if (ready) {
                Ui.snack(this, f.getAbsolutePath());
                return;
            }
            Ui.snack(this, "Unpacking the bundled tools\u2026");
            new Thread(() -> {
                try {
                    com.ahmaeddev.studio.build.Toolchain.ensure(SdkManagerActivity.this);
                } catch (Throwable t) {
                    LogStore.e("SDK", "could not unpack the tools", t);
                }
                main.post(() -> show(platforms));
            }).start();
        });
    }
}
