package com.ahmaeddev.studio.core;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.URLSpan;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders Markdown into styled text for the Docs screen: headings, code fences, quotes, lists, rules,
 * links and the inline emphasis a project README really uses.
 *
 * <p>Only what the text says is drawn: markdown that this renderer does not know (tables, custom
 * extensions) is shown as its own source instead of being turned into invented formatting.</p>
 */
public final class Markdown {

    /** The colours of the theme the viewer is in; the body colour comes from the view itself. */
    public static final class Style {
        /** The colours of a rendered document: dimmed text, inline code, its background, links,
         * headings, quotes and the horizontal rule. */
        public final int dim, code, codeBg, link, heading, quote, rule;

        public Style(int dim, int code, int codeBg, int link, int heading, int quote, int rule) {
            this.dim = dim;
            this.code = code;
            this.codeBg = codeBg;
            this.link = link;
            this.heading = heading;
            this.quote = quote;
            this.rule = rule;
        }
    }

    /**
     * The viewer's palette, read from the theme the app is in.
     *
     * <p>One place resolves the colours, so the Docs screen and any other reader draw the same
     * document the same way, and a dark theme only has to change the resource.</p>
     */
    public static Style of(android.content.Context c) {
        return new Style(
                androidx.core.content.ContextCompat.getColor(c, com.ahmaeddev.studio.R.color.text2),
                androidx.core.content.ContextCompat.getColor(c, com.ahmaeddev.studio.R.color.text),
                androidx.core.content.ContextCompat.getColor(c, com.ahmaeddev.studio.R.color.surface2),
                androidx.core.content.ContextCompat.getColor(c, com.ahmaeddev.studio.R.color.link),
                androidx.core.content.ContextCompat.getColor(c, com.ahmaeddev.studio.R.color.accent),
                androidx.core.content.ContextCompat.getColor(c, com.ahmaeddev.studio.R.color.text2),
                androidx.core.content.ContextCompat.getColor(c, com.ahmaeddev.studio.R.color.line));
    }

