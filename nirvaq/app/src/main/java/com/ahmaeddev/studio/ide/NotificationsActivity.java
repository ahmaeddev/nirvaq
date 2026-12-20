package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.view.View;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

public class NotificationsActivity extends SubActivity {

    private static class N {
        final int icon, tile;
        final String title, body, time;
        boolean unread;

        N(int icon, int tile, String title, String body, String time, boolean unread) {
            this.icon = icon;
            this.tile = tile;
            this.title = title;
            this.body = body;
            this.time = time;
            this.unread = unread;
        }
    }

    private final List<N> items = new ArrayList<>();

    @Override protected int contentLayout() { return R.layout.content_list; }
    @Override protected String screenTitle() { return "Notifications"; }
    @Override protected String screenSubtitle() { return "Tap to mark as read, long press to dismiss"; }
    @Override protected int actionIcon() { return R.drawable.ide_ic_check; }

    @Override
    protected void onAction() {
        for (N n : items) n.unread = false;
        build();
    }

    @Override
    protected void onReady() {
        items.add(new N(R.drawable.ic_ok, 2, "Build finished", "Weather App \u00B7 app-debug.apk is ready", "2 min", true));
        items.add(new N(R.drawable.ide_ic_android, 0, "SDK update available", "Android SDK Platform 37 can be installed", "1 h", true));
        items.add(new N(R.drawable.ide_ic_git, 1, "3 new commits", "origin/develop \u00B7 NIRVAQ Components", "Yesterday", false));
        items.add(new N(R.drawable.ic_err, 3, "Build failed", "NIRVAQ Components \u00B7 Unresolved reference: Theme", "2 d", false));
        build();
    }

    private void build() {
        list.removeAllViews();
        if (items.isEmpty()) {
            TextView t = new TextView(this);
            t.setText("You\u2019re all caught up");
            t.setTextColor(ContextCompat.getColor(this, R.color.text2));
            t.setTextSize(14);
            t.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            t.setPadding(0, Ui.dp(this, 64), 0, 0);
            list.addView(t);
            return;
        }
        for (final N n : items) {
            final View r = row(list, n.icon, n.tile, n.title, n.body + " \u00B7 " + n.time);
            r.findViewById(R.id.rDot).setVisibility(n.unread ? View.VISIBLE : View.GONE);
            r.setOnClickListener(v -> {
                n.unread = false;
                r.findViewById(R.id.rDot).setVisibility(View.GONE);
            });
            r.setOnLongClickListener(v -> {
                r.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).setDuration(180)
                        .withEndAction(() -> {
                            items.remove(n);
                            build();
                        }).start();
                return true;
            });
            Ui.press(r, r, 0.98f);
        }
    }
}
