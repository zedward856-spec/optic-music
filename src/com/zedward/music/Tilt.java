package com.zedward.music;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Choreographer;

import java.lang.ref.WeakReference;
import java.util.ArrayList;

/**
 * How far the phone is tilted from where it has been resting, -1..1 on each axis, eased per frame.
 * Same feel as the 2B wallpaper (it re-centres on the resting angle over ~1.6 s), so the glass
 * highlights move together with the wallpaper behind the app. Glass drawables register to be redrawn.
 */
public final class Tilt implements SensorEventListener, Choreographer.FrameCallback {
    static final float GAIN = 3.2f, REST_TC = 1.6f, SMOOTH = 0.14f;
    public static final Tilt I = new Tilt();

    public float x, y;                      // eased, what glass draws with
    private float tx, ty, restX, restY;
    private boolean restInit, running;
    private long lastNs;
    private SensorManager sm;
    private final ArrayList<WeakReference<Glass>> glass = new ArrayList<>();

    private Tilt() {}

    public void add(Glass g) { glass.add(new WeakReference<>(g)); }

    public void start(Context c) {
        if (running) return;
        sm = (SensorManager) c.getApplicationContext().getSystemService(Context.SENSOR_SERVICE);
        Sensor s = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_GRAVITY);
        if (s == null && sm != null) s = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (s == null) return;
        running = true;
        restInit = false;
        sm.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME);
        Choreographer.getInstance().postFrameCallback(this);
    }

    public void stop() {
        if (!running) return;
        running = false;
        sm.unregisterListener(this);
        Choreographer.getInstance().removeFrameCallback(this);
    }

    @Override public void onSensorChanged(SensorEvent e) {
        float gx = e.values[0] / SensorManager.GRAVITY_EARTH, gy = e.values[1] / SensorManager.GRAVITY_EARTH;
        if (!restInit) { restX = gx; restY = gy; restInit = true; lastNs = e.timestamp; }
        float dt = Math.min(0.1f, Math.max(0f, (e.timestamp - lastNs) / 1e9f));
        lastNs = e.timestamp;
        float k = dt / (REST_TC + dt);
        restX += (gx - restX) * k;
        restY += (gy - restY) * k;
        tx = clamp((gx - restX) * GAIN);
        ty = clamp((gy - restY) * GAIN);
    }

    @Override public void onAccuracyChanged(Sensor s, int a) {}

    @Override public void doFrame(long t) {
        if (!running) return;
        Choreographer.getInstance().postFrameCallback(this);
        float px = x, py = y;
        x += (tx - x) * SMOOTH;
        y += (ty - y) * SMOOTH;
        if (Math.abs(x - px) < 2e-4f && Math.abs(y - py) < 2e-4f) return;   // still: no redraws
        for (int i = glass.size() - 1; i >= 0; i--) {
            Glass g = glass.get(i).get();
            if (g == null) glass.remove(i); else g.invalidateSelf();
        }
    }

    private static float clamp(float v) { return Math.max(-1f, Math.min(1f, v)); }
}
