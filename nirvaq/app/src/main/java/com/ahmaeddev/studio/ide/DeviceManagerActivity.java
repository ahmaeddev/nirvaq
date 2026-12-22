package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.view.View;

import java.util.ArrayList;
import java.util.List;

public class DeviceManagerActivity extends SubActivity {

    private static final String KEY_CUSTOM = "custom_devices";

    @Override protected int contentLayout() { return R.layout.content_list; }
    @Override protected String screenTitle() { return "Device Manager"; }
    @Override protected String screenSubtitle() { return "Emulators and connected phones"; }
    @Override protected int actionIcon() { return R.drawable.ic_plus; }

    @Override
    protected void onAction() {
        build();
        Ui.snack(this, "Device info refreshed");
    }

    @Override
    protected void onReady() {
        build();
    }

    private void build() {
        list.removeAllViews();
        label(list, "THIS PHONE");
        row(list, R.drawable.ic_phone, 0, android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL,
                "Android " + android.os.Build.VERSION.RELEASE + " \u00B7 API "
                        + android.os.Build.VERSION.SDK_INT + " \u00B7 " + abis());
        label(list, "HARDWARE");
        row(list, R.drawable.ic_layers, 1, "CPU ABIs", abis());
        row(list, R.drawable.ic_box, 2, "Memory", memory());
        row(list, R.drawable.ic_code, 3, "Screen", screen());
        row(list, R.drawable.ic_layers, 0, "Storage", storage());
        label(list, "BUILD TARGET");
        row(list, R.drawable.ic_build, 1, "APK for this phone",
                "this device is " + android.os.Build.SUPPORTED_ABIS[0] + ", so that ABI is what its APK must carry");
        label(list, "ADB AND DEBUGGING");
        row(list, R.drawable.ic_term, 2, "USB debugging",
                "any device that allows it can install an APK straight from the build screen");
    }

    private static String abis() {
        StringBuilder b = new StringBuilder();
        for (String a : android.os.Build.SUPPORTED_ABIS) {
            if (b.length() > 0) b.append(" \u00B7 ");
            b.append(a);
        }
        return b.toString();
    }

    private String memory() {
        android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
        if (am == null) return "unknown";
        am.getMemoryInfo(mi);
        return com.ahmaeddev.studio.core.FileUtil.human(mi.totalMem - mi.availMem) + " used of "
                + com.ahmaeddev.studio.core.FileUtil.human(mi.totalMem);
    }

    private String storage() {
        android.os.StatFs s = new android.os.StatFs(getFilesDir().getAbsolutePath());
        long free = s.getAvailableBytes(), total = s.getTotalBytes();
        return com.ahmaeddev.studio.core.FileUtil.human(total - free) + " used of "
                + com.ahmaeddev.studio.core.FileUtil.human(total) + " on internal storage";
    }

    private String screen() {
        android.util.DisplayMetrics d = getResources().getDisplayMetrics();
        return d.densityDpi + " dpi \u00B7 " + d.widthPixels + " x " + d.heightPixels + " px";
    }
}
