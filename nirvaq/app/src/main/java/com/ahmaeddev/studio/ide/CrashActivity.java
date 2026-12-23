package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.CrashHandler;
import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.assist.LogcatParser;
import com.ahmaeddev.studio.core.CrashStore;
import com.ahmaeddev.studio.core.FileUtil;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The crash screen: the report this app saved about itself, and the reports apps built here sent back.
 *
 * <p>Two different things end up here and they are kept apart. One is this app's own last crash, written
 * by {@link CrashHandler} before the process died, so it survives the restart. The other is a report from an
 * app built in debug mode: the crash hook the build adds to debug builds posts the trace back to
 * {@link com.ahmaeddev.studio.CrashReceiver}, which stores it here and shows a notification. Nothing is
 * fetched from anywhere and nothing is sent anywhere: both reports are files inside this app's storage.</p>
 */
public class CrashActivity extends SettingsBase {

    @Override protected String screenTitle() { return "Crashes"; }
    @Override protected String screenSubtitle() { return "This app, and the apps you build here"; }
    @Override protected int actionIcon() { return R.drawable.ic_trash; }

    @Override
    protected void onReady() {
        paint();
    }

    private void paint() {
        list.removeAllViews();

        // ---- this app ----
        final String report = CrashHandler.load(this);
        label(list, "THIS APP");
        LinearLayout c = card();
        if (report == null || report.trim().isEmpty()) {
            action(c, R.drawable.ic_ok, 2, "No crash saved",
                    "The last run ended normally, so there is nothing to report", false,
                    () -> Sheets.info(this, "No crash saved",
                            "This app writes a report here only when it is killed by an uncaught error."
                                    + " An error caught and shown as a message is not a crash and does not"
                                    + " appear on this screen; it is in Logs."));
        } else {
            final String first = firstLine(report);
            action(c, R.drawable.ic_ft_binary, 3, "Last crash",
                    first.isEmpty() ? "saved report" : first, false,
                    () -> Sheets.info(this, "Last crash", report));
            action(c, R.drawable.ic_file, 1, "Copy the report", "Puts the whole trace on the clipboard",
                    false, () -> {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("crash", report));
                        Ui.snack(this, "Report copied");
                    });
            action(c, R.drawable.ic_share, 2, "Share the report", "Send it to someone or to yourself",
                    false, () -> {
                        android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND);
                        send.setType("text/plain");
                        send.putExtra(android.content.Intent.EXTRA_SUBJECT, "NIRVAQ crash report");
                        send.putExtra(android.content.Intent.EXTRA_TEXT, report);
                        startActivity(android.content.Intent.createChooser(send, "Share crash report"));
                    });
            action(c, R.drawable.ic_trash, 3, "Remove it", "Deletes the saved report", true, () ->
                    Sheets.confirm(this, "Remove the saved report?", "This cannot be undone.", "Remove", true, () -> {
                        CrashHandler.clear(this);
                        LogStore.i("Crash", "Saved report removed");
                        paint();
                    }));
        }

        // ---- reports from apps built here ----
        final List<CrashStore.Crash> from = CrashStore.list(this);
        label(list, "REPORTED BY APPS YOU BUILT" + (from.isEmpty() ? "" : " (" + from.size() + ")"));
        c = card();
        if (from.isEmpty()) {
            action(c, R.drawable.ic_warn, 3, "No report received",
                    "Build an app in debug mode: if it crashes on the phone, the trace arrives here", false,
                    () -> Sheets.info(this, "How a report gets here",
                            "A debug build gets a small crash hook added by the build, and it is listed in the"
                                    + " build log when the app is packaged. When the app then crashes, the hook"
                                    + " sends the exception, the thread name and the app's package to this one."
                                    + "\n\nThe notification needs the notification permission; the report is"
                                    + " stored even when it is denied."
                                    + "\n\nRelease builds get no hook, so they never report back."));
        } else {
            for (int i = 0; i < from.size(); i++) {
                final CrashStore.Crash cr = from.get(i);
                String when = cr.time > 0
                        ? new SimpleDateFormat("MM-dd HH:mm", Locale.US).format(new Date(cr.time)) : "?";
                String what = LogcatParser.firstException(cr.trace);
                action(c, R.drawable.ic_err, i % Ui.TILE.length, cr.pkg,
                        when + (cr.thread.isEmpty() || "null".equals(cr.thread) ? "" : " \u00B7 " + cr.thread)
                                + (what == null || what.isEmpty() ? "" : " \u00B7 " + what), false,
                        () -> Sheets.info(this, cr.pkg, cr.trace));
            }
            action(c, R.drawable.ic_trash, 3, "Clear the reports", "Deletes all " + from.size()
                    + " report(s) from built apps", true, () ->
                    Sheets.confirm(this, "Clear all reports?", "Every report from a built app is deleted.",
                            "Clear", true, () -> {
                                CrashStore.clear(this);
                                LogStore.i("Crash", "Built-app reports cleared");
                                paint();
                            }));
        }

        label(list, "ALSO HERE");
        c = card();
        action(c, R.drawable.ic_history, 0, "Open Logs",
                "The full log of this app, including everything caught before it could crash", false, () ->
                startActivity(new android.content.Intent(this, LogsActivity.class)));
        action(c, R.drawable.ic_term, 1, "System logcat", "The Android log for this app's process", false, () ->
                Sheets.info(this, "logcat", CrashHandler.logcat()));

        TextView foot = new TextView(this);
        foot.setText("Reports are files in this app's storage. Nothing is uploaded, and the screen never"
                + " contacts a server to show them.");
        foot.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.text2));
        foot.setTextSize(12);
        foot.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 16));
        list.addView(foot);
    }

    /** The first line of a report that names something, for the row's second line. */
    private static String firstLine(String report) {
        for (String l : report.split("\n")) {
            String t = l.trim();
            if (!t.isEmpty() && !t.startsWith("NIRVAQ") && !t.startsWith("===")) return t;
        }
        return "";
    }
}
