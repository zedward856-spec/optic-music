package com.zedward.music;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Liquid glass panel: almost clear body, a rim that is bright on the lit side and faint opposite, and
 * light physics: a hot spot where the light enters, a beam crossing the glass along the light, a warm
 * caustic where it gathers on the far side, prism fringes on the rim (warm / cool) and a thin inner highlight. The light follows the phone's
 * tilt (Tilt), like the glass clock on the lock screen, so the glass catches light as 2B moves behind it.
 * radius < 0 = pill / circle (half the height).
 */
public final class Glass extends Drawable {
    private float radius;
    private final float rimW;
    private final int tint;                    // body colour (ARGB), e.g. a whisper of white
    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG),
            sheen = new Paint(Paint.ANTI_ALIAS_FLAG), inner = new Paint(Paint.ANTI_ALIAS_FLAG),
            glow = new Paint(Paint.ANTI_ALIAS_FLAG), fringe = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF(), ri = new RectF();
    private final Path clip = new Path();
    private int alpha = 255;
    private float edge = 1f;                   // 0..1: the rim, its prism fringes and the inner highlight

    public Glass(float radiusDp, int tint) {
        this.radius = radiusDp < 0 ? -1 : Ui.dp(radiusDp);
        this.tint = tint;
        rimW = Math.max(1f, Ui.dp(1.1f));
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(rimW);
        inner.setStyle(Paint.Style.STROKE);
        inner.setStrokeWidth(Math.max(1f, Ui.dp(0.8f)));
        fringe.setStyle(Paint.Style.STROKE);
        fringe.setStrokeWidth(Math.max(1f, Ui.dp(1f)));
        Tilt.I.add(this);
    }

    /** The usual clear glass. */
    public static Glass clear(float radiusDp) { return new Glass(radiusDp, 0x14FFFFFF); }

    @Override protected void onBoundsChange(Rect b) {
        r.set(b);
        float h = rimW / 2f;
        r.inset(h, h);
        float rad = rad();
        clip.reset();
        clip.addRoundRect(r, rad, rad, Path.Direction.CW);
    }

    /** Change the corner radius (px; < 0 = pill) and rebuild the clip for the current bounds. */
    /** Fade the card's edge (rim, fringes, inner highlight) without touching the light inside. */
    public void setEdge(float e) {
        e = Math.max(0f, Math.min(1f, e));
        if (e != edge) { edge = e; invalidateSelf(); }
    }

    public void setRadiusPx(float px) {
        if (px == radius) return;
        radius = px;
        onBoundsChange(getBounds());
    }

    private float rad() { return radius < 0 ? r.height() / 2f : radius; }

    @Override public void draw(Canvas c) {
        if (r.isEmpty()) return;
        float tx = Tilt.I.x, ty = Tilt.I.y;
        float rad = rad(), w = r.width(), hgt = r.height();
        // light comes from the top-left at rest and swings with the tilt
        float lx = -0.55f + tx * 0.9f, ly = -1f - ty * 0.6f;
        float len = (float) Math.hypot(lx, ly);
        lx /= len; ly /= len;
        float cx = r.centerX(), cy = r.centerY(), reach = (float) Math.hypot(w, hgt) / 2f;

        // body: a faint vertical gradient, a touch brighter at the top
        body.setShader(new LinearGradient(0, r.top, 0, r.bottom, scale(tint, 1.35f), scale(tint, 0.6f), Shader.TileMode.CLAMP));
        c.drawRoundRect(r, rad, rad, body);

        c.save();
        c.clipPath(clip);
        float minS = Math.min(w, hgt), maxS = Math.max(w, hgt);
        // light physics, all following the tilt:
        // 1. where the light enters: a soft hot spot just inside the lit edge
        float ex = cx + lx * (w / 2f) * 0.85f, ey = cy + ly * (hgt / 2f) * 0.85f;
        glow.setShader(new RadialGradient(ex, ey, Math.max(1f, minS * 0.9f),
                new int[]{a(0x2E), a(0x0C), 0x00FFFFFF}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(r, glow);
        // 2. the beam: light crossing the glass along its direction, a soft band through the body
        float px = -ly, py = lx;                                  // across the beam
        float off = (tx * 0.35f) * maxS;                          // the beam drifts as you tilt
        float bcx = cx + px * off * 0.3f, bcy = cy + py * off * 0.3f, half = maxS * 0.22f;
        sheen.setShader(new LinearGradient(bcx - px * half, bcy - py * half, bcx + px * half, bcy + py * half,
                new int[]{0x00FFFFFF, a(0x14), a(0x1E), a(0x14), 0x00FFFFFF}, new float[]{0f, 0.35f, 0.5f, 0.65f, 1f},
                Shader.TileMode.CLAMP));
        c.drawRect(r, sheen);
        // 3. caustic: the light that went through gathers on the far side, a warm soft glow on the inside edge
        float fx = cx - lx * (w / 2f) * 0.9f, fy = cy - ly * (hgt / 2f) * 0.9f;
        glow.setShader(new RadialGradient(fx, fy, Math.max(1f, minS * 0.7f),
                new int[]{tintA(0x1C, 0xFFF3E0), tintA(0x08, 0xFFE8D0), 0x00FFFFFF}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(r, glow);
        c.restore();

        if (edge <= 0f) return;                             // edge faded out (full-page sheet): no rim
        int saved = alpha;
        alpha = Math.round(alpha * edge);
        // 4. dispersion: the rim splits the light a little, warm on one side of the edge, cool on the other
        float sh = Ui.dp(0.7f);
        fringe.setShader(new LinearGradient(cx + lx * reach, cy + ly * reach, cx - lx * reach, cy - ly * reach,
                new int[]{tintA(0x44, 0xFF7AB0), tintA(0x10, 0xFF7AB0), 0x00FFFFFF, tintA(0x18, 0xFF7AB0)},
                new float[]{0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        c.save(); c.translate(lx * sh, ly * sh); c.drawRoundRect(r, rad, rad, fringe); c.restore();
        fringe.setShader(new LinearGradient(cx + lx * reach, cy + ly * reach, cx - lx * reach, cy - ly * reach,
                new int[]{tintA(0x44, 0x7AC8FF), tintA(0x10, 0x7AC8FF), 0x00FFFFFF, tintA(0x18, 0x7AC8FF)},
                new float[]{0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        c.save(); c.translate(-lx * sh, -ly * sh); c.drawRoundRect(r, rad, rad, fringe); c.restore();

        // rim: bright where the light hits, faint on the far side
        rim.setShader(new LinearGradient(cx + lx * reach, cy + ly * reach, cx - lx * reach, cy - ly * reach,
                new int[]{a(0xA0), a(0x26), a(0x10), a(0x48)}, new float[]{0f, 0.45f, 0.75f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, rad, rad, rim);

        // thin inner highlight just inside the rim on the lit side (the glass thickness)
        float in = Ui.dp(1.6f);
        ri.set(r.left + in, r.top + in, r.right - in, r.bottom - in);
        float rr = Math.max(0, rad - in);
        inner.setShader(new LinearGradient(cx + lx * reach, cy + ly * reach, cx, cy,
                new int[]{a(0x40), 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        c.drawRoundRect(ri, rr, rr, inner);
        alpha = saved;
    }

    private int tintA(int al, int rgb) { return ((al * alpha / 255) << 24) | (rgb & 0xFFFFFF); }

    private int a(int al) { return ((al * alpha / 255) << 24) | 0x00FFFFFF; }

    private int scale(int argb, float k) {
        int al = Math.min(255, Math.round((argb >>> 24) * k * alpha / 255f));
        return (al << 24) | (argb & 0x00FFFFFF);
    }

    @Override public void setAlpha(int a) { alpha = a; invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter cf) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
