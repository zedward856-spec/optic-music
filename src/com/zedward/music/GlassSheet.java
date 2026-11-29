package com.zedward.music;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.view.View;

/** The mini player's glass card, free to grow: drawn at any rect / corner radius inside this full-screen
 *  view, so the card can stretch into the player page (and shrink back) keeping all its glass light. */
public final class GlassSheet extends View {
    final Glass g = Glass.clear(18);
    // a dark tint under the glass so the card's text reads clearly (the mini card has the same idea)
    private final android.graphics.Paint base = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.RectF br = new android.graphics.RectF();
    private float rad;

    public void setTint(int argb) { base.setColor(argb); invalidate(); }

    public GlassSheet(Context c) {
        super(c);
        g.setCallback(this);
        setWillNotDraw(false);
    }

    private boolean full;

    /** Fill the whole view (and keep filling it if the view's size changes). */
    public void full(float radiusPx) {
        full = true;
        g.setEdge(0f);                          // a full-page sheet has no visible card edge
        g.setRadiusPx(radiusPx);
        g.setBounds(0, 0, getWidth(), getHeight());
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        if (full) g.setBounds(0, 0, w, h);
    }

    public void set(int l, int t, int r, int b, float radiusPx) { set(l, t, r, b, radiusPx, 1f); }

    public void set(int l, int t, int r, int b, float radiusPx, float edge) {
        full = false;
        rad = radiusPx;
        g.setEdge(edge);
        g.setRadiusPx(radiusPx);
        g.setBounds(l, t, r, b);
        invalidate();
    }

    @Override protected boolean verifyDrawable(Drawable d) { return d == g || super.verifyDrawable(d); }
    @Override protected void onDraw(Canvas c) {
        if (base.getAlpha() > 0) {
            br.set(g.getBounds());
            c.drawRoundRect(br, rad, rad, base);
        }
        g.draw(c);
    }
}
