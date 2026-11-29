package com.zedward.music;

import android.media.audiofx.Visualizer;

/** Visualizer -> SpectrumView (top-level: the by-hand dex build dislikes inner classes). */
final class SpecListener implements Visualizer.OnDataCaptureListener {
    private final SpectrumView v;
    SpecListener(SpectrumView v) { this.v = v; }
    @Override public void onWaveFormDataCapture(Visualizer vis, byte[] w, int rate) {}
    @Override public void onFftDataCapture(Visualizer vis, byte[] f, int rate) { v.fft(f, rate); }
}
