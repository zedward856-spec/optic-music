package com.zedward.music;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.TextView;

public final class Ui {
    public static final int WHITE = 0xFFFFFFFF, DIM = 0xFF8A8A8A, FAINT = 0xFF2A2A2A, LINE = 0xFF1C1C1C;
    private static Typeface mono, head;
    private static float d = 3;

    public static void init(Context c) {
        d = c.getResources().getDisplayMetrics().density;
        if (mono == null) {
            mono = Typeface.createFromAsset(c.getAssets(), "fonts/ShareTechMono.ttf");
            head = Typeface.createFromAsset(c.getAssets(), "fonts/Orbitron.ttf");
        }
    }

    public static Typeface mono() { return mono; }
    public static Typeface head() { return head; }
    public static int dp(float v) { return Math.round(v * d); }

    public static TextView text(Context c, String s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (tf != null) t.setTypeface(tf);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** Outlined (or filled white) pill label. */
    public static TextView pill(Context c, String s) {
        TextView t = text(c, s, 12, WHITE, mono);
        t.setLetterSpacing(0.12f);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(8), dp(16), dp(8));
        setPill(t, false);
        Press.on(t);
        return t;
    }

    public static void setPill(TextView t, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(40));
        if (on) { g.setColor(WHITE); t.setBackground(g); }
        else t.setBackground(Glass.clear(-1));      // liquid glass pill
        t.setTextColor(on ? 0xFF000000 : WHITE);
    }

    public static ImageView icon(Context c, int res, int sizeDp, int padDp) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setColorFilter(WHITE);
        int p = dp(padDp);
        v.setPadding(p, p, p, p);
        v.setMinimumWidth(dp(sizeDp));
        v.setMinimumHeight(dp(sizeDp));
        return v;
    }

    public static String time(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format("%d:%02d", s / 60, s % 60);
    }
}
