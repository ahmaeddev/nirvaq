package com.ahmaeddev.studio.ide;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

/**
 * The renderer for a pty's byte stream. A pty produces control characters the shell really sends
 * (carriage returns for prompt redraws, backspaces, SGR colours, erase-in-line) and a {@code TextView}
 * cannot show them raw, so this keeps one growing screen buffer, a cursor column and the current
 * colour, and applies what the escape sequences ask for.
 *
 * <p>It is deliberately a line-oriented screen, not a full VT emulator: it handles the sequences an
 * interactive shell, {@code busybox} and {@code ls --color} use, and ignores absolute cursor moves,
 * which only a full-screen program would need.</p>
 */
final class AnsiScreen {

    /** The 16 ANSI colours, as they read on the terminal's dark background. */
    private static final int[] PALETTE = {
            0xFF5C5F66, 0xFFE5686C, 0xFF4CC38A, 0xFFDDBB55,
            0xFF5C8BF3, 0xFFB07CE8, 0xFF4BB8C4, 0xFFD7D9E0,
            0xFF8A8E96, 0xFFF08A8D, 0xFF7FD8AC, 0xFFF2D379,
            0xFF8FB2F7, 0xFFCDA6F2, 0xFF85D8E2, 0xFFFFFFFF};

    private static final int MAX_CHARS = 60000, TRIM_TO = 40000;

    private final SpannableStringBuilder out = new SpannableStringBuilder();
    private int lineStart, col, color = -1;
    private boolean bold;
    private int runStart = -1, runEnd = -1, runColor = -2;

    /** The whole screen, ready to hand to a {@code TextView}. */
    CharSequence text() { return out; }

    int length() { return out.length(); }

    void clear() {
        out.clear();
        lineStart = 0;
        col = 0;
        resetRun();
    }

    /** One chunk of terminal output, exactly as it came off the master descriptor. */
    void feed(String chunk) {
        int i = 0;
        while (i < chunk.length()) {
            char c = chunk.charAt(i++);
            if (c == 0x1b) {
                if (i >= chunk.length()) break;
                char d = chunk.charAt(i++);
                if (d == '[') {
                    StringBuilder p = new StringBuilder();
                    while (i < chunk.length()) {
                        char e = chunk.charAt(i++);
                        if (e >= 0x40 && e <= 0x7e) {
                            csi(e, p.toString());
                            break;
                        }
                        p.append(e);
                    }
                } else if (d == ']') {
                    while (i < chunk.length()) {
                        char e = chunk.charAt(i++);
                        if (e == 0x07) break;
                        if (e == 0x1b && i < chunk.length() && chunk.charAt(i) == '\\') { i++; break; }
                    }
                } else if (d == '(' || d == ')') {
                    i++;
                }
                continue;
            }
            if (c == '\n') {
                out.append('\n');
                lineStart = out.length();
                col = 0;
                resetRun();
            } else if (c == '\r') {
                eraseLine(2);
                col = 0;
                resetRun();
            } else if (c == 0x08) {
                if (col > 0) {
                    out.delete(lineStart + col - 1, lineStart + col);
                    col--;
                }
                resetRun();
            } else if (c == 0x07) {
                // the bell: nothing to show
            } else if (c < 0x20) {
                // other control characters carry no printable meaning here
            } else {
                put(c);
            }
        }
        trim();
    }

