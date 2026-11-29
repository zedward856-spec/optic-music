package com.zedward.music;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.Size;
import android.widget.ImageView;

import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small covers for the song list, loaded off the main thread and kept in a small cache. */
final class Thumbs {
    private static final HashMap<Long, Bitmap> cache = new HashMap<>();
    private static final HashMap<Long, Boolean> none = new HashMap<>();     // songs with no cover at all
    private static final ExecutorService pool = Executors.newFixedThreadPool(2);
    private static final Handler main = new Handler(Looper.getMainLooper());
    static final int PX = 128;

    /** Forget "no cover" verdicts (covers may have been added since), e.g. when the app comes back. */
    static void retryMisses() { none.clear(); }

    /** The player already has this song's art: use it (scaled) for the list too. */
    static void put(long id, Bitmap art) {
        if (art == null || cache.containsKey(id)) return;
        none.remove(id);
        cache.put(id, Bitmap.createScaledBitmap(art, PX, PX, true));
    }

    static void into(Context c, ImageView v, Song s) {
        v.setTag(s.id);
        Bitmap b = cache.get(s.id);
        if (b != null || none.containsKey(s.id)) { v.setImageBitmap(b); return; }
        v.setImageBitmap(null);
        Context app = c.getApplicationContext();
        pool.execute(() -> {
            Bitmap t = load(app, s);
            main.post(() -> {
                if (cache.size() > 300) cache.clear();
                if (t != null) cache.put(s.id, t); else none.put(s.id, true);
                if (Long.valueOf(s.id).equals(v.getTag())) v.setImageBitmap(t);    // still showing this song
            });
        });
    }

    private static Bitmap load(Context c, Song s) {
        try { return c.getContentResolver().loadThumbnail(s.uri(), new Size(PX, PX), null); } catch (Exception ignored) {}
        Bitmap f = Art.found(c, s);
        if (f == null) return null;
        Bitmap t = Bitmap.createScaledBitmap(f, PX, PX, true);
        if (t != f) f.recycle();
        return t;
    }
}
