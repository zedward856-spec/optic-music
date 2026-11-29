package com.zedward.music;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Playback: MediaPlayer + MediaSession in a mediaPlayback foreground service. */
public final class PlayerService extends Service implements MediaPlayer.OnPreparedListener,
        MediaPlayer.OnCompletionListener, MediaPlayer.OnErrorListener, AudioManager.OnAudioFocusChangeListener {

    public interface Cmd { void run(PlayerService s); }

    static final String TAG = "OpticMusic";
    static final int NOTE_ID = 1;
    public static PlayerService I;
    public static Runnable onChange;          // set by the activity; called on the main thread
    private static Cmd pending;

    public final ArrayList<Song> queue = new ArrayList<>();
    private int[] order = new int[0];
    private int pos;
    public boolean shuffle;
    public int repeat;                        // 0 off, 1 all, 2 one
    public boolean playing;                   // what the user asked for (true while preparing too)

    private MediaPlayer mp;
    private boolean prepared, counted, resumeOnFocus, noisyOn, foreground;
    private long seekOnPrep;
    private int errors;
    private MediaSession session;
    private AudioManager am;
    private AudioFocusRequest focusReq;
    private NoisyReceiver noisy;
    private Bitmap art, sysArt;
    private long artFor = -1;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable saver = this::tick;

    /** Run a command on the service, starting it first if needed (caller must be in the foreground). */
    public static void with(Context c, Cmd cmd) {
        if (I != null) cmd.run(I);
        else {
            pending = cmd;
            c.startService(new Intent(c, PlayerService.class));
        }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        I = this;
        Ui.init(this);
        Store.init(this);
        if (!Library.loaded) Library.load(this);
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        focusReq = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs()).setOnAudioFocusChangeListener(this, h).build();
        noisy = new NoisyReceiver();
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel("playback", "Playback", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);

        session = new MediaSession(this, "OpticMusic");
        session.setCallback(new SessionCb(this), h);
        session.setSessionActivity(openApp());
        ComponentName mbr = new ComponentName(this, MediaButtonReceiver.class);
        if (Build.VERSION.SDK_INT >= 31) session.setMediaButtonBroadcastReceiver(mbr);
        else session.setMediaButtonReceiver(PendingIntent.getBroadcast(this, 0,
                new Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(mbr), PendingIntent.FLAG_IMMUTABLE));
        restore();
        session.setActive(true);
    }

    private static AudioAttributes attrs() {
        return new AudioAttributes.Builder().setUsage(Output.earpiece() ? AudioAttributes.USAGE_VOICE_COMMUNICATION : AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    }

    private PendingIntent openApp() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).putExtra("now", true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        String a = i == null ? null : i.getAction();
        if (i != null && i.getBooleanExtra("fg", false)) goForeground();   // started with startForegroundService
        if (pending != null) { Cmd c = pending; pending = null; c.run(this); }
        if ("toggle".equals(a)) toggle();
        else if ("next".equals(a)) next(true);
        else if ("prev".equals(a)) prev();
        else if ("stop".equals(a)) stopPlayback();
        else if ("shuffle".equals(a)) setShuffle(!shuffle);
        else if ("like".equals(a)) toggleLike();
        else if ("key".equals(a)) {
            KeyEvent k = i.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
            if (k != null && k.getAction() == KeyEvent.ACTION_DOWN) key(k.getKeyCode());
        }
        if (!playing && foreground) leaveForeground(current() == null);
        return START_NOT_STICKY;
    }

    private void key(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_MEDIA_PLAY: play(); break;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: pause(); break;
            case KeyEvent.KEYCODE_HEADSETHOOK:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: toggle(); break;
            case KeyEvent.KEYCODE_MEDIA_NEXT: next(true); break;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: prev(); break;
            case KeyEvent.KEYCODE_MEDIA_STOP: stopPlayback(); break;
        }
    }

    // ---------------------------------------------------------------- queue

    /** The next n songs in play order (for the big widget). */
    public java.util.List<Song> upNext(int n) {
        java.util.ArrayList<Song> out = new java.util.ArrayList<>();
        for (int i = 1; i <= n && order.length > 0; i++) {
            int k = pos + i;
            if (k >= order.length) { if (repeat != 1) break; k %= order.length; }
            out.add(queue.get(order[k]));
        }
        return out;
    }

    public Song current() { return pos >= 0 && pos < order.length ? queue.get(order[pos]) : null; }

    /** Start a list at a given song (index < 0: first, or a random one when shuffling). */
    public void playQueue(List<Song> songs, int index, boolean shuffleOn) {
        if (songs.isEmpty()) return;
        queue.clear();
        queue.addAll(songs);
        shuffle = shuffleOn;
        if (index < 0) index = shuffle ? new Random().nextInt(queue.size()) : 0;
        buildOrder(index);
        Store.saveQueue(queue);
        errors = 0;
        load(true, 0);
    }

    private void buildOrder(int currentIndex) {
        int n = queue.size();
        order = new int[n];
        for (int k = 0; k < n; k++) order[k] = k;
        if (shuffle && n > 1) {
            Random r = new Random();
            for (int k = n - 1; k > 0; k--) { int j = r.nextInt(k + 1); int t = order[k]; order[k] = order[j]; order[j] = t; }
            for (int k = 0; k < n; k++) if (order[k] == currentIndex) { order[k] = order[0]; order[0] = currentIndex; break; }
            pos = 0;
        } else pos = Math.max(0, Math.min(n - 1, currentIndex));
    }

    public void setShuffle(boolean on) {
        shuffle = on;
        if (order.length > 0) buildOrder(order[pos]);
        save();
        publish();
    }

    public void cycleRepeat() { repeat = (repeat + 1) % 3; save(); publish(); }

    public void toggleLike() {
        Song s = current();
        if (s == null) return;
        Store.toggleLike(s);
        publish();
    }

    // ---------------------------------------------------------------- transport

    private void load(boolean autoplay, long seekMs) {
        Song s = current();
        if (s == null) return;
        if (mp != null) {
            if (xNext && prepared && mp.isPlaying()) fadeOut(mp);   // crossfade: the old song fades out under the new one
            else mp.release();
            mp = null;
        }
        xNext = false;
        outKey = Output.key();
        prepared = false;
        counted = false;
        seekOnPrep = seekMs;
        playing = autoplay;
        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(attrs());
            Output.init(this);
            Output.bind(mp);
            mp.setAudioSessionId(Eq.session(this));   // one session for every song: the EQ / effects stay on it
            mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            mp.setOnPreparedListener(this);
            mp.setOnCompletionListener(this);
            mp.setOnErrorListener(this);
            mp.setDataSource(this, s.uri());
            mp.prepareAsync();
        } catch (Exception e) {
            Log.w(TAG, "load " + s.path, e);
            onError(mp, 0, 0);
            return;
        }
        if (autoplay) goForeground();
        loadArt(s);
        save();
        publish();
    }

    @Override public void onPrepared(MediaPlayer m) {
        if (m != mp) return;
        prepared = true;
        errors = 0;
        if (seekOnPrep > 0) mp.seekTo(seekOnPrep, MediaPlayer.SEEK_CLOSEST);
        if (playing) startNow(); else publish();
    }

    private String outKey = "";
    private boolean waitOut;                  // playing was asked for but the chosen output isn't there yet

    /** The output choice changed or headphones came / went: restart on the new route, hold, or resume. */
    public void outputChanged() {
        if (mp == null || current() == null) return;
        if (Output.blocked()) {
            if (playing) { waitOut = true; pauseKeepFocus(); }
            return;
        }
        boolean differs = !Output.key().equals(outKey);
        if (waitOut) {
            waitOut = false;
            if (differs || !prepared) load(true, prepared ? mp.getCurrentPosition() : seekOnPrep);
            else play();
            return;
        }
        if (differs && prepared) load(playing, mp.getCurrentPosition());
    }

    /** Tell visualizers / EQ apps (Edge Bars) which audio session we play on: call-type audio (earpiece) isn't in the global mix. */
    private void announceSession(boolean open) {
        try {
            Intent i = new Intent(open ? android.media.audiofx.AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION
                    : android.media.audiofx.AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
            i.putExtra(android.media.audiofx.AudioEffect.EXTRA_AUDIO_SESSION, Eq.session(this));
            i.putExtra(android.media.audiofx.AudioEffect.EXTRA_PACKAGE_NAME, getPackageName());
            i.putExtra(android.media.audiofx.AudioEffect.EXTRA_CONTENT_TYPE, android.media.audiofx.AudioEffect.CONTENT_TYPE_MUSIC);
            sendBroadcast(i);
        } catch (Throwable ignored) {
        }
    }

    private void startNow() {
        if (Output.blocked()) {
            waitOut = true;
            playing = false;
            publish();
            return;
        }
        if (am.requestAudioFocus(focusReq) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            playing = false;
            publish();
            return;
        }
        if (fading != null) mp.setVolume(0f, 0f);  // fading in: fadeStep raises it
        mp.start();
        playing = true;
        announceSession(true);
        h.removeCallbacks(xWatch);
        h.post(xWatch);
        Eq.attach(mp);                             // reverb send + speed / pitch (only possible while playing)
        if (!noisyOn) {
            IntentFilter f = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(noisy, f, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(noisy, f);
            noisyOn = true;
        }
        Song s = current();
        if (!counted && s != null) { counted = true; Store.played(s); }
        goForeground();
        h.removeCallbacks(saver);
        h.postDelayed(saver, 10000);
        publish();
    }

    public void play() {
        if (current() == null) return;
        resumeOnFocus = false;
        if (mp == null) { load(true, seekOnPrep); return; }
        playing = true;
        if (prepared) startNow(); else publish();
    }

    public void pause() { waitOut = false; resumeOnFocus = false; pauseKeepFocus(); am.abandonAudioFocusRequest(focusReq); }

    private void pauseKeepFocus() {
        endFade();
        if (mp != null && prepared && mp.isPlaying()) mp.pause();
        playing = false;
        announceSession(false);
        if (noisyOn) { unregisterReceiver(noisy); noisyOn = false; }
        h.removeCallbacks(saver);
        save();
        publish();
        leaveForeground(false);
    }

    public void toggle() { if (playing) pause(); else play(); }

    // ---------------------------------------------------------------- crossfade

    private MediaPlayer fading;                 // the previous song, fading out
    private long fadeStart;
    private int fadeMs;
    private boolean xNext;                      // the next load() is a crossfade
    private long xFor = -1;                     // the song a crossfade was already started from

    /** While playing: when the song is within the crossfade time of its end, start the next one now. */
    private final Runnable xWatch = new XWatch(this);

    void checkCrossfade() {
        if (!playing || mp == null || !prepared || Eq.crossfade <= 0 || repeat == 2 || fading != null) return;
        Song s = current();
        if (s == null || s.id == xFor) return;
        boolean hasNext = pos + 1 < order.length || repeat == 1;
        if (!hasNext) return;
        long left;
        try { left = mp.getDuration() - mp.getCurrentPosition(); } catch (Exception e) { return; }
        if (left > Eq.crossfade * 1000L || left < 300) return;
        xFor = s.id;
        xNext = true;
        next(false);
    }

    void postXWatch() { if (playing) h.postDelayed(xWatch, 200); }

    private void fadeOut(MediaPlayer old) {
        if (fading != null) fading.release();
        fading = old;
        fading.setOnCompletionListener(null);
        fadeStart = android.os.SystemClock.uptimeMillis();
        fadeMs = Math.max(500, Eq.crossfade * 1000);
        h.removeCallbacks(fadeStep);
        h.post(fadeStep);
    }

    private final Runnable fadeStep = new FadeStep(this);

    /** One step of the crossfade (equal-power: the sum sounds steady). Returns false when done. */
    boolean stepFade() {
        if (fading == null) return false;
        float t = Math.min(1f, (android.os.SystemClock.uptimeMillis() - fadeStart) / (float) fadeMs);
        float out = (float) Math.cos(t * Math.PI / 2), in = (float) Math.sin(t * Math.PI / 2);
        try { fading.setVolume(out, out); } catch (Exception ignored) {}
        try { if (mp != null && prepared) mp.setVolume(in, in); } catch (Exception ignored) {}
        if (t >= 1f) { endFade(); return false; }
        return true;
    }

    void postFade() { h.postDelayed(fadeStep, 40); }

    private void endFade() {
        h.removeCallbacks(fadeStep);
        if (fading != null) { try { fading.release(); } catch (Exception ignored) {} fading = null; }
        try { if (mp != null && prepared) mp.setVolume(1f, 1f); } catch (Exception ignored) {}
    }

    public void next(boolean user) {
        if (order.length == 0) return;
        if (!user && repeat == 2) { load(true, 0); return; }
        boolean keep = playing || !user;
        if (pos + 1 < order.length) { pos++; load(keep, 0); }
        else if (user || repeat == 1) {
            if (shuffle && order.length > 1) { buildOrder(order[pos]); pos = 1; } else pos = 0;
            load(keep, 0);
        } else { pos = 0; load(false, 0); am.abandonAudioFocusRequest(focusReq); leaveForeground(false); }
    }

    public void prev() {
        if (order.length == 0) return;
        if (position() > 3000) { seek(0); return; }
        pos = pos > 0 ? pos - 1 : order.length - 1;
        load(playing, 0);
    }

    public void seek(long ms) {
        if (mp != null && prepared) mp.seekTo(ms, MediaPlayer.SEEK_CLOSEST); else seekOnPrep = ms;
        publish();
    }

    public long position() {
        try { return mp != null && prepared ? mp.getCurrentPosition() : seekOnPrep; } catch (Exception e) { return 0; }
    }

    public long duration() {
        Song s = current();
        try { return mp != null && prepared ? mp.getDuration() : s == null ? 0 : s.duration; } catch (Exception e) { return 0; }
    }

    public void stopPlayback() {
        pause();
        leaveForeground(true);
    }

    @Override public void onCompletion(MediaPlayer m) { if (m == mp && prepared) next(false); }

    @Override public boolean onError(MediaPlayer m, int what, int extra) {
        Log.w(TAG, "player error " + what + "/" + extra);
        prepared = false;
        if (mp != null) { mp.release(); mp = null; }
        if (playing && ++errors < 4 && order.length > 1) { pos = (pos + 1) % order.length; load(true, 0); }
        else { playing = false; publish(); leaveForeground(false); }
        return true;
    }

    @Override public void onAudioFocusChange(int change) {
        if (change == AudioManager.AUDIOFOCUS_LOSS) pause();
        else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            boolean was = playing;
            pauseKeepFocus();
            resumeOnFocus = was;
        } else if (change == AudioManager.AUDIOFOCUS_GAIN && resumeOnFocus) play();
    }

    // ---------------------------------------------------------------- state out

    private void tick() {
        if (!playing) return;
        save();
        h.postDelayed(saver, 10000);
    }

    private void save() {
        if (order.length == 0) return;
        Store.prefs().edit().putInt("index", order[pos]).putLong("position", position())
                .putBoolean("shuffle", shuffle).putInt("repeat", repeat).apply();
    }

    private void restore() {
        SharedPreferences p = Store.prefs();
        shuffle = p.getBoolean("shuffle", false);
        repeat = p.getInt("repeat", 0);
        queue.addAll(Store.loadQueue());
        if (queue.isEmpty()) return;
        buildOrder(Math.min(p.getInt("index", 0), queue.size() - 1));
        seekOnPrep = p.getLong("position", 0);
        loadArt(current());
        publish();
    }

    private void loadArt(Song s) {
        if (s.id == artFor && art != null) return;
        new Thread(() -> {
            Bitmap b = Art.get(this, s);
            Bitmap sys = Art.forSystem(b, Art.isOwn(s) && Store.prefs().getBoolean("lock_cover", false));
            h.post(() -> {
                if (current() != s) return;
                art = b;
                sysArt = sys;
                artFor = s.id;
                publish();
            });
        }).start();
    }

    /** The "cover on lock-screen card" setting changed: rebuild what the system is given. */
    public void reloadArt() { artFor = -1; Song s = current(); if (s != null) loadArt(s); }

    public Bitmap art() { Song s = current(); return s != null && s.id == artFor ? art : null; }

    /** Push the current state to the session, the notification and the activity. */
    public void publish() {
        Song s = current();
        if (s != null) {
            MediaMetadata.Builder m = new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, String.valueOf(s.id))
                    .putString(MediaMetadata.METADATA_KEY_TITLE, s.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, s.artistLine())
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, Meta.albumLine(s))
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, duration());
            Bitmap b = art() == null ? null : sysArt;
            if (b != null) m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, b);
            session.setMetadata(m.build());
            boolean liked = Store.isLiked(s);
            PlaybackState.Builder st = new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                            | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                            | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_STOP)
                    .setState(playing ? (prepared ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_BUFFERING)
                            : PlaybackState.STATE_PAUSED, position(), playing && prepared ? 1f : 0f)
                    .addCustomAction(new PlaybackState.CustomAction.Builder("like", liked ? "Unlike" : "Like",
                            liked ? R.drawable.ic_heart_on : R.drawable.ic_heart).build())
                    .addCustomAction(new PlaybackState.CustomAction.Builder("shuffle", shuffle ? "Shuffle on" : "Shuffle off",
                            shuffle ? R.drawable.ic_shuffle_on : R.drawable.ic_shuffle).build());
            session.setPlaybackState(st.build());
            if (foreground || playing) getSystemService(NotificationManager.class).notify(NOTE_ID, note());
        }
        if (s != null) Store.prefs().edit().putString("w_title", s.title).putString("w_artist", s.artistLine())
                .putString("w_album", Meta.albumLine(s)).putLong("w_dur", duration()).apply();
        Widgets.update(this);
        h.removeCallbacks(widgetTick);
        if (playing && Widgets.hasLarge(this)) h.postDelayed(widgetTick, tickDelay());
        if (onChange != null) onChange.run();
    }

    // the big widget's time and progress line move once per second while music plays, on the second boundary
    private long tickDelay() {
        float sp = Math.max(0.5f, Eq.speed);
        return Math.max(150, (long) ((1000 - position() % 1000) / sp) + 40);
    }

    private final Runnable widgetTick = this::widgetTick;

    private void widgetTick() {
        if (!playing) return;
        Widgets.update(this);
        h.postDelayed(widgetTick, tickDelay());
    }

    private PendingIntent svc(String action, int rc) {
        return PendingIntent.getService(this, rc, new Intent(this, PlayerService.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification.Action act(int icon, String title, String action, int rc) {
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), title, svc(action, rc)).build();
    }

    private Notification note() {
        Song s = current();
        Notification.Builder b = new Notification.Builder(this, "playback")
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(s == null ? "Optic Music" : s.title)
                .setContentText(s == null ? "" : s.artistLine())
                .setContentIntent(openApp())
                .setDeleteIntent(svc("stop", 4))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setOngoing(playing)
                .addAction(act(R.drawable.ic_prev, "Previous", "prev", 1))
                .addAction(act(playing ? R.drawable.ic_pause : R.drawable.ic_play, playing ? "Pause" : "Play", "toggle", 2))
                .addAction(act(R.drawable.ic_next, "Next", "next", 3))
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2));
        if (art() != null && sysArt != null) b.setLargeIcon(sysArt);
        return b.build();
    }

    private void goForeground() {
        try {
            if (Build.VERSION.SDK_INT >= 29)
                startForeground(NOTE_ID, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(NOTE_ID, note());
            foreground = true;
        } catch (Exception e) {
            Log.w(TAG, "startForeground refused", e);
        }
    }

    private void leaveForeground(boolean removeNote) {
        stopForeground(removeNote ? STOP_FOREGROUND_REMOVE : STOP_FOREGROUND_DETACH);
        foreground = false;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (removeNote) nm.cancel(NOTE_ID);
        else if (current() != null) nm.notify(NOTE_ID, note());
    }

    @Override public void onTaskRemoved(Intent root) {
        if (!playing) { save(); stopSelf(); }
    }

    @Override public void onDestroy() {
        endFade();
        h.removeCallbacks(xWatch);
        save();
        h.removeCallbacksAndMessages(null);
        if (noisyOn) unregisterReceiver(noisy);
        if (mp != null) mp.release();
        Output.release();
        am.abandonAudioFocusRequest(focusReq);
        session.setActive(false);
        session.release();
        I = null;
        super.onDestroy();
    }
}
