package com.zedward.music;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Headphones unplugged / Bluetooth gone: pause instead of blasting the speaker. */
public final class NoisyReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (PlayerService.I != null) PlayerService.I.pause();
    }
}
