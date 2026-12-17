package com.ahmaeddev.studio.assist;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a Java stack trace and turns it into places in the project.
 *
 * <p>ART prints frames as {@code at com.example.MainActivity.onCreate(MainActivity.java:42)}.
 * The class name maps back to a source file, so a crash stops being a wall of text and becomes a
 * list of lines you can open.</p>
 */
public final class StackTrace {
    private StackTrace() {}

    public static final class Frame {
        public String className, method, fileName;
        public int line;
        public File source;          // resolved inside the project, or null
        public String text = "";

        public String label() {
            String simple = className == null ? "" : className.substring(className.lastIndexOf('.') + 1);
            return simple + "." + method + (line > 0 ? "  ·  " + line : "");
        }
    }

    private static final Pattern FRAME =
            Pattern.compile("at\\s+([\\w$.]+)\\.([\\w$<>]+)\\(([\\w$]+\\.java):(\\d+)\\)");
    private static final Pattern FRAME_NATIVE =
            Pattern.compile("at\\s+([\\w$.]+)\\.([\\w$<>]+)\\((Native Method|Unknown Source)\\)");

    /** Every frame of the trace that points at a real .java file, in order. */
    public static List<Frame> frames(String trace) {
        List<Frame> out = new ArrayList<>();
        if (trace == null) return out;
        for (String raw : trace.split("\n")) {
            String line = raw.trim();
            Matcher m = FRAME.matcher(line);
            if (m.find()) {
                Frame f = new Frame();
                f.className = m.group(1);
                f.method = m.group(2);
                f.fileName = m.group(3);
                try { f.line = Integer.parseInt(m.group(4)); } catch (NumberFormatException ignored) { }
                f.text = line;
                out.add(f);
            } else if ((m = FRAME_NATIVE.matcher(line)).find()) {
                Frame f = new Frame();
                f.className = m.group(1);
                f.method = m.group(2);
                f.text = line;
                out.add(f);
            }
        }
        return out;
    }

    /** Points each frame at the source file that declares its class. */
    public static List<Frame> resolve(List<Frame> frames, List<File> sourceDirs) {
        for (Frame f : frames) {
            if (f.fileName == null) continue;
            String pkgPath = f.className.substring(0, Math.max(0, f.className.lastIndexOf('.'))).replace('.', File.separatorChar);
            for (File dir : sourceDirs) {
                File cand = new File(dir, pkgPath + File.separator + f.fileName);
                if (cand.isFile()) { f.source = cand; break; }
            }
            if (f.source == null) {
                for (File dir : sourceDirs) {
                    File found = find(dir, f.fileName);
                    if (found != null) { f.source = found; break; }
                }
            }
        }
        return frames;
    }

    private static File find(File dir, String name) {
        File[] kids = dir.listFiles();
        if (kids == null) return null;
        for (File k : kids) {
            if (k.isDirectory()) {
                File r = find(k, name);
                if (r != null) return r;
            } else if (k.getName().equals(name)) {
                return k;
            }
        }
        return null;
    }
}