    public static final int MAX_SOURCE = 400000;

    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.*)$");
    private static final Pattern RULE = Pattern.compile("^\\s*([*\\-_])\\1\\1+\\s*$");
    private static final Pattern BULLET = Pattern.compile("^\\s*([*\\-+])\\s+(.*)$");
    private static final Pattern CHECK = Pattern.compile("^\\s*([*\\-+])\\s+\\[([ xX])\\]\\s+(.*)$");
    private static final Pattern NUMBER = Pattern.compile("^\\s*(\\d+[.)])\\s+(.*)$");
    private static final Pattern QUOTE = Pattern.compile("^\\s*>\\s?(.*)$");
    private static final Pattern BARE_URL = Pattern.compile("(https?://[^\\s<>()\\[\\]]+)");

    private Markdown() { }

    /** The whole document, ready for a {@code TextView} with a link movement method. */
    public static CharSequence render(String source, Style st) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        if (source == null) return out;
        String text = source;
        boolean clipped = false;
        if (text.length() > MAX_SOURCE) {
            text = text.substring(0, MAX_SOURCE);
            clipped = true;
        }
        text = text.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = text.split("\n", -1);

        boolean inCode = false;
        String fence = null;
        boolean inPar = false;

        for (String line : lines) {
            String trimmed = line.trim();

            if (inCode) {
                if ((trimmed.startsWith("```") || trimmed.startsWith("~~~"))
                        && trimmed.substring(0, 3).equals(fence)) {
                    inCode = false;
                    fence = null;
                    blankLine(out);
                    inPar = false;
                } else {
                    int s = out.length();
                    out.append(line);
                    span(out, s, out.length(), new TypefaceSpan("monospace"));
                    span(out, s, out.length(), new ForegroundColorSpan(st.code));
                    span(out, s, out.length(), new BackgroundColorSpan(st.codeBg));
                    newLine(out);
                }
                continue;
            }

            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inCode = true;
                fence = trimmed.substring(0, 3);
                String lang = trimmed.length() > 3 ? trimmed.substring(3).trim() : "";
                blankLine(out);
                if (!lang.isEmpty()) {
                    int s = out.length();
                    out.append(lang);
                    span(out, s, out.length(), new ForegroundColorSpan(st.dim));
                    span(out, s, out.length(), new RelativeSizeSpan(0.8f));
                    newLine(out);
                }
                inPar = false;
                continue;
            }

            if (trimmed.isEmpty()) {
                blankLine(out);
                inPar = false;
                continue;
            }

            Matcher h = HEADING.matcher(line);
            if (h.matches()) {
                blankLine(out);
                int level = h.group(1).length();
                int s = out.length();
                out.append(inline(h.group(2), st));
                int e = out.length();
                span(out, s, e, new StyleSpan(android.graphics.Typeface.BOLD));
                span(out, s, e, new RelativeSizeSpan(1.6f - level * 0.1f));
                span(out, s, e, new ForegroundColorSpan(st.heading));
                newLine(out);
                inPar = false;
                continue;
            }

            if (RULE.matcher(line).matches()) {
                blankLine(out);
                int s = out.length();
                out.append(repeat("\u2500", 20));
                span(out, s, out.length(), new ForegroundColorSpan(st.rule));
                newLine(out);
                inPar = false;
                continue;
            }

            Matcher q = QUOTE.matcher(line);
            if (q.matches()) {
                newLine(out);
                int s = out.length();
                out.append("\u2503 ");
                span(out, s, out.length(), new ForegroundColorSpan(st.quote));
                appendInline(out, q.group(1), st);
                newLine(out);
                inPar = false;
                continue;
            }

            Matcher c = CHECK.matcher(line);
            if (c.matches()) {
                newLine(out);
                int s = out.length();
                out.append("x".equalsIgnoreCase(c.group(2)) ? "\u2611  " : "\u2610  ");
                span(out, s, out.length(), new ForegroundColorSpan(st.dim));
                appendInline(out, c.group(3), st);
                newLine(out);
                inPar = false;
                continue;
            }

            Matcher b = BULLET.matcher(line);
            if (b.matches()) {
                newLine(out);
                String pad = repeat("  ", indentOf(line) / 4);
                int s = out.length();
                out.append(pad).append("\u2022  ");
                span(out, s, out.length(), new ForegroundColorSpan(st.dim));
                appendInline(out, b.group(2), st);
                newLine(out);
                inPar = false;
                continue;
            }

            Matcher n = NUMBER.matcher(line);
            if (n.matches()) {
                newLine(out);
                String pad = repeat("  ", indentOf(line) / 4);
                int s = out.length();
                out.append(pad).append(n.group(1)).append(' ');
                span(out, s, out.length(), new ForegroundColorSpan(st.dim));
                appendInline(out, n.group(2), st);
                newLine(out);
                inPar = false;
                continue;
            }

            if (line.startsWith("    ")) {
                newLine(out);
                int s = out.length();
                out.append(line.substring(4));
                span(out, s, out.length(), new TypefaceSpan("monospace"));
                span(out, s, out.length(), new ForegroundColorSpan(st.code));
                newLine(out);
                inPar = false;
                continue;
            }

            if (trimmed.startsWith("|")) {
                newLine(out);
                int s = out.length();
                out.append(line);
                span(out, s, out.length(), new TypefaceSpan("monospace"));
                span(out, s, out.length(), new RelativeSizeSpan(0.85f));
                newLine(out);
                inPar = false;
                continue;
            }

            // an ordinary paragraph: source lines of one paragraph flow together, the view wraps them
            if (inPar) out.append(' ');
            appendInline(out, line, st);
            inPar = true;
            if (line.endsWith("  ")) {
                newLine(out);
                inPar = false;
            }
        }

        if (clipped) {
            blankLine(out);
            int s = out.length();
            out.append("The preview stops at " + (MAX_SOURCE / 1000) + "000 characters; open this file in the"
                    + " editor to read the rest.");
            span(out, s, out.length(), new ForegroundColorSpan(st.dim));
            newLine(out);
        }
        return out;
    }

    // ---- inline ------------------------------------------------------------------------------

    private static void appendInline(SpannableStringBuilder out, String text, Style st) {
        out.append(inline(text, st));
    }

    /** Emphasis, code spans, links and images inside one line. */
    private static CharSequence inline(String line, Style st) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        int i = 0;
        while (i < line.length()) {
            char ch = line.charAt(i);
            if (ch == '\\' && i + 1 < line.length()) {
                b.append(line.charAt(i + 1));
                i += 2;
                continue;
            }
            if (ch == '`') {
                int close = line.indexOf('`', i + 1);
                if (close > i) {
                    int s = b.length();
                    b.append(line.substring(i + 1, close));
                    span(b, s, b.length(), new TypefaceSpan("monospace"));
                    span(b, s, b.length(), new ForegroundColorSpan(st.code));
                    span(b, s, b.length(), new BackgroundColorSpan(st.codeBg));
                    i = close + 1;
                    continue;
                }
            }
            if ((ch == '*' || ch == '_') && i + 1 < line.length()) {
                String mark = repeat(String.valueOf(ch), 2);
                if (line.startsWith(mark, i)) {
                    int close = line.indexOf(mark, i + 2);
                    if (close > i + 1) {
                        int s = b.length();
                        b.append(inline(line.substring(i + 2, close), st));
                        span(b, s, b.length(), new StyleSpan(android.graphics.Typeface.BOLD));
                        i = close + 2;
                        continue;
                    }
                }
                int close = line.indexOf(ch, i + 1);
                if (close > i + 1 && close + 1 < line.length() + 1 && !Character.isWhitespace(line.charAt(close - 1))) {
                    int s = b.length();
                    CharSequence inner = inline(line.substring(i + 1, close), st);
                    b.append(inner);
                    span(b, s, b.length(), new StyleSpan(android.graphics.Typeface.ITALIC));
                    i = close + 1;
                    continue;
                }
            }
            if (ch == '~' && line.startsWith("~~", i)) {
                int close = line.indexOf("~~", i + 2);
                if (close > i + 1) {
                    int s = b.length();
                    b.append(line.substring(i + 2, close));
                    span(b, s, b.length(), new StrikethroughSpan());
                    i = close + 2;
                    continue;
                }
            }
            if (ch == '!' && i + 1 < line.length() && line.charAt(i + 1) == '[') {
                int closeText = line.indexOf(']', i + 2);
                if (closeText > i + 1 && closeText + 1 < line.length() && line.charAt(closeText + 1) == '(') {
                    int closeSrc = line.indexOf(')', closeText + 2);
                    if (closeSrc > closeText) {
                        String alt = line.substring(i + 2, closeText).trim();
                        String src = line.substring(closeText + 2, closeSrc).trim();
                        b.append(alt.isEmpty() ? "image" : alt);
                        int s = b.length();
                        b.append(" (").append(src).append(")");
                        span(b, s, b.length(), new ForegroundColorSpan(st.dim));
                        span(b, s, b.length(), new RelativeSizeSpan(0.85f));
                        i = closeSrc + 1;
                        continue;
                    }
                }
            }
            if (ch == '[') {
                int closeText = line.indexOf(']', i + 1);
                if (closeText > i && closeText + 1 < line.length() && line.charAt(closeText + 1) == '(') {
                    int closeSrc = line.indexOf(')', closeText + 2);
                    if (closeSrc > closeText) {
                        String label = line.substring(i + 1, closeText);
                        String url = line.substring(closeText + 2, closeSrc).trim();
                        int s = b.length();
                        b.append(label.isEmpty() ? url : label);
                        int e = b.length();
                        if (!url.isEmpty()) {
                            b.setSpan(new URLSpan(url), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            span(b, s, e, new ForegroundColorSpan(st.link));
                        }
                        i = closeSrc + 1;
                        continue;
                    }
                }
            }
            if (ch == '<') {
                int close = line.indexOf('>', i + 1);
                if (close > i) {
                    String url = line.substring(i + 1, close).trim();
                    if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("mailto:")) {
                        int s = b.length();
                        b.append(url);
                        b.setSpan(new URLSpan(url), s, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        span(b, s, b.length(), new ForegroundColorSpan(st.link));
                        i = close + 1;
                        continue;
                    }
                }
            }
            b.append(ch);
            i++;
        }
        // a bare address that is not already a link becomes one
        if (b.getSpans(0, b.length(), URLSpan.class).length == 0) linkify(b, st);
        return b;
    }

    private static void linkify(SpannableStringBuilder b, Style st) {
        String s = b.toString();
        Matcher m = BARE_URL.matcher(s);
        while (m.find()) {
            b.setSpan(new URLSpan(m.group(1)), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.setSpan(new ForegroundColorSpan(st.link), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    // ---- helpers -----------------------------------------------------------------------------

    /** Ends the current line (never adds a second one). */
    private static void newLine(SpannableStringBuilder out) {
        if (out.length() == 0) return;
        if (out.charAt(out.length() - 1) != '\n') out.append('\n');
    }

    /** Ends the current line and leaves exactly one empty line behind (idempotent). */
    private static void blankLine(SpannableStringBuilder out) {
        if (out.length() == 0) return;
        newLine(out);
        if (out.length() == 1 || out.charAt(out.length() - 2) != '\n') out.append('\n');
    }

    private static int indentOf(String line) {
        int i = 0;
        while (i < line.length() && line.charAt(i) == ' ') i++;
        return i;
    }

    private static String repeat(String s, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n && i < 8; i++) b.append(s);
        return b.toString();
    }

    private static void span(SpannableStringBuilder out, int start, int end, Object what) {
        if (end <= start) return;
        out.setSpan(what, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
}
