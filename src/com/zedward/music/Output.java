package com.zedward.music;

import android.content.Context;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/** Where the sound goes: system default, the phone speaker, the earpiece or wireless headphones. */
public final class Output {
    public static final String[] NAMES = {"AUTO", "SPEAKER", "EARPIECE", "BLUETOOTH"};
    public static final int AUTO = 0, SPEAKER = 1, EARPIECE = 2, BLUETOOTH = 3;
    private static final String TAG = "OpticMusicOut";
    public static int mode;
    private static AudioManager am;
    private static MediaPlayer cur;
    private static Runnable onChange;                  // UI refresh
    private static boolean inited;
    private static final Handler h = new Handler(Looper.getMainLooper());

    public static synchronized void init(Context c) {
        if (inited) return;
        inited = true;
        Context app = c.getApplicationContext();
        am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        mode = Store.prefs().getInt("output", AUTO);
        am.registerAudioDeviceCallback(new DevWatch(), h);
    }

    /** The service hands over each new player so the choice follows the song. */
    public static void bind(MediaPlayer mp) {
        cur = mp;
        comm();
        aim();
    }

    /** Phones only route to the earpiece for call-type audio, so that mode plays as a call stream. */
    public static boolean earpiece() { return mode == EARPIECE && wanted() != null; }

    /** The volume stream the slider should drive. */
    public static int stream() { return earpiece() ? AudioManager.STREAM_VOICE_CALL : AudioManager.STREAM_MUSIC; }

    private static boolean commOn;

    /** Switch the phone into / out of call routing to match the choice. */
    private static void comm() {
        if (am == null) return;
        try {
            if (earpiece()) {
                am.setMode(AudioManager.MODE_IN_COMMUNICATION);
                if (android.os.Build.VERSION.SDK_INT >= 31) am.setCommunicationDevice(wanted());
                else am.setSpeakerphoneOn(false);
                if (!commOn && am.getStreamVolume(AudioManager.STREAM_VOICE_CALL) < 2)
                    am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, Math.max(2, am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL) / 2), 0);
                commOn = true;
            } else if (commOn) {
                if (android.os.Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice();
                am.setMode(AudioManager.MODE_NORMAL);
                commOn = false;
            }
        } catch (Throwable t) {
            Log.w(TAG, "comm route", t);
        }
    }

    /** Leave call routing (service stopping). */
    public static void release() {
        boolean was = commOn;
        if (was) {
            try {
                if (android.os.Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice();
                am.setMode(AudioManager.MODE_NORMAL);
            } catch (Throwable ignored) {
            }
            commOn = false;
        }
    }

    /** True when a specific output is chosen but not there: nothing may play (no falling back to the speaker). */
    public static boolean blocked() { return mode != AUTO && wanted() == null; }

    /** Identifies the route a player was set up for, so the service knows when it has to restart it. */
    public static String key() {
        AudioDeviceInfo d = wanted();
        return mode + ":" + (d == null ? "-" : d.getId());
    }

    public static void setOnChange(Runnable r) { onChange = r; }

    public static void set(int m) {
        mode = m;
        Store.prefs().edit().putInt("output", m).apply();
        changed();
    }

    static boolean wireless(int t) {
        return t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLE_HEADSET
                || t == AudioDeviceInfo.TYPE_BLE_BROADCAST || t == AudioDeviceInfo.TYPE_HEARING_AID
                || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO;
    }

    /** The device this choice points at, or null (AUTO, or not available right now). */
    static AudioDeviceInfo wanted() {
        if (am == null || mode == AUTO) return null;
        AudioDeviceInfo best = null;
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType();
            if (mode == SPEAKER && t == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) return d;
            if (mode == EARPIECE && t == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) return d;
            if (mode == BLUETOOTH && wireless(t) && (best == null || t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)) best = d;
        }
        return best;
    }

    /** The choice or the set of connected devices changed: re-aim, and let the service restart / hold / resume. */
    public static void changed() {
        comm();
        aim();
        PlayerService svc = PlayerService.I;
        if (svc != null) svc.outputChanged();
        Runnable r = onChange;
        if (r != null) h.post(r);
    }

    private static void aim() {
        MediaPlayer mp = cur;
        if (mp != null) {
            try {
                mp.setPreferredDevice(wanted());
            } catch (Throwable t) {
                Log.w(TAG, "preferred device", t);
            }
        }
    }

    /** One line for the UI: what the choice resolves to right now. */
    public static String status() {
        AudioDeviceInfo w = wanted();
        if (mode == AUTO) return "System default";
        if (w == null) return mode == BLUETOOTH ? "Waiting for wireless headphones. Music starts when they connect" : "Not available on this phone";
        String n = w.getProductName() == null ? "" : w.getProductName().toString();
        return mode == BLUETOOTH ? "Playing on " + n : mode == EARPIECE ? "Playing on the earpiece (call volume)" : "Playing on the loudspeaker";
    }

    /** What the player is actually routed to (for the UI and for tests). */
    public static String routed() {
        MediaPlayer mp = cur;
        if (mp == null) return "";
        try {
            AudioDeviceInfo d = mp.getRoutedDevice();
            return d == null ? "" : d.getType() + ":" + d.getProductName();
        } catch (Throwable t) {
            return "";
        }
    }
}
