package com.zedward.music;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.audiofx.BassBoost;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.LoudnessEnhancer;
import android.media.audiofx.EnvironmentalReverb;
import android.media.audiofx.PresetReverb;
import android.media.audiofx.Virtualizer;
import android.util.Log;

/**
 * The sound engine behind the EQ panel. All players share one audio session, so the effects stay put
 * from song to song:
 *  - DynamicsProcessing: preamp, 10-band graphic EQ (31 Hz .. 16 kHz), 3-band compressor, limiter
 *  - BassBoost, Virtualizer (3D width), LoudnessEnhancer
 *  - PresetReverb as an aux send (room type + mix)
 *  - speed / pitch (PlaybackParams), for slowed / nightcore versions on the fly
 * Settings live in the "eq" prefs. Every effect is optional: a phone without one just skips it.
 */
public final class Eq {
    static final String TAG = "OpticMusic";
    public static final float[] FREQ = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    public static final String[] ROOMS = {"OFF", "SMALL ROOM", "MEDIUM ROOM", "LARGE ROOM", "MEDIUM HALL", "LARGE HALL", "PLATE"};
    public static final String[] PRESETS = {"FLAT", "BASS", "PHONK", "VOCAL", "TREBLE", "NIGHT", "LOUD"};
    private static final float[][] PRESET_GAINS = {
            {0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            {7, 6, 4, 2, 0, 0, 0, 0, 0, 0},
            {8, 7, 4, 0, -2, -1, 1, 3, 4, 3},
            {-3, -2, -1, 1, 3, 4, 4, 3, 1, 0},
            {0, 0, 0, 0, 0, 1, 3, 5, 6, 6},
            {2, 2, 1, 0, -1, -1, -2, -3, -4, -5},
            {5, 4, 2, 0, -1, 0, 1, 3, 4, 4}};

    // ---- settings
    public static boolean on = true, comp, limiter = true;
    public static final float[] gain = new float[10];     // dB, -12..12
    public static float preamp;                           // dB, -12..12
    public static int bass, width, loud;                  // 0..1000
    public static int room;                               // index in ROOMS
    public static float mix = 0.6f;                       // reverb send 0..1
    public static float size = 0.5f, tone = 0.5f, pre = 0.2f;   // reverb: tail length, brightness, pre-delay (0..1)
    // the rooms as starting points for size / tone / pre-delay (OFF first)
    private static final float[][] ROOM_SET = {{0.5f, 0.5f, 0.2f}, {0.12f, 0.7f, 0.05f}, {0.28f, 0.6f, 0.12f},
            {0.45f, 0.5f, 0.2f}, {0.6f, 0.45f, 0.3f}, {0.8f, 0.4f, 0.4f}, {0.35f, 0.85f, 0.02f}};

    public static void roomPreset(int k) {
        room = k;
        if (k > 0) { size = ROOM_SET[k][0]; tone = ROOM_SET[k][1]; pre = ROOM_SET[k][2]; }
    }
    public static float speed = 1f, pitch = 1f;           // 0.5 .. 1.5
    public static boolean level;                          // volume levelling (after the EQ, so a custom curve still counts)
    public static int crossfade;                          // seconds, 0 = off

    private static int session;
    private static DynamicsProcessing dp;
    private static BassBoost bb;
    private static Virtualizer virt;
    private static LoudnessEnhancer le;
    private static PresetReverb rev;                       // fallback if the phone has no environmental reverb
    private static EnvironmentalReverb env;
    private static MediaPlayer player;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("eq", Context.MODE_PRIVATE); }

    public static void load(Context c) {
        SharedPreferences p = prefs(c);
        on = p.getBoolean("on", true);
        comp = p.getBoolean("comp", false);
        limiter = p.getBoolean("limiter", true);
        for (int i = 0; i < 10; i++) gain[i] = p.getFloat("g" + i, 0);
        preamp = p.getFloat("pre", 0);
        bass = p.getInt("bass", 0);
        width = p.getInt("width", 0);
        loud = p.getInt("loud", 0);
        room = p.getInt("room", 0);
        mix = p.getFloat("mix", 0.6f);
        size = p.getFloat("size", 0.5f);
        tone = p.getFloat("tone", 0.5f);
        pre = p.getFloat("prd", 0.2f);
        speed = p.getFloat("speed", 1f);
        pitch = p.getFloat("pitch", 1f);
        level = p.getBoolean("level", false);
        crossfade = p.getInt("xfade", 0);
    }

    public static void save(Context c) {
        SharedPreferences.Editor e = prefs(c).edit();
        e.putBoolean("on", on).putBoolean("comp", comp).putBoolean("limiter", limiter);
        for (int i = 0; i < 10; i++) e.putFloat("g" + i, gain[i]);
        e.putFloat("pre", preamp).putInt("bass", bass).putInt("width", width).putInt("loud", loud)
                .putInt("room", room).putFloat("mix", mix).putFloat("size", size).putFloat("tone", tone).putFloat("prd", pre).putFloat("speed", speed).putFloat("pitch", pitch)
                .putBoolean("level", level).putInt("xfade", crossfade).apply();
    }

    public static void preset(int k) { System.arraycopy(PRESET_GAINS[k], 0, gain, 0, 10); }

    /** One audio session for every player, created on first use. */
    public static int session(Context c) {
        if (session == 0) {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            session = am.generateAudioSessionId();
            load(c);
            build();
        }
        return session;
    }

