package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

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
            label(list, "ANDROID PLATFORMS");
            for (int i = CreateProjectActivity.API.length - 1; i >= 0; i--) {
                int api = CreateProjectActivity.API[i];
                String name = "Android " + CreateProjectActivity.VER[i];
                boolean def = api == 34 || api == 36;
                View r = row(list, R.drawable.ide_ic_android, i % 4, "SDK Platform " + name,
                        "API level " + api + " \u00B7 " + SIZES[i]);
                toggleRow(r, "sdk_p" + api, def, "Install", "Installed", "Installing\u2026",
                        "API level " + api + " \u00B7 " + SIZES[i], "API level " + api + " \u00B7 installed", 2400);
            }
        } else {
            label(list, "BUILD TOOLS");
            tool("Android SDK Build-Tools 34.0.0", "Compilers, dx/d8, aapt2", "52 MB", "t_bt34", true, R.drawable.ide_ui_ic_build);
            tool("Android SDK Build-Tools 35.0.0", "Compilers, dx/d8, aapt2", "54 MB", "t_bt35", false, R.drawable.ide_ui_ic_build);
            label(list, "PLATFORM TOOLS");
            tool("Android SDK Platform-Tools", "adb and fastboot", "13 MB", "t_pt", true, R.drawable.ic_term);
            tool("Android SDK Command-line Tools", "sdkmanager, avdmanager", "152 MB", "t_cl", true, R.drawable.ide_ui_ic_code);
            label(list, "EMULATION AND NATIVE");
            tool("Android Emulator", "Virtual devices", "287 MB", "t_em", false, R.drawable.ic_phone);
            tool("NDK (Side by side)", "C and C++ toolchain", "1.1 GB", "t_ndk", false, R.drawable.ic_box);
            tool("CMake 3.22", "Native build system", "28 MB", "t_cmake", false, R.drawable.ic_layers);
        }
    }

    private void tool(String title, String desc, String size, String key, boolean def, int icon) {
        View r = row(list, icon, 1, title, desc + " \u00B7 " + size);
        toggleRow(r, key, def, "Install", "Installed", "Installing\u2026", desc + " \u00B7 " + size,
                desc + " \u00B7 installed", 2800);
    }
}
