package com.zedward.music;

import android.content.Context;
import android.database.Cursor;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.TreeMap;

/** All music on the phone, read once from MediaStore and grouped by folder. */
public final class Library {
    public static final ArrayList<Song> all = new ArrayList<>();
    public static final HashMap<String, Song> byPath = new HashMap<>();
    public static final TreeMap<String, ArrayList<Song>> folders = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    public static boolean loaded;

    public static synchronized void load(Context c) {
        ArrayList<Song> list = new ArrayList<>();
        String[] proj = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.DATE_ADDED};
        try (Cursor cur = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj,
                MediaStore.Audio.Media.IS_MUSIC + "!=0", null, null)) {
            while (cur != null && cur.moveToNext()) {
                Song s = new Song();
                s.id = cur.getLong(0);
                s.title = cur.getString(1);
                s.artist = cur.getString(2);
                s.album = cur.getString(3);
                s.path = cur.getString(4);
                s.duration = cur.getLong(5);
                s.added = cur.getLong(6);
                if (s.path == null) continue;
                int slash = s.path.lastIndexOf('/');
                s.folder = slash > 0 ? s.path.substring(0, slash) : "/";
                if (s.title == null || s.title.isEmpty()) s.title = s.path.substring(slash + 1);
                Meta.clean(s);
                if (Meta.unknown(s.artist)) s.artist = foundArtist(c, s, s.artist);   // artist found with the cover online
                list.add(s);
            }
        } catch (Exception e) {
            android.util.Log.w("OpticMusic", "library", e);
        }
        Collections.sort(list, (a, b) -> a.title.compareToIgnoreCase(b.title));
        all.clear();
        byPath.clear();
        folders.clear();
        for (Song s : list) {
            all.add(s);
            byPath.put(s.path, s);
            ArrayList<Song> f = folders.get(s.folder);
            if (f == null) folders.put(s.folder, f = new ArrayList<>());
            f.add(s);
        }
        loaded = true;
    }

    /** covers/<song file name>.artist (written by the cover finder next to the cover), else `fallback`. */
    static String foundArtist(Context c, Song s, String fallback) {
        try {
            String n = new java.io.File(s.path).getName();
            int dot = n.lastIndexOf('.');
            java.io.File f = new java.io.File(c.getExternalFilesDir("covers"), (dot > 0 ? n.substring(0, dot) : n) + ".artist");
            if (!f.isFile()) return fallback;
            String a = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8).trim();
            return a.isEmpty() ? fallback : a;
        } catch (Exception e) {
            return fallback;
        }
    }

    public static String folderName(String folder) {
        int i = folder.lastIndexOf('/');
        return i >= 0 ? folder.substring(i + 1) : folder;
    }

    /** Folder path shortened for display: /storage/emulated/0/Music/phonk -> Music/phonk */
    public static String folderShort(String folder) {
        String p = "/storage/emulated/0/";
        return folder.startsWith(p) ? folder.substring(p.length()) : folder;
    }

    /** Find a song from a path, file name or title (used by the importers). */
    public static Song match(String ref, String title) {
        if (ref != null) {
            Song s = byPath.get(ref);
            if (s != null) return s;
            String name = ref.substring(ref.lastIndexOf('/') + 1);
            for (Song x : all) if (x.path.endsWith("/" + name)) return x;
        }
        if (title != null) for (Song x : all) if (x.title.equalsIgnoreCase(title)) return x;
        return null;
    }
}
