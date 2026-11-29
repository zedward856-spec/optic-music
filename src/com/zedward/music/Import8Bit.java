package com.zedward.music;

import android.content.ComponentName;
import android.content.Context;
import android.media.MediaDescription;
import android.media.browse.MediaBrowser;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads 8Bit Player's liked songs and history through its public media-browser service (the same
 * interface Android Auto uses to show its library). Nothing is modified in 8Bit Player.
 */
public final class Import8Bit {
    public interface Done { void done(String report); }

    static final String TAG = "OpticMusic";
    static final ComponentName SVC = new ComponentName("com.shenron.a8_bitplayer",
            "com.shenron.a8_bitplayer.PlaybackService");
    private final Context c;
    private final Done done;
    private final Handler h = new Handler(Looper.getMainLooper());
    private MediaBrowser browser;
    private int open;
    private boolean finished;
    /** node label path -> playable children, in the order the service lists them */
    private final LinkedHashMap<String, ArrayList<MediaBrowser.MediaItem>> nodes = new LinkedHashMap<>();
    private final Runnable timeout = () -> finish("8Bit Player did not answer in time.");

    public Import8Bit(Context c, Done done) { this.c = c.getApplicationContext(); this.done = done; }

    public void start() {
        try {
            browser = new MediaBrowser(c, SVC, new BrowserConn(this), null);
            browser.connect();
            h.postDelayed(timeout, 15000);
        } catch (Exception e) {
            finish("Could not reach 8Bit Player: " + e.getMessage());
        }
    }

    void connected() {
        String root = browser.getRoot();
        Log.i(TAG, "8bit root=" + root + " extras=" + browser.getExtras());
        sub(root, "", 0);
    }

    void failed(String why) { finish("8Bit Player refused the connection (" + why + ")."); }

    private void sub(String id, String label, int depth) {
        open++;
        browser.subscribe(id, new BrowserSub(this, label, depth));
    }

    void children(String parentId, String label, int depth, List<MediaBrowser.MediaItem> items) {
        browser.unsubscribe(parentId);
        ArrayList<MediaBrowser.MediaItem> play = new ArrayList<>();
        for (MediaBrowser.MediaItem it : items) {
            MediaDescription d = it.getDescription();
            String t = String.valueOf(d.getTitle());
            if (depth < 2 || play.size() < 3)
                Log.i(TAG, "8bit " + label + "/" + t + " id=" + it.getMediaId() + " uri=" + d.getMediaUri()
                        + (it.isBrowsable() ? " [dir]" : "") + (it.isPlayable() ? " [song]" : ""));
            if (it.isBrowsable() && depth < 3 && it.getMediaId() != null) sub(it.getMediaId(), label + "/" + t, depth + 1);
            else if (it.isPlayable()) play.add(it);
        }
        if (!play.isEmpty()) nodes.put(label, play);
        Log.i(TAG, "8bit node '" + label + "' songs=" + play.size() + " of " + items.size());
        if (--open == 0) summarize();
    }

    void error(String parentId, String label) {
        Log.i(TAG, "8bit node '" + label + "' error");
        if (--open == 0) summarize();
    }

    static Song resolve(MediaBrowser.MediaItem it) {
        MediaDescription d = it.getDescription();
        Uri u = d.getMediaUri();
        String id = it.getMediaId();
        Song s = null;
        try {
            if (u != null && "content".equals(u.getScheme())) s = M3u.byId(Long.parseLong(u.getLastPathSegment()));
            else if (u != null && u.getPath() != null) s = Library.match(u.getPath(), null);
        } catch (Exception ignored) {
        }
        if (s == null && id != null) {
            if (id.startsWith("/")) s = Library.match(id, null);
            else {
                String tail = id.substring(Math.max(id.lastIndexOf('/'), Math.max(id.lastIndexOf(':'), id.lastIndexOf('_'))) + 1);
                try { s = M3u.byId(Long.parseLong(tail)); } catch (Exception ignored) { }
            }
        }
        if (s == null && d.getTitle() != null) s = Library.match(null, d.getTitle().toString());
        return s;
    }

    private void summarize() {
        ArrayList<Song> liked = new ArrayList<>(), hist = new ArrayList<>();
        int likedSeen = 0, histSeen = 0;
        boolean likedNode = false, histNode = false;
        for (Map.Entry<String, ArrayList<MediaBrowser.MediaItem>> e : nodes.entrySet()) {
            String k = e.getKey().toLowerCase(Locale.ROOT);
            boolean isLiked = k.contains("favo") || k.contains("liked");
            boolean isHist = k.contains("history") || k.contains("recent");
            if (!isLiked && !isHist) continue;
            for (MediaBrowser.MediaItem it : e.getValue()) {
                Song s = resolve(it);
                if (isLiked) { likedNode = true; likedSeen++; if (s != null && !liked.contains(s)) liked.add(s); }
                else { histNode = true; histSeen++; if (s != null && !hist.contains(s)) hist.add(s); }
            }
        }
        int a = Store.addLiked(liked), b = Store.addHistoryTail(hist);
        StringBuilder sb = new StringBuilder();
        if (likedNode) sb.append("Liked: ").append(liked.size()).append(" of ").append(likedSeen).append(" matched, ").append(a).append(" new. ");
        else sb.append("8Bit Player does not list its liked songs to other apps. ");
        if (histNode) sb.append("History: ").append(hist.size()).append(" of ").append(histSeen).append(" matched, ").append(b).append(" new.");
        else sb.append("No history list offered.");
        finish(sb.toString());
    }

    private void finish(String report) {
        if (finished) return;
        finished = true;
        h.removeCallbacks(timeout);
        Log.i(TAG, "8bit import: " + report);
        try { if (browser != null) browser.disconnect(); } catch (Exception ignored) { }
        h.post(() -> done.done(report));
    }
}
