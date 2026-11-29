package com.zedward.music;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;

/** Finishes the player page's expand / minimise animation (top-level: the by-hand dex build dislikes inner classes). */
final class MorphEnd extends AnimatorListenerAdapter {
    private final MainActivity a;
    private final boolean open;
    private boolean cancelled;

    MorphEnd(MainActivity a, boolean open) { this.a = a; this.open = open; }

    @Override public void onAnimationCancel(Animator an) { cancelled = true; }
    @Override public void onAnimationEnd(Animator an) { if (!cancelled) a.endMorph(open); }
}
