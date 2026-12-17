package com.ahmaeddev.studio.core;

/**
 * The C++ half of the app.
 *
 * <p>{@code libahmaedcore.so} is compiled by the NDK for arm64-v8a and armeabi-v7a and shipped in
 * {@code jniLibs}. It does the two jobs that are pure number crunching: SHA-256 of a file, and
 * scanning a document for the next match. Every method has a Java implementation as well, used
 * whenever the library could not be loaded, so a device without a matching ABI still works.</p>
 */
public final class NativeCore {
    private NativeCore() {}

    private static final boolean LOADED;

    static {
        boolean ok;
        try {
            System.loadLibrary("ahmaedcore");
            ok = true;
        } catch (Throwable t) {
            ok = false;
        }
        LOADED = ok;
    }

    public static boolean available() {
        return LOADED;
    }

    /** SHA-256 as 64 lowercase hex characters. */
    public static String sha256(byte[] data) {
        if (data == null) return "";
        if (LOADED) {
            try {
                return sha256Native(data);
            } catch (Throwable ignored) {
            }
        }
        return sha256Java(data);
    }

    public static String sha256(java.io.File f) {
        try {
            return sha256(FileUtil.readBytes(f));
        } catch (Exception e) {
            return "";
        }
    }

    /** Index of {@code needle} in {@code hay} at or after {@code from}, or -1. */
    public static int indexOf(String hay, String needle, int from) {
        if (hay == null || needle == null || needle.isEmpty()) return -1;
        if (from < 0) from = 0;
        if (LOADED) {
            try {
                return indexOfNative(hay, needle, from);
            } catch (Throwable ignored) {
            }
        }
        return hay.indexOf(needle, from);
    }

    private static String sha256Java(byte[] data) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(data);
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static native String sha256Native(byte[] data);
    private static native int indexOfNative(String hay, String needle, int from);
}
