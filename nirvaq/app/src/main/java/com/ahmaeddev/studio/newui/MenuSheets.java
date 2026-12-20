package com.ahmaeddev.studio.newui;

import android.app.Activity;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.fragment.app.FragmentActivity;

import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.core.MenuSheet;
import com.ahmaeddev.studio.core.Prefs;
import com.ahmaeddev.studio.core.Res;

/**
 * The three sheets of the mockup, built on the app's existing {@link MenuSheet}.
 *
 * <h3>1. App menu</h3>
 * {@code NIRVAQ IDE / Android Development Studio} then Terminal, SDK Manager, Library Manager,
 * Device Manager, Notifications, Switch theme. The four manager rows have no destination in the
 * mockup either - they close the sheet and toast {@code "<tool> is ready to be connected"}.
 * Notifications toasts {@code "No new notifications"}. Switch theme flips the theme and closes.
 *
 * <h3>2. Project menu</h3>
 * Project name + package, then Open in editor, Build APK, Rename, and Remove from list in the
 * error colour. Remove from list opens {@link ConfirmSheet} - the mockup never deletes straight
 * from the menu.
 *
 * <h3>3. Confirm sheet</h3>
 * {@link ConfirmSheet}: title, subtitle, Cancel + Remove.
 *
 * <p>MenuSheet renders a title row as a normal row with an icon slot; the title block below is
 * added with the id {@link #ID_TITLE} and a null icon, and the listener ignores it.</p>
 */
public final class MenuSheets {

    /** Non-actionable title row (name + package / app name + tagline). */
    public static final int ID_TITLE = -1;

    // ---- app menu row ids ---------------------------------------------------
    public static final int ROW_TERMINAL = 0;
    public static final int ROW_SDK_MANAGER = 1;
    public static final int ROW_LIBRARY_MANAGER = 2;
    public static final int ROW_DEVICE_MANAGER = 3;
    public static final int ROW_NOTIFICATIONS = 4;
    public static final int ROW_SWITCH_THEME = 5;

    // ---- project menu row ids -----------------------------------------------
    public static final int ROW_OPEN_IN_EDITOR = 0;
    public static final int ROW_BUILD_APK = 1;
    public static final int ROW_RENAME = 2;
    public static final int ROW_REMOVE_FROM_LIST = 3;

    /** Theme preference - true means dark. The mockup persists {@code localStorage['theme']}. */
    private static final String PREF_THEME_DARK = "ide_theme_dark";

    private MenuSheets() { }

    // ------------------------------------------------------------------ app menu

    /** The top bar's hamburger sheet, anchored on the button that opened it. */
    public static void showAppMenu(final Activity activity, View anchor) {
        new MenuSheet(activity)
                .add(ID_TITLE, 0, Res.s(R.string.ide_app_title), Res.s(R.string.ide_app_tagline))
                .add(ROW_TERMINAL, R.drawable.ide_ic_term, Res.s(R.string.ide_menu_terminal))
                .add(ROW_SDK_MANAGER, R.drawable.ide_ic_box, Res.s(R.string.ide_menu_sdk_manager))
                .add(ROW_LIBRARY_MANAGER, R.drawable.ide_ic_book,
                        Res.s(R.string.ide_menu_library_manager))
                .add(ROW_DEVICE_MANAGER, R.drawable.ide_ic_phone,
                        Res.s(R.string.ide_menu_device_manager))
                .add(ROW_NOTIFICATIONS, R.drawable.ide_ic_bell,
                        Res.s(R.string.ide_menu_notifications))
                .add(ROW_SWITCH_THEME, R.drawable.ide_ic_theme, Res.s(R.string.ide_menu_switch_theme))
                .show(anchor, new MenuSheet.Pick() {
                    @Override public void on(int id) {
                        if (id == ID_TITLE) return;
                        switch (id) {
                            case ROW_NOTIFICATIONS:
                                toast(activity, Res.s(R.string.ide_toast_no_notifications));
                                break;
                            case ROW_SWITCH_THEME:
                                // The theme is applied before the sheet closes, as in the mockup.
                                toggleTheme(activity);
                                break;
                            case ROW_TERMINAL:
                                toolRow(activity, Res.s(R.string.ide_menu_terminal));
                                break;
                            case ROW_SDK_MANAGER:
                                toolRow(activity, Res.s(R.string.ide_menu_sdk_manager));
                                break;
                            case ROW_LIBRARY_MANAGER:
                                toolRow(activity, Res.s(R.string.ide_menu_library_manager));
                                break;
                            case ROW_DEVICE_MANAGER:
                                toolRow(activity, Res.s(R.string.ide_menu_device_manager));
                                break;
                            default:
                                break;
                        }
                    }
                });
    }

