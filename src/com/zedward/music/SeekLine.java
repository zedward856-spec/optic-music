package com.zedward.music;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** Thin seek line with a pill knob. The line is inset by more than the knob's radius, so the knob is never cut off at the ends. */
public final class SeekLine extends View {
    public interface OnSeek { void seek(long ms); }

    public long max = 1, value;
    public boolean dragging;
    public OnSeek onSeek, onMove;               // onMove: live while dragging (EQ sliders)
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    public SeekLine(Context c) { super(c); }

    public void set(long value, long max) {
        if (dragging) return;
        this.value = value;
        this.max = Math.max(1, max);
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(36));
    }

    @Override protected void onDraw(Canvas cv) {
        float pad = Ui.dp(11), w = getWidth() - 2 * pad, y = getHeight() / 2f, t = Ui.dp(1.5f);
        float x = pad + w * Math.min(1f, value / (float) max);
        p.setColor(0xFF333333);
        cv.drawRect(pad, y - t, pad + w, y + t, p);
        p.setColor(Ui.WHITE);
        cv.drawRect(pad, y - t, x, y + t, p);
        float kw = Ui.dp(dragging ? 9 : 7), kh = Ui.dp(dragging ? 9 : 7);
        cv.drawRoundRect(x - kw, y - kh, x + kw, y + kh, kh, kh, p);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float pad = Ui.dp(11), w = getWidth() - 2 * pad;
        float f = Math.max(0, Math.min(1, (e.getX() - pad) / w));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                dragging = true;
            case MotionEvent.ACTION_MOVE:
                value = (long) (f * max);
                if (onMove != null) onMove.seek(value);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                dragging = false;
                value = (long) (f * max);
                if (onSeek != null) onSeek.seek(value);
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                invalidate();
                return true;
        }
        return false;
    }
}
