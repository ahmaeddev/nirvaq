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
    @Override protected int actionIcon() { return R.drawable.ic_check; }

    @Override
    protected void onAction() {
        for (N n : items) n.unread = false;
        build();
    }

    @Override
    protected void onReady() {
        items.clear();
        com.ahmaeddev.studio.BuildManager m = com.ahmaeddev.studio.BuildManager.get();
        if (m.isRunning()) {
            items.add(new N(R.drawable.ic_build, 1, "Building now",
                    m.projectName() + " \u00B7 " + m.stage() + " \u00B7 " + m.percent() + "%",
                    ProjectRepo.relative(m.startedAt("", System.currentTimeMillis())), true));
        }
        // everything else here comes from the engine's own log, newest first
        List<LogStore.Entry> log = LogStore.snapshot();
        int n = 0;
        for (int i = log.size() - 1; i >= 0 && n < 12; i--) {
            LogStore.Entry e = log.get(i);
            if (!"Build".equals(e.tag)) continue;
            n++;
            boolean err = e.level >= LogStore.W;
            items.add(new N(err ? R.drawable.ic_err : R.drawable.ic_ok, err ? 3 : 2,
                    err ? "Build problem" : "Build", e.msg, ProjectRepo.relative(e.time), false));
        }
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
