package com.ahmaeddev.studio.ai;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ahmaeddev.studio.R;
import com.ahmaeddev.studio.core.FileUtil;
import com.ahmaeddev.studio.core.UI;
import com.ahmaeddev.studio.core.Res;

import java.io.File;

/** Full view of an attached picture or file. */
public final class AttachViewer {
    private AttachViewer() {}

    public static void show(Activity a, File f) {
        if (f == null || !f.isFile()) { UI.toast(a, Res.s(R.string.this_attachment_is_no_longer_available)); return; }
        AlertDialog.Builder b = UI.dialog(a).setTitle(Res.s(R.string.arg_1_arg_2_4, f.getName(), FileUtil.human(f.length()))).setPositiveButton(Res.s(R.string.close), null);
        String e = FileDigest.ext(f.getName());
        if (FileDigest.isImageExt(e)) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int s = 1;
            while (o.outWidth / s > 2000 || o.outHeight / s > 2000) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            Bitmap bm = BitmapFactory.decodeFile(f.getPath(), o2);
            if (bm != null) {
                ImageView iv = new ImageView(a);
                iv.setImageBitmap(bm);
                iv.setAdjustViewBounds(true);
                iv.setPaddingRelative(UI.dp(a, 12), UI.dp(a, 8), UI.dp(a, 12), UI.dp(a, 4));
                b.setView(iv);
                b.show();
                return;
            }
        }
        FileDigest.Result r = FileDigest.read(f, 20000);
        TextView t = new TextView(a);
        t.setText(r.text.isEmpty() ? r.note : r.text);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextSize(11.5f);
        t.setTextColor(UI.color(a, R.attr.bText));
        t.setTextIsSelectable(true);
        t.setHorizontallyScrolling(true);
        t.setPaddingRelative(UI.dp(a, 16), UI.dp(a, 8), UI.dp(a, 16), UI.dp(a, 8));
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.addView(t);
        ScrollView sv = new ScrollView(a);
        sv.addView(hs, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        b.setView(sv).show();
    }
}