    private static void build() {
        try {
            DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                    true, 10, true, 3, false, 0, true).setPreferredFrameDuration(10).build();
            dp = new DynamicsProcessing(0, session, cfg);
        } catch (Throwable t) { dp = null; Log.w(TAG, "eq: no DynamicsProcessing", t); }
        try { bb = new BassBoost(0, session); } catch (Throwable t) { bb = null; }
        try { virt = new Virtualizer(0, session); } catch (Throwable t) { virt = null; }
        try { le = new LoudnessEnhancer(session); } catch (Throwable t) { le = null; }
        try { env = new EnvironmentalReverb(0, 0); } catch (Throwable t) { env = null; Log.w(TAG, "eq: no environmental reverb", t); }
        if (env == null) try { rev = new PresetReverb(0, 0); } catch (Throwable t) { rev = null; Log.w(TAG, "eq: no reverb", t); }
        apply();
    }

    /** Push the current settings into the effects (and the playing song's speed / pitch). */
    public static void apply() {
        if (session == 0) return;
        try {
            if (dp != null) {
                dp.setInputGainAllChannelsTo(on ? preamp : 0);
                DynamicsProcessing.Eq eq = new DynamicsProcessing.Eq(true, on, 10);
                for (int i = 0; i < 10; i++) {
                    float edge = i == 9 ? 20000f : (float) Math.sqrt(FREQ[i] * FREQ[i + 1]);
                    eq.setBand(i, new DynamicsProcessing.EqBand(true, edge, on ? gain[i] : 0));
                }
                dp.setPreEqAllChannelsTo(eq);
                // compressor stage (after the EQ): levelling = slow, strong compression with make-up gain, so quiet
                // and loud rips come out about equally loud; otherwise the gentler "compressor" switch
                boolean lv = on && level;
                DynamicsProcessing.Mbc mbc = new DynamicsProcessing.Mbc(true, lv || (on && comp), 3);
                float[] cut = {200, 2500, 20000};
                for (int i = 0; i < 3; i++)
                    // attack, release, ratio, threshold, knee, noise gate, expander ratio, pre gain, post gain
                    mbc.setBand(i, lv ? new DynamicsProcessing.MbcBand(true, cut[i], 8, 400, 4f, -32, 10, -70, 1, 0, 10)
                                      : new DynamicsProcessing.MbcBand(true, cut[i], 3, 90, 3f, -26, 6, -90, 1, 0, 3));
                dp.setMbcAllChannelsTo(mbc);
                // the limiter always guards levelling's make-up gain
                dp.setLimiterAllChannelsTo(new DynamicsProcessing.Limiter(true, on && (limiter || lv), 0, 1, 60, 10, -1, 0));
                dp.setEnabled(true);
            }
            if (bb != null) { bb.setStrength((short) (on ? bass : 0)); bb.setEnabled(on && bass > 0); }
            if (virt != null) { virt.setStrength((short) (on ? width : 0)); virt.setEnabled(on && width > 0); }
            if (le != null) { le.setTargetGain(on ? loud : 0); le.setEnabled(on && loud > 0); }
            boolean r = on && room > 0;
            if (env != null) {
                if (r) {
                    env.setDecayTime((int) (300 + size * size * 7700));          // 0.3 s room .. 8 s hall
                    env.setDecayHFRatio((short) (250 + tone * 1500));            // dark .. bright tail
                    env.setRoomHFLevel((short) (-2500 + tone * 2500));
                    env.setDensity((short) 1000);
                    env.setDiffusion((short) 1000);
                    env.setReflectionsDelay((int) (pre * 60));
                    env.setReflectionsLevel((short) -600);
                    env.setReverbDelay((int) (5 + pre * 90));
                    env.setReverbLevel((short) 600);                             // clearly audible
                    env.setRoomLevel((short) 0);
                }
                env.setEnabled(r);
            } else if (rev != null) {
                if (r) rev.setPreset((short) room);
                rev.setEnabled(r);
            }
            Log.d(TAG, "eq reverb room=" + room + " on=" + r + " env=" + (env != null) + " size=" + size);
        } catch (Throwable t) {
            Log.w(TAG, "eq apply", t);
        }
        attach(player);
    }

    /** A new player: hook it to the reverb send and give it the speed / pitch. Call once it is prepared. */
    public static void attach(MediaPlayer mp) {
        player = mp;
        if (mp == null) return;
        try {
            int id = env != null ? env.getId() : rev != null ? rev.getId() : 0;
            if (id != 0 && on && room > 0) {
                mp.attachAuxEffect(id);
                mp.setAuxEffectSendLevel(mix);
            } else mp.attachAuxEffect(0);
        } catch (Throwable t) { Log.w(TAG, "eq aux", t); }
        params(mp);
    }

    /** Speed / pitch. Setting these on a paused player would start it, so only while it plays. */
    public static void params(MediaPlayer mp) {
        if (mp == null) return;
        try {
            if (!mp.isPlaying()) return;
            float sp = on ? speed : 1f, pt = on ? pitch : 1f;
            PlaybackParams p = mp.getPlaybackParams();
            if (Math.abs(p.getSpeed() - sp) > 0.001f || Math.abs(p.getPitch() - pt) > 0.001f)
                mp.setPlaybackParams(p.setSpeed(sp).setPitch(pt));
        } catch (Throwable t) { Log.w(TAG, "eq params", t); }
    }
}
