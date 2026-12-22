package com.ahmaeddev.studio.ide;

import android.content.Context;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Lightweight on-device error detection: bracket balance, unterminated strings and XML well-formedness. */
public final class Diagnostics {
    private Diagnostics() {}

    public static final class Issue {
        public final String path;
        public final int line;      // 0-based
        public final int col;       // 0-based
        public final int offset;
        public final String message;
        public final boolean error;

        Issue(String path, int line, int col, int offset, String message, boolean error) {
            this.path = path;
            this.line = line;
            this.col = col;
            this.offset = offset;
            this.message = message;
            this.error = error;
        }
    }

    public static List<Issue> check(String path, String text) {
        List<Issue> out = new ArrayList<>();
        if (text == null || text.length() > 400000) return out;
        String ext = ProjectFiles.ext(path);
        switch (ext) {
            case "xml":
                xml(path, text, out);
                break;
            case "kt": case "kts": case "java": case "gradle":
                code(path, text, ext, out);
                break;
            default:
                break;
        }
        return out;
    }

    /** Checks every file of a project as stored on disk. */
    public static List<Issue> checkProject(Context c, Project p) {
        List<Issue> all = new ArrayList<>();
        for (String f : ProjectFiles.list(c, p)) all.addAll(check(f, ProjectFiles.read(c, p, f)));
        return all;
    }

    public static int offsetOfLine(String text, int line) {
        int off = 0;
        for (int i = 0; i < line; i++) {
            int n = text.indexOf('\n', off);
            if (n < 0) return text.length();
            off = n + 1;
        }
        return off;
    }

    private static Issue at(String path, String text, int offset, String msg, boolean error) {
        int o = Math.max(0, Math.min(offset, text.length()));
        int line = 0, ls = 0;
        for (int i = 0; i < o; i++) if (text.charAt(i) == '\n') {
            line++;
            ls = i + 1;
        }
        return new Issue(path, line, o - ls, o, msg, error);
    }

    private static void xml(String path, String text, List<Issue> out) {
        try {
            XmlPullParser xp = android.util.Xml.newPullParser();
            xp.setInput(new StringReader(text));
            while (xp.next() != XmlPullParser.END_DOCUMENT) { /* just parse */ }
        } catch (XmlPullParserException e) {
            int line = Math.max(0, e.getLineNumber() - 1);
            int off = offsetOfLine(text, line) + Math.max(0, e.getColumnNumber() - 1);
            String m = String.valueOf(e.getMessage());
            int cut = m.indexOf(" (position");
            if (cut > 0) m = m.substring(0, cut);
            out.add(at(path, text, off, m.isEmpty() ? "Malformed XML" : m, true));
        } catch (Exception e) {
            out.add(at(path, text, 0, "Unreadable XML", true));
        }
    }

    private static final class Open {
        final char ch;
        final int off;
        final boolean template;
        final boolean triple;

        Open(char ch, int off, boolean template, boolean triple) {
            this.ch = ch;
            this.off = off;
            this.template = template;
            this.triple = triple;
        }
    }

    private static void code(String path, String s, String ext, List<Issue> out) {
        boolean templates = !ext.equals("java");
        ArrayDeque<Open> st = new ArrayDeque<>();
        int n = s.length();
        int i = 0;
        while (i < n && out.size() < 50) {
            char c = s.charAt(i);
            if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
                while (i < n && s.charAt(i) != '\n') i++;
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
                int e = s.indexOf("*/", i + 2);
                if (e < 0) {
                    out.add(at(path, s, i, "Unclosed comment", true));
                    return;
                }
                i = e + 2;
            } else if (c == '"') {
                i = string(path, s, i, templates, st, out, false, false);
            } else if (c == '\'') {
                int j = i + 1;
                while (j < n && s.charAt(j) != '\n' && s.charAt(j) != '\'') j += s.charAt(j) == '\\' ? 2 : 1;
                i = j < n && s.charAt(j) == '\'' ? j + 1 : i + 1;
            } else if (c == '(' || c == '[' || c == '{') {
                st.push(new Open(c, i, false, false));
                i++;
            } else if (c == ')' || c == ']' || c == '}') {
                Open top = st.peek();
                if (top == null) {
                    out.add(at(path, s, i, "Unexpected '" + c + "'", true));
                } else if (c == '}' && top.template) {
                    st.pop();
                    i = string(path, s, i + 1, templates, st, out, true, top.triple);
                    continue;
                } else if ("([{".indexOf(top.ch) == ")]}".indexOf(c)) {
                    st.pop();
                } else {
                    out.add(at(path, s, i, "Expected '" + ")]}".charAt("([{".indexOf(top.ch)) + "' but found '" + c + "'", true));
                    st.pop();
                }
                i++;
            } else {
                i++;
            }
        }
        for (Open o : st) {
            if (out.size() >= 50) break;
            if (!o.template) out.add(at(path, s, o.off, "Unclosed '" + o.ch + "'", true));
        }
    }

    /**
     * Scans a string literal. {@code from} is the opening quote, or, when {@code resumeTriple} comes from a
     * Kotlin template, the position right after the closing brace of "${...}".
     */
    private static int string(String path, String s, int from, boolean templates, ArrayDeque<Open> st,
                              List<Issue> out, boolean resuming, boolean resumeTriple) {
        int n = s.length();
        int i = from;
        boolean triple = resumeTriple;
        if (!resuming) {
            triple = s.startsWith("\"\"\"", i) && templates;
            i += triple ? 3 : 1;
        }
        int start = from;
        while (i < n) {
            char c = s.charAt(i);
            if (triple) {
                if (s.startsWith("\"\"\"", i)) {
                    i += 3;
                    while (i < n && s.charAt(i) == '"') i++;
                    return i;
                }
            } else {
                if (c == '\n') {
                    out.add(at(path, s, start, "Unterminated string", true));
                    return i;
                }
                if (c == '\\') {
                    i += 2;
                    continue;
                }
                if (c == '"') return i + 1;
            }
            if (templates && c == '$' && i + 1 < n && s.charAt(i + 1) == '{') {
                st.push(new Open('{', i + 1, true, triple));
                return i + 2;
            }
            i++;
        }
        out.add(at(path, s, start, "Unterminated string", true));
        return n;
    }
}
