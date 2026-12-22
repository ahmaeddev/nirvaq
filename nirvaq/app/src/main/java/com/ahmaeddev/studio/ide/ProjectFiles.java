package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Real project files, stored under filesDir/projects/&lt;id&gt;/ and edited by the code editor. */
public final class ProjectFiles {
    private ProjectFiles() {}

    public static File root(Context c, Project p) {
        // the project lives where the engine builds it, not in a private copy under files/
        return Engine.root(c, p);
    }

    /** Rejects absolute paths and "..". */
    public static boolean validPath(String rel) {
        if (rel == null || rel.isEmpty() || rel.startsWith("/") || rel.endsWith("/")) return false;
        for (String s : rel.split("/")) if (s.isEmpty() || s.equals("..") || s.equals(".")) return false;
        return true;
    }

    private static File file(Context c, Project p, String rel) {
        return new File(root(c, p), rel);
    }

    public static List<String> list(Context c, Project p) {
        List<String> out = new ArrayList<>();
        walk(root(c, p), "", out);
        Collections.sort(out);
        return out;
    }

    private static void walk(File dir, String prefix, List<String> out) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            String rel = prefix + f.getName();
            if (f.isDirectory()) walk(f, rel + "/", out); else out.add(rel);
        }
    }

    public static String read(Context c, Project p, String rel) {
        try (FileInputStream in = new FileInputStream(file(c, p, rel))) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    public static boolean write(Context c, Project p, String rel, String text) {
        if (!validPath(rel)) return false;
        File f = file(c, p, rel);
        File parent = f.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) return false;
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** All folders, including empty ones (relative paths). */
    public static List<String> listDirs(Context c, Project p) {
        List<String> out = new ArrayList<>();
        walkDirs(root(c, p), "", out);
        Collections.sort(out);
        return out;
    }

    private static void walkDirs(File dir, String prefix, List<String> out) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) {
                out.add(prefix + f.getName());
                walkDirs(f, prefix + f.getName() + "/", out);
            }
        }
    }

    public static boolean isDir(Context c, Project p, String rel) {
        return validPath(rel) && file(c, p, rel).isDirectory();
    }

    public static boolean mkdir(Context c, Project p, String rel) {
        return validPath(rel) && !file(c, p, rel).exists() && file(c, p, rel).mkdirs();
    }

    public static boolean deleteDir(Context c, Project p, String rel) {
        if (!validPath(rel)) return false;
        File f = file(c, p, rel);
        if (!f.isDirectory()) return false;
        deleteRec(f);
        return !f.exists();
    }

    /** Copies a file or a whole folder. The target must not exist and must not be inside the source. */
    public static boolean copy(Context c, Project p, String from, String to) {
        if (!validPath(from) || !validPath(to) || to.equals(from) || to.startsWith(from + "/")) return false;
        File src = file(c, p, from), dst = file(c, p, to);
        if (!src.exists() || dst.exists()) return false;
        return copyRec(src, dst);
    }

    private static boolean copyRec(File src, File dst) {
        if (src.isDirectory()) {
            if (!dst.mkdirs()) return false;
            File[] fs = src.listFiles();
            if (fs != null) for (File f : fs) if (!copyRec(f, new File(dst, f.getName()))) return false;
            return true;
        }
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) return false;
        try (FileInputStream in = new FileInputStream(src); FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean exists(Context c, Project p, String rel) {
        return validPath(rel) && file(c, p, rel).exists();
    }

    public static boolean delete(Context c, Project p, String rel) {
        if (!validPath(rel)) return false;
        File f = file(c, p, rel);
        boolean ok = f.delete();
        File parent = f.getParentFile();
        File top = root(c, p);
        while (ok && parent != null && !parent.equals(top)) { // drop folders that became empty
            String[] left = parent.list();
            if (left != null && left.length == 0 && parent.delete()) parent = parent.getParentFile(); else break;
        }
        return ok;
    }

    public static boolean rename(Context c, Project p, String from, String to) {
        if (!validPath(from) || !validPath(to)) return false;
        if (to.equals(from) || to.startsWith(from + "/")) return false;
        File dst = file(c, p, to);
        File parent = dst.getParentFile();
        if (dst.exists() || (parent != null && !parent.exists() && !parent.mkdirs())) return false;
        return file(c, p, from).renameTo(dst);
    }

    public static void deleteAll(Context c, Project p) {
        deleteRec(root(c, p));
    }

    private static void deleteRec(File f) {
        File[] fs = f.listFiles();
        if (fs != null) for (File x : fs) deleteRec(x);
        f.delete();
    }

    // ---- file kinds ----------------------------------------------------------------------

    public static String ext(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase();
    }

    public static String baseName(String rel) {
        return rel.substring(rel.lastIndexOf('/') + 1);
    }

    public static String languageLabel(String name) {
        switch (ext(name)) {
            case "kt": return "Kotlin";
            case "kts": return "Kotlin script";
            case "java": return "Java";
            case "xml": return "XML";
            case "gradle": return "Gradle";
            case "properties": return "Properties";
            case "md": return "Markdown";
            default: return "Plain text";
        }
    }

    public static int iconFor(String name) {
        // one drawn badge per language, the same one the tree, the tabs and the menus use
        int id = com.ahmaeddev.studio.core.FileIcons.of(name);
        return id == 0 ? R.drawable.ic_file : id;
    }

    public static int colorFor(String name) {
        switch (ext(name)) {
            case "kt": case "kts": return 0xFFA283E6;
            case "java": return 0xFFF0A05A;
            case "xml": return 0xFF4CC38A;
            case "gradle": return 0xFF4AA3EA;
            case "c": case "h": return 0xFF7E9BC4;
            case "cpp": case "cc": case "cxx": case "hpp": case "hh": return 0xFF6E9FD8;
            case "py": case "pyw": return 0xFF5BA0D0;
            case "js": case "jsx": case "mjs": return 0xFFE8C86A;
            case "ts": case "tsx": return 0xFF6BA7E8;
            case "json": return 0xFFCBC06A;
            case "yaml": case "yml": return 0xFFB9A2E0;
            case "md": case "markdown": return 0xFF8FB3D9;
            case "sh": case "bash": return 0xFF7FC8A8;
            case "rs": return 0xFFD8A683;
            case "go": return 0xFF6FC6E8;
            default: return 0xFF8A8F9C;
        }
    }

    // ---- text or binary ------------------------------------------------------------------

    /** True when the file is not meant to be opened as text: an image, an archive, a compiled
     *  class, a dex, a shared object, an APK. Detected by extension first, then by content. */
    public static boolean isBinary(Context c, Project p, String rel) {
        File f = file(c, p, rel);
        if (!f.isFile()) return false;
        return com.ahmaeddev.studio.core.FileUtil.isBinaryExt(f)
                || com.ahmaeddev.studio.core.FileUtil.looksBinary(f);
    }

    /** UTF-8 text, or an empty string when the file is binary. */
    public static String text(Context c, Project p, String rel) {
        return isBinary(c, p, rel) ? "" : read(c, p, rel);
    }

    public static long sizeOf(Context c, Project p, String rel) {
        return file(c, p, rel).length();
    }

    /** A hex dump of the first bytes, so a binary file still says what it is. */
    public static String hexPreview(Context c, Project p, String rel, int maxBytes) {
        File f = file(c, p, rel);
        if (!f.isFile()) return "";
        byte[] data = new byte[(int) Math.min(Math.max(0, maxBytes), f.length())];
        try (FileInputStream in = new FileInputStream(f)) {
            int read = 0;
            while (read < data.length) {
                int n = in.read(data, read, data.length - read);
                if (n <= 0) break;
                read += n;
            }
            if (read < data.length) {
                byte[] cut = new byte[read];
                System.arraycopy(data, 0, cut, 0, read);
                data = cut;
            }
        } catch (Exception e) {
            return "";
        }
        return dump(data, f.length());
    }

    private static String dump(byte[] data, long total) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < data.length; i += 16) {
            sb.append(pad(Long.toHexString(i), 8)).append("  ");
            StringBuilder ascii = new StringBuilder();
            for (int j = 0; j < 16; j++) {
                if (i + j < data.length) {
                    int b = data[i + j] & 0xFF;
                    sb.append(pad(Integer.toHexString(b), 2)).append(' ');
                    ascii.append(b >= 32 && b < 127 ? (char) b : '.');
                } else {
                    sb.append("   ");
                }
                if (j == 7) sb.append(' ');
            }
            sb.append(" |").append(ascii).append("|\n");
        }
        sb.append("\n").append(data.length).append(" of ").append(total).append(" bytes shown");
        sb.append("\nThis file has no text to edit.\n");
        return sb.toString();
    }

    private static String pad(String s, int width) {
        StringBuilder sb = new StringBuilder();
        for (int i = s.length(); i < width; i++) sb.append('0');
        return sb.append(s).toString();
    }

    // ---- seeding -------------------------------------------------------------------------

    /** Writes the starter files the first time a project is opened. */
    public static void ensureSeed(Context c, Project p) {
        // a project on disk is a real Studio project; when the folder is empty it is scaffolded
        Engine.ensureScaffold(c, p);
    }
}
