package com.ahmaeddev.studio.ai;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.MenuSheet;
import com.ahmaeddev.studio.core.Prefs;
import com.ahmaeddev.studio.core.Project;
import com.ahmaeddev.studio.core.ProjectStore;
import com.ahmaeddev.studio.core.UI;
import com.ahmaeddev.studio.core.Res;
import com.ahmaeddev.studio.core.Fonts;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Side page with all chats: search, pinned, project folders, custom folders and per-chat actions. */
public class ChatDrawer extends LinearLayout {

    public interface Listener {
        void onOpenChat(Chat c);
        void onNewChat(String projectRoot, String folder);
        void onChatDeleted(String id);
        void onChatRenamed(Chat c);
        void onOpenProject(File root);
        void onClose();
    }

    private final Activity act;
    private final ChatStore store;
    private final Listener l;
    private final LinearLayout list;
    private String query = "";
    private String currentId = "";

    public ChatDrawer(Activity a, Listener l) {
        super(a);
        this.act = a;
        this.l = l;
        this.store = Ai.chats(a);
        setOrientation(VERTICAL);
        setBackgroundColor(UI.color(a, R.attr.bBg));
        setPadding(0, 0, 0, 0);

        LinearLayout head = UI.hbox(a);
        head.setPaddingRelative(UI.dp(a, 16), UI.dp(a, 10), UI.dp(a, 6), UI.dp(a, 4));
        TextView t = UI.label(a, Res.s(R.string.chats), 19, false);
        t.setTypeface(Fonts.medium());
        head.addView(t, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageButton nf = btn(R.drawable.ic_folder);
        nf.setOnClickListener(v -> newFolderDialog());
        head.addView(nf, new LayoutParams(UI.dp(a, 42), UI.dp(a, 42)));
        ImageButton nc = btn(R.drawable.ic_add);
        nc.setOnClickListener(v -> { l.onNewChat("", ""); l.onClose(); });
        head.addView(nc, new LayoutParams(UI.dp(a, 42), UI.dp(a, 42)));
        addView(head);

        EditText search = UI.input(a, Res.s(R.string.search_chats), "");
        LinearLayout.LayoutParams sl = (LinearLayout.LayoutParams) search.getLayoutParams();
        sl.setMargins(UI.dp(a, 14), UI.dp(a, 2), UI.dp(a, 14), UI.dp(a, 6));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void afterTextChanged(Editable s) { query = s.toString(); refresh(); }
        });
        addView(search);

        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        list = UI.vbox(a);
        list.setPaddingRelative(UI.dp(a, 8), 0, UI.dp(a, 8), UI.dp(a, 24));
        sv.addView(list);
        addView(sv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        refresh();
    }

    private ImageButton btn(int res) {
        ImageButton b = new ImageButton(act, null, 0, R.style.BIconBtn);
        b.setImageResource(res);
        return b;
    }

    public void setCurrent(String id) { currentId = id == null ? "" : id; }

    // ------------------------------------------------------------------ list

    public void refresh() {
        list.removeAllViews();
        List<Chat> all = new ArrayList<>();
        for (Chat c : store.loadAll()) if (ChatStore.matches(c, query)) all.add(c);
        boolean searching = !query.trim().isEmpty();

        List<Chat> pinned = new ArrayList<>();
        Map<String, List<Chat>> projects = new LinkedHashMap<>();
        Map<String, List<Chat>> folders = new LinkedHashMap<>();
        for (String f : store.folders()) folders.put(f, new ArrayList<Chat>());
        List<Chat> recent = new ArrayList<>();
        for (Chat c : all) {
            if (c.pinned) pinned.add(c);
            else if (!c.projectRoot.isEmpty()) {
                List<Chat> g = projects.get(c.projectRoot);
                if (g == null) { g = new ArrayList<>(); projects.put(c.projectRoot, g); }
                g.add(c);
            } else if (!c.folder.isEmpty() && folders.containsKey(c.folder)) folders.get(c.folder).add(c);
            else recent.add(c);
        }
        if (!pinned.isEmpty()) {
            list.addView(section(Res.s(R.string.pinned)));
            for (Chat c : pinned) list.addView(chatRow(c));
        }
        if (!projects.isEmpty()) {
            list.addView(section(Res.s(R.string.project_folders)));
            for (Map.Entry<String, List<Chat>> e : projects.entrySet()) projectFolder(e.getKey(), e.getValue(), searching);
        }
        if (!folders.isEmpty()) {
            list.addView(section(Res.s(R.string.folders)));
            for (Map.Entry<String, List<Chat>> e : folders.entrySet()) {
                if (searching && e.getValue().isEmpty()) continue;
                customFolder(e.getKey(), e.getValue(), searching);
            }
        }
        if (!recent.isEmpty()) {
            String lastLabel = "";
            for (Chat c : recent) {
                String lb = dayLabel(c.updated);
                if (!lb.equals(lastLabel)) { list.addView(section(lb)); lastLabel = lb; }
                list.addView(chatRow(c));
            }
        }
        if (all.isEmpty()) {
            TextView e = UI.label(act, searching ? "No chats match your search." : "No chats yet. Start one with the + button.", 13, true);
            e.setPaddingRelative(UI.dp(act, 12), UI.dp(act, 24), UI.dp(act, 12), 0);
            list.addView(e);
        }
    }

