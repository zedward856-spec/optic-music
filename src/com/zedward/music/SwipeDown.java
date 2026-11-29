package com.zedward.music;

import android.view.MotionEvent;
import android.view.View;

/** Pull the player page down to minimise it. The expand/minimise transition follows the finger
 *  (art, title and play button travel back toward the mini player as you pull); let go past ~40 %
 *  of the way or with a quick flick and it finishes, otherwise it springs back open. */
final class SwipeDown implements View.OnTouchListener {
    private final MainActivity a;
    private float y0, x0, lastY;
    private long lastT;
    private float vel;                       // px / ms, downward positive
    private boolean drag;

    SwipeDown(MainActivity a) { this.a = a; }

    @Override public boolean onTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                y0 = lastY = e.getRawY(); x0 = e.getRawX(); lastT = e.getEventTime(); vel = 0; drag = false;
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dy = e.getRawY() - y0, dx = e.getRawX() - x0;
                long dt = Math.max(1, e.getEventTime() - lastT);
                vel = 0.7f * vel + 0.3f * (e.getRawY() - lastY) / dt;
                lastY = e.getRawY(); lastT = e.getEventTime();
                if (!drag && dy > Ui.dp(10) && dy > Math.abs(dx)) { drag = true; y0 = e.getRawY(); a.dragStart(); }
                if (drag) a.dragTo((e.getRawY() - y0) / (v.getHeight() * 0.62f));
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (drag) {
                    float pulled = (e.getRawY() - y0) / (v.getHeight() * 0.62f);
                    a.dragEnd(vel > 0.9f || (pulled > 0.4f && vel > -0.3f));
                }
                drag = false;
                return true;
            }
        }
        return false;
    }
}
