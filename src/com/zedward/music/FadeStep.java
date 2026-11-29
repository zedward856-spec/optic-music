package com.zedward.music;

/** One crossfade volume step, every 40 ms until the fade is done. */
final class FadeStep implements Runnable {
    private final PlayerService s;
    FadeStep(PlayerService s) { this.s = s; }
    @Override public void run() { if (s.stepFade()) s.postFade(); }
}
