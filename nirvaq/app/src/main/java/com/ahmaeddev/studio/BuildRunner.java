package com.ahmaeddev.studio;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ahmaeddev.studio.build.AutoFix;
import com.ahmaeddev.studio.build.BuildEngine;
import com.ahmaeddev.studio.build.Catalog;
import com.ahmaeddev.studio.build.ErrorHints;
import com.ahmaeddev.studio.build.LibraryDetector;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Installer;
import com.ahmaeddev.studio.core.Prefs;
import com.ahmaeddev.studio.core.Project;
import com.ahmaeddev.studio.core.UI;
import com.ahmaeddev.studio.core.Res;
import com.ahmaeddev.studio.core.Fonts;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Shows build progress, the success dialog (download / install / share) and the clickable error list. */
final class BuildRunner {
    private BuildRunner() {}

    private static volatile ProgressUi active;

    /** Starts a build in the foreground service and shows the progress dialog. */
    static void start(IdeActivity act, Project p, BuildEngine.Options opt) {
        if (!BuildManager.get().start(act, p, opt)) {
            UI.toast(act, BuildManager.get().isRunning() ? "A build is already running" : "Could not start the build service");
            if (BuildManager.get().isRunning()) attach(act, p);
            return;
        }
        attach(act, p);
    }

    /** Call from onResume: re-attaches to a running build or shows a result that arrived while the app was in the background. */
    static void attach(IdeActivity act, Project p) {
        String root = p.root.getAbsolutePath();
        BuildManager m = BuildManager.get();
        if (m.isRunningFor(root)) {
            ProgressUi cur = active;
            if (cur != null && cur.act == act && cur.dlg != null && cur.dlg.isShowing()) return;
            detach(act);                       // this activity's own screen, if it is still up
            ProgressUi stale = active;         // a screen left behind by an activity that is gone
            if (stale != null) {
                active = null;
                stale.close();
            }
            ProgressUi ui = new ProgressUi(act, p);
            active = ui;
            ui.show();
            return;
        }
        BuildEngine.Result r = m.takeUnseenResult(root);
        if (r != null) showResult(act, p, r);
    }

    /** Closes the progress screen only if it belongs to {@code act}; another activity's screen is left alone. */
    static void detach(IdeActivity act) {
        ProgressUi ui = active;
        if (ui == null || ui.act != act) return;
        active = null;
        ui.close();
    }

    /** Once, after a build that took real time, offer the battery exemption with the reason. */
    static void maybeAskBattery(final IdeActivity act) {
        android.os.PowerManager pm = (android.os.PowerManager) act.getSystemService(android.content.Context.POWER_SERVICE);
        if (pm != null && pm.isIgnoringBatteryOptimizations(act.getPackageName())) return;
        if (Prefs.bool(act, "asked_battery", false)) return;
        Prefs.put(act, "asked_battery", true);
        UI.dialog(act)
                .setTitle(Res.s(R.string.battery_title))
                .setMessage(Res.s(R.string.battery_why))
                .setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.battery_allow), (d, w) -> {
                    try {
                        android.content.Intent i = new android.content.Intent(
                                android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                        i.setData(android.net.Uri.parse("package:" + act.getPackageName()));
                        act.startActivity(i);
                    } catch (Exception e) {
                        try {
                            act.startActivity(new android.content.Intent(
                                    android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                        } catch (Exception ignored) {
                            UI.toast(act, Res.s(R.string.battery_manual));
                        }
                    }
                }).show();
    }

    private static void showResult(IdeActivity act, Project p, BuildEngine.Result r) {
        act.onBuildFinished(r);
        maybeAskBattery(act);
        if (r.success) showSuccess(act, p, r);
        else if (r.cancelled) UI.toast(act, Res.s(R.string.build_cancelled));
        else if (act.consumeAiHandled()) { /* the AI fix loop continues in the chat */ }
        else showErrors(act, p, r);
    }

    /** Header used by the progress, success and error panels: icon, title, subtitle. */
    private static View header(IdeActivity act, int icon, int colorAttr, String title, String sub) {
        LinearLayout h = UI.hbox(act);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPaddingRelative(0, UI.dp(act, 4), 0, UI.dp(act, 12));
        android.widget.ImageView iv = new android.widget.ImageView(act);
        iv.setImageResource(icon);
        iv.setColorFilter(UI.color(act, colorAttr));
        h.addView(iv, new LinearLayout.LayoutParams(UI.dp(act, 26), UI.dp(act, 26)));
        LinearLayout col = UI.vbox(act);
        col.setPaddingRelative(UI.dp(act, 12), 0, 0, 0);
        TextView t = UI.label(act, title, 16, false);
        t.setTypeface(Fonts.medium());
        t.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        col.addView(t);
        if (sub != null && !sub.isEmpty()) col.addView(UI.label(act, sub, 12, true));
        h.addView(col);
        return h;
    }

    /** A button that carries its icon, so no action is text only. */
    private static TextView action(IdeActivity act, int icon, String text, boolean primary) {
        TextView b = UI.button(act, text, primary);
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
        b.setCompoundDrawablePadding(UI.dp(act, 8));
        android.graphics.drawable.Drawable d = b.getCompoundDrawablesRelative()[0];
        if (d != null) {
            d = d.mutate();
            d.setTint(UI.color(act, primary ? R.attr.bOnAccent : R.attr.bText));
            b.setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null);
        }
        return b;
    }

