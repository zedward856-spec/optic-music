package com.zedward.music;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

import java.util.List;

/** The home screen players: 2 x 2 (now playing + controls) and 3 x 5 (adds album, progress, shuffle,
 *  like and up next). No album art. They draw from the running player, or from what it saved last. */
public final class Widgets {
    private Widgets() {}

    static boolean any(Context c, Class<?> k) {
        return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, k)).length > 0;
    }

    public static boolean hasLarge(Context c) { return any(c, LargeWidget.class); }

    /** Redraw every placed widget. Cheap enough to call on every state change. */
    public static void update(Context c) {
        Context a = c.getApplicationContext();
        AppWidgetManager m = AppWidgetManager.getInstance(a);
        int[] small = m.getAppWidgetIds(new ComponentName(a, SmallWidget.class));
        int[] large = m.getAppWidgetIds(new ComponentName(a, LargeWidget.class));
        if (small.length == 0 && large.length == 0) return;

        Store.init(a);
        SharedPreferences p = Store.prefs();
        PlayerService s = PlayerService.I;
        Song cur = s != null ? s.current() : null;
        String title = cur != null ? cur.title : p.getString("w_title", "");
        String artist = cur != null ? cur.artistLine() : p.getString("w_artist", "");
        String album = cur != null ? Meta.albumLine(cur) : p.getString("w_album", "");
        boolean playing = s != null && s.playing;
        boolean liked = cur != null && Store.isLiked(cur);
        boolean shuffle = s != null ? s.shuffle : p.getBoolean("shuffle", false);
        long pos = s != null && cur != null ? s.position() : p.getLong("position", 0);
        long dur = s != null && cur != null ? s.duration() : p.getLong("w_dur", 0);
        boolean empty = title == null || title.isEmpty();

        if (small.length > 0) {
            RemoteViews v = new RemoteViews(a.getPackageName(), R.layout.widget_small);
            common(a, v, empty, title, artist, playing);
            m.updateAppWidget(small, v);
        }
        if (large.length > 0) {
            RemoteViews v = new RemoteViews(a.getPackageName(), R.layout.widget_large);
            common(a, v, empty, title, artist, playing);
            v.setTextViewText(R.id.w_album, empty ? "" : album);
            v.setProgressBar(R.id.w_prog, 1000, dur > 0 ? (int) Math.min(1000, pos * 1000 / dur) : 0, false);
            v.setTextViewText(R.id.w_pos, dur > 0 ? time(pos) : "");
            v.setTextViewText(R.id.w_dur, dur > 0 ? time(dur) : "");
            v.setImageViewResource(R.id.w_shuffle, shuffle ? R.drawable.ic_shuffle_on : R.drawable.ic_shuffle);
            v.setImageViewResource(R.id.w_like, liked ? R.drawable.ic_heart_on : R.drawable.ic_heart);
            v.setOnClickPendingIntent(R.id.w_shuffle, svc(a, "shuffle", 15));
            v.setOnClickPendingIntent(R.id.w_like, svc(a, "like", 16));
            List<Song> next = s != null ? s.upNext(5) : null;
            int[] rows = {R.id.w_up0, R.id.w_up1, R.id.w_up2, R.id.w_up3, R.id.w_up4};
            for (int i = 0; i < rows.length; i++) {
                String t = "";
                if (next != null && i < next.size()) {
                    Song n = next.get(i);
                    t = n.title + "  ·  " + n.artistLine();
                } else if (i == 0 && next == null) t = "Press play to see the queue";
                v.setTextViewText(rows[i], t);
            }
            m.updateAppWidget(large, v);
        }
    }

    private static void common(Context a, RemoteViews v, boolean empty, String title, String artist, boolean playing) {
        v.setTextViewText(R.id.w_label, playing ? "NOW PLAYING" : empty ? "OPTIC MUSIC" : "PAUSED");
        v.setTextViewText(R.id.w_title, empty ? "Nothing playing" : title);
        v.setTextViewText(R.id.w_artist, empty ? "Open the app to pick music" : artist);
        v.setImageViewResource(R.id.w_play, playing ? R.drawable.ic_pause : R.drawable.ic_play);
        v.setOnClickPendingIntent(R.id.w_play, svc(a, "toggle", 12));
        v.setOnClickPendingIntent(R.id.w_prev, svc(a, "prev", 11));
        v.setOnClickPendingIntent(R.id.w_next, svc(a, "next", 13));
        v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(a, 17,
                new Intent(a, MainActivity.class).putExtra("now", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
    }

    // A tap on a widget may start the player even when it is not running (a widget tap allows it).
    private static PendingIntent svc(Context a, String action, int rc) {
        Intent i = new Intent(a, PlayerService.class).setAction(action).putExtra("fg", true);
        return PendingIntent.getForegroundService(a, rc, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static String time(long ms) {
        long s = ms / 1000;
        return (s / 60) + ":" + String.format(java.util.Locale.US, "%02d", s % 60);
    }
}
