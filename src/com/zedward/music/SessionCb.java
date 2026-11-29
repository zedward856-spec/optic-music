package com.zedward.music;

import android.media.session.MediaSession;
import android.os.Bundle;

/** Lock screen card, headset and Bluetooth controls arrive here. */
public final class SessionCb extends MediaSession.Callback {
    private final PlayerService s;

    public SessionCb(PlayerService s) { this.s = s; }

    @Override public void onPlay() { s.play(); }
    @Override public void onPause() { s.pause(); }
    @Override public void onSkipToNext() { s.next(true); }
    @Override public void onSkipToPrevious() { s.prev(); }
    @Override public void onSeekTo(long pos) { s.seek(pos); }
    @Override public void onStop() { s.stopPlayback(); }

    @Override public void onCustomAction(String action, Bundle extras) {
        if ("like".equals(action)) s.toggleLike();
        else if ("shuffle".equals(action)) s.setShuffle(!s.shuffle);
    }
}