    // ------------------------------------------------------------------ progress

    private static final class ProgressUi implements BuildManager.Listener {
        final IdeActivity act;
        final Project p;
        AlertDialog dlg;
        TextView title, time, log, tabOutput, tabProblems, dlName, dlSize;
        View dlBox;
        ProgressBar dlBar;
        ProgressBar bar;
        LinearLayout stages, problems;
        ScrollView svLog, svProblems;
        final StringBuilder shown = new StringBuilder();
        // resume from the build's own start so leaving the app and coming back does not restart
        // the clock: BuildManager records the instant the service began the build.
        final android.os.Handler ticker = new android.os.Handler(android.os.Looper.getMainLooper());
        final List<StageRow> stageRows = new ArrayList<>();
        int shownPercent;
        boolean showingProblems;
        int problemCount;

        /** One line of the stage list: its views and when it started. */
        private static final class StageRow {
            final String name;
            final LinearLayout row;
            final android.widget.FrameLayout slot;
            final TextView label, time;
            final long startedAt = System.currentTimeMillis();
            StageRow(String name, LinearLayout row, android.widget.FrameLayout slot, TextView label, TextView time) {
                this.name = name; this.row = row; this.slot = slot; this.label = label; this.time = time;
            }
        }

        private long started;

        ProgressUi(IdeActivity act, Project p) {
            this.act = act;
            this.p = p;
            this.started = BuildManager.get().startedAt(p.root.getAbsolutePath(), System.currentTimeMillis());
        }

        long started() { return started; }

        void show() {
            View root = android.view.LayoutInflater.from(act).inflate(R.layout.sheet_build, null, false);
            title = root.findViewById(R.id.tvBuildTitle);
            time = root.findViewById(R.id.tvBuildTime);
            bar = root.findViewById(R.id.pbBuild);
            stages = root.findViewById(R.id.llStages);
            log = root.findViewById(R.id.tvLog);
            svLog = root.findViewById(R.id.svLog);
            svProblems = root.findViewById(R.id.svProblems);
            problems = root.findViewById(R.id.llProblems);
            tabOutput = root.findViewById(R.id.tabOutput);
            tabProblems = root.findViewById(R.id.tabProblems);
            dlBox = root.findViewById(R.id.llDownload);
            dlBar = root.findViewById(R.id.pbDl);
            dlName = root.findViewById(R.id.tvDlName);
            dlSize = root.findViewById(R.id.tvDlSize);
            View bg = root.findViewById(R.id.btnBackground);
            View cancel = root.findViewById(R.id.btnCancelBuild);

            BuildManager m = BuildManager.get();
            title.setText(Res.s(R.string.building_arg_1_arg_2, m.projectName(), m.variantName()));
            dlg = UI.dialog(act).setView(root).setCancelable(false).create();
            dlg.show();

            root.findViewById(R.id.ibBuildClose).setOnClickListener(v -> close());
            bg.setOnClickListener(v -> close());
            cancel.setOnClickListener(v -> {
                ((TextView) v).setText(Res.s(R.string.cancelling));
                BuildManager.get().cancel();
            });
            tabOutput.setOnClickListener(v -> showTab(false));
            tabProblems.setOnClickListener(v -> showTab(true));
            showTab(false);

            // Seed the log and register as a listener inside the manager's own lock. A line
            // appended between the snapshot and attach() can no longer be lost, and the stamp
            // BuildManager records at attach keeps the in-flight ones from arriving twice.
            synchronized (m) {
                shown.append(m.logSnapshot());
                log.setText(shown);
                m.attach(this);
            }
            bar.setProgress(0);
            setProgress(m.percent());
            for (String st : stageHistory(m)) addStage(st);
            tick();
        }

