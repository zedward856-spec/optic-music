package com.zedward.music;

import android.view.MotionEvent;
import android.view.View;

/** Horizontal swipe on the song list switches pages (Files <- Liked -> All). Vertical scrolling and taps
 *  are left to the list; once a gesture is clearly sideways the list is told to cancel (no stray click). */
final class TabSwipe implements View.OnTouchListener {
    private final MainActivity a;
    private float x0, y0;
    private long t0;
    private boolean side, decided;

    TabSwipe(MainActivity a) { this.a = a; }

    @Override public boolean onTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0 = e.getRawX(); y0 = e.getRawY(); t0 = e.getEventTime(); side = false; decided = false;
                return false;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                if (!decided && Math.hypot(dx, dy) > Ui.dp(14)) {
                    decided = true;
                    side = Math.abs(dx) > Math.abs(dy) * 1.4f;
                    if (side) {                       // ours now: cancel the list's own tap / scroll
                        MotionEvent c = MotionEvent.obtain(e);
                        c.setAction(MotionEvent.ACTION_CANCEL);
                        v.onTouchEvent(c);
                        c.recycle();
                    }
                }
                if (side) a.swipeDrag(dx);
                return side;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (!side) return false;
                float dx = e.getRawX() - x0;
                long dt = Math.max(1, e.getEventTime() - t0);
                boolean go = e.getActionMasked() == MotionEvent.ACTION_UP
                        && (Math.abs(dx) > v.getWidth() * 0.28f || (Math.abs(dx) > Ui.dp(40) && Math.abs(dx) / dt > 0.6f));
                a.swipeEnd(go ? (dx < 0 ? 1 : -1) : 0);
                side = false;
                return true;
            }
        }
        return false;
    }
}
