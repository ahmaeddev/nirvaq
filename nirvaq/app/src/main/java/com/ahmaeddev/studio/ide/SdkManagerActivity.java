package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import androidx.core.content.ContextCompat;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

public class SdkManagerActivity extends SubActivity {

    private View tabA, tabB;
    private boolean platforms = true;
    private IndeterminateBar bar;
    private boolean busy;

    @Override protected int contentLayout() { return R.layout.content_list; }
    @Override protected String screenTitle() { return "SDK Manager"; }
    @Override protected String screenSubtitle() { return "Platforms and command-line tools"; }

    @Override
    protected void onReady() {
        LinearLayout slot = findViewById(R.id.headSlot);
        View tabs = LayoutInflater.from(this).inflate(R.layout.head_tabs, slot, false);
        slot.addView(tabs);
        bar = new IndeterminateBar(this);
        slot.addView(bar, new LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 3)));
        bar.setVisibility(View.GONE);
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
            label(list, "DOWNLOAD IN THE APP");
            sdk(com.ahmaeddev.studio.build.SdkRepo.PLATFORM);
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
            label(list, "DOWNLOAD IN THE APP");
            sdk(com.ahmaeddev.studio.build.SdkRepo.BUILD_TOOLS);
            sdk(com.ahmaeddev.studio.build.SdkRepo.PLATFORM_TOOLS);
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

    /**
     * One package of the Android SDK repository, as this app can install it.
     *
     * <p>The row says what is on the phone: the unpacked size and the member the build reads when the
     * package is there, the size still to fetch when it is not, and where a stopped download left off.
     * Tapping it opens the actions, so a package can be installed, its stopped download resumed or
     * deleted, and what was installed removed again.</p>
     */
    private void sdk(com.ahmaeddev.studio.build.SdkRepo.Entry e) {
        View r = row(list, sdkIcon(e), com.ahmaeddev.studio.build.SdkRepo.installed(this, e) > 0 ? 2 : 3,
                e.label, com.ahmaeddev.studio.build.SdkRepo.state(this, e));
        r.setOnClickListener(v -> sdkActions(e));
    }

    private static int sdkIcon(com.ahmaeddev.studio.build.SdkRepo.Entry e) {
        if (e.kind == com.ahmaeddev.studio.build.SdkRepo.Kind.PLATFORM) return R.drawable.ic_android;
        if (e.kind == com.ahmaeddev.studio.build.SdkRepo.Kind.BUILD_TOOLS) return R.drawable.ic_build;
        return R.drawable.ic_term;
    }

    private void sdkActions(final com.ahmaeddev.studio.build.SdkRepo.Entry e) {
        final java.io.File part = com.ahmaeddev.studio.build.SdkRepo.archive(this, e);
        final boolean have = com.ahmaeddev.studio.build.SdkRepo.installed(this, e) > 0;
        java.util.List<Sheets.Item> items = new java.util.ArrayList<>();
        items.add(new Sheets.Item(1, R.drawable.ic_cloud,
                have ? "Download and install it again" : "Download and install"));
        if (part.length() > 0) items.add(new Sheets.Item(2, R.drawable.ic_import,
                "Drop the stopped download (" + com.ahmaeddev.studio.core.FileUtil.human(part.length()) + " here)"));
        if (have) items.add(new Sheets.Item(3, R.drawable.ic_trash, "Remove what is installed", true));
        Sheets.actions(this, e.label, e.file + " \u00B7 " + com.ahmaeddev.studio.core.FileUtil.human(e.size)
                + " \u00B7 goes to " + e.kind.path, items, id -> {
            if (id == 1) installSdk(e);
            else if (id == 2) {
                com.ahmaeddev.studio.build.SdkRepo.discardPartial(this, e);
                LogStore.i("SDK", "Dropped the stopped download of " + e.id);
                show(platforms);
            } else {
                com.ahmaeddev.studio.build.SdkRepo.remove(this, e);
                LogStore.i("SDK", "Removed " + e.id);
                show(platforms);
            }
        });
    }

    /**
     * Downloads, verifies and unpacks one package, with the bar on the screen following the bytes.
     *
     * <p>The work runs off the main thread and only the last word comes back to it: the outcome
     * (installed, installed but unusable here, or the reason it stopped) is shown as it is, and the
     * rows are redrawn from what is now on disk.</p>
     */
    private void installSdk(final com.ahmaeddev.studio.build.SdkRepo.Entry e) {
        if (busy) {
            Ui.snack(this, "Something else is already running");
            return;
        }
        busy = true;
        bar.setProgress(0f);
        bar.setVisibility(View.VISIBLE);
        Ui.snack(this, "Downloading " + e.file + "\u2026");
        new Thread(() -> {
            String text;
            boolean ok;
            try {
                com.ahmaeddev.studio.build.SdkRepo.Outcome o = com.ahmaeddev.studio.build.SdkRepo.install(this, e,
                        new com.ahmaeddev.studio.core.Net.Progress() {
                            @Override public void onBytes(long done, long total) {
                                final float f = total > 0 ? (float) ((double) done / total) : 0f;
                                main.post(() -> {
                                    if (!isFinishing() && !isDestroyed()) bar.setProgress(f);
                                });
                            }
                        });
                ok = o.ok;
                text = o.text;
            } catch (Exception ex) {
                ok = false;
                text = ex.getMessage() == null ? ex.toString() : ex.getMessage();
            }
            final String msg = text;
            final boolean good = ok;
            main.post(() -> {
                busy = false;
                bar.setVisibility(View.GONE);
                Sheets.info(SdkManagerActivity.this, good ? e.label : "Install failed", msg);
                show(platforms);
            });
        }, "nv-sdk").start();
    }
}