        /** stages already finished before this screen was attached (build started in the background) */
        private List<String> stageHistory(BuildManager m) {
            List<String> out = new ArrayList<>();
            String cur = m.stage();
            if (cur != null && !cur.isEmpty()) out.add(cur);
            return out;
        }

        private void tick() {
            ticker.postDelayed(new Runnable() {
                @Override public void run() {
                    if (dlg == null || !dlg.isShowing()) return;
                    long s = (System.currentTimeMillis() - started()) / 1000;
                    time.setText(String.format(Locale.US, "%d:%02d", s / 60, s % 60));
                    ticker.postDelayed(this, 500);
                }
            }, 100);
        }

        private void showTab(boolean p) {
            showingProblems = p;
            svLog.setVisibility(p ? View.GONE : View.VISIBLE);
            svProblems.setVisibility(p ? View.VISIBLE : View.GONE);
            tabOutput.setTextColor(UI.color(act, p ? R.attr.bTextDim : R.attr.bAccent));
            tabProblems.setTextColor(UI.color(act, p ? R.attr.bAccent : R.attr.bTextDim));
            tabOutput.setTypeface(p ? Fonts.regular() : Fonts.medium());
            tabProblems.setTypeface(p ? Fonts.medium() : Fonts.regular());
        }

        private void setProgress(int to) {
            android.animation.ObjectAnimator.ofInt(bar, "progress", shownPercent, Math.max(0, Math.min(100, to)))
                    .setDuration(240).start();
            shownPercent = to;
        }

        /** Adds a stage row and animates it in; the previous stage is closed off as done. */
        private void addStage(String name) {
            if (name == null || name.isEmpty()) return;
            for (StageRow r : stageRows) if (name.equals(r.name)) { markActive(r); return; }
            for (StageRow r : stageRows) markDone(r);

            LinearLayout row = UI.hbox(act);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPaddingRelative(0, UI.dp(act, 5), 0, UI.dp(act, 5));

            android.widget.FrameLayout slot = new android.widget.FrameLayout(act);
            row.addView(slot, new LinearLayout.LayoutParams(UI.dp(act, 18), UI.dp(act, 18)));

            TextView n = UI.label(act, name, 13, false);
            n.setPaddingRelative(UI.dp(act, 10), 0, 0, 0);
            row.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            TextView t = UI.label(act, "", 11, true);
            t.setTypeface(Fonts.mono());
            row.addView(t);

            row.setAlpha(0f);
            row.setTranslationY(UI.dp(act, 4));
            stages.addView(row);
            row.animate().alpha(1f).translationY(0).setDuration(180).start();

            StageRow r = new StageRow(name, row, slot, n, t);
            stageRows.add(r);
            markActive(r);
            final ScrollView sv = (ScrollView) stages.getParent();
            if (sv != null) sv.post(new Runnable() {
                @Override public void run() { sv.fullScroll(View.FOCUS_DOWN); }
            });
        }

        private void markActive(StageRow r) {
            r.slot.removeAllViews();
            ProgressBar sp = new ProgressBar(act);
            sp.setIndeterminate(true);
            r.slot.addView(sp, new android.widget.FrameLayout.LayoutParams(UI.dp(act, 16), UI.dp(act, 16), Gravity.CENTER));
            r.label.setTextColor(UI.color(act, R.attr.bText));
            r.label.setTypeface(Fonts.medium());
        }

