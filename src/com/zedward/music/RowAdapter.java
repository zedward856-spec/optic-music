package com.zedward.music;

import android.content.Context;
import android.graphics.drawable.InsetDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;

public final class RowAdapter extends BaseAdapter {
    public interface Host { void playAll(boolean shuffle); }

    public final ArrayList<Row> rows = new ArrayList<>();
    public long currentId = -1;
    private final Context c;
    private final Host host;

    public RowAdapter(Context c, Host host) { this.c = c; this.host = host; }

    @Override public int getCount() { return rows.size(); }
    @Override public Object getItem(int i) { return rows.get(i); }
    @Override public long getItemId(int i) { return i; }
    @Override public int getViewTypeCount() { return 4; }
    @Override public int getItemViewType(int i) { return rows.get(i).type; }
    @Override public boolean isEnabled(int i) { int t = rows.get(i).type; return t == Row.FOLDER || t == Row.SONG; }

    @Override public View getView(int i, View v, ViewGroup parent) {
        Row r = rows.get(i);
        if (r.type == Row.ACTIONS) {
            if (v == null) {
                LinearLayout l = new LinearLayout(c);
                l.setPadding(Ui.dp(20), Ui.dp(6), Ui.dp(20), Ui.dp(12));
                TextView a = Ui.pill(c, "PLAY ALL"), b = Ui.pill(c, "SHUFFLE");
                Ui.setPill(a, true);
                a.setOnClickListener(x -> host.playAll(false));
                b.setOnClickListener(x -> host.playAll(true));
                l.addView(a);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.leftMargin = Ui.dp(10);
                l.addView(b, lp);
                TextView n = Ui.text(c, "", 11, Ui.DIM, Ui.mono());
                n.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
                l.addView(n, new LinearLayout.LayoutParams(0, -1, 1));
                v = l;
            }
            ((TextView) ((LinearLayout) v).getChildAt(2)).setText(r.sub);
            return v;
        }
        if (r.type == Row.EMPTY) {
            if (v == null) {
                TextView t = Ui.text(c, "", 12, Ui.DIM, Ui.mono());
                t.setSingleLine(false);
                t.setLineSpacing(Ui.dp(4), 1f);
                t.setPadding(Ui.dp(24), Ui.dp(48), Ui.dp(24), Ui.dp(24));
                v = t;
            }
            ((TextView) v).setText(r.title);
            return v;
        }
        if (v == null) {
            LinearLayout l = new LinearLayout(c);
            l.setGravity(Gravity.CENTER_VERTICAL);
            l.setPadding(0, Ui.dp(11), Ui.dp(20), Ui.dp(11));
            View bar = new View(c);
            bar.setBackgroundColor(Ui.WHITE);
            l.addView(bar, new LinearLayout.LayoutParams(Ui.dp(3), Ui.dp(30)));
            // small cover for songs (child 1)
            ImageView th = new ImageView(c);
            th.setScaleType(ImageView.ScaleType.CENTER_CROP);
            android.graphics.drawable.GradientDrawable tb = new android.graphics.drawable.GradientDrawable();
            tb.setColor(0xFF141414);
            tb.setCornerRadius(Ui.dp(6));
            th.setBackground(tb);
            th.setClipToOutline(true);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(Ui.dp(42), Ui.dp(42));
            tp.leftMargin = Ui.dp(13);
            l.addView(th, tp);
            ImageView ic = Ui.icon(c, R.drawable.ic_folder, 24, 0);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Ui.dp(24), Ui.dp(24));
            ip.leftMargin = Ui.dp(17);
            l.addView(ic, ip);
            LinearLayout col = new LinearLayout(c);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(Ui.text(c, "", 15, Ui.WHITE, null));
            TextView sub = Ui.text(c, "", 11, Ui.DIM, Ui.mono());
            sub.setPadding(0, Ui.dp(3), 0, 0);
            col.addView(sub);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
            cp.leftMargin = Ui.dp(17);
            l.addView(col, cp);
            v = l;
        }
        LinearLayout l = (LinearLayout) v;
        boolean cur = r.type == Row.SONG && r.song.id == currentId;
        l.getChildAt(0).setVisibility(View.INVISIBLE);   // (the old white marker; the glass card shows the song now)
        // the song that is playing sits on a liquid glass card
        if (cur) {
            Object g = l.getTag();
            if (g == null) { g = new InsetDrawable(Glass.clear(18), Ui.dp(10), Ui.dp(3), Ui.dp(10), Ui.dp(3)); l.setTag(g); }
            l.setBackground((InsetDrawable) g);
            l.setPadding(0, Ui.dp(19), Ui.dp(20), Ui.dp(19));      // taller row, so the card has room around the text
        } else {
            l.setBackground(null);
            l.setPadding(0, Ui.dp(11), Ui.dp(20), Ui.dp(11));
        }
        ImageView th = (ImageView) l.getChildAt(1);
        th.setVisibility(r.type == Row.SONG ? View.VISIBLE : View.GONE);
        if (r.type == Row.SONG) Thumbs.into(c, th, r.song);
        l.getChildAt(2).setVisibility(r.type == Row.FOLDER ? View.VISIBLE : View.GONE);
        LinearLayout col = (LinearLayout) l.getChildAt(3);
        ((LinearLayout.LayoutParams) col.getLayoutParams()).leftMargin = Ui.dp(r.type == Row.SONG ? 12 : 17);
        TextView t = (TextView) col.getChildAt(0);
        t.setText(r.title);
        t.setTypeface(null, cur ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        ((TextView) col.getChildAt(1)).setText(r.sub);
        return v;
    }
}
