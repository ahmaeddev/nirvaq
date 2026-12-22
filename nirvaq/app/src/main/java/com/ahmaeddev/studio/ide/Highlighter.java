package com.ahmaeddev.studio.ide;

import android.text.Editable;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Syntax colouring for Kotlin, Java, XML, Gradle and properties files. */
public final class Highlighter {
    private Highlighter() {}

    private static final Pattern TYPE = Pattern.compile("\\b[A-Z][A-Za-z0-9_]*\\b");
    private static final Pattern KEYWORD = Pattern.compile("\\b(package|import|class|interface|enum|object|fun|val|var|override|open|abstract|"
            + "public|private|protected|internal|static|final|void|extends|implements|new|return|if|else|for|while|do|when|switch|case|default|"
            + "break|continue|try|catch|finally|throw|throws|null|true|false|this|super|is|in|as|by|init|constructor|companion|lateinit|const|"
            + "data|sealed|suspend|inline|typealias|instanceof|synchronized|volatile|transient|int|long|short|byte|float|double|boolean|char)\\b");
    private static final Pattern GRADLE = Pattern.compile("\\b(plugins|android|dependencies|implementation|api|id|repositories|defaultConfig|buildTypes|"
            + "buildFeatures|namespace|compileSdk|minSdk|targetSdk|versionCode|versionName|include|rootProject|pluginManagement)\\b");
    private static final Pattern FUNC = Pattern.compile("\\b[a-z_][A-Za-z0-9_]*(?=\\s*\\()");
    private static final Pattern ANNOT = Pattern.compile("@[A-Za-z_][\\w.]*");
    private static final Pattern NUMBER = Pattern.compile("\\b\\d+(\\.\\d+)?[fFLl]?\\b");
    private static final Pattern STRING = Pattern.compile("\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])'");
    private static final Pattern COMMENT = Pattern.compile("//.*|/\\*[\\s\\S]*?\\*/");
    private static final Pattern XML_COMMENT = Pattern.compile("<!--[\\s\\S]*?-->");
    private static final Pattern XML_TAG = Pattern.compile("</?[A-Za-z][\\w.\\-:]*|/?>");
    private static final Pattern XML_ATTR = Pattern.compile("[\\w:.\\-]+(?==\")");
    private static final Pattern XML_STRING = Pattern.compile("\"[^\"]*\"");
    private static final Pattern PROP_KEY = Pattern.compile("^[\\w.\\-]+(?=\\s*=)", Pattern.MULTILINE);
    private static final Pattern PROP_COMMENT = Pattern.compile("^\\s*#.*", Pattern.MULTILINE);

    public static void clear(Editable e) {
        for (ForegroundColorSpan s : e.getSpans(0, e.length(), ForegroundColorSpan.class)) e.removeSpan(s);
    }

    public static void apply(Editable e, EditorTheme t, String ext) {
        clear(e);
        if (e.length() > 60000) return;
        String s = e.toString();
        switch (ext) {
            case "xml":
                paint(e, XML_TAG, s, t.tag);
                paint(e, XML_ATTR, s, t.func);
                paint(e, XML_STRING, s, t.string);
                paint(e, XML_COMMENT, s, t.comment);
                break;
            case "properties":
                paint(e, PROP_KEY, s, t.func);
                paint(e, PROP_COMMENT, s, t.comment);
                break;
            case "kt": case "kts": case "java": case "gradle":
                paint(e, TYPE, s, t.type);
                paint(e, KEYWORD, s, t.keyword);
                if (ext.equals("kts") || ext.equals("gradle")) paint(e, GRADLE, s, t.keyword);
                paint(e, FUNC, s, t.func);
                paint(e, NUMBER, s, t.number);
                paint(e, ANNOT, s, t.type);
                paint(e, STRING, s, t.string);
                paint(e, COMMENT, s, t.comment);
                break;
            default:
                break;
        }
    }

    private static void paint(Editable e, Pattern p, String s, int color) {
        Matcher m = p.matcher(s);
        while (m.find()) e.setSpan(new ForegroundColorSpan(color), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
}
