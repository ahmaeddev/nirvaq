package com.ahmaeddev.studio.ide;

import android.content.Context;

/** Colour schemes of the code editor. */
public final class EditorTheme {
    public final String id, name;
    public final boolean dark;
    public final int bg, fg, gutter, line, selection, keyword, type, string, number, comment, tag, func, find, findCur, bracket;

    private EditorTheme(String id, String name, boolean dark, long bg, long fg, long gutter, long line, long keyword, long type,
                        long string, long number, long comment, long tag, long func) {
        this.id = id;
        this.name = name;
        this.dark = dark;
        this.bg = (int) bg;
        this.fg = (int) fg;
        this.gutter = (int) gutter;
        this.line = (int) line;
        this.keyword = (int) keyword;
        this.type = (int) type;
        this.string = (int) string;
        this.number = (int) number;
        this.comment = (int) comment;
        this.tag = (int) tag;
        this.func = (int) func;
        this.selection = Ui.alpha((int) keyword, 0.28f);
        this.find = Ui.alpha(0xFFFFC857, dark ? 0.28f : 0.45f);
        this.findCur = Ui.alpha(0xFFFF9F1C, dark ? 0.62f : 0.75f);
        this.bracket = Ui.alpha((int) fg, 0.22f);
    }

    public static final EditorTheme NIRVAQ_DARK = new EditorTheme("nirvaq_dark", "NIRVAQ Dark", true,
            0xFF12141A, 0xFFD6D9E0, 0xFF4E5461, 0xFF1A1D25, 0xFFC792EA, 0xFF7CC0FF, 0xFF8BD49C, 0xFFF2B26B, 0xFF636B7A, 0xFFFF8FA3, 0xFF82AAFF);
    public static final EditorTheme NIRVAQ_LIGHT = new EditorTheme("nirvaq_light", "NIRVAQ Light", false,
            0xFFFBFBFD, 0xFF1F2328, 0xFFA0A6B1, 0xFFEEF2F9, 0xFF8250DF, 0xFF0B6BCB, 0xFF1A7F37, 0xFFB35900, 0xFF8A919E, 0xFFCF222E, 0xFF0550AE);
    public static final EditorTheme DRACULA = new EditorTheme("dracula", "Dracula", true,
            0xFF282A36, 0xFFF8F8F2, 0xFF6272A4, 0xFF313442, 0xFFFF79C6, 0xFF8BE9FD, 0xFFF1FA8C, 0xFFBD93F9, 0xFF6272A4, 0xFFFF79C6, 0xFF50FA7B);
    public static final EditorTheme MONOKAI = new EditorTheme("monokai", "Monokai", true,
            0xFF272822, 0xFFF8F8F2, 0xFF75715E, 0xFF3E3D32, 0xFFF92672, 0xFF66D9EF, 0xFFE6DB74, 0xFFAE81FF, 0xFF75715E, 0xFFF92672, 0xFFA6E22E);
    public static final EditorTheme ONE_DARK = new EditorTheme("one_dark", "One Dark", true,
            0xFF282C34, 0xFFABB2BF, 0xFF5C6370, 0xFF2C313C, 0xFFC678DD, 0xFFE5C07B, 0xFF98C379, 0xFFD19A66, 0xFF5C6370, 0xFFE06C75, 0xFF61AFEF);
    public static final EditorTheme SOLARIZED = new EditorTheme("solarized", "Solarized Light", false,
            0xFFFDF6E3, 0xFF586E75, 0xFF93A1A1, 0xFFEEE8D5, 0xFF859900, 0xFFB58900, 0xFF2AA198, 0xFFD33682, 0xFF93A1A1, 0xFF268BD2, 0xFF268BD2);

    private static final EditorTheme[] ALL = {NIRVAQ_DARK, NIRVAQ_LIGHT, DRACULA, MONOKAI, ONE_DARK, SOLARIZED};

    /** Labels for the settings list; index 0 is "Match app theme". */
    public static String[] labels() {
        String[] l = new String[ALL.length + 1];
        l[0] = "Match app theme";
        for (int i = 0; i < ALL.length; i++) l[i + 1] = ALL[i].name;
        return l;
    }

    public static String idAt(int index) {
        return index == 0 ? "auto" : ALL[index - 1].id;
    }

    public static int indexOf(String id) {
        for (int i = 0; i < ALL.length; i++) if (ALL[i].id.equals(id)) return i + 1;
        return 0;
    }

    public static EditorTheme current(Context c) {
        String id = Prefs.editorThemeId();
        for (EditorTheme t : ALL) if (t.id.equals(id)) return t;
        return Ui.isDark(c) ? NIRVAQ_DARK : NIRVAQ_LIGHT;
    }
}
