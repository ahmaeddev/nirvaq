package com.ahmaeddev.studio.ide;

import com.ahmaeddev.studio.R;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.Xml;
import android.view.View;

import androidx.core.graphics.PathParser;

import org.xmlpull.v1.XmlPullParser;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws the phone mock-ups of the template gallery. The previews live in assets/previews/*.xml
 * as a small SVG subset (svg, defs, clipPath, g, rect, circle, text, path and a custom
 * &lt;icon name x y size fill&gt; element) so they are identical to the HTML design.
 */
public class PreviewView extends View {

    private static final class Node {
        String tag;
        final Map<String, String> a = new HashMap<>();
        final List<Node> kids = new ArrayList<>();
        String text = "";
    }

    private static final Map<String, Node> CACHE = new HashMap<>();
    private static final Map<String, Path> ICON_PATHS = new HashMap<>();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private Node root;
    private final Map<String, Node> clips = new HashMap<>();
    private float vbW = 100, vbH = 180;

    public PreviewView(Context c) {
        this(c, null);
    }

    public PreviewView(Context c, AttributeSet a) {
        super(c, a);
        paint.setSubpixelText(true);
    }

    public void setSource(String asset) {
        root = load(getContext().getAssets(), asset);
        clips.clear();
        if (root != null) {
            collectClips(root);
            String vb = root.a.get("viewBox");
            if (vb != null) {
                String[] p = vb.trim().split("[ ,]+");
                if (p.length == 4) {
                    vbW = Float.parseFloat(p[2]);
                    vbH = Float.parseFloat(p[3]);
                }
            }
        }
        invalidate();
    }

    private static synchronized Node load(AssetManager am, String asset) {
        Node n = CACHE.get(asset);
        if (n != null) return n;
        try (InputStream in = am.open(asset)) {
            XmlPullParser p = Xml.newPullParser();
            p.setInput(in, "UTF-8");
            List<Node> stack = new ArrayList<>();
            Node top = null;
            for (int e = p.getEventType(); e != XmlPullParser.END_DOCUMENT; e = p.next()) {
                if (e == XmlPullParser.START_TAG) {
                    Node x = new Node();
                    x.tag = p.getName();
                    for (int i = 0; i < p.getAttributeCount(); i++) x.a.put(p.getAttributeName(i), p.getAttributeValue(i));
                    if (!stack.isEmpty()) stack.get(stack.size() - 1).kids.add(x); else top = x;
                    stack.add(x);
                } else if (e == XmlPullParser.TEXT) {
                    if (!stack.isEmpty()) stack.get(stack.size() - 1).text += p.getText();
                } else if (e == XmlPullParser.END_TAG) {
                    stack.remove(stack.size() - 1);
                }
            }
            if (top != null) CACHE.put(asset, top);
            return top;
        } catch (Exception ex) {
            return null;
        }
    }

    private void collectClips(Node n) {
        if ("clipPath".equals(n.tag) && n.a.get("id") != null) clips.put(n.a.get("id"), n);
        for (Node k : n.kids) collectClips(k);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (root == null) return;
        float s = Math.min(getWidth() / vbW, getHeight() / vbH);
        c.save();
        c.translate((getWidth() - vbW * s) / 2f, (getHeight() - vbH * s) / 2f);
        c.scale(s, s);
        for (Node k : root.kids) draw(c, k);
        c.restore();
    }

    // ---- SVG subset ----------------------------------------------------------------------