    /** {@code else if(d.tool){close(); toast(d.tool + ' is ready to be connected')}} */
    private static void toolRow(Activity activity, String tool) {
        toast(activity, activity.getString(R.string.ide_toast_tool_ready, tool));
    }

    // ------------------------------------------------------------------ project menu

    /** What the four project rows do. Implemented by the host screen. */
    public interface ProjectActions {
        void onOpenInEditor();

        void onBuildApk();

        void onRename();

        void onRemoveFromList();
    }

    /**
     * The per-project overflow sheet. {@code name} and {@code pkg} are the values captured when
     * the sheet opens - a list refresh behind the sheet does not retarget the actions.
     */
    public static void showProjectMenu(final Activity activity, View anchor,
                                       String name, String pkg,
                                       final ProjectActions actions) {
        new MenuSheet(activity)
                .add(ID_TITLE, 0, name, pkg)
                .add(ROW_OPEN_IN_EDITOR, R.drawable.ide_ic_code,
                        Res.s(R.string.ide_menu_open_in_editor))
                .add(ROW_BUILD_APK, R.drawable.ide_ic_bolt, Res.s(R.string.ide_menu_build_apk))
                .add(ROW_RENAME, R.drawable.ide_ic_edit, Res.s(R.string.ide_menu_rename))
                .danger(ROW_REMOVE_FROM_LIST, R.drawable.ide_ic_trash,
                        Res.s(R.string.ide_menu_remove_from_list))
                .show(anchor, new MenuSheet.Pick() {
                    @Override public void on(int id) {
                        switch (id) {
                            case ROW_OPEN_IN_EDITOR:
                                actions.onOpenInEditor();
                                break;
                            case ROW_BUILD_APK:
                                actions.onBuildApk();
                                break;
                            case ROW_RENAME:
                                actions.onRename();
                                break;
                            case ROW_REMOVE_FROM_LIST:
                                // data-p="del": a second sheet, never a silent delete.
                                if (activity instanceof FragmentActivity) {
                                    ConfirmSheet.show((FragmentActivity) activity,
                                            Res.s(R.string.ide_confirm_remove_title),
                                            activity.getString(R.string.ide_confirm_remove_sub,
                                                    name),
                                            Res.s(R.string.ide_action_remove),
                                            new ConfirmSheet.OnConfirm() {
                                                @Override public void onConfirm() {
                                                    actions.onRemoveFromList();
                                                }
                                            });
                                }
                                break;
                            default:
                                break;
                        }
                    }
                });
    }

    // ------------------------------------------------------------------ theme

    /** {@code theme(current=='dark' ? 'light' : 'dark')} - flip, persist, apply. */
    public static void toggleTheme(Activity activity) {
        boolean wasDark = Prefs.bool(activity, PREF_THEME_DARK, true);
        boolean dark = !wasDark;
        Prefs.put(activity, PREF_THEME_DARK, dark);
        AppCompatDelegate.setDefaultNightMode(dark
                ? AppCompatDelegate.MODE_NIGHT_YES
                : AppCompatDelegate.MODE_NIGHT_NO);
    }

    /** Reads the persisted choice back - call before the first {@code setContentView}. */
    public static void applySavedTheme(Activity activity) {
        boolean dark = Prefs.bool(activity, PREF_THEME_DARK, true);
        int mode = dark ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO;
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode);
        }
    }

    private static void toast(Activity activity, String message) {
        if (message == null) return;
        Toast.makeText(activity.getApplicationContext(), message, Toast.LENGTH_SHORT).show();
    }
}
