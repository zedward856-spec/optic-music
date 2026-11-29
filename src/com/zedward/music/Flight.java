package com.zedward.music;

import android.view.View;

/**
 * One element flying between the mini player and the player page (shared-element transition): the
 * page's view is moved and scaled so that at t = 0 it sits exactly on its twin in the mini player, and at
 * t = 1 it is back in its own place. Text is matched by its top-left corner, everything else by centre.
 */
final class Flight {
    final View v;
    final float dx, dy, sx, sy;
    final boolean corner;

    /** from = the twin's rect on screen, to = the view's own rect on screen (both without transforms). */
    Flight(View v, int[] from, int[] to, boolean corner) {
        this.v = v;
        this.corner = corner;
        float fw = from[2] - from[0], fh = from[3] - from[1], tw = Math.max(1, to[2] - to[0]), th = Math.max(1, to[3] - to[1]);
        if (corner) {               // text: same size ratio both ways, keep the line's start in place
            float k = fh / th;
            sx = k; sy = k;
            dx = from[0] - to[0];
            dy = from[1] - to[1];
        } else {
            sx = fw / tw; sy = fh / th;
            dx = (from[0] + from[2]) / 2f - (to[0] + to[2]) / 2f;
            dy = (from[1] + from[3]) / 2f - (to[1] + to[3]) / 2f;
        }
    }

    /** Text twins: matched by font size and baseline (padding and box heights differ between the two). */
    Flight(android.widget.TextView v, android.widget.TextView from) {
        this.v = v;
        this.corner = true;
        int[] f = rect(from), t = rect(v);
        float k = from.getTextSize() / Math.max(1f, v.getTextSize());
        sx = k; sy = k;
        baseY = v.getBaseline();
        dx = (f[0] + from.getPaddingLeft()) - (t[0] + v.getPaddingLeft());
        dy = (f[1] + from.getBaseline()) - (t[1] + baseY);
        padX = v.getPaddingLeft();
    }

    private float baseY, padX;

    void at(float t) {
        float u = 1f - t;
        if (corner) { v.setPivotX(padX); v.setPivotY(baseY); }   // grow from the start of the text's baseline
        else { v.setPivotX(v.getWidth() / 2f); v.setPivotY(v.getHeight() / 2f); }
        v.setTranslationX(dx * u);
        v.setTranslationY(dy * u);
        v.setScaleX(sx + (1f - sx) * t);
        v.setScaleY(sy + (1f - sy) * t);
    }

    void reset() { v.setTranslationX(0); v.setTranslationY(0); v.setScaleX(1); v.setScaleY(1); }

    static int[] rect(View v) {
        int[] p = new int[2];
        v.getLocationOnScreen(p);
        return new int[]{p[0], p[1], p[0] + v.getWidth(), p[1] + v.getHeight()};
    }
}