    private void draw(Canvas c, Node n) {
        switch (n.tag) {
            case "g": {
                boolean clipped = applyClip(c, n.a.get("clip-path"));
                for (Node k : n.kids) draw(c, k);
                if (clipped) c.restore();
                break;
            }
            case "rect": {
                float x = f(n, "x", 0), y = f(n, "y", 0), w = f(n, "width", 0), h = f(n, "height", 0);
                float rx = f(n, "rx", 0), ry = n.a.containsKey("ry") ? f(n, "ry", 0) : rx;
                rect.set(x, y, x + w, y + h);
                if (setFill(n)) c.drawRoundRect(rect, rx, ry, paint);
                if (setStroke(n)) c.drawRoundRect(rect, rx, ry, paint);
                break;
            }
            case "circle": {
                float cx = f(n, "cx", 0), cy = f(n, "cy", 0), r = f(n, "r", 0);
                if (setFill(n)) c.drawCircle(cx, cy, r, paint);
                if (setStroke(n)) c.drawCircle(cx, cy, r, paint);
                break;
            }
            case "path": {
                String d = n.a.get("d");
                if (d == null) break;
                Path p = PathParser.createPathFromPathData(d);
                if (p == null) break;
                if (setFill(n)) c.drawPath(p, paint);
                if (setStroke(n)) c.drawPath(p, paint);
                break;
            }
            case "text": {
                if (!setFill(n)) break;
                paint.setTextSize(f(n, "font-size", 4));
                paint.setTypeface(Ui.font(getContext(), (int) f(n, "font-weight", 400)));
                String anchor = n.a.get("text-anchor");
                paint.setTextAlign("middle".equals(anchor) ? Paint.Align.CENTER
                        : "end".equals(anchor) ? Paint.Align.RIGHT : Paint.Align.LEFT);
                c.drawText(n.text.trim(), f(n, "x", 0), f(n, "y", 0), paint);
                paint.setTextAlign(Paint.Align.LEFT);
                break;
            }
            case "icon": {
                String name = n.a.get("name");
                Path p = iconPath(name);
                if (p == null || !setFill(n)) break;
                float size = f(n, "size", 12);
                c.save();
                c.translate(f(n, "x", 0), f(n, "y", 0));
                c.scale(size / 24f, size / 24f);
                c.drawPath(p, paint);
                c.restore();
                break;
            }
            default:
                break; // defs, clipPath, ...
        }
    }

    private boolean applyClip(Canvas c, String ref) {
        if (ref == null || !ref.startsWith("url(#")) return false;
        String id = ref.substring(5, ref.length() - 1);
        Node cp = clips.get(id);
        if (cp == null || cp.kids.isEmpty()) return false;
        Node r = cp.kids.get(0);
        float x = f(r, "x", 0), y = f(r, "y", 0), w = f(r, "width", 0), h = f(r, "height", 0);
        float rx = f(r, "rx", 0);
        Path p = new Path();
        p.addRoundRect(new RectF(x, y, x + w, y + h), rx, rx, Path.Direction.CW);
        c.save();
        c.clipPath(p);
        return true;
    }

    private static Path iconPath(String name) {
        if (name == null) return null;
        Path p = ICON_PATHS.get(name);
        if (p == null) {
            String d = PreviewIcons.PATHS.get(name);
            if (d == null) return null;
            p = PathParser.createPathFromPathData(d);
            ICON_PATHS.put(name, p);
        }
        return p;
    }

    private boolean setFill(Node n) {
        String fill = n.a.containsKey("fill") ? n.a.get("fill") : "#000";
        Integer col = color(fill);
        if (col == null) return false;
        paint.reset();
        paint.setAntiAlias(true);
        paint.setSubpixelText(true);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withOpacity(col, n));
        return true;
    }

    private boolean setStroke(Node n) {
        Integer col = color(n.a.get("stroke"));
        if (col == null) return false;
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(f(n, "stroke-width", 1));
        paint.setColor(withOpacity(col, n));
        return true;
    }

    private static int withOpacity(int col, Node n) {
        String o = n.a.get("opacity");
        if (o == null) return col;
        float op = Float.parseFloat(o);
        int a = Math.round(Color.alpha(col) * op);
        return (col & 0x00FFFFFF) | (a << 24);
    }

    private static float f(Node n, String k, float def) {
        String v = n.a.get(k);
        if (v == null) return def;
        try {
            return Float.parseFloat(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** #rgb, #rrggbb or "none" (-> null). */
    private static Integer color(String s) {
        if (s == null || s.equals("none")) return null;
        try {
            if (s.length() == 4 && s.charAt(0) == '#') {
                char r = s.charAt(1), g = s.charAt(2), b = s.charAt(3);
                s = "#" + r + r + g + g + b + b;
            }
            return Color.parseColor(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
