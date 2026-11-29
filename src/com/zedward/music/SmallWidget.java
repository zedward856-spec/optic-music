package com.zedward.music;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;

/** Home screen player widget (2 x 2); drawn by {@link Widgets}. */
public final class SmallWidget extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { Widgets.update(c); }
}
