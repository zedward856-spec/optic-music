package com.zedward.music;

public final class Row {
    public static final int FOLDER = 0, SONG = 1, ACTIONS = 2, EMPTY = 3;
    public int type;
    public String title, sub, folder;
    public Song song;

    public static Row of(int type, String title, String sub) {
        Row r = new Row();
        r.type = type; r.title = title; r.sub = sub;
        return r;
    }
}
