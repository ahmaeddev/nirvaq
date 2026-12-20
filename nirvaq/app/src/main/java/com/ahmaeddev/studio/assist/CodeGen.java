package com.ahmaeddev.studio.assist;

import java.util.ArrayList;
import java.util.List;

/**
 * Generates the boilerplate everybody writes by hand: getters, setters and a constructor for the
 * fields declared in the class that is open in the editor.
 */
public final class CodeGen {
    private CodeGen() {}

    public static final class Field {
        public final String type, name;
        Field(String type, String name) { this.type = type; this.name = name; }
    }

    /** Simple `private Type name;` / `= value;` declarations, in source order. */
    public static List<Field> fields(String text) {
        List<Field> out = new ArrayList<>();
        if (text == null) return out;
        for (String raw : text.split("\n")) {
            String s = raw.trim();
            if (s.isEmpty() || s.startsWith("//") || s.startsWith("*") || s.startsWith("/*") || s.startsWith("@")) continue;
            if (s.contains("(")) continue;                 // methods
            if (s.startsWith("return") || s.startsWith("package") || s.startsWith("import")) continue;
            if (!s.endsWith(";")) continue;
            s = s.substring(0, s.length() - 1).trim();
            int eq = s.indexOf('=');
            if (eq > 0) s = s.substring(0, eq).trim();
            String[] parts = s.split("\\s+");
            if (parts.length < 2) continue;
            String name = parts[parts.length - 1];
            if (!name.matches("[A-Za-z_$][\\w$]*")) continue;
            StringBuilder type = new StringBuilder();
            for (int i = 0; i < parts.length - 1; i++) {
                if (parts[i].equals("private") || parts[i].equals("public") || parts[i].equals("protected")
                        || parts[i].equals("static") || parts[i].equals("final") || parts[i].equals("volatile")
                        || parts[i].equals("transient")) continue;
                if (type.length() > 0) type.append(' ');
                type.append(parts[i]);
            }
            if (type.length() == 0) continue;
            out.add(new Field(type.toString(), name));
        }
        return out;
    }

    public static String getters(List<Field> fs) {
        StringBuilder b = new StringBuilder();
        for (Field f : fs) {
            b.append("\n    public ").append(f.type).append(" get").append(cap(f.name)).append("() {\n")
             .append("        return ").append(f.name).append(";\n    }\n");
        }
        return b.toString();
    }

    public static String setters(List<Field> fs) {
        StringBuilder b = new StringBuilder();
        for (Field f : fs) {
            b.append("\n    public void set").append(cap(f.name)).append("(").append(f.type).append(' ').append(f.name).append(") {\n")
             .append("        this.").append(f.name).append(" = ").append(f.name).append(";\n    }\n");
        }
        return b.toString();
    }

    public static String constructor(List<Field> fs, String className) {
        StringBuilder b = new StringBuilder();
        b.append("\n    public ").append(className).append("(");
        for (int i = 0; i < fs.size(); i++) {
            if (i > 0) b.append(", ");
            b.append(fs.get(i).type).append(' ').append(fs.get(i).name);
        }
        b.append(") {\n");
        for (Field f : fs) b.append("        this.").append(f.name).append(" = ").append(f.name).append(";\n");
        b.append("    }\n");
        return b.toString();
    }

    /** Inserts the block just before the closing brace of the outermost class. */
    public static String insert(String text, String block) {
        if (text == null) return block;
        int i = text.lastIndexOf('}');
        if (i < 0) return text + block;
        return text.substring(0, i) + block + text.substring(i);
    }

    /** The class name of the file, or "Main" when it cannot be found. */
    public static String className(String text, String fallback) {
        if (text != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("\\b(?:class|record)\\s+([A-Za-z_$][\\w$]*)").matcher(text);
            if (m.find()) return m.group(1);
        }
        return fallback;
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
