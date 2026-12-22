package com.ahmaeddev.studio.ide;

import android.content.Context;
import android.graphics.Canvas;
import android.text.Layout;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;

import androidx.appcompat.widget.AppCompatEditText;

/** EditText that highlights the current line and the bracket pair next to the cursor. */
public class CodeEditText extends AppCompatEditText {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private int lineColor = 0, bracketColor = 0;
    private boolean highlightLine = true, matchBrackets = true;
    private int m1 = -1, m2 = -1;
    private GutterView gutter;
    private Runnable selectionListener;

    public CodeEditText(Context c) {
        this(c, null);
    }

    public CodeEditText(Context c, AttributeSet a) {
        super(c, a);
    }

    public void setup(int lineColor, int bracketColor, boolean highlightLine, boolean matchBrackets, GutterView gutter) {
        this.lineColor = lineColor;
        this.bracketColor = bracketColor;
        this.highlightLine = highlightLine;
        this.matchBrackets = matchBrackets;
        this.gutter = gutter;
        invalidate();
    }

    public void setSelectionListener(Runnable r) {
        selectionListener = r;
    }

    public int currentLine() {
        Layout l = getLayout();
        int sel = getSelectionStart();
        return l == null || sel < 0 ? 0 : l.getLineForOffset(sel);
    }

    @Override
    protected void onSelectionChanged(int selStart, int selEnd) {
        super.onSelectionChanged(selStart, selEnd);
        findMatch(selStart, selEnd);
        if (gutter != null) gutter.invalidate();
        if (selectionListener != null) selectionListener.run();
    }

    @Override
    protected void onTextChanged(CharSequence text, int start, int lengthBefore, int lengthAfter) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter);
        if (gutter != null) gutter.invalidate();
    }

    private void findMatch(int a, int b) {
        m1 = m2 = -1;
        if (!matchBrackets || a != b || a < 0) return;
        CharSequence t = getText();
        if (t == null) return;
        int[] cand = {a - 1, a};
        for (int pos : cand) {
            if (pos < 0 || pos >= t.length()) continue;
            char c = t.charAt(pos);
            int open = "([{".indexOf(c), close = ")]}".indexOf(c);
            if (open >= 0) {
                char cl = ")]}".charAt(open);
                int depth = 0;
                for (int i = pos, n = Math.min(t.length(), pos + 50000); i < n; i++) {
                    char x = t.charAt(i);
                    if (x == c) depth++;
                    else if (x == cl && --depth == 0) {
                        m1 = pos;
                        m2 = i;
                        return;
                    }
                }
            } else if (close >= 0) {
                char op = "([{".charAt(close);
                int depth = 0;
                for (int i = pos, n = Math.max(-1, pos - 50000); i > n; i--) {
                    char x = t.charAt(i);
                    if (x == c) depth++;
                    else if (x == op && --depth == 0) {
                        m1 = i;
                        m2 = pos;
                        return;
                    }
                }
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Layout l = getLayout();
        if (l != null) {
            int top = getTotalPaddingTop();
            int sel = getSelectionStart();
            if (highlightLine && sel >= 0 && sel == getSelectionEnd()) {
                int line = l.getLineForOffset(sel);
                paint.setColor(lineColor);
                canvas.drawRect(0, l.getLineTop(line) + top, getWidth(), l.getLineBottom(line) + top, paint);
            }
            if (m1 >= 0) {
                paint.setColor(bracketColor);
                for (int pos : new int[]{m1, m2}) {
                    int line = l.getLineForOffset(pos);
                    float x1 = l.getPrimaryHorizontal(pos) + getTotalPaddingLeft();
                    float x2 = l.getPrimaryHorizontal(pos + 1) + getTotalPaddingLeft();
                    rect.set(x1, l.getLineTop(line) + top, x2, l.getLineBottom(line) + top);
                    canvas.drawRoundRect(rect, 4, 4, paint);
                }
            }
        }
        super.onDraw(canvas);
    }
}
