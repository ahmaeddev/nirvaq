package com.ahmaeddev.studio.newui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;


/**
 * The drawn phone preview of a template card (mockup {@code .pv svg}).
 *
 * <p>The mockup generates these as procedural SVG inside a {@code 0 0 100 160} viewBox from two
 * helpers - {@code phone(body)} for the device frame and {@code r(x,y,w,h,fill,rx)} for every
 * block. This view is a direct transcription: the same coordinates, the same colours, the same
 * corner radii, scaled by {@code min(w/100, h/160)} and centred. Nothing is parsed at runtime.</p>
 *
 * <p>Palette from the mockup: {@code B #3574f0}, {@code L #dbe6fd}, {@code G #e3e5ea},
 * phone body {@code #f7f8fa} fill / {@code #c9ccd3} stroke, secondary dots {@code #9ab8f7},
 * list cards {@code #eef0f4}.</p>
 */
public class TemplatePreviewView extends View {

    /** Template preview indices - the order of the mockup's {@code T} array. */
    public static final int EMPTY = 0;
    public static final int BASIC = 1;
    public static final int BOTTOM_NAV = 2;
    public static final int DRAWER = 3;
    public static final int TABS = 4;
    public static final int COMPOSE = 5;
    public static final int LIST = 6;
    public static final int NO_ACTIVITY = 7;

    private static final int BLUE = 0xFF3574F0;        // B
    private static final int LIGHT = 0xFFDBE6FD;       // L
    private static final int GREY = 0xFFE3E5EA;        // G
    private static final int PHONE_FILL = 0xFFF7F8FA;
    private static final int PHONE_STROKE = 0xFFC9CCD3;
    private static final int SECONDARY = 0xFF9AB8F7;
    private static final int CARD = 0xFFEEF0F4;
    private static final int WHITE = 0xFFFFFFFF;

    private static final float[] LIST_ROWS = {22f, 53f, 84f, 115f};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path path = new Path();

    private int preview = EMPTY;

    public TemplatePreviewView(Context context) {
        super(context);
    }

    public TemplatePreviewView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public TemplatePreviewView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    /** Which of the eight drawings to show - one of the constants above. */
    public void setPreview(int preview) {
        if (this.preview == preview) return;
        this.preview = preview;
        invalidate();
    }

    public int getPreview() {
        return preview;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float scale = Math.min(getWidth() / 100f, getHeight() / 160f);
        if (scale <= 0f) return;
        int save = canvas.save();
        canvas.translate((getWidth() - 100f * scale) / 2f, (getHeight() - 160f * scale) / 2f);
        canvas.scale(scale, scale);
        drawPhone(canvas);
        drawBody(canvas);
        canvas.restoreToCount(save);
    }

    /** {@code phone(body)} - the device frame, drawn under every body. */
    private void drawPhone(Canvas c) {
        rect(c, 1, 1, 98, 158, 15, PHONE_FILL);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setColor(PHONE_STROKE);
        box.set(1, 1, 99, 159);
        c.drawRoundRect(box, 15f, 15f, paint);
        rect(c, 38, 7, 24, 5, 2.5f, PHONE_STROKE);      // notch
        rect(c, 36, 150, 28, 3, 1.5f, PHONE_STROKE);    // home bar
    }

    private void drawBody(Canvas c) {
        switch (preview) {
            case BASIC:
                head(c);
                lines(c);
                rect(c, 68, 118, 22, 22, 8, BLUE);
                rect(c, 74, 128, 10, 2, 1, WHITE);
                rect(c, 78, 124, 2, 10, 1, WHITE);
                break;
            case BOTTOM_NAV:
                head(c);
                lines(c);
                rect(c, 8, 122, 84, 23, 8, LIGHT);
                circle(c, 26, 133, 6, BLUE);
                circle(c, 50, 133, 6, SECONDARY);
                circle(c, 74, 133, 6, SECONDARY);
                break;
            case DRAWER:
                head(c);
                lines(c);
                rect(c, 8, 19, 58, 126, 8, LIGHT);
                circle(c, 25, 42, 10, BLUE);
                rect(c, 17, 66, 38, 6, 3, SECONDARY);
                rect(c, 17, 82, 30, 6, 3, SECONDARY);
                rect(c, 17, 98, 35, 6, 3, SECONDARY);
                break;
            case TABS:
                head(c);
                rect(c, 8, 41, 84, 17, 6, LIGHT);
                rect(c, 14, 48, 20, 3, 1, BLUE);
                rect(c, 40, 48, 20, 3, 1, SECONDARY);
                rect(c, 66, 48, 20, 3, 1, SECONDARY);
                rect(c, 16, 70, 68, 58, 10, GREY);
                break;
            case COMPOSE:
                rect(c, 12, 24, 76, 54, 14, LIGHT);
                circle(c, 50, 51, 16, BLUE);
                rect(c, 16, 92, 68, 7, 3, GREY);
                rect(c, 16, 107, 48, 7, 3, GREY);
                rect(c, 16, 123, 68, 17, 8.5f, BLUE);
                break;
            case LIST:
                for (float y : LIST_ROWS) {
                    rect(c, 10, y, 80, 26, 9, CARD);
                    circle(c, 25, y + 13, 8, BLUE);
                    rect(c, 39, y + 7, 40, 5, 2, PHONE_STROKE);
                    rect(c, 39, y + 16, 28, 4, 2, GREY);
                }
                break;
            case NO_ACTIVITY:
                // <path d="M39 60 22 79l17 19M61 60l17 19-17 19" stroke-width 6, round caps>
                path.reset();
                path.moveTo(39, 60);
                path.lineTo(22, 79);
                path.lineTo(39, 98);
                path.moveTo(61, 60);
                path.lineTo(78, 79);
                path.lineTo(61, 98);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(6f);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setColor(BLUE);
                c.drawPath(path, paint);
                paint.setStrokeCap(Paint.Cap.BUTT);
                paint.setStrokeJoin(Paint.Join.MITER);
                break;
            case EMPTY:
            default:
                head(c);
                rect(c, 28, 88, 44, 7, 3, GREY);
                break;
        }
    }

    /** {@code var head = r(8,19,84,18,B,6) + r(16,26,34,4,'#fff',2)} */
    private void head(Canvas c) {
        rect(c, 8, 19, 84, 18, 6, BLUE);
        rect(c, 16, 26, 34, 4, 2, WHITE);
    }

    /** {@code var lines = r(16,52,68,6,G) + r(16,65,52,6,G) + r(16,78,60,6,G)} */
    private void lines(Canvas c) {
        rect(c, 16, 52, 68, 6, 3, GREY);
        rect(c, 16, 65, 52, 6, 3, GREY);
        rect(c, 16, 78, 60, 6, 3, GREY);
    }

    /** {@code function r(x,y,w,h,f,rx)} */
    private void rect(Canvas c, float x, float y, float w, float h, float rx, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        box.set(x, y, x + w, y + h);
        c.drawRoundRect(box, rx, rx, paint);
    }

    private void circle(Canvas c, float cx, float cy, float r, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawCircle(cx, cy, r, paint);
    }
}
