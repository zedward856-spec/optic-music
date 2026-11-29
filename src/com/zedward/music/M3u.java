package com.zedward.music;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/** Playlist importers: .m3u/.m3u8 text and MediaStore playlists. */
public final class M3u {
    public int lines;                       // entries seen
    public final ArrayList<Song> songs = new ArrayList<>();

    public static M3u parse(InputStream in) throws Exception {
        M3u r = new M3u();
        BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String l, title = null;
        while ((l = br.readLine()) != null) {
            l = l.trim();
            if (l.startsWith("﻿")) l = l.substring(1);
            if (l.isEmpty()) continue;
            if (l.startsWith("#EXTINF")) {       // #EXTINF:123,Artist - Title
                int c = l.indexOf(',');
                title = c > 0 ? l.substring(c + 1).trim() : null;
                continue;
            }
            if (l.startsWith("#")) continue;
            r.lines++;
            String ref = l.replace('\\', '/');
            if (ref.startsWith("file://")) ref = Uri.decode(ref.substring(7));
            Song s = null;
            if (ref.startsWith("content://")) {
                try { s = byId(Long.parseLong(Uri.parse(ref).getLastPathSegment())); } catch (Exception ignored) { }
            } else s = Library.match(ref, null);
            if (s == null && title != null) {
                s = Library.match(null, title);
                int dash = title.indexOf(" - ");
                if (s == null && dash > 0) s = Library.match(null, title.substring(dash + 3).trim());
            }
            title = null;
            if (s != null && !r.songs.contains(s)) r.songs.add(s);
        }
        return r;
    }

    public static Song byId(long id) {
        for (Song s : Library.all) if (s.id == id) return s;
        return null;
    }

    /** MediaStore playlists as {id, name} pairs. */
    public static ArrayList<String[]> playlists(Context c) {
        ArrayList<String[]> out = new ArrayList<>();
        try (Cursor cur = c.getContentResolver().query(MediaStore.Audio.Playlists.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Audio.Playlists._ID, MediaStore.Audio.Playlists.NAME}, null, null, null)) {
            while (cur != null && cur.moveToNext()) out.add(new String[]{cur.getString(0), cur.getString(1)});
        } catch (Exception ignored) {
        }
        return out;
    }

    public static M3u playlist(Context c, long id) {
        M3u r = new M3u();
        try (Cursor cur = c.getContentResolver().query(MediaStore.Audio.Playlists.Members.getContentUri("external", id),
                new String[]{MediaStore.Audio.Playlists.Members.AUDIO_ID}, null, null,
                MediaStore.Audio.Playlists.Members.PLAY_ORDER)) {
            while (cur != null && cur.moveToNext()) {
                r.lines++;
                Song s = byId(cur.getLong(0));
                if (s != null && !r.songs.contains(s)) r.songs.add(s);
            }
        } catch (Exception ignored) {
        }
        return r;
    }
}
