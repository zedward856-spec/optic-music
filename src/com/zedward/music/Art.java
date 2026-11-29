package com.zedward.music;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.Size;

/** Cover art: the song's own art, or an Optic-styled generated cover (black, grid, title in the house font). */
public final class Art {
    public static final int SIZE = 720;
    private static long cacheId = -1;
    private static Bitmap cache;
    private static boolean cacheOwn;

    /** Blocking; call off the main thread. */
    public static synchronized Bitmap get(Context c, Song s) {
        if (s.id == cacheId && cache != null) return cache;
        Bitmap b = null;
        try {
            b = c.getContentResolver().loadThumbnail(s.uri(), new Size(SIZE, SIZE), null);
        } catch (Exception ignored) {
        }
        if (b == null) b = found(c, s);           // a cover found online for a song without its own (covers/<file>.jpg)
        cacheOwn = b != null;
        if (b == null) b = optic(s);
        cacheId = s.id;
        cache = b;
        return b;
    }

    /** covers/<song file name>.jpg in the app's own storage (pushed there by the cover finder). */
    static Bitmap found(Context c, Song s) {
        try {
            if (s.path == null) return null;
            String n = new java.io.File(s.path).getName();
            int dot = n.lastIndexOf('.');
            java.io.File f = new java.io.File(c.getExternalFilesDir("covers"), (dot > 0 ? n.substring(0, dot) : n) + ".jpg");
            if (!f.isFile()) return null;
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(f.getPath(), o);
            int k = 1;
            while (o.outWidth / (k * 2) >= SIZE) k *= 2;
            o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = k;
            return android.graphics.BitmapFactory.decodeFile(f.getPath(), o);
        } catch (Exception e) {
            return null;
        }
    }

    public static synchronized boolean isOwn(Song s) { return s.id == cacheId && cacheOwn; }

    private static Bitmap plain;

    /**
     * Art handed to the system (lock-screen / shade card, notification). The card crops the art, lays its
     * own title over it and takes its colours from it, so a cover-less song gets the bare black grid:
     * no lettering to collide with the card's text, and a neutral black/white colour scheme.
     */
    public static synchronized Bitmap forSystem(Bitmap shown, boolean own) {
        if (own) return shown;
        if (plain == null) plain = optic(null);
        return plain;
    }

    public static Bitmap optic(Song s) {
        int S = SIZE;
        Bitmap b = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        cv.drawColor(0xFF000000);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        // grid: fine lines every 30 px, stronger every 150 (the wallpaper's 0.5 cm / 1 cm idea)
        for (int i = 0; i <= S; i += 30) {
            p.setColor(i % 150 == 0 ? 0xFF262626 : 0xFF121212);
            cv.drawRect(i, 0, i + 2, S, p);
            cv.drawRect(0, i, S, i + 2, p);
        }
        if (s == null) return b;
        // Optic eye, top-left, on its 48-unit grid
        float u = 3.5f, ox = 52, oy = 20;
        Path eye = new Path();
        eye.setFillType(Path.FillType.EVEN_ODD);
        poly(eye, u, ox, oy, 2, 24, 14, 12, 34, 12, 46, 24, 34, 36, 14, 36);
        poly(eye, u, ox, oy, 6, 24, 15, 15, 33, 15, 42, 24, 33, 33, 15, 33);
        poly(eye, u, ox, oy, 15, 24, 24, 15, 33, 24, 24, 33);
        poly(eye, u, ox, oy, 20, 24, 24, 20, 28, 24, 24, 28);
        p.setColor(0xFFFFFFFF);
        cv.drawPath(eye, p);
        p.setColor(0xFF000000);
        cv.drawRect(ox, oy + 23 * u, ox + 48 * u, oy + 25 * u, p);

        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(Ui.mono());
        tp.setColor(0xFF9A9A9A);
        tp.setTextSize(30);
        tp.setLetterSpacing(0.1f);
        int m = 56, w = S - 2 * m;
        String artist = TextUtils.ellipsize(s.artistLine().toUpperCase(), tp, w, TextUtils.TruncateAt.END).toString();
        cv.drawText(artist, m, S - 60, tp);
        cv.drawText("OPTIC MUSIC", ox + 48 * u + 24, oy + 24 * u + 11, tp);

        tp.setTypeface(Ui.head());
        tp.setColor(0xFFFFFFFF);
        tp.setLetterSpacing(0.02f);
        float size = s.title.length() > 40 ? 46 : 58;
        tp.setTextSize(size);
        StaticLayout sl = StaticLayout.Builder.obtain(s.title, 0, s.title.length(), tp, w)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(5)
                .setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(6, 1f).build();
        cv.save();
        cv.translate(m, S - 120 - sl.getHeight());
        // black plate behind the text so the grid does not cut through the letters
        p.setColor(0xFF000000);
        cv.drawRect(-12, -10, w + 12, sl.getHeight() + 10, p);
        sl.draw(cv);
        cv.restore();
        return b;
    }

    private static void poly(Path path, float u, float ox, float oy, float... xy) {
        path.moveTo(ox + xy[0] * u, oy + xy[1] * u);
        for (int i = 2; i < xy.length; i += 2) path.lineTo(ox + xy[i] * u, oy + xy[i + 1] * u);
        path.close();
    }
}
