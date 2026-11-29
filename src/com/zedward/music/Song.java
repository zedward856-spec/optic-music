package com.zedward.music;

import android.content.ContentUris;
import android.net.Uri;
import android.provider.MediaStore;

public final class Song {
    public long id;
    public String title, artist, album, path, folder;
    public long duration;
    public long added;                          // MediaStore DATE_ADDED (seconds): for "newest first"

    public Uri uri() {
        return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
    }

    private static final java.util.regex.Pattern NOISE = java.util.regex.Pattern.compile(
            "\\s*[(\\[][^)\\]]*(slowed|sped|speed|reverb|lyrics?|official|audio|video|visuali[sz]er|nightcore|spotisaver|bass ?boost|tiktok|version|hq|4k|8d)[^)\\]]*[)\\]]",
            java.util.regex.Pattern.CASE_INSENSITIVE);
    private String shortT;

    /** The title without the extras ("(Super Slowed)", "|| Lyrics", "[Official Video]", "Nightcore - "...),
     *  for the small spaces (mini player). Falls back to the full title if nothing is left. */
    public String shortTitle() {
        if (shortT != null) return shortT;
        String t = title == null ? "" : title;
        t = t.replaceAll("\\s*\\|\\|.*$", "").replaceAll("\\s\\|\\s.*$", "");
        t = NOISE.matcher(t).replaceAll("");
        t = t.replaceAll("(?i)^\\s*nightcore\\s*-\\s*", "").replaceAll("(?i)\\s*-?\\s*(super\\s+)?slowed(\\s*\\+\\s*reverb)?\\s*$", "");
        t = t.replaceAll("\\s*[—–]\\s.*$", "");          // "Name — MONTAGEM AH..." -> "Name"
        t = t.replaceAll("\\s+", " ").trim();
        return shortT = t.isEmpty() ? title : t;
    }

    public String artistLine() {
        return Meta.unknown(artist) ? "Unknown artist" : artist;
    }
}
