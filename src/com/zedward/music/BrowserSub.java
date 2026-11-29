package com.zedward.music;

import android.media.browse.MediaBrowser;

import java.util.List;

public final class BrowserSub extends MediaBrowser.SubscriptionCallback {
    private final Import8Bit imp;
    private final String label;
    private final int depth;
    public BrowserSub(Import8Bit imp, String label, int depth) { this.imp = imp; this.label = label; this.depth = depth; }
    @Override public void onChildrenLoaded(String parentId, List<MediaBrowser.MediaItem> children) {
        imp.children(parentId, label, depth, children);
    }
    @Override public void onError(String parentId) { imp.error(parentId, label); }
}
