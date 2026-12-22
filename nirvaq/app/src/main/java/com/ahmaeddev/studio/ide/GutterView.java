package com.ahmaeddev.studio.ide;

import android.content.Context;
import android.graphics.Canvas;
import android.text.Layout;
import android.graphics.Paint;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;

/** Line numbers drawn from the editor's own layout so they always line up with the text. */
public class GutterView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect clip = new Rect();
    private CodeEditText code;
    private int normal, current;
    private boolean show = true;
    private java.util.Set<Integer> errLines = new java.util.HashSet<>(), warnLines = new java.util.HashSet<>();

    public GutterView(Context c) {
        this(c, null);
    }

    public GutterView(Context c, AttributeSet a) {
        super(c, a);
        paint.setTextAlign(Paint.Align.RIGHT);
    }

    public void bind(CodeEditText code, int normal, int current, boolean show) {
        this.code = code;
        this.normal = normal;
        this.current = current;
        this.show = show;
        paint.setTypeface(Ui.mono(getContext(), 400));
        invalidate();
    }

    public void setMarks(java.util.Set<Integer> errors, java.util.Set<Integer> warnings) {
        errLines = errors;
        warnLines = warnings;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (code == null || !show) return;
        Layout l = code.getLayout();
        if (l == null) return;
        paint.setTextSize(code.getTextSize() * 0.92f);
        c.getClipBounds(clip);
        int pad = code.getTotalPaddingTop();
        int first = l.getLineForVertical(Math.max(0, clip.top - pad));
        int last = l.getLineForVertical(Math.max(0, clip.bottom - pad));
        int cur = code.currentLine();
        float x = getWidth() - Ui.dp(getContext(), 10);
        for (int i = first; i <= last && i < l.getLineCount(); i++) {
            paint.setColor(i == cur ? current : normal);
            c.drawText(String.valueOf(i + 1), x, l.getLineBaseline(i) + pad, paint);
            boolean err = errLines.contains(i);
            if (err || warnLines.contains(i)) {
                int old = paint.getColor();
                paint.setColor(err ? 0xFFFF5C6C : 0xFFF2B26B);
                float cy = (l.getLineTop(i) + l.getLineBottom(i)) / 2f + pad;
                c.drawCircle(Ui.dp(getContext(), 8), cy, Ui.dp(getContext(), 3), paint);
                paint.setColor(old);
            }
        }
    }
}