        private void markDone(StageRow r) {
            if (r.slot.getChildCount() == 1 && r.slot.getChildAt(0) instanceof android.widget.ImageView) return;
            r.slot.removeAllViews();
            android.widget.ImageView iv = new android.widget.ImageView(act);
            iv.setImageResource(R.drawable.ic_check);
            iv.setColorFilter(UI.color(act, R.attr.bAccent));
            r.slot.addView(iv, new android.widget.FrameLayout.LayoutParams(UI.dp(act, 14), UI.dp(act, 14), Gravity.CENTER));
            iv.setScaleX(0.6f); iv.setScaleY(0.6f);
            iv.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
            long ms = System.currentTimeMillis() - r.startedAt;
            r.time.setText(ms < 1000 ? ms + " ms" : String.format(Locale.US, "%.1f s", ms / 1000.0));
            r.label.setTextColor(UI.color(act, R.attr.bTextDim));
            r.label.setTypeface(Fonts.regular());
        }

        void close() {
            ticker.removeCallbacksAndMessages(null);
            BuildManager.get().detach(this);
            if (dlg != null && dlg.isShowing()) dlg.dismiss();
        }

        @Override public void onStage(String s, int percent) {
            addStage(s);
            setProgress(percent);
            if (!s.startsWith("Resolving") && dlBox != null) {
                dlBox.setVisibility(View.GONE);
                dlBar.setVisibility(View.GONE);
            }
        }

        @Override public void onDownload(String name, long done, long total, int files) {
            dlBox.setVisibility(View.VISIBLE);
            dlBar.setVisibility(View.VISIBLE);
            dlName.setText(name);
            dlSize.setText(FileUtil.human(done) + (total > 0 ? " / " + FileUtil.human(total) : ""));
            if (total > 0) { dlBar.setIndeterminate(false); dlBar.setProgress((int) (done * 1000 / total)); }
            else dlBar.setIndeterminate(true);
        }

        @Override public void onLog(String line) {
            shown.append(line).append('\n');
            if (shown.length() > 24000) shown.delete(0, shown.length() - 16000);
            log.setText(shown);
            if (line.contains(": error:") || line.contains("error:")) addProblem(line);
            svLog.post(new Runnable() { @Override public void run() { svLog.fullScroll(View.FOCUS_DOWN); } });
        }

        private void addProblem(String line) {
            problemCount++;
            tabProblems.setText(Res.s(R.string.problems) + " (" + problemCount + ")");
            TextView t = UI.label(act, line.trim(), 12, false);
            t.setTypeface(Fonts.mono());
            t.setTextColor(UI.color(act, R.attr.bError));
            t.setPaddingRelative(0, UI.dp(act, 4), 0, UI.dp(act, 4));
            problems.addView(t);
        }

        @Override public void onFinished(BuildEngine.Result r) {
            close();
            if (active == this) active = null;
            showResult(act, p, r);
        }
    }

    // ------------------------------------------------------------------ success

