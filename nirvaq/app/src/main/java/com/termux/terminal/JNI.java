package com.termux.terminal;

/**
 * Native entry points implemented by {@code cpp/termux/termux.c}, the Termux terminal-emulator (GPLv3,
 * see THIRD_PARTY_NOTICES.md). The library is built for all four ABIs by {@code .github/workflows/native-so.yml}
 * and shipped in {@code jniLibs/}; the symbol names below must keep matching the C file, because the JNI
 * names are derived from this class name.
 */
final class JNI {

    static { System.loadLibrary("termux"); }

    /**
     * Starts a process on a new pseudoterminal: its stdin, stdout and stderr all become the pts, so the
     * child sees a real terminal (line editing, signals, window size). Returns the {@code /dev/ptmx}
     * master descriptor, which the caller owns and must close.
     */
    static native int createSubprocess(String cmd, String cwd, String[] args, String[] envVars,
                                       int[] processId, int rows, int columns, int cellWidth, int cellHeight);

    /** Tells the pty how large the screen is (TIOCSWINSZ, which also signals the child). */
    static native void setPtyWindowSize(int fd, int rows, int cols, int cellWidth, int cellHeight);

    /** Turns on the IUTF8 input flag so the terminal can erase multi-byte characters correctly. */
    static native void setPtyUTF8Mode(int fd);

    /** Blocks until the child exits; the result is its exit status, or the signal that killed it. */
    static native int waitFor(int processId);

    /** {@code close(2)} on the master descriptor. */
    static native void close(int fileDescriptor);
}
