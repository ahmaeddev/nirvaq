package com.ahmaeddev.studio.ide;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.LruCache;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** Launcher icons chosen by the user: decoded, centre-cropped to 192px and stored in filesDir/icons. */
public final class Icons {
    private Icons() {}

    private static final int SIZE = 192;
    private static final LruCache<String, Bitmap> CACHE = new LruCache<>(24);

    private static File file(Context c, String id) {
        File dir = new File(c.getFilesDir(), "icons");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, id + ".png");
    }

    /** Decodes an image from a content Uri to a square bitmap (null on failure). */
    public static Bitmap decode(Context c, Uri uri) {
        try {
            ContentResolver cr = c.getContentResolver();
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = cr.openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, o);
            }
            int sample = 1;
            while (o.outWidth / (sample * 2) >= SIZE && o.outHeight / (sample * 2) >= SIZE) sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            Bitmap src;
            try (InputStream in = cr.openInputStream(uri)) {
                src = BitmapFactory.decodeStream(in, null, o);
            }
            if (src == null) return null;
            int side = Math.min(src.getWidth(), src.getHeight());
            Bitmap sq = Bitmap.createBitmap(src, (src.getWidth() - side) / 2, (src.getHeight() - side) / 2, side, side);
            return Bitmap.createScaledBitmap(sq, SIZE, SIZE, true);
        } catch (Exception e) {
            return null;
        }
    }

    public static void save(Context c, String id, Bitmap b) {
        try (FileOutputStream out = new FileOutputStream(file(c, id))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
            CACHE.put(id, b);
        } catch (Exception ignored) {
        }
    }

    public static Bitmap get(Context c, Project p) {
        if (!p.hasIcon) return null;
        Bitmap b = CACHE.get(p.id);
        if (b == null) {
            b = BitmapFactory.decodeFile(file(c, p.id).getAbsolutePath());
            if (b != null) CACHE.put(p.id, b);
        }
        return b;
    }

    public static void delete(Context c, String id) {
        CACHE.remove(id);
        File f = file(c, id);
        if (f.exists()) f.delete();
    }

    /** Deletes icon files that no project uses any more. @return how many were removed. */
    public static int cleanup(Context c, java.util.Set<String> keepIds) {
        File dir = new File(c.getFilesDir(), "icons");
        File[] fs = dir.listFiles();
        int n = 0;
        if (fs != null) {
            for (File f : fs) {
                String id = f.getName().replace(".png", "");
                if (!keepIds.contains(id) && f.delete()) {
                    CACHE.remove(id);
                    n++;
                }
            }
        }
        return n;
    }
}