    private static void showSuccess(final IdeActivity act, final Project p, final BuildEngine.Result r) {
        final File out = r.output();
        LinearLayout box = UI.vbox(act);
        box.setPaddingRelative(UI.dp(act, 20), UI.dp(act, 14), UI.dp(act, 20), UI.dp(act, 12));
        final AlertDialog[] d = new AlertDialog[1];
        final boolean isLibrary = r.library != null && !r.library.isEmpty();
        box.addView(header(act, R.drawable.ic_check, R.attr.bAccent,
                Res.s(r.aab != null ? R.string.bundle_ready
                        : isLibrary ? R.string.library_ready : R.string.build_successful),
                out.getName() + "  ·  " + FileUtil.human(out.length())));

        StringBuilder info = new StringBuilder();
        info.append(Res.s(R.string.variant_arg_1, r.variant))
                .append("  ·  ").append(String.format(Locale.US, "%.1f", r.millis / 1000.0)).append(" s");
        if (r.mapping != null) info.append("\nR8: ").append(r.mapping.getPath());
        info.append(SignDialog.resultText(r));
        TextView t = UI.label(act, info.toString(), 12, true);
        t.setTextIsSelectable(true);
        t.setPaddingRelative(0, 0, 0, UI.dp(act, 10));
        box.addView(t);
        TextView download = action(act, R.drawable.mi_download, Res.s(R.string.download), true);
        TextView install = action(act, R.drawable.mi_phone, Res.s(R.string.install), false);
        if (isLibrary) install.setVisibility(View.GONE);   // a jar/aar is not installable
        TextView share = action(act, R.drawable.ic_share, Res.s(R.string.share), false);
        TextView close = action(act, R.drawable.ic_close, Res.s(R.string.close), false);
        box.addView(download);
        TextView signBtn = action(act, R.drawable.mi_shield,
                r.aab == null ? Res.s(r.keyDebug ? R.string.sign_apk : R.string.re_sign_apk) : Res.s(R.string.backup_key), false);
        box.addView(signBtn);
        final String keyName = r.keyName;
        if (r.aab != null) {
            TextView copyKey = action(act, R.drawable.mi_copy, Res.s(R.string.copy_key_details), false);
            box.addView(copyKey);
            copyKey.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { SignDialog.copyDetails(act, keyName); } });
        }
        signBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (r.aab == null) { d[0].dismiss(); SignDialog.show(act, p, false); }
                else {
                    File f = SignDialog.backupFile(act, keyName);
                    UI.toastLong(act, f != null ? "Key saved to " + f.getAbsolutePath() : "Debug key cannot be backed up");
                }
            }
        });
        if (r.aab == null) box.addView(install);
        if (r.aab == null) {
            TextView open = action(act, R.drawable.ic_play, Res.s(R.string.open_app), false);
            TextView logs = action(act, R.drawable.ic_bug, Res.s(R.string.logcat_crashes), false);
            box.addView(open);
            box.addView(logs);
            final String appId = p.activeVariant().applicationId;
            open.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    android.content.Intent li = act.getPackageManager().getLaunchIntentForPackage(appId);
                    if (li == null) UI.toast(act, Res.s(R.string.install_the_app_first_install_button));
                    else act.startActivity(li);
                }
            });
            logs.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    act.startActivity(new android.content.Intent(act, LogcatActivity.class).putExtra("package", appId));
                }
            });
        }
        box.addView(share);
        box.addView(close);
        download.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    File f = Installer.copyToDownloads(out);
                    UI.toastLong(act, Res.s(R.string.saved_to_arg_1, f.getAbsolutePath()));
                } catch (Exception e) {
                    UI.toastLong(act, Res.s(R.string.download_failed_arg_1, e.getMessage()));
                }
            }
        });
        install.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Installer.install(act, out); }
        });
        share.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Installer.share(act, out); }
        });
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d[0].dismiss(); }
        });
        d[0] = UI.dialog(act).setView(box).create();
        d[0].show();
        if (r.aab == null && com.ahmaeddev.studio.core.Prefs.bool(act, com.ahmaeddev.studio.core.Prefs.AUTO_INSTALL, false)) Installer.install(act, out);
    }

    // ------------------------------------------------------------------ errors

    static void showErrors(final IdeActivity act, final Project p, final BuildEngine.Result r) {
        LinearLayout box = UI.vbox(act);
        box.setPaddingRelative(UI.dp(act, 16), UI.dp(act, 14), UI.dp(act, 16), UI.dp(act, 12));
        final AlertDialog[] d = new AlertDialog[1];
        final boolean kotlinNeedsRuntime = r.errorText != null && r.errorText.contains("Kotlin needs the JVM runtime");
        TextView aiFix = new TextView(act);
        aiFix.setText(Res.s(R.string.ahmaeddev_ai_fix));
        aiFix.setTextSize(12.5f);
        aiFix.setTypeface(Fonts.medium());
        aiFix.setTextColor(UI.color(act, R.attr.bOnAccent));
        aiFix.setBackgroundResource(R.drawable.bg_btn_primary);
        aiFix.setPaddingRelative(UI.dp(act, 12), UI.dp(act, 7), UI.dp(act, 12), UI.dp(act, 7));
        aiFix.setOnClickListener(v -> { d[0].dismiss(); act.startAiFix(r); });

        LinearLayout titleRow = UI.hbox(act);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(header(act, R.drawable.mi_x_circle, R.attr.bError,
                Res.s(kotlinNeedsRuntime ? R.string.kotlin_needs_runtime : R.string.build_failed), null),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipLp.setMarginStart(UI.dp(act, 8));
        titleRow.addView(aiFix, chipLp);
        box.addView(titleRow);
        boolean fixable = false;
        for (BuildEngine.Diag g : r.diags) if (isUnresolved(g)) { fixable = true; break; }
        boolean autoFixable = false;
        for (BuildEngine.Diag g : r.diags) if (AutoFix.canFix(p, g)) { autoFixable = true; break; }
        if (autoFixable) {
            TextView auto = action(act, R.drawable.mi_bolt, Res.s(R.string.autofix_all), false);
            auto.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    autoFixAll(act, p, r);
                    d[0].dismiss();
                }
            });
            box.addView(auto);
        }
        if (fixable) {
            TextView fix = action(act, R.drawable.mi_bolt, Res.s(R.string.quick_fix_all), true);
            fix.setOnClickListener(v -> { d[0].dismiss(); quickFix(act, p, r); });
            box.addView(fix);
        }
        if (kotlinNeedsRuntime) {
            TextView install = action(act, R.drawable.mi_download, Res.s(R.string.install_now), true);
            install.setOnClickListener(v -> {
                d[0].dismiss();
                act.startActivity(new android.content.Intent(act, SettingsActivity.class));
            });
            box.addView(install);
            TextView note = UI.label(act, Res.s(R.string.kotlin_runtime_body), 12, true);
            note.setPaddingRelative(0, UI.dp(act, 10), 0, UI.dp(act, 4));
            note.setTextDirection(View.TEXT_DIRECTION_LOCALE);
            box.addView(note);
        }

        final List<BuildEngine.Diag> rows = new ArrayList<>();
        for (BuildEngine.Diag g : r.diags) if (g.error && g.file != null && new File(g.file).isFile()) rows.add(g);

        ScrollView sv = new ScrollView(act);
        LinearLayout list = UI.vbox(act);
        sv.addView(list);
        if (rows.isEmpty()) {
            TextView t = new TextView(act);
            t.setText(r.errorText);
            t.setTextIsSelectable(true);
            t.setTypeface(Typeface.MONOSPACE);
            t.setTextSize(11);
            t.setTextColor(UI.color(act, R.attr.bText));
            t.setPaddingRelative(UI.dp(act, 10), UI.dp(act, 8), UI.dp(act, 10), UI.dp(act, 8));
            t.setBackgroundResource(R.drawable.bg_input);
            list.addView(t);
            String h = ErrorHints.hint(r.errorText, null);
            if (h != null) {
                TextView ht = UI.label(act, Res.s(R.string.hint_arg_1, h), 12, true);
                ht.setPaddingRelative(0, UI.dp(act, 8), 0, 0);
                list.addView(ht);
            }
        } else {
            TextView head = UI.label(act, Res.s(R.string.arg_1_arg_2_tap_one_to_jump_to_the_line, rows.size(), (rows.size() == 1 ? " problem" : " problems")), 12, true);
            head.setPaddingRelative(0, 0, 0, UI.dp(act, 6));
            list.addView(head);
            int shown = 0;
            for (final BuildEngine.Diag g : rows) {
                if (shown++ >= 60) break;
                list.addView(row(act, p, g, d));
            }
        }
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UI.dp(act, 340)));

        LinearLayout btns = UI.hbox(act);
        TextView copy = UI.button(act, Res.s(R.string.copy_all), true);
        TextView full = UI.button(act, Res.s(R.string.log_full), false);
        TextView close = UI.button(act, Res.s(R.string.close), false);
        btns.addView(copy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        btns.addView(new View(act), new LinearLayout.LayoutParams(UI.dp(act, 6), 1));
        btns.addView(full, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        btns.addView(new View(act), new LinearLayout.LayoutParams(UI.dp(act, 6), 1));
        btns.addView(close, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        btns.setGravity(Gravity.CENTER);
        box.addView(btns);
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                UI.copy(act, Res.s(R.string.app_build_errors), r.errorText);
                UI.toast(act, Res.s(R.string.all_errors_copied));
            }
        });
        full.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showLog(act, r); }
        });
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d[0].dismiss(); }
        });
        d[0] = UI.dialog(act).setView(box).create();
        d[0].show();
    }

    /** Errors that a missing import would explain. */
    /** Applies every rule that recognises an error, then says what changed. */
    private static void autoFixAll(final IdeActivity act, final Project p, final BuildEngine.Result r) {
        final AutoFix.Result all = new AutoFix.Result();
        int fixed = 0;
        for (BuildEngine.Diag g : r.diags) {
            if (!AutoFix.canFix(p, g)) continue;
            AutoFix.Result one = AutoFix.fix(p, g, com.ahmaeddev.studio.build.Toolchain.androidJar(act));
            com.ahmaeddev.studio.build.FixRules.Rule rule =
                    com.ahmaeddev.studio.build.FixRules.first(act, g.message);
            if (rule != null && rule.confidence >= 0.5) AutoFix.applyRule(p, g, rule, one);
            if (one.changed()) {
                fixed++;
                all.changes.addAll(one.changes);
            }
        }
        try { p.save(); } catch (Exception ignored) { }
        if (fixed == 0) { UI.toast(act, Res.s(R.string.autofix_nothing)); return; }
        StringBuilder sb = new StringBuilder();
        for (String c : all.changes) sb.append("• ").append(c).append('\n');
        UI.dialog(act).setTitle(Res.s(R.string.autofix_done_arg_1, fixed))
                .setMessage(sb.toString().trim())
                .setNegativeButton(Res.s(R.string.close), null)
                .setPositiveButton(Res.s(R.string.build), new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface di, int w) { act.runBuild(); }
                }).show();
    }

    private static boolean isUnresolved(BuildEngine.Diag g) {
        String m = g.message == null ? "" : g.message;
        return m.contains("cannot be resolved") || m.contains("cannot find symbol");
    }

    /** The symbol an error is about: "X cannot be resolved …" or the name on that source line. */
    private static String symbolOf(BuildEngine.Diag g) {
        String m = g.message == null ? "" : g.message.trim();
        java.util.regex.Matcher mm = java.util.regex.Pattern
                .compile("^([A-Za-z_$][\\w$]*)\\s+cannot be resolved").matcher(m);
        if (mm.find()) return mm.group(1);
        try {
            File f = new File(g.file);
            String[] lines = FileUtil.readText(f).split("\\n", -1);
            if (g.line > 0 && g.line <= lines.length) {
                java.util.regex.Matcher w = java.util.regex.Pattern
                        .compile("\\b([A-Z][A-Za-z0-9_$]{2,})\\b").matcher(lines[g.line - 1]);
                if (w.find()) return w.group(1);
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    /**
     * Adds the imports the errors ask for. One candidate is applied silently; several are offered
     * as a list, so the fix never guesses between two classes with the same simple name.
     */
    static void quickFix(final IdeActivity act, final Project p, final BuildEngine.Result r) {
        final File jar = com.ahmaeddev.studio.build.Toolchain.androidJar(act);
        final java.util.Map<String, java.util.List<String>> bySymbol = new java.util.LinkedHashMap<>();
        final java.util.Map<String, File> fileOfSymbol = new java.util.LinkedHashMap<>();
        for (BuildEngine.Diag g : r.diags) {
            if (!isUnresolved(g) || g.file == null) continue;
            String sym = symbolOf(g);
            if (sym.isEmpty() || bySymbol.containsKey(sym)) continue;
            java.util.List<String> cands = com.ahmaeddev.studio.build.ImportIndex.candidates(jar, sym, p.javaDirs);
            if (cands.isEmpty()) continue;
            bySymbol.put(sym, cands);
            fileOfSymbol.put(sym, new File(g.file));
        }
        if (bySymbol.isEmpty()) {
            UI.toastLong(act, Res.s(R.string.no_automatic_fix_found));
            return;
        }
        int applied = 0;
        java.util.List<String> ambiguous = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, java.util.List<String>> e : bySymbol.entrySet()) {
            if (e.getValue().size() == 1) {
                if (applyImport(fileOfSymbol.get(e.getKey()), e.getValue().get(0))) applied++;
            } else ambiguous.add(e.getKey());
        }
        if (applied > 0) UI.toastLong(act, Res.s(R.string.fixed_arg_1_imports_rebuild_to_check, applied));
        if (!ambiguous.isEmpty()) pickImport(act, ambiguous.get(0), bySymbol, fileOfSymbol);
    }

    private static boolean applyImport(File f, String fqcn) {
        try {
            String text = FileUtil.readText(f);
            String out = com.ahmaeddev.studio.build.ImportIndex.addImport(text, fqcn);
            if (out.equals(text)) return false;
            FileUtil.writeText(f, out);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void pickImport(final IdeActivity act, final String symbol,
                                   final java.util.Map<String, java.util.List<String>> bySymbol,
                                   final java.util.Map<String, File> fileOfSymbol) {
        java.util.List<String> cands = bySymbol.get(symbol);
        com.ahmaeddev.studio.core.MenuSheet m = new com.ahmaeddev.studio.core.MenuSheet(act)
                .header(Res.s(R.string.import_which_arg_1, symbol));
        for (int i = 0; i < Math.min(cands.size(), 30); i++)
            m.add(i, R.drawable.ic_import, cands.get(i));
        final java.util.List<String> list = cands;
        m.show(act.findViewById(android.R.id.content), new com.ahmaeddev.studio.core.MenuSheet.Pick() {
            @Override public void on(int id) {
                if (id < 0 || id >= list.size()) return;
                if (applyImport(fileOfSymbol.get(symbol), list.get(id)))
                    UI.toastLong(act, Res.s(R.string.fixed_arg_1_imports_rebuild_to_check, 1));
            }
        });
    }

    private static View row(final IdeActivity act, final Project p, final BuildEngine.Diag g, final AlertDialog[] dlg) {
        LinearLayout r = UI.vbox(act);
        r.setBackgroundResource(R.drawable.bg_card);
        r.setPaddingRelative(UI.dp(act, 12), UI.dp(act, 10), UI.dp(act, 12), UI.dp(act, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UI.dp(act, 8);
        r.setLayoutParams(lp);
        String rel = FileUtil.relPath(p.root, new File(g.file));
        TextView where = UI.label(act, rel + (g.line > 0 ? "  :  " + g.line : ""), 12, false);
        where.setTextColor(UI.color(act, R.attr.bAccent));
        where.setTypeface(Fonts.medium());
        r.addView(where);
        TextView msg = UI.label(act, g.message, 13, false);
        msg.setPaddingRelative(0, UI.dp(act, 3), 0, 0);
        r.addView(msg);
        String hint = ErrorHints.hint(g.message, g.file);
        if (hint != null) {
            TextView h = UI.label(act, hint, 12, true);
            h.setPaddingRelative(0, UI.dp(act, 5), 0, 0);
            r.addView(h);
        }
        java.util.regex.Matcher im = java.util.regex.Pattern.compile("The import ([\\w.]+) cannot be resolved").matcher(g.message);
        if (im.find()) {
            final Catalog.Lib lib = LibraryDetector.forPackage(im.group(1));
            if (lib != null && lib.addable()) {
                TextView add = UI.button(act, Res.s(R.string.fix_add_library_arg_1, lib.name), true);
                add.setTextSize(12);
                add.setPaddingRelative(UI.dp(act, 10), UI.dp(act, 7), UI.dp(act, 10), UI.dp(act, 7));
                r.addView(add);
                add.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { dlg[0].dismiss(); act.addLibraryFix(lib); }
                });
            }
        }
        final String missing = ErrorHints.missingType(g.message);
        if (missing != null && g.file.endsWith(".java")) {
            TextView fix = UI.button(act, Res.s(R.string.fix_add_import_for_arg_1, missing), false);
            fix.setTextSize(12);
            fix.setPaddingRelative(UI.dp(act, 10), UI.dp(act, 7), UI.dp(act, 10), UI.dp(act, 7));
            r.addView(fix);
            fix.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { act.fixMissingImport(g.file, missing); }
            });
        }
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dlg[0].dismiss();
                act.openFileAt(g.file, g.line);
            }
        });
        return r;
    }

    private static void showLog(IdeActivity act, final BuildEngine.Result r) {
        TextView t = new TextView(act);
        t.setText(r.log.length() > 60000 ? r.log.substring(r.log.length() - 60000) : r.log);
        t.setTextIsSelectable(true);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextSize(10);
        t.setTextColor(UI.color(act, R.attr.bText));
        t.setPaddingRelative(UI.dp(act, 14), UI.dp(act, 8), UI.dp(act, 14), UI.dp(act, 8));
        ScrollView sv = new ScrollView(act);
        sv.addView(t);
        UI.dialog(act).setTitle(Res.s(R.string.full_build_log)).setView(sv).setPositiveButton(Res.s(R.string.close), null).show();
    }
}
