package com.zedward.music;

import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;

/** Headphones connecting / leaving: re-aim the player. */
final class DevWatch extends AudioDeviceCallback {
    @Override public void onAudioDevicesAdded(AudioDeviceInfo[] d) { Output.changed(); }
    @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] d) { Output.changed(); }
}
