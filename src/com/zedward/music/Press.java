package com.zedward.music;

import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;

/** Press feedback: the view sinks a little while touched and springs back on release. Clicks still work. */
public final class Press implements View.OnTouchListener {
    public static final Press I = new Press();
    private final OvershootInterpolator spring = new OvershootInterpolator(3f);

    public static void on(View v) { v.setOnTouchListener(I); }

    @Override public boolean onTouch(View v, MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            v.animate().scaleX(0.93f).scaleY(0.93f).setDuration(90).setInterpolator(null).start();
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            v.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(spring).start();
        }
        return false;
    }
}
