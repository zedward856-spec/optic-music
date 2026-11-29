package com.zedward.music;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/** The 10-band graphic EQ: a smooth curve through the band handles; drag a handle up / down (±12 dB). */
public final class EqView extends View {
    public Runnable onChange;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
            dot = new Paint(Paint.ANTI_ALIAS_FLAG), grid = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path curve = new Path(), area = new Path();
    private int active = -1, lastTap = -1;
    private long lastTapT;
    private boolean holdZero;                   // a double-tap zeroed the band: don't drag it away again

    public EqView(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Ui.dp(2));
        line.setColor(0xFFFFFFFF);
        dot.setColor(0xFFFFFFFF);
        grid.setColor(0x22FFFFFF);
        grid.setStrokeWidth(Math.max(1, Ui.dp(0.7f)));
        txt.setColor(0xFF8A8A8A);
        txt.setTextSize(Ui.dp(9));
        txt.setTypeface(Ui.mono());
        txt.setTextAlign(Paint.Align.CENTER);
    }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(190)); }

    private float x(int i) { float pad = Ui.dp(18); return pad + (getWidth() - 2 * pad) * i / 9f; }
    private float top() { return Ui.dp(14); }
    private float bot() { return getHeight() - Ui.dp(26); }
    private float y(float db) { return top() + (bot() - top()) * (12f - db) / 24f; }

    @Override protected void onDraw(Canvas c) {
        float t = top(), b = bot(), mid = y(0);
        for (int db = -12; db <= 12; db += 6) c.drawLine(Ui.dp(10), y(db), getWidth() - Ui.dp(10), y(db), grid);
        for (int i = 0; i < 10; i++) {
            c.drawLine(x(i), t, x(i), b, grid);
            float f = Eq.FREQ[i];
            c.drawText(f >= 1000 ? (int) (f / 1000) + "K" : String.valueOf((int) f), x(i), getHeight() - Ui.dp(8), txt);
        }
        // smooth curve (Catmull-Rom as cubic Béziers) through the handles
        curve.reset();
        curve.moveTo(x(0), y(Eq.gain[0]));
        for (int i = 0; i < 9; i++) {
            float x0 = x(Math.max(0, i - 1)), y0 = y(Eq.gain[Math.max(0, i - 1)]);
            float x1 = x(i), y1 = y(Eq.gain[i]), x2 = x(i + 1), y2 = y(Eq.gain[i + 1]);
            float x3 = x(Math.min(9, i + 2)), y3 = y(Eq.gain[Math.min(9, i + 2)]);
            curve.cubicTo(x1 + (x2 - x0) / 6f, y1 + (y2 - y0) / 6f, x2 - (x3 - x1) / 6f, y2 - (y3 - y1) / 6f, x2, y2);
        }
        area.set(curve);
        area.lineTo(x(9), mid);
        area.lineTo(x(0), mid);
        area.close();
        fill.setShader(new LinearGradient(0, t, 0, b, 0x40FFFFFF, 0x08FFFFFF, Shader.TileMode.CLAMP));
        c.drawPath(area, fill);
        line.setAlpha(Eq.on ? 255 : 90);
        c.drawPath(curve, line);
        for (int i = 0; i < 10; i++) {
            float r = Ui.dp(i == active ? 8 : 5);
            dot.setAlpha(Eq.on ? 255 : 90);
            c.drawCircle(x(i), y(Eq.gain[i]), r, dot);
        }
        if (active >= 0) {
            txt.setColor(0xFFFFFFFF);
            String v = (Eq.gain[active] > 0 ? "+" : "") + String.format("%.1f dB", Eq.gain[active]);
            c.drawText(v, x(active), Math.max(Ui.dp(11), y(Eq.gain[active]) - Ui.dp(14)), txt);
            txt.setColor(0xFF8A8A8A);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                getParent().requestDisallowInterceptTouchEvent(true);
                float best = Float.MAX_VALUE;
                for (int i = 0; i < 10; i++) { float d = Math.abs(e.getX() - x(i)); if (d < best) { best = d; active = i; } }
                // double-tap a dot: back to 0 dB
                if (active == lastTap && e.getEventTime() - lastTapT < 300) {
                    Eq.gain[active] = 0;
                    if (onChange != null) onChange.run();
                    lastTap = -1;
                    holdZero = true;
                    invalidate();
                    return true;
                }
                lastTap = active; lastTapT = e.getEventTime(); holdZero = false;
            }
            case MotionEvent.ACTION_MOVE: {
                if (active < 0 || holdZero) return true;
                float db = 12f - 24f * (e.getY() - top()) / (bot() - top());
                db = Math.round(Math.max(-12f, Math.min(12f, db)) * 2f) / 2f;      // 0.5 dB steps
                if (db != Eq.gain[active]) { Eq.gain[active] = db; if (onChange != null) onChange.run(); }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                active = -1;
                invalidate();
                return true;
        }
        return false;
    }
}