    /** A whole line of the app's own text (no escape sequences), in one colour. */
    void note(String text, int argb) {
        if (text == null) return;
        int start = out.length();
        out.append(text);
        if (argb != 0) out.setSpan(new ForegroundColorSpan(argb), start, out.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.append('\n');
        lineStart = out.length();
        col = 0;
        resetRun();
        trim();
    }

    // ---- escape sequences ---------------------------------------------------------------------

    private void csi(char finalByte, String param) {
        int[] n = numbers(param);
        switch (finalByte) {
            case 'K':
                if (n.length > 0 && n[0] == 1) {
                    if (col > 0) out.delete(lineStart, lineStart + col);
                    col = 0;
                } else if (n.length > 0 && n[0] == 2) {
                    eraseLine(2);
                    col = 0;
                } else {
                    eraseLine(0);
                }
                resetRun();
                break;
            case 'J':
                if (n.length > 0 && (n[0] == 2 || n[0] == 3)) clear();
                else eraseLine(0);
                resetRun();
                break;
            case 'm':
                sgr(n);
                break;
            case 'C':
                col = Math.min(col + (n.length > 0 ? Math.max(1, n[0]) : 1), lineLength());
                break;
            case 'G':
                col = Math.min(n.length > 0 ? Math.max(1, n[0]) - 1 : 0, lineLength());
                break;
            default:
                // cursor addressing ('A','B','H','f', ...) only matters to full-screen programs
                break;
        }
    }

    /** SGR: reset, bold and the foreground colours, including the 256-colour and true-colour forms. */
    private void sgr(int[] n) {
        if (n.length == 0) {
            color = -1;
            bold = false;
            return;
        }
        int i = 0;
        while (i < n.length) {
            int v = n[i++];
            if (v == 0) {
                color = -1;
                bold = false;
            } else if (v == 1) {
                bold = true;
            } else if (v == 22) {
                bold = false;
            } else if (v >= 30 && v <= 37) {
                color = v - 30;
            } else if (v == 39) {
                color = -1;
            } else if (v >= 90 && v <= 97) {
                color = v - 90 + 8;
            } else if (v == 38 && i < n.length) {
                int mode = n[i++];
                if (mode == 5 && i < n.length) {
                    int idx = n[i++];
                    if (idx >= 0 && idx < 16) color = idx;
                    else color = -1;
                } else if (mode == 2 && i + 2 < n.length) {
                    int r = n[i++], g = n[i++], b = n[i++];
                    color = 0xFF000000 | (r << 16) | (g << 8) | b;
                }
            }
            runStart = -1;
        }
    }

    // ---- the screen itself --------------------------------------------------------------------

    private void put(char c) {
        int pos = lineStart + col;
        if (col < lineLength()) out.replace(pos, pos + 1, String.valueOf(c));
        else out.insert(pos, String.valueOf(c));
        col++;
        int paint = color >= 0 ? color : (bold ? 8 : -1);
        if (paint < 0) {
            resetRun();
            return;
        }
        int argb = paint < 16 ? PALETTE[paint] : paint;
        if (runStart >= 0 && runEnd == pos && runColor == argb) {
            ForegroundColorSpan[] old = out.getSpans(runStart, runEnd, ForegroundColorSpan.class);
            for (ForegroundColorSpan s : old) out.removeSpan(s);
            out.setSpan(new ForegroundColorSpan(argb), runStart, pos + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            runEnd = pos + 1;
        } else {
            out.setSpan(new ForegroundColorSpan(argb), pos, pos + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            runStart = pos;
            runEnd = pos + 1;
            runColor = argb;
        }
    }

    private int lineLength() { return out.length() - lineStart; }

    /** 0 = cursor to end, 2 = the whole line; both keep the line's start. */
    private void eraseLine(int mode) {
        if (mode == 2) {
            out.delete(lineStart, out.length());
        } else {
            out.delete(lineStart + Math.min(col, lineLength()), out.length());
        }
    }

    private void resetRun() {
        runStart = -1;
        runEnd = -1;
        runColor = -2;
    }

    /** Keeps a long session from filling memory: the oldest lines go, the cursor follows. */
    private void trim() {
        if (out.length() <= MAX_CHARS) return;
        int cut = out.length() - TRIM_TO;
        out.delete(0, cut);
        lineStart = Math.max(0, lineStart - cut);
        col = Math.min(col, lineLength());
        resetRun();
    }

    private static int[] numbers(String param) {
        if (param == null || param.isEmpty()) return new int[0];
        String[] parts = param.split(";");
        int[] n = new int[Math.min(parts.length, 8)];
        int k = 0;
        for (String p : parts) {
            if (k >= n.length) break;
            try {
                n[k] = (int) Math.min(Integer.MAX_VALUE, Long.parseLong(p.trim()));
            } catch (NumberFormatException e) {
                n[k] = 0;
            }
            k++;
        }
        return k == n.length ? n : java.util.Arrays.copyOf(n, k);
    }
}
