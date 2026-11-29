package com.zedward.music;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.audiofx.Visualizer;
import android.view.View;

/**
 * A black spectrum along the whole right edge of the app, behind the glass: bars grow in from the edge,
 * bass at the bottom, treble at the top, and they taper off toward both ends so the top and bottom stay low.
 * Fed by an android.media.audiofx.Visualizer on the player's audio session (needs RECORD_AUDIO).
 */
public final class SpectrumView extends View {
    static final int BARS = 56;
    private final float[] target = new float[BARS], shown = new float[BARS];
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private Visualizer vis;
    private boolean live, playing;
    private float fade;                          // 0..1: the whole spectrum fades in on play, out (quickly) on pause / stop

    /** Music playing or not: the spectrum eases in, or fades out quickly with its bars dropping. */
    public void setPlaying(boolean p) {
        if (p == playing) return;
        playing = p;
        postInvalidateOnAnimation();
    }

    public SpectrumView(Context c) {
        super(c);
        p.setColor(0xF2000000);
    }

    /** Start listening to `session` (0 = stop). */
    public void attach(int session) {
        detach();
        if (session == 0) return;
        try {
            vis = new Visualizer(session);
            vis.setEnabled(false);
            vis.setCaptureSize(Visualizer.getCaptureSizeRange()[1]);
            vis.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED);
            vis.setDataCaptureListener(new SpecListener(this), Math.min(Visualizer.getMaxCaptureRate(), 30000), false, true);
            vis.setEnabled(true);
            live = true;
            postInvalidateOnAnimation();
        } catch (Throwable t) {
            android.util.Log.w("OpticMusic", "spectrum", t);
            vis = null;
        }
    }

    public void detach() {
        live = false;
        fade = 0f;
        if (vis != null) { try { vis.setEnabled(false); vis.release(); } catch (Throwable ignored) {} vis = null; }
    }

    /** FFT bytes: [re0, reN/2, re1, im1, re2, im2 ...]. Log-spaced bands, ~40 Hz .. 16 kHz. */
    void fft(byte[] f, int rate) {
        int n = f.length / 2;
        float hzPerBin = rate / 1000f / f.length;          // rate is in mHz
        for (int b = 0; b < BARS; b++) {
            float f0 = (float) (40 * Math.pow(400, b / (float) BARS)), f1 = (float) (40 * Math.pow(400, (b + 1) / (float) BARS));
            int i0 = Math.max(1, (int) (f0 / hzPerBin)), i1 = Math.min(n - 1, Math.max(i0 + 1, (int) (f1 / hzPerBin)));
            float m = 0;
            for (int i = i0; i < i1; i++) {
                float re = f[2 * i], im = f[2 * i + 1];
                m = Math.max(m, (float) Math.hypot(re, im));
            }
            float db = (float) (20 * Math.log10(Math.max(1e-3, m / 128f)));   // ~ -60 .. 0
            float v = Math.max(0f, Math.min(1f, (db + 48f) / 48f));
            v *= 0.75f + 0.5f * b / BARS;                    // lift the treble a little (it is quieter)
            target[b] = Math.min(1f, v);
        }
    }

    @Override protected void onDraw(Canvas c) {
        int h = getHeight(), w = getWidth();
        if (h == 0) return;
        float slot = h / (float) BARS, gap = Math.max(1f, slot * 0.28f), maxLen = w * 0.34f;
        boolean on = live && playing;
        fade += ((on ? 1f : 0f) - fade) * (on ? 0.10f : 0.28f);     // in over ~0.4 s, out in ~0.15 s
        if (fade < 0.005f) fade = 0f;
        p.setAlpha(Math.round(0xF2 * fade));
        boolean moving = fade > 0f;
        for (int b = 0; b < BARS; b++) {
            float tgt = on ? target[b] : 0f;
            // fast attack, slow fall (quick fall when stopping)
            shown[b] += (tgt - shown[b]) * (tgt > shown[b] ? 0.55f : on ? 0.12f : 0.3f);
            if (Math.abs(shown[b] - tgt) > 0.002f) moving = true;
            // taper toward the top and bottom of the screen
            float pos = (b + 0.5f) / BARS;
            float env = (float) Math.pow(Math.sin(Math.PI * pos), 0.9);
            float len = shown[b] * env * maxLen;
            if (len < 1.5f || fade == 0f) continue;
            float y = h - (b + 1) * slot;                     // bass at the bottom
            r.set(w - len, y + gap / 2, w + slot, y + slot - gap / 2);   // grows in from the right edge
            c.drawRoundRect(r, (slot - gap) / 2, (slot - gap) / 2, p);
        }
        if (live || moving) postInvalidateOnAnimation();
    }
}
