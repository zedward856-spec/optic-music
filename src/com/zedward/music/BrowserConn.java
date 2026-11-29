package com.zedward.music;

import android.media.browse.MediaBrowser;

public final class BrowserConn extends MediaBrowser.ConnectionCallback {
    private final Import8Bit imp;
    public BrowserConn(Import8Bit imp) { this.imp = imp; }
    @Override public void onConnected() { imp.connected(); }
    @Override public void onConnectionFailed() { imp.failed("connection failed"); }
    @Override public void onConnectionSuspended() { imp.failed("connection lost"); }
}