    private String dayLabel(long t) {
        Calendar now = Calendar.getInstance(), c = Calendar.getInstance();
        c.setTimeInMillis(t);
        if (now.get(Calendar.YEAR) == c.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == c.get(Calendar.DAY_OF_YEAR)) return "Today";
        now.add(Calendar.DAY_OF_YEAR, -1);
        if (now.get(Calendar.YEAR) == c.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == c.get(Calendar.DAY_OF_YEAR)) return "Yesterday";
        return "Earlier";
    }

    private TextView section(String s) {
        TextView t = UI.label(act, s.toUpperCase(Locale.ROOT), 10.5f, true);
        t.setTypeface(Fonts.medium());
        t.setLetterSpacing(0.08f);
        t.setPaddingRelative(UI.dp(act, 10), UI.dp(act, 14), 0, UI.dp(act, 4));
        return t;
    }

    private boolean collapsed(String key, boolean searching) { return !searching && Prefs.bool(act, "ai_fold_" + key, false); }

    private void projectFolder(final String root, List<Chat> chats, boolean searching) {
        final File rf = new File(root);
        String name = rf.getName() + (rf.isDirectory() ? "" : " (missing)");
        final String key = "p" + root.hashCode();
        header(name, chats.size(), R.drawable.ic_android, key, searching, v -> {
            MenuSheet ms = new MenuSheet(act).add(1, R.drawable.mi_edit, Res.s(R.string.new_chat_in_this_project));
            if (rf.isDirectory()) ms.add(2, R.drawable.mi_code, Res.s(R.string.open_project_in_ide));
            ms.divider().danger(3, R.drawable.mi_trash, Res.s(R.string.delete_all_chats_here));
            ms.show(v, id -> {
                if (id == 1) { l.onNewChat(root, ""); l.onClose(); }
                else if (id == 2) l.onOpenProject(rf);
                else confirmDeleteMany(chats, "all chats of " + rf.getName());
            });
        });
        if (!collapsed(key, searching)) for (Chat c : chats) list.addView(chatRow(c));
    }

    private void customFolder(final String name, final List<Chat> chats, boolean searching) {
        final String key = "f" + name.hashCode();
        header(name, chats.size(), R.drawable.ic_folder, key, searching, v -> new MenuSheet(act)
                .add(1, R.drawable.mi_edit, Res.s(R.string.new_chat_in_this_folder))
                .add(2, R.drawable.mi_rename, Res.s(R.string.rename_folder))
                .divider()
                .add(3, R.drawable.mi_folder, Res.s(R.string.delete_folder), Res.s(R.string.keep_the_chats))
                .danger(4, R.drawable.mi_trash, Res.s(R.string.delete_folder_and_chats))
                .show(v, id -> {
                    switch (id) {
                        case 1: l.onNewChat("", name); l.onClose(); break;
                        case 2: promptText("Rename folder", name, s -> { store.renameFolder(name, s); refresh(); }); break;
                        case 3: store.deleteFolder(name, false); refresh(); break;
                        case 4: UI.dialog(act).setTitle(Res.s(R.string.delete_folder_and_its_chats)).setMessage(Res.s(R.string.arg_1_chat_s_will_be_deleted, chats.size()))
                                .setPositiveButton(Res.s(R.string.delete), (d, w) -> { for (Chat c : chats) l.onChatDeleted(c.id); store.deleteFolder(name, true); refresh(); })
                                .setNegativeButton(Res.s(R.string.cancel), null).show(); break;
                    }
                }));
        if (!collapsed(key, searching)) for (Chat c : chats) list.addView(chatRow(c));
    }

