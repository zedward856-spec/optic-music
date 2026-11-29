package com.zedward.music;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Liked songs, play history and the saved queue. Plain text files, one path per line, newest first. */
public final class Store {
    public static final int HISTORY_MAX = 500;
    public static final ArrayList<String> liked = new ArrayList<>();
    public static final ArrayList<String> history = new ArrayList<>();
    private static File dir;
    private static SharedPreferences prefs;

    public static synchronized void init(Context c) {
        if (dir != null) return;
        dir = c.getFilesDir();
        prefs = c.getSharedPreferences("player", 0);
        liked.addAll(read("liked.txt"));
        history.addAll(read("history.txt"));
    }

    public static SharedPreferences prefs() { return prefs; }

    static List<String> read(String name) {
        try {
            File f = new File(dir, name);
            if (!f.exists()) return new ArrayList<>();
            ArrayList<String> out = new ArrayList<>();
            for (String l : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) if (!l.isEmpty()) out.add(l);
            return out;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    static void write(String name, List<String> lines) {
        try {
            File tmp = new File(dir, name + ".tmp");
            Files.write(tmp.toPath(), lines, StandardCharsets.UTF_8);
            tmp.renameTo(new File(dir, name));
        } catch (Exception e) {
            android.util.Log.w("OpticMusic", "write " + name, e);
        }
    }

    public static synchronized boolean isLiked(Song s) { return s != null && liked.contains(s.path); }

    public static synchronized boolean toggleLike(Song s) {
        boolean now;
        if (liked.remove(s.path)) now = false;
        else { liked.add(0, s.path); now = true; }
        write("liked.txt", liked);
        return now;
    }

    /** Importers: append songs that are not liked yet, keeping the given order. Returns how many were added. */
    public static synchronized int addLiked(List<Song> songs) {
        int n = 0;
        for (Song s : songs) if (!liked.contains(s.path)) { liked.add(s.path); n++; }
        if (n > 0) write("liked.txt", liked);
        return n;
    }

    public static synchronized int addHistoryTail(List<Song> songs) {
        int n = 0;
        for (Song s : songs) if (!history.contains(s.path)) { history.add(s.path); n++; }
        if (n > 0) write("history.txt", history);
        return n;
    }

    /** How many times a song was played (counted since Optic Music 2.6). */
    public static int plays(Song s) { return prefs().getInt("plays:" + s.path, 0); }

    public static synchronized void played(Song s) {
        prefs().edit().putInt("plays:" + s.path, plays(s) + 1).apply();
        history.remove(s.path);
        history.add(0, s.path);
        while (history.size() > HISTORY_MAX) history.remove(history.size() - 1);
        write("history.txt", history);
    }

    public static synchronized ArrayList<Song> songs(List<String> paths) {
        ArrayList<Song> out = new ArrayList<>();
        for (String p : paths) { Song s = Library.byPath.get(p); if (s != null) out.add(s); }
        return out;
    }

    public static void saveQueue(List<Song> q) {
        ArrayList<String> l = new ArrayList<>();
        for (Song s : q) l.add(s.path);
        write("queue.txt", l);
    }

    public static ArrayList<Song> loadQueue() { return songs(read("queue.txt")); }
}
