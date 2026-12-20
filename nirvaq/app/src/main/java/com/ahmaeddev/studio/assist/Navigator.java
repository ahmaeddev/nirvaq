package com.ahmaeddev.studio.assist;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Jump-to-definition and find-usages over the project's own sources.
 *
 * <p>It is a line scanner, not a compiler: fast enough to run on every tap, and it never needs a
 * build first. Types, methods, fields and R.* resources are recognised; when a name is both a
 * declaration and a usage the declaration wins.</p>
 */
public final class Navigator {
    private Navigator() {}

    public static final class Hit {
        public File file;
        public int line;          // 1-based
        public String text;       // the trimmed line
        public String kind;       // type, method, field, resource, usage
        public String where() { return file.getName() + " : " + line; }
    }

    /** The identifier under the caret, including a dotted R.string.name form. */
    public static String wordAt(CharSequence text, int caret) {
        if (text == null) return "";
        int n = text.length();
        if (caret < 0) caret = 0;
        if (caret > n) caret = n;
        int a = caret, b = caret;
        while (a > 0 && isWord(text.charAt(a - 1))) a--;
        while (b < n && isWord(text.charAt(b))) b++;
        if (a == b) return "";
        String w = text.subSequence(a, b).toString();
        // widen to R.type.name when the caret sits inside it
        int dot = caret;
        while (dot > 0 && (text.charAt(dot - 1) == '.' || isWord(text.charAt(dot - 1)))) dot--;
        int end = caret;
        while (end < n && (text.charAt(end) == '.' || isWord(text.charAt(end)))) end++;
        String full = text.subSequence(dot, end).toString();
        if (full.startsWith("R.") && full.split("\\.").length >= 3) return full;
        return w;
    }

    private static boolean isWord(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$';
    }

    public static List<Hit> definitions(List<File> javaDirs, List<File> resDirs, String word) {
        List<Hit> out = new ArrayList<>();
        if (word == null || word.isEmpty()) return out;
        if (word.startsWith("R.")) {
            resource(resDirs, word, out);
            return out;
        }
        Pattern type = Pattern.compile("\\b(class|interface|enum|record)\\s+" + Pattern.quote(word) + "\\b");
        Pattern method = Pattern.compile("(?:^|\\s)(?:public|private|protected|static|final|synchronized|abstract|native|default|[A-Za-z_$][\\w$<>\\[\\],.? ]*)\\s+" + Pattern.quote(word) + "\\s*\\(");
        Pattern field = Pattern.compile("(?:^|\\s)(?:public|private|protected|static|final|volatile|transient|[A-Za-z_$][\\w$<>\\[\\],.?]*)\\s+" + Pattern.quote(word) + "\\s*(?:=|;)");
        for (File dir : javaDirs) scan(dir, new LineVisitor() {
            @Override public boolean line(File f, int no, String s) {
                if (type.matcher(s).find()) { add(out, f, no, s, "type"); return true; }
                if (method.matcher(s).find()) { add(out, f, no, s, "method"); return true; }
                if (field.matcher(s).find()) { add(out, f, no, s, "field"); return true; }
                return false;
            }
        });
        return out;
    }

    public static List<Hit> usages(List<File> javaDirs, String word) {
        List<Hit> out = new ArrayList<>();
        if (word == null || word.isEmpty()) return out;
        Pattern p = Pattern.compile("\\b" + Pattern.quote(word) + "\\b");
        for (File dir : javaDirs) scan(dir, new LineVisitor() {
            @Override public boolean line(File f, int no, String s) {
                if (p.matcher(s).find()) { add(out, f, no, s, "usage"); return false; }
                return false;
            }
        });
        return out;
    }

    private static void resource(List<File> resDirs, String word, List<Hit> out) {
        String[] parts = word.split("\\.");
        if (parts.length < 3) return;
        String type = parts[1], name = parts[2];
        String folder = "string".equals(type) ? "strings.xml"
                : "color".equals(type) ? "colors.xml"
                : "dimen".equals(type) ? "dimens.xml"
                : "style".equals(type) ? "styles.xml" : null;
        Pattern decl = Pattern.compile("<" + type + "\\s+name=\"" + Pattern.quote(name) + "\"");
        Pattern anyDecl = Pattern.compile("<[a-z-]+\\s+name=\"" + Pattern.quote(name) + "\"");
        for (File res : resDirs) {
            if (res == null || !res.isDirectory()) continue;
            File[] values = res.listFiles();
            if (values == null) continue;
            for (File v : values) {
                if (!v.isDirectory() || !v.getName().startsWith("values")) continue;
                File f = folder == null ? null : new File(v, folder);
                List<File> files = new ArrayList<>();
                if (f != null && f.isFile()) files.add(f);
                else {
                    File[] xmls = v.listFiles();
                    if (xmls != null) for (File x : xmls) if (x.getName().endsWith(".xml")) files.add(x);
                }
                for (File x : files) {
                    final Pattern pat = decl;
                    scanFile(x, new LineVisitor() {
                        @Override public boolean line(File file, int no, String s) {
                            if (pat.matcher(s).find() || anyDecl.matcher(s).find()) { add(out, file, no, s, "resource"); return true; }
                            return false;
                        }
                    });
                }
            }
        }
    }

    private interface LineVisitor { boolean line(File f, int no, String s); }

    private static void add(List<Hit> out, File f, int no, String s, String kind) {
        Hit h = new Hit();
        h.file = f; h.line = no; h.text = s.trim(); h.kind = kind;
        out.add(h);
    }

    private static void scan(File dir, LineVisitor v) {
        if (dir == null || !dir.isDirectory()) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (k.isDirectory()) scan(k, v);
            else if (k.getName().endsWith(".java")) scanFile(k, v);
        }
    }

    private static void scanFile(File f, LineVisitor v) {
        try {
            String[] lines = read(f).split("\n", -1);
            for (int i = 0; i < lines.length; i++) if (v.line(f, i + 1, lines[i])) return;
        } catch (IOException ignored) {
        }
    }

    private static String read(File f) throws IOException {
        return com.ahmaeddev.studio.core.FileUtil.readText(f);
    }
}