    private void header(String name, int count, int icon, final String key, final boolean searching, final java.util.function.Consumer<View> menu) {
        LinearLayout r = UI.hbox(act);
        r.setBackgroundResource(R.drawable.bg_ripple_rect);
        r.setPaddingRelative(UI.dp(act, 10), UI.dp(act, 4), UI.dp(act, 2), UI.dp(act, 4));
        boolean col = collapsed(key, searching);
        TextView t = UI.label(act, Res.s(R.string.arg_1_arg_2_4, name, count), 13.5f, false);
        t.setTypeface(Fonts.medium());
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        UI.tintIcon(act, t, icon, R.attr.bAccent, 18);
        r.addView(t, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView arrow = UI.label(act, col ? "▸" : "▾", 14, true);
        arrow.setPaddingRelative(UI.dp(act, 6), 0, UI.dp(act, 2), 0);
        r.addView(arrow);
        final ImageButton more = btn(R.drawable.ic_more);
        more.setOnClickListener(v -> menu.accept(v));
        r.addView(more, new LayoutParams(UI.dp(act, 38), UI.dp(act, 38)));
        r.setOnClickListener(v -> { Prefs.put(act, "ai_fold_" + key, !Prefs.bool(act, "ai_fold_" + key, false)); refresh(); });
        list.addView(r);
    }

    private View chatRow(final Chat c) {
        LinearLayout r = UI.hbox(act);
        boolean cur = c.id.equals(currentId);
        r.setBackgroundResource(cur ? R.drawable.bg_chip : R.drawable.bg_ripple_rect);
        r.setPaddingRelative(UI.dp(act, 12), UI.dp(act, 7), UI.dp(act, 2), UI.dp(act, 7));
        LinearLayout col = UI.vbox(act);
        TextView t = UI.label(act, (c.pinned ? "📌 " : "") + c.title, 14, false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (cur) t.setTextColor(UI.color(act, R.attr.bAccent));
        col.addView(t);
        ChatStore.Meta m = ChatStore.meta(c);
        TextView s = UI.label(act, Res.s(R.string.arg_1_arg_2_msg, new SimpleDateFormat("d MMM, HH:mm", Locale.US).format(new Date(c.updated)), m.count), 11, true);
        col.addView(s);
        r.addView(col, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final ImageButton more = btn(R.drawable.ic_more);
        more.setOnClickListener(v -> chatMenu(c, v));
        r.addView(more, new LayoutParams(UI.dp(act, 38), UI.dp(act, 38)));
        r.setOnClickListener(v -> { l.onOpenChat(store.load(c.id)); l.onClose(); });
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UI.dp(act, 2);
        r.setLayoutParams(lp);
        return r;
    }

    // ------------------------------------------------------------------ chat menu

    private void chatMenu(final Chat c, View anchor) {
        File pr = c.projectRoot.isEmpty() ? null : new File(c.projectRoot);
        MenuSheet ms = new MenuSheet(act)
                .add(1, R.drawable.mi_rename, Res.s(R.string.rename))
                .add(2, R.drawable.mi_pin, c.pinned ? "Unpin" : "Pin to top")
                .add(3, R.drawable.mi_move, Res.s(R.string.move_to_project_folder))
                .divider()
                .add(4, R.drawable.mi_duplicate, Res.s(R.string.duplicate))
                .add(5, R.drawable.mi_export, Res.s(R.string.export));
        if (pr != null && pr.isDirectory()) ms.add(6, R.drawable.mi_code, Res.s(R.string.open_project_in_ide));
        ms.divider().add(7, R.drawable.mi_eraser, Res.s(R.string.clear_messages_2)).danger(8, R.drawable.mi_trash, Res.s(R.string.delete));
        ms.show(anchor, id -> {
            switch (id) {
                case 1: promptText("Rename chat", c.title, s -> { c.title = s; c.autoTitled = true; store.save(c); l.onChatRenamed(c); refresh(); }); break;
                case 2: c.pinned = !c.pinned; store.save(c); refresh(); break;
                case 3: moveDialog(c); break;
                case 4: store.duplicate(c.id); refresh(); UI.toast(act, Res.s(R.string.chat_duplicated)); break;
                case 5: exportDialog(c); break;
                case 6: l.onOpenProject(new File(c.projectRoot)); break;
                case 7: UI.dialog(act).setTitle(Res.s(R.string.clear_messages)).setMessage(Res.s(R.string.the_chat_stays_all_messages_are_removed))
                        .setPositiveButton(Res.s(R.string.clear), (d, w) -> { c.messages.clear(); c.tokensIn = 0; c.tokensOut = 0; store.save(c); l.onChatRenamed(c); refresh(); }).setNegativeButton(Res.s(R.string.cancel), null).show(); break;
                case 8: confirmDeleteMany(java.util.Collections.singletonList(c), "this chat"); break;
            }
        });
    }

    private void confirmDeleteMany(final List<Chat> chats, String what) {
        UI.dialog(act).setTitle(Res.s(R.string.delete_arg_1, what)).setMessage(Res.s(R.string.arg_1_chat_s_will_be_removed_from_this_phone, chats.size()))
                .setPositiveButton(Res.s(R.string.delete), (d, w) -> { for (Chat c : chats) { store.delete(c.id); l.onChatDeleted(c.id); } refresh(); })
                .setNegativeButton(Res.s(R.string.cancel), null).show();
    }

    private interface TextCb { void on(String s); }

    private void promptText(String title, String init, final TextCb cb) {
        final EditText e = UI.input(act, title, init);
        LinearLayout box = UI.vbox(act);
        box.setPaddingRelative(UI.dp(act, 20), UI.dp(act, 6), UI.dp(act, 20), 0);
        box.addView(e);
        UI.dialog(act).setTitle(title).setView(box).setPositiveButton(Res.s(R.string.ok), (d, w) -> {
            String s = e.getText().toString().trim();
            if (!s.isEmpty()) cb.on(s);
        }).setNegativeButton(Res.s(R.string.cancel), null).show();
    }

    private void newFolderDialog() {
        promptText("New folder", "", s -> { if (!store.addFolder(s)) UI.toast(act, Res.s(R.string.folder_already_exists)); refresh(); });
    }

    private void moveDialog(final Chat c) {
        final List<String> labels = new ArrayList<>();
        final List<String[]> targets = new ArrayList<>();      // {projectRoot, folder}
        labels.add("No folder (recent)"); targets.add(new String[]{"", ""});
        for (Project p : ProjectStore.list()) { labels.add("Project: " + p.root.getName()); targets.add(new String[]{p.root.getPath(), ""}); }
        for (String f : store.folders()) { labels.add("Folder: " + f); targets.add(new String[]{"", f}); }
        labels.add("＋ New folder…"); targets.add(null);
        com.ahmaeddev.studio.core.MenuSheet mv = new com.ahmaeddev.studio.core.MenuSheet(act)
                .header(Res.s(R.string.move_chat_to))
                .add(0, R.drawable.ic_file, Res.s(R.string.chat_no_folder));
        for (int i = 0; i < ProjectStore.list().size(); i++) {
            Project p = ProjectStore.list().get(i);
            mv.add(1 + i, R.drawable.mi_folder, Res.s(R.string.chat_project_arg_1, p.root.getName()));
        }
        for (int i = 0; i < store.folders().size(); i++)
            mv.add(1000 + i, R.drawable.mi_folder, Res.s(R.string.chat_folder_arg_1, store.folders().get(i)));
        mv.divider().add(2000, R.drawable.ic_add, Res.s(R.string.new_folder_menu));
        mv.show(act.findViewById(android.R.id.content), new com.ahmaeddev.studio.core.MenuSheet.Pick() {
            @Override public void on(int which) {
                if (which == 2000) {
                    promptText(Res.s(R.string.new_folder), "", s -> { store.addFolder(s); c.projectRoot = ""; c.folder = s; store.save(c); l.onChatRenamed(c); refresh(); });
                    return;
                }
                if (which >= 1000) { c.projectRoot = ""; c.folder = store.folders().get(which - 1000); }
                else if (which >= 1) { c.projectRoot = ProjectStore.list().get(which - 1).root.getPath(); c.folder = ""; }
                else { c.projectRoot = ""; c.folder = ""; }
                store.save(c);
                l.onChatRenamed(c);
                refresh();
            }
        });
    }

    private void exportDialog(final Chat c) {
        com.ahmaeddev.studio.core.MenuSheet ex = new com.ahmaeddev.studio.core.MenuSheet(act)
                .header(Res.s(R.string.export_chat))
                .add(0, R.drawable.ic_share, Res.s(R.string.share_as_text))
                .add(1, R.drawable.mi_download, Res.s(R.string.save_as_md_file))
                .add(2, R.drawable.ic_copy, Res.s(R.string.copy_to_clipboard));
        ex.show(act.findViewById(android.R.id.content), new com.ahmaeddev.studio.core.MenuSheet.Pick() {
            @Override public void on(int which) {
                String md = c.toMarkdown();
                if (which == 0) {
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("text/plain");
                    i.putExtra(Intent.EXTRA_SUBJECT, c.title);
                    i.putExtra(Intent.EXTRA_TEXT, md);
                    act.startActivity(Intent.createChooser(i, Res.s(R.string.export_chat)));
                } else if (which == 1) {
                    try {
                        File dir = new File(Project.baseDir(), "AI_Exports");
                        dir.mkdirs();
                        File f = FileUtil.unique(new File(dir, c.title.replaceAll("[^A-Za-z0-9_ -]+", "").trim().replace(' ', '_') + ".md"));
                        FileUtil.writeText(f, md);
                        UI.toastLong(act, Res.s(R.string.saved_arg_1_2, f.getPath()));
                    } catch (Exception e) { UI.toast(act, Res.s(R.string.could_not_save_arg_1, e.getMessage())); }
                } else {
                    UI.copy(act, Res.s(R.string.chat), md);
                    UI.toast(act, Res.s(R.string.copied));
                }
            }
        });
    }
}
