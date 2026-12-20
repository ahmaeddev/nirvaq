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
        Sheets.input(this, "Create virtual device", "Device name", "Pixel 9", "Create",
                v -> v.isEmpty() ? "Enter a device name" : null,
                v -> {
                    String cur = prefs().getString(KEY_CUSTOM, "");
                    prefs().edit().putString(KEY_CUSTOM, cur.isEmpty() ? v : cur + "\n" + v).apply();
                    build();
                    Ui.snack(this, "\u201C" + v + "\u201D created");
                });
    }

    @Override
    protected void onReady() {
        build();
    }

    private void build() {
        list.removeAllViews();
        label(list, "VIRTUAL DEVICES");
        virtual("Pixel 8", "Android 14 \u00B7 API 34 \u00B7 arm64", "dev_pixel8", 0);
        virtual("Pixel Tablet", "Android 14 \u00B7 API 34 \u00B7 x86_64", "dev_tablet", 1);
        for (String n : custom()) virtual(n, "Android 16 \u00B7 API 36 \u00B7 x86_64", "dev_c_" + n, 2);
        label(list, "PHYSICAL DEVICES");
        View r = row(list, R.drawable.ic_phone, 3, "Galaxy S23", "USB \u00B7 Android 14 \u00B7 debugging authorised");
        toggleRow(r, "dev_s23", true, "Connect", "Connected", "Connecting\u2026",
                "USB \u00B7 not connected", "USB \u00B7 connected \u00B7 R5CW31", 1200);
    }

    private List<String> custom() {
        List<String> out = new ArrayList<>();
        String cur = prefs().getString(KEY_CUSTOM, "");
        if (!cur.isEmpty()) for (String s : cur.split("\n")) out.add(s);
        return out;
    }

    private void virtual(String name, String info, String key, int c) {
        View r = row(list, R.drawable.ic_phone, c, name, info);
        toggleRow(r, key, false, "Start", "Stop", "Starting\u2026", info, info + " \u00B7 running", 2200);
    }
}
