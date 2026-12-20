package com.ahmaeddev.studio;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import com.ahmaeddev.studio.build.Keystores;
import com.ahmaeddev.studio.build.Toolchain;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.Locales;
import com.ahmaeddev.studio.core.FilePicker;
import com.ahmaeddev.studio.core.Net;
import com.ahmaeddev.studio.core.Perm;
import com.ahmaeddev.studio.core.Prefs;
import com.ahmaeddev.studio.core.Project;
import com.ahmaeddev.studio.core.UI;
import com.ahmaeddev.studio.editor.EditorScheme;
import com.ahmaeddev.studio.core.Res;
import com.ahmaeddev.studio.core.Fonts;

import java.io.File;

public class SettingsActivity extends BaseActivity {

    private LinearLayout content;
    private ScrollView scroll;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = UI.vbox(this);
        root.setBackgroundColor(UI.color(this, R.attr.bBg));
        root.setFitsSystemWindows(true);

        LinearLayout top = UI.hbox(this);
        top.setPaddingRelative(UI.dp(this, 6), 0, UI.dp(this, 12), 0);
        ImageButton back = new ImageButton(this, null, 0, R.style.BIconBtn);
        back.setImageResource(R.drawable.ic_arrow_back);
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(UI.dp(this, 48), UI.dp(this, 56)));
        TextView title = UI.label(this, Res.s(R.string.settings), 20, false);
        title.setTypeface(Fonts.medium());
        top.addView(title);
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UI.dp(this, 56)));

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        content = UI.vbox(this);
        content.setPaddingRelative(UI.dp(this, 16), 0, UI.dp(this, 16), UI.dp(this, 40));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        styleBars();
        render();
    }


    // ------------------------------------------------------------------ AhmaedDev AI

    private void aiSection() {
        final com.ahmaeddev.studio.ai.ProviderStore ps = com.ahmaeddev.studio.ai.Ai.providers(this);
        int active = ps.active().size();
        actionRow(Res.s(R.string.ai_providers), ps.count() == 0 ? "Add OpenRouter, Gemini, Groq, OpenAI or your own provider"
                : ps.count() + " providers · " + active + " active", () -> startActivity(new android.content.Intent(this, com.ahmaeddev.studio.ai.AiProvidersActivity.class)));
        String[] d = ps.resolveDefault();
        com.ahmaeddev.studio.ai.AiProvider dp = d == null ? null : ps.get(d[0]);
        actionRow(Res.s(R.string.default_model), d == null ? "No model yet" : (dp == null ? "" : dp.name + " · ") + d[1], () ->
                com.ahmaeddev.studio.ai.ModelPicker.show(this, d == null ? "" : d[0], d == null ? "" : d[1], (p, m) -> { ps.setDefault(p.id, m.id); render(); }));
        actionRow(Res.s(R.string.open_ahmaeddev_ai_chat), Res.s(R.string.build_and_fix_apps_by_chatting), () -> startActivity(new android.content.Intent(this, com.ahmaeddev.studio.ai.AiChatActivity.class)));
        sliderRow(Res.s(R.string.creativity_temperature), Prefs.AI_TEMP, 0, 100, 30, " %");
        choiceRow(Res.s(R.string.project_context_sent_to_ai), Prefs.AI_CTX, new String[]{Res.s(R.string.small_12k_characters), Res.s(R.string.medium_40k_characters), Res.s(R.string.large_120k_characters)}, 1, null);
        maxTokensRow();
        switchRow(Res.s(R.string.keep_ai_working_in_the_background), Res.s(R.string.ai_keeps_writing_when_you_leave_the_app_or_lock_the_screen_s), Prefs.AI_BG, true, null);
        switchRow(Res.s(R.string.notify_when_ai_finishes), Res.s(R.string.get_a_notification_when_a_reply_is_ready_while_you_are_away), Prefs.AI_NOTIFY, true, null);
        switchRow(Res.s(R.string.token_counter_in_chat_header), Res.s(R.string.show_how_many_tokens_the_chat_has_used_next_to_the_new_chat), Prefs.AI_TOKBOX, true, null);
        choiceRow(Res.s(R.string.attached_picture_size), Prefs.AI_IMG_MAX, new String[]{Res.s(R.string.small_800_px), Res.s(R.string.medium_1200_px), Res.s(R.string.large_1600_px), Res.s(R.string.very_large_2400_px)}, 2, null);
        choiceRow(Res.s(R.string.pdf_pages_sent_as_pictures), Prefs.AI_PDF_PAGES, new String[]{Res.s(R.string.n_2_pages), Res.s(R.string.n_4_pages), Res.s(R.string.n_8_pages), Res.s(R.string.n_12_pages)}, 1, null);
        switchRow(Res.s(R.string.stream_replies), Res.s(R.string.show_the_answer_while_it_is_written), Prefs.AI_STREAM, true, null);
        switchRow(Res.s(R.string.send_project_files_with_messages), Res.s(R.string.lets_the_ai_read_your_project_turn_off_to_chat_only), Prefs.AI_SEND_CTX, true, null);
        switchRow(Res.s(R.string.auto_apply_ai_file_changes), Res.s(R.string.write_the_ai_s_files_without_asking_undo_is_always_available), Prefs.AI_AUTOAPPLY, false, null);
        switchRow(Res.s(R.string.auto_build_after_ai_fix), Res.s(R.string.run_the_build_again_after_a_fix_and_retry_if_it_still_fails), Prefs.AI_AUTOBUILD, true, null);
        choiceRow(Res.s(R.string.max_auto_fix_rounds), Prefs.AI_FIXLOOPS, new String[]{"0", "1", "2", "3", "4", "5"}, 3, null);
        switchRow(Res.s(R.string.agent_mode), Res.s(R.string.the_ai_can_use_35_tools_read_search_edit_build_diagnostics_s), Prefs.AI_AGENT, true, null);
        choiceRow(Res.s(R.string.max_agent_steps_per_request), Prefs.AI_AGENT_STEPS, new String[]{Res.s(R.string.n_4_steps), Res.s(R.string.n_8_steps), Res.s(R.string.n_12_steps), Res.s(R.string.n_20_steps), Res.s(R.string.n_30_steps)}, 2, null);
        choiceRow(Res.s(R.string.ai_shell_commands_and_python), Prefs.AI_SHELL, new String[]{Res.s(R.string.ask_me_each_time), Res.s(R.string.always_allow), Res.s(R.string.never)}, 0, null);
        switchRow(Res.s(R.string.ai_web_access), Res.s(R.string.lets_the_ai_search_the_web_and_read_pages_search_web_fetch_u), Prefs.AI_WEB, true, null);
        switchRow(Res.s(R.string.name_chats_automatically), Res.s(R.string.use_the_first_message_as_the_chat_title), Prefs.AI_AUTOTITLE, true, null);
        sliderRow(Res.s(R.string.chat_text_size), Prefs.AI_FONT, 11, 18, 13, Res.s(R.string.sp));
        textRow(Res.s(R.string.custom_instructions), Prefs.AI_EXTRA, Res.s(R.string.e_g_always_comment_in_english_use_arraylist_not_arrays), false);
    }

    // ------------------------------------------------------------------ rows

    private void section(String t) {
        TextView s = UI.label(this, t.toUpperCase(), 11, true);
        s.setTypeface(Fonts.medium());
        s.setLetterSpacing(0.08f);
        s.setTextColor(UI.color(this, R.attr.bAccent));
        s.setPaddingRelative(UI.dp(this, 4), UI.dp(this, 24), 0, UI.dp(this, 6));
        content.addView(s);
    }

    private LinearLayout row(String title, String desc) {
        LinearLayout r = UI.hbox(this);
        r.setBackgroundResource(R.drawable.bg_ripple_rect);
        r.setPaddingRelative(UI.dp(this, 6), UI.dp(this, 11), UI.dp(this, 6), UI.dp(this, 11));
        LinearLayout col = UI.vbox(this);
        col.addView(UI.label(this, title, 15, false));
        if (desc != null && !desc.isEmpty()) {
            TextView d = UI.label(this, desc, 12, true);
            d.setPaddingRelative(0, UI.dp(this, 2), 0, 0);
            col.addView(d);
        }
        r.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        content.addView(r);
        return r;
    }

    private void switchRow(String title, String desc, final String key, boolean def, final Runnable after) {
        LinearLayout r = row(title, desc);
        final Switch sw = new Switch(this);
        sw.setChecked(Prefs.bool(this, key, def));
        sw.setClickable(false);
        r.addView(sw);
        r.setOnClickListener(v -> {
            sw.toggle();
            Prefs.put(this, key, sw.isChecked());
            if (after != null) after.run();
        });
    }

    private void choiceRow(String title, final String key, final String[] labels, final int def, final Runnable after) {
        final int cur = Math.max(0, Math.min(labels.length - 1, Prefs.num(this, key, def)));
        LinearLayout r = row(title, labels[cur]);
        r.setOnClickListener(v -> UI.dialog(this).setTitle(title).setSingleChoiceItems(labels, cur, (d, which) -> {
            Prefs.put(this, key, which);
            d.dismiss();
            if (after != null) after.run();
            render();
        }).show());
    }

    /** Language picker: the list of shipped translations, restarting the app on a change. */
    private void languageRow() {
        final int cur = Locales.index(this);
        final String[] labels = Locales.labels(this);
        LinearLayout r = row(Res.s(R.string.language), labels[Math.max(0, Math.min(labels.length - 1, cur))]);
        r.setOnClickListener(v -> UI.dialog(this)
                .setTitle(Res.s(R.string.choose_language))
                .setSingleChoiceItems(labels, cur, (d, which) -> {
                    d.dismiss();
                    if (which != cur) Locales.apply(SettingsActivity.this, which);
                })
                .setNegativeButton(Res.s(R.string.cancel), null)
                .show());
    }

    /** Layout direction on its own: it does not have to follow the language. */
    private void directionRow() {
        final int cur = Locales.direction(this);
        final String[] labels = {Res.s(R.string.dir_auto), Res.s(R.string.dir_ltr), Res.s(R.string.dir_rtl)};
        LinearLayout r = row(Res.s(R.string.layout_direction), labels[Math.max(0, Math.min(2, cur))]);
        r.setOnClickListener(v -> UI.dialog(this)
                .setTitle(Res.s(R.string.layout_direction))
                .setSingleChoiceItems(labels, cur, (d, which) -> {
                    d.dismiss();
                    if (which != cur) Locales.applyDirection(SettingsActivity.this, which);
                })
                .setNegativeButton(Res.s(R.string.cancel), null)
                .show());
    }

    private void sdkRow(String title, final String key, int def) {
        final String[] names = new String[14];
        for (int i = 0; i < names.length; i++) names[i] = String.valueOf(21 + i);
        final int cur = Math.max(21, Math.min(34, Prefs.num(this, key, def)));
        LinearLayout r = row(title, Res.s(R.string.api_arg_1, cur));
        r.setOnClickListener(v -> UI.dialog(this).setTitle(title).setSingleChoiceItems(names, cur - 21, (d, which) -> {
            Prefs.put(this, key, 21 + which);
            d.dismiss();
            render();
        }).show());
    }

    private static boolean isIntKey(String key) { return key.equals(Prefs.DEF_RADIUS) || key.equals(Prefs.AI_TEMP); }

    private void maxTokensRow() {
        final int[] vals = {0, 1024, 2048, 4096, 8192, 16384, 32768};
        final String[] labels = {"Provider default", "1,024 tokens", "2,048 tokens", "4,096 tokens", "8,192 tokens", "16,384 tokens", "32,768 tokens"};
        int cur = Prefs.num(this, Prefs.AI_MAXTOK, 0), sel = 0;
        for (int i = 0; i < vals.length; i++) if (vals[i] == cur) sel = i;
        final int fsel = sel;
        LinearLayout r = row(Res.s(R.string.max_reply_length), labels[sel]);
        r.setOnClickListener(v -> UI.dialog(this).setTitle(Res.s(R.string.max_reply_length)).setSingleChoiceItems(labels, fsel, (d, which) -> {
            Prefs.put(this, Prefs.AI_MAXTOK, vals[which]);
            d.dismiss();
            render();
        }).show());
    }

    private void sliderRow(final String title, final String key, final int min, final int max, final int def, final String unit) {
        final int cur = isIntKey(key) ? Prefs.num(this, key, def) : Math.round(Prefs.flt(this, key, def));
        LinearLayout r = row(title, cur + unit);
        r.setOnClickListener(v -> {
            LinearLayout box = UI.vbox(this);
            box.setPaddingRelative(UI.dp(this, 24), UI.dp(this, 16), UI.dp(this, 24), 0);
            final TextView val = UI.label(this, cur + unit, 16, false);
            val.setGravity(Gravity.CENTER);
            box.addView(val);
            final SeekBar sb = new SeekBar(this);
            sb.setMax(max - min);
            sb.setProgress(cur - min);
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar s, int p, boolean u) { val.setText((p + min) + unit); }
                @Override public void onStartTrackingTouch(SeekBar s) { }
                @Override public void onStopTrackingTouch(SeekBar s) { }
            });
            box.addView(sb);
            UI.dialog(this).setTitle(title).setView(box).setNegativeButton(Res.s(R.string.cancel), null)
                    .setPositiveButton(Res.s(R.string.ok), (d, w) -> {
                        int v2 = sb.getProgress() + min;
                        if (isIntKey(key)) Prefs.put(this, key, v2); else Prefs.put(this, key, (float) v2);
                        render();
                    }).show();
        });
    }

    private void textRow(final String title, final String key, final String hint, final boolean secret) {
        String cur = Prefs.str(this, key, "");
        String shown = cur.isEmpty() ? "Not set" : (secret ? "••••••••" : cur);
        LinearLayout r = row(title, shown);
        r.setOnClickListener(v -> {
            final EditText e = UI.input(this, hint, Prefs.str(this, key, ""));
            if (secret) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            LinearLayout box = UI.vbox(this);
            box.setPaddingRelative(UI.dp(this, 20), UI.dp(this, 4), UI.dp(this, 20), 0);
            box.addView(e);
            UI.dialog(this).setTitle(title).setView(box).setNegativeButton(Res.s(R.string.cancel), null)
                    .setPositiveButton(Res.s(R.string.save), (d, w) -> { Prefs.put(this, key, e.getText().toString().trim()); render(); }).show();
        });
    }

    private static final String LINK_TELEGRAM = "https://t.me/Ahmaed_dev1";
    private static final String LINK_WEB = "https://ahmaeddev.cv";

    private void openLink(String url) {
        try {
            android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url));
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            UI.copy(this, Res.s(R.string.link), url);
            UI.toast(this, Res.s(R.string.no_browser_found_link_copied));
        }
    }

    /** A row with an icon button on the right (opens a link). */
    private void iconActionRow(String title, String desc, int icon, final Runnable r) {
        LinearLayout row = row(title, desc);
        android.widget.ImageView iv = new android.widget.ImageView(this);
        iv.setImageResource(icon);
        iv.setColorFilter(UI.color(this, R.attr.bAccent));
        row.addView(iv, new LinearLayout.LayoutParams(UI.dp(this, 24), UI.dp(this, 24)));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setOnClickListener(v -> r.run());
    }

    /** Contact icons, centred: our Telegram channel and the website. */
    private void contactIcons() {
        LinearLayout bar = UI.hbox(this);
        bar.setGravity(Gravity.CENTER);
        bar.setPaddingRelative(0, UI.dp(this, 18), 0, UI.dp(this, 6));
        int[] icons = {R.drawable.ic_telegram, R.drawable.ic_web};
        String[] names = {Res.s(R.string.support_telegram), Res.s(R.string.website)};
        final String[] links = {LINK_TELEGRAM, LINK_WEB};
        for (int k = 0; k < links.length; k++) {
            final String url = links[k];
            LinearLayout cell = UI.vbox(this);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setBackgroundResource(R.drawable.bg_ripple_rect);
            cell.setPaddingRelative(UI.dp(this, 10), UI.dp(this, 8), UI.dp(this, 10), UI.dp(this, 8));
            android.widget.ImageView iv = new android.widget.ImageView(this);
            iv.setImageResource(icons[k]);
            iv.setColorFilter(UI.color(this, R.attr.bAccent));
            cell.addView(iv, new LinearLayout.LayoutParams(UI.dp(this, 30), UI.dp(this, 30)));
            TextView t = UI.label(this, names[k], 11, true);
            t.setGravity(Gravity.CENTER);
            t.setPaddingRelative(0, UI.dp(this, 4), 0, 0);
            cell.addView(t);
            cell.setContentDescription(Res.s(R.string.arg_1_arg_2_3, names[k], url));
            cell.setOnClickListener(v -> openLink(url));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            bar.addView(cell, lp);
        }
        content.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void actionRow(String title, String desc, final Runnable r) {
        LinearLayout row = row(title, desc);
        row.setOnClickListener(v -> r.run());
    }

    // ------------------------------------------------------------------ page

    private void render() {
        final int sy = scroll.getScrollY();
        content.removeAllViews();

        section(Res.s(R.string.appearance));
        languageRow();
        directionRow();
        choiceRow(Res.s(R.string.app_theme), Prefs.THEME, new String[]{Res.s(R.string.follow_system), Res.s(R.string.light), Res.s(R.string.dark)}, 0, null);

        section(Res.s(R.string.code_editor));
        switchRow(Res.s(R.string.code_completion), Res.s(R.string.suggestions_for_java_and_xml_while_you_type_key_forces_it), Prefs.COMPLETION, true, null);
        choiceRow(Res.s(R.string.color_scheme), Prefs.SCHEME, EditorScheme.names(), dark ? 1 : 0, null);
        sliderRow(Res.s(R.string.font_size), Prefs.FONT_SIZE, 8, 24, 12, Res.s(R.string.sp));
        choiceRow(Res.s(R.string.font_family), Prefs.FONT_FAMILY, new String[]{Res.s(R.string.monospace), Res.s(R.string.sans_serif_monospace), Res.s(R.string.serif_monospace), Res.s(R.string.custom_ttf_file)}, 0, () -> {
            if (Prefs.num(this, Prefs.FONT_FAMILY, 0) == 3) {
                FilePicker.pickFile(this, "Choose a .ttf / .otf font", android.os.Environment.getExternalStorageDirectory(),
                        new String[]{"ttf", "otf"}, f -> { Prefs.put(this, Prefs.FONT_PATH, f.getAbsolutePath()); render(); });
            }
        });
        choiceRow(Res.s(R.string.tab_size), Prefs.TAB_SIZE, new String[]{"0", "1", "2", "3", "4", "5", "6", "7", "8"}, 4, null);
        switchRow(Res.s(R.string.use_spaces_for_tabs), Res.s(R.string.insert_spaces_instead_of_the_tab_character), Prefs.USE_SPACES, true, null);
        switchRow(Res.s(R.string.word_wrap), Res.s(R.string.wrap_long_lines_instead_of_scrolling_sideways), Prefs.WORD_WRAP, false, null);
        switchRow(Res.s(R.string.line_numbers), null, Prefs.LINE_NUMBERS, true, null);
        switchRow(Res.s(R.string.highlight_current_line), null, Prefs.HL_LINE, true, null);
        switchRow(Res.s(R.string.auto_indent), Res.s(R.string.keep_indentation_when_pressing_enter), Prefs.AUTO_INDENT, true, null);
        switchRow(Res.s(R.string.auto_close_brackets_tags), "( ) { } [ ] \" \" and XML end tags", Prefs.AUTO_CLOSE, true, null);
        switchRow(Res.s(R.string.auto_save), Res.s(R.string.save_files_while_you_type_and_when_leaving_the_editor), Prefs.AUTO_SAVE, true, null);
        switchRow(Res.s(R.string.live_error_check), Res.s(R.string.show_red_lines_for_xml_bracket_mistakes_while_typing), Prefs.LIVE_LINT, true, null);
        switchRow(Res.s(R.string.symbol_bar), Res.s(R.string.quick_keys_above_the_keyboard), Prefs.SYMBOL_BAR, true, null);
        switchRow(Res.s(R.string.show_hidden_files), Res.s(R.string.files_starting_with_a_dot_git_ahmaeddev), Prefs.SHOW_HIDDEN, false, null);
        switchRow(Res.s(R.string.confirm_before_deleting), null, Prefs.CONFIRM_DELETE, true, null);

        section(Res.s(R.string.ahmaeddev_ai));
        aiSection();

        section(Res.s(R.string.build));
        switchRow(Res.s(R.string.auto_detect_libraries), Res.s(R.string.add_libraries_your_imports_and_layouts_need_before_each_buil), Prefs.AUTO_LIBS, true, null);
        switchRow(Res.s(R.string.crash_reporter_in_debug_builds), Res.s(R.string.apps_you_build_report_crashes_to_app_logcat), Prefs.CRASH_REPORTS, true, null);
        switchRow(Res.s(R.string.annotation_processing), Res.s(R.string.run_annotation_processors_room_glide_dagger_autovalue_config), Prefs.APT, true, null);
        switchRow(Res.s(R.string.offline_builds), Res.s(R.string.never_download_use_only_libraries_and_processors_already_in), Prefs.OFFLINE, false, null);
        switchRow(Res.s(R.string.incremental_builds), Res.s(R.string.reuse_compiled_resources_and_only_recompile_changed_java_fil), Prefs.INCREMENTAL, true, null);
        switchRow(Res.s(R.string.build_notification), Res.s(R.string.show_progress_and_the_result_in_the_notification_bar), Prefs.NOTIFY, true, null);
        switchRow(Res.s(R.string.verify_signature_after_build), Res.s(R.string.checks_the_v2_v3_signature_of_every_apk), Prefs.VERIFY_SIG, true, null);
        switchRow(Res.s(R.string.align_native_libraries_to_16_kb), Res.s(R.string.needed_for_devices_with_16_kb_memory_pages_android_15), Prefs.ALIGN_16K, true, null);
        switchRow(Res.s(R.string.delete_intermediate_files_after_build), Res.s(R.string.saves_storage_ahmaeddev_build), Prefs.CLEAN_BEFORE, true, null);
        switchRow(Res.s(R.string.keep_screen_on_while_building), null, Prefs.KEEP_AWAKE, true, null);
        switchRow(Res.s(R.string.install_automatically_after_build), Res.s(R.string.opens_the_installer_when_the_apk_is_ready), Prefs.AUTO_INSTALL, false, null);
        switchRow(Res.s(R.string.auto_increment_version_code), Res.s(R.string.n_1_after_every_successful_build), Prefs.AUTO_VERSION, false, null);
        switchRow(Res.s(R.string.optimized_dex_release_mode), Res.s(R.string.smaller_dex_slower_build_no_debug_info), Prefs.DEX_RELEASE, false, null);

        section(Res.s(R.string.signing));
        String active;
        try { active = Keystores.active(this).name; } catch (Exception e) { active = "AhmaedDev Studio debug key"; }
        actionRow(Res.s(R.string.signing_keys), Res.s(R.string.active_arg_1_generate_import_export, active), () -> startActivity(new android.content.Intent(this, KeystoreActivity.class)));

        section(Res.s(R.string.toolchain));
        actionRow(Res.s(R.string.toolchain_status), Res.s(R.string.aapt2_android_jar_ecj_d8_apksig), this::showToolchain);
        actionRow(Res.s(R.string.import_aapt2_binary), Res.s(R.string.android_arm_x86_executable_named_aapt2), () ->
                FilePicker.pickFile(this, "Select aapt2", android.os.Environment.getExternalStorageDirectory(), null, f -> {
                    try { Toolchain.importAapt2(this, f); UI.toast(this, Res.s(R.string.aapt2_imported)); } catch (Exception e) { UI.toast(this, e.getMessage()); }
                }));
        actionRow(Res.s(R.string.download_aapt2_from_url), Res.s(R.string.direct_link_to_an_aapt2_binary_or_a_zip_containing_it), this::downloadAapt2);
        actionRow(Res.s(R.string.import_android_jar), Res.s(R.string.platform_jar_used_to_compile_your_apps), () ->
                FilePicker.pickFile(this, "Select android.jar", android.os.Environment.getExternalStorageDirectory(), new String[]{"jar"}, f -> {
                    try { Toolchain.importAndroidJar(this, f); UI.toast(this, Res.s(R.string.android_jar_imported)); } catch (Exception e) { UI.toast(this, e.getMessage()); }
                }));
        actionRow(Res.s(R.string.reset_toolchain_to_bundled), Res.s(R.string.re_extract_the_tools_shipped_inside_app), () -> {
            try { Toolchain.resetToBundled(this); UI.toast(this, Res.s(R.string.toolchain_reset)); } catch (Exception e) { UI.toast(this, e.getMessage()); }
        });
        actionRow(Res.s(R.string.clear_incremental_build_cache), Res.s(R.string.forces_the_next_build_of_every_project_to_compile_everything), () -> {
            new Thread(() -> {
                for (com.ahmaeddev.studio.core.Project pr : com.ahmaeddev.studio.core.ProjectStore.list()) FileUtil.deleteRecursive(new File(pr.workDir(), "cache"));
                runOnUiThread(() -> UI.toast(this, Res.s(R.string.build_caches_cleared)));
            }).start();
        });
        actionRow(Res.s(R.string.clear_dependency_cache), Res.s(R.string.deletes_downloaded_libraries_and_dex_caches), () -> UI.dialog(this)
                .setTitle(Res.s(R.string.clear_caches)).setMessage(Res.s(R.string.downloaded_libraries_will_be_fetched_again_on_the_next_build))
                .setNegativeButton(Res.s(R.string.cancel), null).setPositiveButton(Res.s(R.string.clear), (d, w) -> {
                    FileUtil.deleteRecursive(new File(getFilesDir(), "m2"));
                    FileUtil.deleteRecursive(new File(getFilesDir(), "dexcache"));
                    UI.toast(this, Res.s(R.string.caches_cleared));
                }).show());

        section(Res.s(R.string.jvm_section_title));
        jvmRows();

        section(Res.s(R.string.shizuku_title));
        shizukuRow();

        section(Res.s(R.string.battery_title));
        batteryRow();

        section(Res.s(R.string.plugins_title));
        pluginRows();

        section(Res.s(R.string.ndk_title));
        ndkRows();

        section(Res.s(R.string.new_projects));
        textRow(Res.s(R.string.default_package_prefix), Prefs.PKG_PREFIX, "com.example", false);
        sdkRow("Default min SDK", Prefs.DEF_MIN_SDK, 21);
        sdkRow("Default target SDK", Prefs.DEF_TARGET_SDK, 34);
        sliderRow(Res.s(R.string.default_icon_corner_radius), Prefs.DEF_RADIUS, 0, 50, 22, "%");

        section(Res.s(R.string.git));
        textRow(Res.s(R.string.author_name), Prefs.GIT_NAME, Res.s(R.string.your_name), false);
        textRow(Res.s(R.string.author_email), Prefs.GIT_EMAIL, "you@example.com", false);
        textRow(Res.s(R.string.username), Prefs.GIT_USER, Res.s(R.string.github_username_optional), false);
        textRow(Res.s(R.string.access_token_password), Prefs.GIT_TOKEN, Res.s(R.string.personal_access_token), true);
        iconActionRow(Res.s(R.string.support_telegram), Res.s(R.string.support_telegram_hint), R.drawable.ic_telegram,
                () -> openLink(LINK_TELEGRAM));

        section(Res.s(R.string.storage));
        actionRow(Res.s(R.string.projects_folder), Project.baseDir().getAbsolutePath(), () -> UI.copy(this, Res.s(R.string.path), Project.baseDir().getAbsolutePath()));
        actionRow(Res.s(R.string.storage_permission), Perm.hasStorage(this) ? "Granted" : "Not granted - tap to allow", () -> Perm.requestStorage(this, 21));

        section(Res.s(R.string.about));
        String ver = "2.1.7";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        actionRow(Res.s(R.string.app_arg_1_ignition, ver), Res.s(R.string.developer_tanzir), () -> { });
        contactIcons();

        scroll.post(() -> scroll.scrollTo(0, sy));
    }

    private void showToolchain() {
        final TextView t = UI.label(this, Res.s(R.string.checking), 13, false);
        t.setPaddingRelative(UI.dp(this, 24), UI.dp(this, 12), UI.dp(this, 24), UI.dp(this, 4));
        t.setTextIsSelectable(true);
        final AlertDialog d = UI.dialog(this).setTitle(Res.s(R.string.toolchain)).setView(t).setPositiveButton(Res.s(R.string.close), null).create();
        d.show();
        new Thread(() -> {
            try { Toolchain.ensure(this); } catch (Exception ignored) { }
            final String s = Toolchain.status(this);
            runOnUiThread(() -> t.setText(s));
        }).start();
    }

    private void downloadAapt2() {
        final EditText e = UI.input(this, Res.s(R.string.https_aapt2), "");
        LinearLayout box = UI.vbox(this);
        box.setPaddingRelative(UI.dp(this, 20), UI.dp(this, 4), UI.dp(this, 20), 0);
        box.addView(e);
        UI.dialog(this).setTitle(Res.s(R.string.download_aapt2)).setView(box).setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.download), (d, w) -> {
                    final String url = e.getText().toString().trim();
                    if (url.isEmpty()) return;
                    UI.toast(this, Res.s(R.string.downloading));
                    new Thread(() -> {
                        String msg;
                        try {
                            File tmp = new File(getCacheDir(), "aapt2.download");
                            if (!Net.download(url, tmp, null)) throw new Exception("Server returned 404");
                            Toolchain.importAapt2Download(this, tmp);
                            tmp.delete();
                            msg = "aapt2 installed: " + Toolchain.aapt2Version(this);
                        } catch (Exception ex) { msg = "Failed: " + ex.getMessage(); }
                        final String m = msg;
                        runOnUiThread(() -> UI.toastLong(this, m));
                    }).start();
                }).show();
    }

    /** Shizuku: the honest state, and one tap to ask for adb-level access. */
    private void shizukuRow() {
        actionRow(Res.s(R.string.shizuku_title), com.ahmaeddev.studio.core.ShizukuBridge.state(this), () -> {
            if (!com.ahmaeddev.studio.core.ShizukuBridge.installed(this)) {
                UI.dialog(this).setTitle(Res.s(R.string.shizuku_title))
                        .setMessage(Res.s(R.string.shizuku_install))
                        .setNegativeButton(Res.s(R.string.close), null)
                        .setPositiveButton(Res.s(R.string.open), (d, w) -> {
                            try {
                                startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse("https://shizuku.rikka.app/download/")));
                            } catch (Exception ignored) { }
                        }).show();
                return;
            }
            if (!com.ahmaeddev.studio.core.ShizukuBridge.running()) {
                UI.dialog(this).setTitle(Res.s(R.string.shizuku_title))
                        .setMessage(Res.s(R.string.shizuku_not_running)).setNegativeButton(Res.s(R.string.close), null).show();
                return;
            }
            UI.dialog(this).setTitle(Res.s(R.string.shizuku_title))
                    .setMessage(Res.s(R.string.shizuku_why))
                    .setNegativeButton(Res.s(R.string.cancel), null)
                    .setPositiveButton(Res.s(R.string.shizuku_allow), (d, w) -> {
                        com.ahmaeddev.studio.core.ShizukuBridge.request(this, 4242);
                        render();
                    }).show();
        });
    }

    /** Battery optimisation: explained before it is requested, never silently. */
    private void batteryRow() {
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        final boolean exempt = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        actionRow(Res.s(exempt ? R.string.battery_done : R.string.battery_action),
                Res.s(exempt ? R.string.battery_done_hint : R.string.battery_hint),
                () -> {
                    if (exempt) { UI.toast(this, Res.s(R.string.battery_done)); return; }
                    UI.dialog(this)
                            .setTitle(Res.s(R.string.battery_title))
                            .setMessage(Res.s(R.string.battery_why))
                            .setNegativeButton(Res.s(R.string.cancel), null)
                            .setPositiveButton(Res.s(R.string.battery_allow), (d, w) -> {
                                try {
                                    android.content.Intent i = new android.content.Intent(
                                            android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                                    i.setData(android.net.Uri.parse("package:" + getPackageName()));
                                    startActivity(i);
                                } catch (Exception e) {
                                    UI.toast(this, Res.s(R.string.battery_manual));
                                }
                            }).show();
                });
    }

    // ------------------------------------------------------------------ plugins

    /** Add-ons installed as separate APKs, with everything their manifest declares. */
    private void pluginRows() {
        java.util.List<com.ahmaeddev.studio.plugins.Plugins.Info> list =
                com.ahmaeddev.studio.plugins.Plugins.installed(this);
        if (list.isEmpty()) {
            row(Res.s(R.string.plugins_none), Res.s(R.string.plugins_none_hint));
        } else {
            for (final com.ahmaeddev.studio.plugins.Plugins.Info p : list) pluginCard(p);
        }
        actionRow(Res.s(R.string.plugin_new_project), Res.s(R.string.plugin_new_project_hint),
                this::newPluginProject);
        actionRow(Res.s(R.string.plugins_how), Res.s(R.string.plugins_how_hint), () -> UI.dialog(this)
                .setTitle(Res.s(R.string.plugins_how))
                .setMessage(com.ahmaeddev.studio.plugins.Plugins.contract())
                .setPositiveButton(Res.s(R.string.close), null).show());
    }

    /**
     * One plugin, presented as a card: its own icon, name and version, the developer, what it does,
     * and what it actually adds — templates, snippets and libraries, counted.
     */
    /** Creates a ready-to-build add-on project from the bundled template. */
    private void newPluginProject() {
        final android.widget.EditText e = UI.input(this, Res.s(R.string.project_name), "MyPlugin");
        UI.dialog(this).setTitle(Res.s(R.string.plugin_new_project))
                .setMessage(Res.s(R.string.plugin_new_project_hint))
                .setView(e)
                .setNegativeButton(Res.s(R.string.cancel), null)
                .setPositiveButton(Res.s(R.string.create), (d, w) -> {
                    final String name = e.getText().toString().trim();
                    if (name.isEmpty()) return;
                    new Thread(() -> {
                        try {
                            File dst = com.ahmaeddev.studio.core.ProjectStore.uniqueRoot(name);
                            dst.mkdirs();
                            try (java.io.InputStream in = getAssets().open("templates/plugin-template.zip")) {
                                File tmp = new File(getCacheDir(), "plug.zip");
                                FileUtil.copyStreamToFile(in, tmp);
                                FileUtil.unzip(tmp, dst);
                                tmp.delete();
                            }
                            com.ahmaeddev.studio.core.Project p = com.ahmaeddev.studio.core.Project.load(dst);
                            p.name = name;
                            p.detectLayout();
                            com.ahmaeddev.studio.core.ProjectScaffold.ensure(p);
                            p.save();
                            runOnUiThread(() -> {
                                android.content.Intent i = new android.content.Intent(this, IdeActivity.class);
                                i.putExtra("root", dst.getAbsolutePath());
                                startActivity(i);
                            });
                        } catch (final Exception ex) {
                            runOnUiThread(() -> UI.message(this, Res.s(R.string.import_failed), String.valueOf(ex.getMessage())));
                        }
                    }).start();
                }).show();
    }

    private void pluginCard(final com.ahmaeddev.studio.plugins.Plugins.Info p) {
        LinearLayout card = UI.hbox(this);
        card.setGravity(Gravity.TOP);
        card.setPadding(UI.dp(this, 12), UI.dp(this, 14), UI.dp(this, 12), UI.dp(this, 14));
        card.setBackgroundResource(R.drawable.bg_card);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = UI.dp(this, 10);
        card.setLayoutParams(clp);

        android.widget.ImageView icon = new android.widget.ImageView(this);
        try {
            icon.setImageDrawable(getPackageManager().getApplicationIcon(p.pkg));
        } catch (Exception e) {
            icon.setImageResource(R.drawable.ic_plugin_tpl);
            icon.setColorFilter(UI.color(this, R.attr.bAccent));
        }
        card.addView(icon, new LinearLayout.LayoutParams(UI.dp(this, 40), UI.dp(this, 40)));

        LinearLayout text = UI.vbox(this);
        text.setPaddingRelative(UI.dp(this, 12), 0, 0, 0);
        TextView name = UI.label(this, p.label, 15, false);
        name.setTypeface(Fonts.medium());
        text.addView(name);

        TextView meta = UI.label(this, "v" + p.version
                + (p.developer.isEmpty() ? "" : "  ·  " + p.developer)
                + "  ·  " + p.sizeKb + " KB", 11.5f, true);
        text.addView(meta);

        if (p.description != null && !p.description.isEmpty()) {
            TextView d = UI.label(this, p.description, 12.5f, false);
            d.setPaddingRelative(0, UI.dp(this, 6), 0, 0);
            d.setMaxLines(3);
            text.addView(d);
        }

        StringBuilder adds = new StringBuilder();
        if (!p.templates.isEmpty()) adds.append(p.templates.size()).append(" template");
        if (!p.snippets.isEmpty()) adds.append(adds.length() > 0 ? " · " : "").append(p.snippets.size()).append(" snippet");
        if (!p.libraries.isEmpty()) adds.append(adds.length() > 0 ? " · " : "").append(p.libraries.size()).append(" librar");
        if (adds.length() > 0) {
            TextView a = UI.label(this, "+ " + adds, 11, true);
            a.setTextColor(UI.color(this, R.attr.bAccent));
            a.setPaddingRelative(0, UI.dp(this, 6), 0, 0);
            text.addView(a);
        }

        TextView state = UI.label(this, p.enabled ? Res.s(R.string.enabled) : Res.s(R.string.disabled), 11, true);
        state.setPaddingRelative(0, UI.dp(this, 6), 0, 0);
        state.setTextColor(UI.color(this, p.enabled ? R.attr.bAccent : R.attr.bTextDim));
        text.addView(state);

        card.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.setOnClickListener(v -> pluginSheet(p));
        content.addView(card);
    }

    private void pluginSheet(final com.ahmaeddev.studio.plugins.Plugins.Info p) {
        com.ahmaeddev.studio.core.MenuSheet m = new com.ahmaeddev.studio.core.MenuSheet(this).header(p.label);
        m.add(0, R.drawable.ic_info, Res.s(R.string.plugin_details), p.pkg + "  ·  v" + p.version);
        if (!p.description.isEmpty()) m.add(1, R.drawable.mi_file_text, Res.s(R.string.plugin_what_it_does), p.description);
        if (!p.capabilities.isEmpty()) m.add(2, R.drawable.mi_shield, Res.s(R.string.plugin_capabilities), p.capabilities);
        if (!p.developer.isEmpty()) m.add(3, R.drawable.mi_shield, Res.s(R.string.plugin_developer), p.developer);
        m.divider();
        if (p.enabled) m.add(10, R.drawable.mi_x_square, Res.s(R.string.disable_plugin));
        else m.add(10, R.drawable.mi_check, Res.s(R.string.enable_plugin));
        m.add(11, R.drawable.mi_download, Res.s(R.string.uninstall_plugin), p.sizeKb + " KB");
        m.show(findViewById(android.R.id.content), id -> {
            if (id == 10) {
                com.ahmaeddev.studio.plugins.Plugins.setEnabled(this, p.pkg, !p.enabled);
                render();
            } else if (id == 11) {
                android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_DELETE, android.net.Uri.parse("package:" + p.pkg));
                startActivity(i);
            } else if (id == 0) {
                UI.dialog(this).setTitle(p.label).setMessage(
                        Res.s(R.string.plugin_details) + "\n\n"
                        + Res.s(R.string.plugin_developer) + ": " + p.developer + "\n"
                        + Res.s(R.string.plugin_version) + ": " + p.version + "\n"
                        + Res.s(R.string.plugin_package) + ": " + p.pkg + "\n"
                        + Res.s(R.string.plugin_size) + ": " + p.sizeKb + " KB\n\n"
                        + p.description).setPositiveButton(Res.s(R.string.close), null).show();
            }
        });
    }

    // ------------------------------------------------------------------ NDK (C/C++)

    /** C/C++ toolchain: one clang that cross-compiles for every Android ABI. */
    private void ndkRows() {
        final com.ahmaeddev.studio.build.NdkToolchain.Entry e =
                com.ahmaeddev.studio.build.NdkToolchain.forDevice();
        if (e == null) {
            row(Res.s(R.string.ndk_title), Res.s(R.string.ndk_32bit));
            return;
        }
        boolean ready = com.ahmaeddev.studio.build.NdkToolchain.installed(this);
        if (!ready) {
            actionRow(Res.s(R.string.ndk_download), Res.s(R.string.ndk_download_hint, FileUtil.human(e.size)), this::downloadNdk);
        } else {
            actionRow(Res.s(R.string.ndk_installed), e.label, () -> UI.toast(this, com.ahmaeddev.studio.build.NdkToolchain
                    .home(this, e).getAbsolutePath()));
            actionRow(Res.s(R.string.ndk_remove), Res.s(R.string.ndk_remove_hint), () -> UI.dialog(this)
                    .setTitle(Res.s(R.string.ndk_remove))
                    .setNegativeButton(Res.s(R.string.cancel), null)
                    .setPositiveButton(Res.s(R.string.remove), (d, w) -> {
                        com.ahmaeddev.studio.build.NdkToolchain.remove(this);
                        render();
                    }).show());
        }
        row(Res.s(R.string.ndk_abis), "arm64-v8a · armeabi-v7a · x86 · x86_64");
    }

    private void downloadNdk() {
        final com.ahmaeddev.studio.build.NdkToolchain.Entry e =
                com.ahmaeddev.studio.build.NdkToolchain.forDevice();
        if (e == null) return;
        LinearLayout box = UI.vbox(this);
        box.setPaddingRelative(UI.dp(this, 20), UI.dp(this, 8), UI.dp(this, 20), UI.dp(this, 8));
        TextView label = UI.label(this, Res.s(R.string.ndk_downloading), 13, false);
        android.widget.ProgressBar bar = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        box.addView(label);
        box.addView(bar);
        final AlertDialog[] d = new AlertDialog[1];
        d[0] = UI.dialog(this).setTitle(Res.s(R.string.ndk_download)).setView(box).setCancelable(false).create();
        d[0].show();
        new Thread(() -> {
            try {
                com.ahmaeddev.studio.build.NdkToolchain.install(this, e, (done, total) -> runOnUiThread(() -> {
                    bar.setProgress(total > 0 ? (int) (done * 1000 / total) : 0);
                    label.setText(FileUtil.human(done) + (total > 0 ? " / " + FileUtil.human(total) : ""));
                }));
                runOnUiThread(() -> { if (d[0].isShowing()) d[0].dismiss(); UI.toast(this, Res.s(R.string.ndk_installed)); render(); });
            } catch (Exception ex) {
                final String msg = String.valueOf(ex.getMessage());
                runOnUiThread(() -> {
                    if (d[0].isShowing()) d[0].dismiss();
                    UI.message(this, Res.s(R.string.ndk_download), msg);
                });
            }
        }).start();
    }

    // ------------------------------------------------------------------ JVM runtime

    private void jvmRows() {
        com.ahmaeddev.studio.jvm.JvmCatalog.Entry e = JvmManager.entry();
        com.ahmaeddev.studio.jvm.JvmRuntime rt = JvmManager.installed(this);
        if (e == null) {
            row(Res.s(R.string.java_runtime), Res.s(R.string.not_available_for_this_cpu));
            return;
        }
        if (rt == null) {
            actionRow(Res.s(R.string.download_jvm_runtime), Res.s(R.string.openjdk_arg_1_for_arg_2_arg_3_download_about_150_mb_installe, e.javaVersion, e.abi, FileUtil.human(e.size)), this::downloadJvm);
        } else {
            String v = rt.info().get("version");
            actionRow(Res.s(R.string.jvm_runtime_installed), Res.s(R.string.openjdk_arg_1_arg_2_arg_3, (v == null ? e.javaVersion : v), e.abi, FileUtil.human(FileUtil.sizeOf(rt.home()))), () ->
                    UI.dialog(this).setTitle(Res.s(R.string.jvm_runtime)).setMessage(rt.home() + "\n\n" + rt.info()).setPositiveButton(Res.s(R.string.ok), null).show());
            actionRow(Res.s(R.string.remove_jvm_runtime_2), Res.s(R.string.deletes_the_runtime_from_this_phone), () -> UI.dialog(this)
                    .setTitle(Res.s(R.string.remove_jvm_runtime)).setMessage(Res.s(R.string.it_can_be_downloaded_again_at_any_time))
                    .setNegativeButton(Res.s(R.string.cancel), null).setPositiveButton(Res.s(R.string.remove), (d, w) -> { JvmManager.remove(this); render(); }).show());
        }
        actionRow(Res.s(R.string.test_jvm), Res.s(R.string.runs_java_version_and_shows_exit_code_output_cpu_type_and_fr), this::testJvm);
        choiceRow(Res.s(R.string.runtime_for_annotation_processing), Prefs.APT_RUNTIME, com.ahmaeddev.studio.jvm.JvmPolicy.LABELS, 0, null);
        choiceRow(Res.s(R.string.jvm_memory_limit), Prefs.JVM_HEAP, JvmManager.HEAP_LABELS, 0, null);
    }

    private void downloadJvm() {
        final android.widget.ProgressBar bar = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        final TextView txt = UI.label(this, Res.s(R.string.starting), 13, true);
        LinearLayout box = UI.vbox(this);
        box.setPaddingRelative(UI.dp(this, 20), UI.dp(this, 8), UI.dp(this, 20), 0);
        box.addView(txt);
        box.addView(bar);
        final boolean[] cancel = {false};
        final AlertDialog d = UI.dialog(this).setTitle(Res.s(R.string.jvm_runtime)).setView(box).setCancelable(false)
                .setNegativeButton(Res.s(R.string.cancel), (x, w) -> cancel[0] = true).show();
        new Thread(() -> {
            String msg;
            try {
                JvmManager.install(this, (stage, done, total) -> {
                    if (cancel[0]) throw new RuntimeException("Cancelled");
                    runOnUiThread(() -> {
                        txt.setText(stage + (done > 0 ? "  " + FileUtil.human(done) + (total > 0 ? " / " + FileUtil.human(total) : "") : "…"));
                        bar.setIndeterminate(total <= 0 || !stage.equals("Downloading"));
                        if (total > 0 && stage.equals("Downloading")) { bar.setMax(1000); bar.setProgress((int) (done * 1000 / total)); }
                    });
                });
                msg = "JVM runtime installed. Tap \"Test JVM\"";
            } catch (Exception ex) { msg = "Failed: " + ex.getMessage(); }
            final String m = msg;
            runOnUiThread(() -> { d.dismiss(); UI.toastLong(this, m); render(); });
        }).start();
    }

    private void testJvm() {
        UI.toast(this, Res.s(R.string.testing));
        new Thread(() -> {
            final String report = JvmManager.test(this);
            runOnUiThread(() -> UI.dialog(this).setTitle(Res.s(R.string.test_jvm)).setMessage(report)
                    .setPositiveButton(Res.s(R.string.copy), (d, w) -> UI.copy(this, Res.s(R.string.jvm_test), report))
                    .setNegativeButton(Res.s(R.string.close), null).show());
        }).start();
    }
}
