package com.zedward.music;

import java.util.regex.Pattern;

/** Clean track info. Files from YouTube and friends often have no tags: MediaStore then gives the file
 *  name as the title ("Artist - Song (Official Video) [dQw4w9WgXcQ]") and "<unknown>" as the artist. */
public final class Meta {
    private Meta() {}

    // (Official Video), [Official Music Video], (Lyrics), (Lyric Video), (Audio), (Visualizer), (HD), [4K] ...
    private static final Pattern JUNK = Pattern.compile(
            "\\s*[\\(\\[\\u3010](?:official[^\\)\\]\\u3011]*|lyrics?(?: video)?|audio|visuali[sz]er|hd|hq|4k|mv|m/v|video|music video|full song)[\\)\\]\\u3011]",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern YT_ID = Pattern.compile("\\s*\\[[A-Za-z0-9_-]{11}\\]");
    private static final Pattern EXT = Pattern.compile("\\.(mp3|m4a|opus|ogg|flac|wav|aac|webm)$", Pattern.CASE_INSENSITIVE);

    static boolean unknown(String a) {
        return a == null || a.trim().isEmpty() || "<unknown>".equals(a) || "unknown".equalsIgnoreCase(a.trim());
    }

    /** Fix s.title / s.artist in place. */
    public static void clean(Song s) {
        String t = s.title == null ? "" : s.title.trim();
        t = EXT.matcher(t).replaceFirst("");
        t = YT_ID.matcher(t).replaceAll("");
        t = JUNK.matcher(t).replaceAll("");
        t = t.replace('_', ' ').replaceAll("\\s{2,}", " ").trim();
        if (unknown(s.artist)) {
            int dash = t.indexOf(" - ");
            if (dash < 0) dash = t.indexOf(" – ");
            if (dash > 0 && dash < t.length() - 3) {
                s.artist = t.substring(0, dash).trim();
                t = t.substring(dash + 3).trim();
            } else {
                s.artist = null;
            }
        } else {
            // a tagged file whose title still repeats the artist: "Artist - Song" -> "Song"
            String pre = s.artist.trim() + " - ";
            if (t.regionMatches(true, 0, pre, 0, pre.length()) && t.length() > pre.length()) t = t.substring(pre.length());
            s.artist = s.artist.trim();
        }
        if (!t.isEmpty()) s.title = t;
    }

    /** The album, unless MediaStore filled in the folder name (what it does for untagged files). */
    public static String albumLine(Song s) {
        if (s.album == null || s.album.isEmpty() || "<unknown>".equals(s.album)) return "";
        if (s.folder != null && s.album.equals(Library.folderName(s.folder))) return "";
        return s.album;
    }
}
