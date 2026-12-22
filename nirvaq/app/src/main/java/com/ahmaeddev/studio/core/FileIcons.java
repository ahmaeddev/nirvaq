package com.ahmaeddev.studio.core;

import com.ahmaeddev.studio.R;

import java.io.File;

/**
 * The icon a file gets in the tree, the tab and the menus: one drawn badge per language, so a
 * Kotlin file never looks like a Python file.
 */
public final class FileIcons {
    private FileIcons() {}

    public static int of(String fileName) {
        String n = fileName == null ? "" : fileName.toLowerCase();
        int dot = n.lastIndexOf('.');
        String ext = dot >= 0 ? n.substring(dot + 1) : n;

        switch (ext) {
            case "java": return R.drawable.ic_ft_java;
            case "kt": case "kts": return R.drawable.ic_ft_kotlin;
            case "py": case "pyw": return R.drawable.ic_ft_python;
            case "js": case "jsx": case "mjs": case "cjs": return R.drawable.ic_ft_js;
            case "ts": case "tsx": return R.drawable.ic_ft_ts;
            case "c": case "h": return R.drawable.ic_ft_c;
            case "cpp": case "cc": case "cxx": case "hpp": case "hh": return R.drawable.ic_ft_cpp;
            case "cs": return R.drawable.ic_ft_csharp;
            case "go": return R.drawable.ic_ft_go;
            case "rs": return R.drawable.ic_ft_rust;
            case "rb": return R.drawable.ic_ft_ruby;
            case "php": return R.drawable.ic_ft_php;
            case "swift": return R.drawable.ic_ft_swift;
            case "dart": return R.drawable.ic_ft_dart;
            case "lua": return R.drawable.ic_ft_lua;
            case "sh": case "bash": case "zsh": return R.drawable.ic_ft_shell;
            case "sql": return R.drawable.ic_ft_sql;
            case "css": case "scss": case "less": return R.drawable.ic_ft_css;
            case "html": case "htm": return R.drawable.ic_ft_html;
            case "xml": case "svg": return R.drawable.ic_ft_xml;
            case "json": return R.drawable.ic_ft_json;
            case "yaml": case "yml": return R.drawable.ic_ft_yaml;
            case "md": case "markdown": return R.drawable.ic_ft_markdown;
            case "properties": case "pro": case "cfg": case "ini": case "toml": case "env": return R.drawable.ic_ft_props;
            case "smali": return R.drawable.ic_ft_smali;
            case "gradle": return R.drawable.ic_ft_gradle;
            case "apk": case "aab": case "ap_": return R.drawable.ic_ft_apk;
            case "ap": return R.drawable.ic_ft_ap;
            case "class": return R.drawable.ic_ft_class;
            case "dex": return R.drawable.ic_ft_dex;
            case "so": case "dylib": case "dll": return R.drawable.ic_ft_so;
            case "aidl": return R.drawable.ic_ft_aidl;
            case "bin": case "dat": case "pdb": case "obj": case "ko": case "a": return R.drawable.ic_ft_binary;
            case "zip": case "jar": case "aar": case "tar": case "gz": case "xz": case "7z": return R.drawable.ic_ft_zip;
            case "png": case "jpg": case "jpeg": case "webp": case "gif": case "bmp": case "ico": return R.drawable.ic_ft_image;
            case "ttf": case "otf": case "woff": case "woff2": return R.drawable.ic_ft_font;
            default: break;
        }
        if (n.endsWith(".gitignore") || n.endsWith(".gitattributes")) return R.drawable.ic_ft_props;
        if (n.startsWith("readme") || n.startsWith("license")) return R.drawable.ic_ft_markdown;
        return R.drawable.ic_ft_text;
    }

    public static int of(File f) {
        return f != null && f.isDirectory() ? R.drawable.ic_folder : of(f == null ? "" : f.getName());
    }
}
