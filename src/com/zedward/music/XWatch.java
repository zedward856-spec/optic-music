package com.zedward.music;

/** Crossfade watcher tick (top-level: the by-hand dex build dislikes inner classes). */
final class XWatch implements Runnable {
    private final PlayerService s;
    XWatch(PlayerService s) { this.s = s; }
    @Override public void run() { s.checkCrossfade(); s.postXWatch(); }
}
