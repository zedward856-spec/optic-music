package com.zedward.music;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.view.KeyEvent;

/** A media button pressed while the service is not running: start it and hand the key over. */
public final class MediaButtonReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        KeyEvent k = i.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
        if (k == null || k.getAction() != KeyEvent.ACTION_DOWN) return;
        try {
            c.startForegroundService(new Intent(c, PlayerService.class).setAction("key")
                    .putExtra(Intent.EXTRA_KEY_EVENT, k).putExtra("fg", true));
        } catch (Exception e) {
            android.util.Log.w("OpticMusic", "media button start refused", e);
        }
    }
}
