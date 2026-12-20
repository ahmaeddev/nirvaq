package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.text.Editable;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Minimal syntax colouring for Kotlin, Java, XML and Gradle files. */
public final class Highlighter {
    private Highlighter() {}

    private static final Pattern TYPE = Pattern.compile("\\b[A-Z][A-Za-z0-9_]*\\b");
    private static final Pattern KEYWORD = Pattern.compile("\\b(package|import|class|fun|val|var|override|public|private|protected|"
            + "void|static|final|extends|implements|new|return|if|else|for|while|when|object|interface|plugins|android|"
            + "dependencies|implementation|true|false|null|this|super|data|sealed|companion|lateinit|by|in|is|as|int|"
            + "boolean|String)\\b");
    private static final Pattern NUMBER = Pattern.compile("\\b\\d+(\\.\\d+)?\\b");
    private static final Pattern TAG = Pattern.compile("</?[A-Za-z][\\w.]*|/?>|[\\w:]+(?==\")");
    private static final Pattern STRING = Pattern.compile("\"(?:\\\\.|[^\"\\\\\\n])*\"");
    private static final Pattern COMMENT = Pattern.compile("//.*|/\\*[\\s\\S]*?\\*/|<!--[\\s\\S]*?-->");

    public static void apply(Editable e, boolean dark, boolean xml) {
        for (ForegroundColorSpan s : e.getSpans(0, e.length(), ForegroundColorSpan.class)) e.removeSpan(s);
        if (e.length() > 30000) return;
        int type = dark ? 0xFF56A8F5 : 0xFF1750B0;
        int kw = dark ? 0xFFCF8E6D : 0xFF9A4A1C;
        int num = dark ? 0xFF2AACB8 : 0xFF0C7A86;
        int str = dark ? 0xFF6AAB73 : 0xFF2B7A3A;
        int com = dark ? 0xFF7A7E85 : 0xFF8A8E96;
        String t = e.toString();
        if (xml) {
            paint(e, TAG, t, kw);
        } else {
            paint(e, TYPE, t, type);
            paint(e, KEYWORD, t, kw);
        }
        paint(e, NUMBER, t, num);
        paint(e, STRING, t, str);
        paint(e, COMMENT, t, com);
    }

    private static void paint(Editable e, Pattern p, String t, int color) {
        Matcher m = p.matcher(t);
        while (m.find()) e.setSpan(new ForegroundColorSpan(color), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
}
