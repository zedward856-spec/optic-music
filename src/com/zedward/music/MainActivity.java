package com.zedward.music;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.animation.ValueAnimator;
import android.os.Bundle;
import android.view.animation.PathInterpolator;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** The whole UI: library (Folders / Liked / History) and the now-playing page. */
public final class MainActivity extends Activity implements RowAdapter.Host {
    static final int FOLDERS = 0, LIKED = 1, HISTORY = 2, ALL = 3;
    static final int[] PAGES = {FOLDERS, LIKED, ALL};          // swipe order: Files <- Liked -> All
    static final int REQ_PERM = 1, REQ_M3U = 2, REQ_DEL = 3;
    static final int SCRIM = 0x8C000000, NOW_SCRIM = 0x59000000;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable ticker = this::tick;
    private int tab;
    private String openFolder;
    private int folderScroll;
    private boolean nowOpen, peek, resumed;
    private List<Song> shown = new ArrayList<>();

    private LinearLayout listPage, nowPage, mini, tabsRow, topRow, timesRow, ctlRow, volRow;
    private SeekLine volSeek;
    private TextView upNext;
    private ImageView shuffleBtn, btnInfo, btnDel;
    private SpectrumView spectrum;

    private void spectrumOn() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        spectrum.attach(Eq.session(this));
    }

    private android.media.AudioManager audio() { return (android.media.AudioManager) getSystemService(AUDIO_SERVICE); }
    private TextView crumb, miniTitle, miniSub, nowTitle, nowArtist, timeA, timeB, nowFrom;
    private ImageView miniArt, miniPlay, nowArt, btnPlay, btnLike, btnShuffle, btnRepeat, backBtn;
    private ListView list;
    private RowAdapter adapter;
    private SeekLine seek;
    private Bitmap shownArt;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Store.init(this);
        tab = Store.prefs().getInt("tab", FOLDERS);
        sort = Store.prefs().getInt("sort", 0);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(SCRIM);           // a dark veil over the moving 2B wallpaper, for reading
        spectrum = new SpectrumView(this);        // the black spectrum on the right edge, behind everything else
        root.addView(spectrum, new FrameLayout.LayoutParams(-1, -1));
        // draw under the status / navigation bars too, so the veil and 2B run up behind the clock
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarContrastEnforced(false);
        getWindow().setNavigationBarContrastEnforced(false);
        buildList();
        buildNow();
        root.addView(listPage, new FrameLayout.LayoutParams(-1, -1));
        // behind the player page: its dark veil, then the glass sheet that grows out of the mini player's card
        nowScrim = new View(this);
        nowScrim.setBackgroundColor(NOW_SCRIM);
        nowScrim.setVisibility(View.INVISIBLE);
        root.addView(nowScrim, new FrameLayout.LayoutParams(-1, -1));
        sheet = new GlassSheet(this);
        sheet.setTint(0xA6000000);                // starts as dark as the mini card, deepens as it opens (morphAt)
        sheet.setVisibility(View.INVISIBLE);
        root.addView(sheet, new FrameLayout.LayoutParams(-1, -1));
        // the player is a floating glass card with a gap around it (the list shows, dimmed, around its edges)
        root.addView(nowPage, new FrameLayout.LayoutParams(-1, -1));
        nowScrim.setOnClickListener(v -> showNow(false));       // tap outside the card: minimise
        // nowPage and the sheet share the root's coordinates: keep the open card's glass on the card
        nowPage.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (nowOpen && morph == null && !dragging) sheet.set(l, t, r, bt, Ui.dp(CARD_R), CARD_EDGE);
        });
        buildEq(root);
        buildInfo(root);
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) nowPage.getLayoutParams();
            lp.height = FrameLayout.LayoutParams.WRAP_CONTENT;   // as tall as its content, no empty gaps
            lp.gravity = Gravity.BOTTOM;
            // the cards sit above the bars only: the keyboard must never squash or push them
            android.graphics.Insets bars = ins.getInsets(android.view.WindowInsets.Type.systemBars());
            boolean ime = ins.isVisible(android.view.WindowInsets.Type.ime());
            lp.setMargins(Ui.dp(10), bars.top + Ui.dp(10), Ui.dp(10), bars.bottom + Ui.dp(12));
            nowPage.setLayoutParams(lp);
            FrameLayout.LayoutParams el = (FrameLayout.LayoutParams) eqCard.getLayoutParams();
            el.setMargins(Ui.dp(10), bars.top + Ui.dp(40), Ui.dp(10), bars.bottom + Ui.dp(12));
            eqCard.setLayoutParams(el);
            FrameLayout.LayoutParams il = (FrameLayout.LayoutParams) infoCard.getLayoutParams();
            il.setMargins(Ui.dp(10), bars.top + Ui.dp(40), Ui.dp(10), bars.bottom + Ui.dp(12));
            infoCard.setLayoutParams(il);
            keyboard(ime);
            android.graphics.Insets imeIn = ins.getInsets(android.view.WindowInsets.Type.ime());
            if (topCard != null) topCard.setPadding(0, Ui.dp(26) + bars.top + Ui.dp(4), 0, Ui.dp(2));
            listPage.setPadding(0, 0, 0, Math.max(bars.bottom, imeIn.bottom));
            return ins;
        });
        setContentView(root);
        nowPage.setVisibility(View.INVISIBLE);    // INVISIBLE, not GONE: stays laid out, so the transition knows where things go
        if (hasAudioPerm()) loadLibrary();
        else requestPermissions(new String[]{audioPerm(), Manifest.permission.POST_NOTIFICATIONS}, REQ_PERM);
        handle(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handle(i); }

    private void handle(Intent i) {
        if (i == null) return;
        if (i.getBooleanExtra("now", false)) showNow(true);
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) return;
        // adb test hooks (debug builds only)
        if (i.hasExtra("peek")) { peek = i.getBooleanExtra("peek", false); applyLock(); }
        if (i.hasExtra("tab")) { tab = i.getIntExtra("tab", 0); openFolder = null; showNow(false); refresh(); }
        String cmd = i.getStringExtra("cmd");
        if (cmd == null) return;
        h.postDelayed(() -> test(cmd, i.getStringExtra("arg")), 1200);
    }

    private void test(String cmd, String arg) {
        if ("import8bit".equals(cmd)) new Import8Bit(this, this::toast).start();
        else if ("folder".equals(cmd)) { for (String f : Library.folders.keySet()) if (f.endsWith(arg)) { tab = FOLDERS; openFolder = f; refresh(); } }
        else if ("play".equals(cmd)) { refresh(); if (!shown.isEmpty()) play(shown, arg == null ? 0 : Integer.parseInt(arg), false); }
        else if ("m3u".equals(cmd)) { try { importStream(new FileInputStream(arg)); } catch (Exception e) { toast(e.toString()); } }
        else if ("menu".equals(cmd)) importMenu();
        else if ("like".equals(cmd)) PlayerService.with(this, PlayerService::toggleLike);
    }

    // ---------------------------------------------------------------- permissions / library

    private static String audioPerm() {
        return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasAudioPerm() { return checkSelfPermission(audioPerm()) == PackageManager.PERMISSION_GRANTED; }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) {
        if (hasAudioPerm()) loadLibrary(); else refresh();
    }

    private void loadLibrary() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !Store.prefs().getBoolean("asked_notif", false)) {
            Store.prefs().edit().putBoolean("asked_notif", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_PERM);
        }
        new Thread(() -> {
            Library.load(this);
            h.post(() -> { refresh(); wakeService(); });
        }).start();
    }

    /** Bring the service up so the last song shows in the mini player (it stays idle until Play). */
    private void wakeService() {
        if (PlayerService.I != null || !resumed) return;
        try { PlayerService.with(this, s -> sync()); } catch (Exception e) { Log.w("OpticMusic", "service start", e); }
    }

    // ---------------------------------------------------------------- library page

    private void buildList() {
        listPage = new LinearLayout(this);
        listPage.setOrientation(LinearLayout.VERTICAL);
        listPage.setFitsSystemWindows(false);     // insets by hand: the top card runs up behind the status bar

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(20), Ui.dp(6), Ui.dp(12), Ui.dp(10));
        TextView title = Ui.text(this, "OPTIC MUSIC", 16, Ui.WHITE, Ui.head());
        title.setLetterSpacing(0.06f);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView imp = Ui.text(this, "MENU", 11, Ui.DIM, Ui.mono());
        imp.setLetterSpacing(0.12f);
        imp.setPadding(Ui.dp(12), Ui.dp(8), 0, Ui.dp(8));
        imp.setOnClickListener(v -> importMenu());
        head.addView(imp);
        imp.setVisibility(View.GONE);             // moved into the ☰ menu card
        // the search bar sits over the header while searching
        FrameLayout headWrap = new FrameLayout(this);
        headWrap.addView(head, new FrameLayout.LayoutParams(-1, -2));
        searchBar = new LinearLayout(this);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable sbg = new GradientDrawable();
        sbg.setColor(0x99000000);
        sbg.setCornerRadius(Ui.dp(24));
        searchBar.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{sbg, Glass.clear(-1)}));
        searchBar.setPadding(Ui.dp(14), 0, Ui.dp(4), 0);
        ImageView mag = Ui.icon(this, R.drawable.ic_search, 20, 0);
        mag.setColorFilter(Ui.DIM);
        searchBar.addView(mag, new LinearLayout.LayoutParams(Ui.dp(20), Ui.dp(20)));
        searchField = new android.widget.EditText(this);
        searchField.setHint("SEARCH SONGS, ARTISTS");
        searchField.setHintTextColor(0xFF6A6A6A);
        searchField.setTextColor(Ui.WHITE);
        searchField.setTextSize(14);
        searchField.setSingleLine(true);
        searchField.setBackground(null);
        searchField.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        searchField.addTextChangedListener(new QueryWatcher(this));
        searchField.setOnEditorActionListener((v, id, ev) -> { hideKeyboard(); return true; });
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(0, -2, 1);
        fl.leftMargin = Ui.dp(8);
        searchBar.addView(searchField, fl);
        ImageView x = Ui.icon(this, R.drawable.ic_close, 40, 10);
        x.setOnClickListener(v -> search(false));
        searchBar.addView(x, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40)));
        FrameLayout.LayoutParams sbp = new FrameLayout.LayoutParams(-1, Ui.dp(46), Gravity.CENTER_VERTICAL);
        sbp.setMargins(Ui.dp(12), 0, Ui.dp(12), 0);
        searchBar.setVisibility(View.GONE);
        headWrap.addView(searchBar, sbp);
        // the top card: glass, reaching up behind the status bar (its top corners are pushed off-screen),
        // with the title, page pills, search and (inside a folder) the back row; the list scrolls on under it
        topCard = new LinearLayout(this);
        topCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable tcb = new GradientDrawable();
        tcb.setColor(0xE0000000);                 // dark enough that the songs passing under it don't read through
        tcb.setCornerRadius(Ui.dp(26));
        Glass tg = Glass.clear(26);
        tg.setEdge(0.7f);
        topCard.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{tcb, tg}));
        topCard.setClickable(true);                // taps on the card don't fall through to the list
        topCard.addView(headWrap);

        // where you are: FILES · LIKED · ALL (swipe sideways on the list to move; History lives in the ☰ menu)
        tabsRow = new LinearLayout(this);
        tabsRow.setGravity(Gravity.CENTER_VERTICAL);
        String[] names = {"FILES", "LIKED", "ALL", "HISTORY"};
        int[] ids = {FOLDERS, LIKED, ALL, HISTORY};
        for (int k = 0; k < 4; k++) {
            TextView p = Ui.text(this, names[k], 11, Ui.DIM, Ui.mono());
            p.setLetterSpacing(0.06f);
            p.setPadding(Ui.dp(7), Ui.dp(6), Ui.dp(7), Ui.dp(6));
            int which = ids[k];
            p.setOnClickListener(v -> goTab(which, 0));
            tabsRow.addView(p);
        }
        // in the header, right of the title, with a glass pill behind the page you're on (it slides between them)
        FrameLayout tabsWrap = new FrameLayout(this);
        tabGlass = new View(this);
        tabGlass.setBackground(Glass.clear(-1));
        tabsWrap.addView(tabGlass, new FrameLayout.LayoutParams(0, 0));
        tabsWrap.addView(tabsRow, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL));
        head.addView(tabsWrap, new LinearLayout.LayoutParams(-2, -2));
        ImageView sb2 = Ui.icon(this, R.drawable.ic_search, 36, 8);
        sb2.setBackground(Glass.clear(-1));
        sb2.setOnClickListener(v -> search(true));
        Press.on(sb2);
        LinearLayout.LayoutParams sbl = new LinearLayout.LayoutParams(Ui.dp(36), Ui.dp(36));
        sbl.leftMargin = Ui.dp(6);
        head.addView(sb2, sbl);
        headTitle = title; headTabs = tabsWrap; headSearchBtn = sb2;

        LinearLayout crumbRow = new LinearLayout(this);
        crumbRow.setGravity(Gravity.CENTER_VERTICAL);
        backBtn = Ui.icon(this, R.drawable.ic_back, 24, 0);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(Ui.dp(24), Ui.dp(24));
        bp.leftMargin = Ui.dp(14);
        crumbRow.addView(backBtn, bp);
        crumb = Ui.text(this, "", 13, Ui.WHITE, Ui.mono());
        crumb.setLetterSpacing(0.08f);
        crumb.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(20), Ui.dp(8));
        crumbRow.addView(crumb);
        crumbRow.setOnClickListener(v -> onBackPressed());
        topCard.addView(crumbRow);

        list = new ListView(this);
        list.setDivider(null);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));   // no flat highlight band: the glass card marks the song
        list.setVerticalScrollBarEnabled(false);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        adapter = new RowAdapter(this, this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> click(adapter.rows.get(i)));
        // the mini player floats over the list (songs scroll on under its glass, no dead gap above it)
        FrameLayout listArea = new FrameLayout(this);
        listArea.addView(list, new FrameLayout.LayoutParams(-1, -1));
        list.setClipToPadding(false);
        listPage.addView(listArea, new LinearLayout.LayoutParams(-1, 0, 1));
        FrameLayout.LayoutParams tcl = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        tcl.setMargins(0, -Ui.dp(26), 0, 0);      // edge to edge; the top corners sit above the screen
        listArea.addView(topCard, tcl);
        topCard.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> padList());

        mini = new LinearLayout(this);
        mini.setGravity(Gravity.CENTER_VERTICAL);
        mini.setPadding(Ui.dp(8), Ui.dp(7), Ui.dp(4), Ui.dp(7));
        // glass over a dark base, so the songs passing under it don't fight with its text
        GradientDrawable base = new GradientDrawable();
        base.setColor(0xA6000000);
        base.setCornerRadius(Ui.dp(18));
        mini.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base, Glass.clear(18)}));
        miniArt = new ImageView(this);
        miniArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        round(miniArt, 8);
        mini.addView(miniArt, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        miniTitle = Ui.text(this, "", 14, Ui.WHITE, null);
        miniSub = Ui.text(this, "", 11, Ui.DIM, Ui.mono());
        miniSub.setLetterSpacing(0.06f);           // same spacing as the player page's artist line, so it morphs cleanly
        col.addView(miniTitle);
        col.addView(miniSub);
        miniSub.setVisibility(View.GONE);          // the mini player shows just the song name
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
        cp.leftMargin = Ui.dp(10);
        mini.addView(col, cp);
        miniPlay = Ui.icon(this, R.drawable.ic_play, 44, 11);
        miniPlay.setOnClickListener(v -> PlayerService.with(this, PlayerService::toggle));
        mini.addView(miniPlay, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44)));
        mini.setOnClickListener(v -> showNow(true));
        Press.on(mini);
        Press.on(miniPlay);
        int bs = Ui.dp(54);                       // = the mini player's height
        FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(-1, bs, Gravity.BOTTOM);
        mp.setMargins(Ui.dp(12) + bs + Ui.dp(8), 0, Ui.dp(12), Ui.dp(10));
        listArea.addView(mini, mp);
        // a round glass menu button (three lines) to the left of the mini player
        shuffleBtn = Ui.icon(this, R.drawable.ic_menu, 54, 15);
        GradientDrawable sb = new GradientDrawable();
        sb.setShape(GradientDrawable.OVAL);
        sb.setColor(0xA6000000);
        shuffleBtn.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{sb, Glass.clear(-1)}));
        shuffleBtn.setOnClickListener(v -> menu(!menuOpen));
        Press.on(shuffleBtn);
        FrameLayout.LayoutParams sp0 = new FrameLayout.LayoutParams(bs, bs, Gravity.BOTTOM | Gravity.START);
        sp0.setMargins(Ui.dp(12), 0, 0, Ui.dp(10));
        listArea.addView(shuffleBtn, sp0);
        buildMenu(listArea);
        list.setOnTouchListener(new TabSwipe(this));
        mini.setVisibility(View.GONE);
        // the list's last songs can scroll up clear of the floating mini player
        mini.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> padList());
    }

    private LinearLayout topCard;
    private int statusTop;

    private void padList() {
        int pad = imeShown ? Ui.dp(8) : Ui.dp(54 + 10 + 8);   // the floating ☰ / mini player row (tucked away while typing)
        int top = topCard == null ? 0 : Math.max(0, topCard.getBottom()) + Ui.dp(4);   // under the top card
        if (list.getPaddingBottom() != pad || list.getPaddingTop() != top) list.setPadding(0, top, 0, pad);
    }

    // ---------------------------------------------------------------- pages (swipe) and the ☰ menu card

    private int pageIndex() {
        for (int i = 0; i < PAGES.length; i++) if (PAGES[i] == tab) return i;
        return 1;                                 // History counts as the middle (Liked)
    }

    void swipeDrag(float dx) {
        list.setTranslationX(dx * 0.5f);
        list.setAlpha(1f - Math.min(0.6f, Math.abs(dx) / list.getWidth()));
    }

    /** dir: +1 = the page on the right, -1 = left, 0 = snap back. */
    void swipeEnd(int dir) {
        int i = pageIndex() + dir;
        if (dir == 0 || i < 0 || i >= PAGES.length) {
            list.animate().translationX(0).alpha(1f).setDuration(220).start();
            return;
        }
        goTab(PAGES[i], dir);
    }

    /** Switch page; the list slides out one way and the new one slides in from the other. */
    private void goTab(int t, int dir) {
        if (dir == 0) dir = pageIndex() < indexOf(t) ? 1 : -1;
        final int d = dir;
        float w = list.getWidth() * 0.35f;
        list.animate().translationX(-d * w).alpha(0f).setDuration(140).withEndAction(() -> {
            tab = t;
            openFolder = null;
            Store.prefs().edit().putInt("tab", tab).apply();
            refresh();
            list.setSelection(0);
            list.setTranslationX(d * w);
            list.animate().translationX(0).alpha(1f).setDuration(260)
                    .setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f)).start();
        }).start();
    }

    private static int indexOf(int t) {
        for (int i = 0; i < PAGES.length; i++) if (PAGES[i] == t) return i;
        return 1;
    }

    // ---------------------------------------------------------------- the EQ panel

    private View eqScrim;
    private FrameLayout eqCard;
    private boolean eqOpen;
    private EqView eqView;
    private TextView eqOnPill, compPill, limPill, levelPill;
    private final ArrayList<TextView> roomPills = new ArrayList<>();
    private final ArrayList<TextView> outPills = new ArrayList<>();
    private TextView outStatus;
    private final ArrayList<Runnable> eqRefresh = new ArrayList<>();   // re-read the settings into the controls

    private void eqChanged() {
        Eq.apply();
        Eq.save(this);
    }

    private void buildEq(FrameLayout root) {
        Eq.load(this);
        eqScrim = new View(this);
        eqScrim.setBackgroundColor(0x80000000);
        eqScrim.setOnClickListener(v -> eq(false));
        eqScrim.setVisibility(View.GONE);
        root.addView(eqScrim, new FrameLayout.LayoutParams(-1, -1));

        eqCard = new FrameLayout(this);
        GradientDrawable base = new GradientDrawable();
        base.setColor(0xEB000000);                // dark enough that the list behind doesn't show through
        base.setCornerRadius(Ui.dp(28));
        Glass g = Glass.clear(28);
        g.setEdge(0.6f);
        eqCard.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base, g}));
        eqCard.setClickable(true);
        android.widget.ScrollView sc = new android.widget.ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        sc.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(18), Ui.dp(16), Ui.dp(18), Ui.dp(18));
        sc.addView(col);
        eqCard.addView(sc, new FrameLayout.LayoutParams(-1, -2));

        // header: title + on / off
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(this, "EQUALIZER", 16, Ui.WHITE, Ui.head());
        title.setLetterSpacing(0.12f);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView reset = Ui.pill(this, "RESET ALL");
        reset.setOnClickListener(v -> {
            Eq.preset(0); Eq.preamp = 0; Eq.bass = 0; Eq.width = 0; Eq.loud = 0; Eq.roomPreset(0); Eq.mix = 0.6f;
            Eq.speed = 1f; Eq.pitch = 1f; Eq.comp = false; Eq.limiter = true; Eq.level = false; Eq.crossfade = 0;
            eqChanged(); eqSync();
        });
        head.addView(reset);
        eqOnPill = Ui.pill(this, "ON");
        eqOnPill.setOnClickListener(v -> { Eq.on = !Eq.on; eqChanged(); eqSync(); });
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-2, -2);
        op.leftMargin = Ui.dp(8);
        head.addView(eqOnPill, op);
        col.addView(head);

        // presets
        col.addView(pillRow(Eq.PRESETS, k -> { Eq.preset(k); eqChanged(); eqSync(); }, null), mt(14));

        // the curve, with its own reset (all bands to 0 dB; the rest of the settings stay)
        LinearLayout curveHead = new LinearLayout(this);
        curveHead.setGravity(Gravity.CENTER_VERTICAL);
        curveHead.addView(section("EQ  ·  DOUBLE-TAP A DOT TO ZERO IT"), new LinearLayout.LayoutParams(0, -2, 1));
        TextView flat = Ui.pill(this, "RESET EQ");
        flat.setOnClickListener(v -> { Eq.preset(0); Eq.preamp = 0; eqChanged(); eqSync(); });
        curveHead.addView(flat);
        col.addView(curveHead, mt(12));
        eqView = new EqView(this);
        eqView.onChange = this::eqChanged;
        col.addView(eqView, mt(4));

        col.addView(section("REVERB"), mt(12));
        col.addView(pillRow(Eq.ROOMS, k -> { Eq.roomPreset(k); eqChanged(); eqSync(); }, roomPills), mt(6));
        col.addView(slider("MIX", 100, () -> Math.round(Eq.mix * 100), v -> Eq.mix = v / 100f, () -> Math.round(Eq.mix * 100) + "%"));
        col.addView(slider("SIZE", 100, () -> Math.round(Eq.size * 100), v -> Eq.size = v / 100f,
                () -> String.format("%.1f s", (300 + Eq.size * Eq.size * 7700) / 1000f)));
        col.addView(slider("TONE", 100, () -> Math.round(Eq.tone * 100), v -> Eq.tone = v / 100f,
                () -> Eq.tone < 0.35f ? "DARK" : Eq.tone > 0.65f ? "BRIGHT" : "WARM"));
        col.addView(slider("PRE-DELAY", 100, () -> Math.round(Eq.pre * 100), v -> Eq.pre = v / 100f,
                () -> Math.round(5 + Eq.pre * 90) + " ms"));

        col.addView(section("OUTPUT"), mt(14));
        Output.init(this);
        col.addView(pillRow(Output.NAMES, k -> { Output.set(k); eqSync(); }, outPills), mt(6));
        outStatus = Ui.text(this, "", 11, 0xFF8A8A8A, Ui.mono());
        col.addView(outStatus, mt(6));
        Output.setOnChange(() -> { if (eqOpen) eqSync(); });

        col.addView(section("TONE"), mt(14));
        col.addView(slider("PREAMP", 240, () -> Math.round((Eq.preamp + 12) * 10),
                v -> Eq.preamp = v / 10f - 12, () -> String.format("%+.1f dB", Eq.preamp)));
        col.addView(slider("BASS BOOST", 1000, () -> Eq.bass, v -> Eq.bass = (int) v, () -> Eq.bass / 10 + "%"));
        col.addView(slider("3D WIDTH", 1000, () -> Eq.width, v -> Eq.width = (int) v, () -> Eq.width / 10 + "%"));
        col.addView(slider("LOUDNESS", 1500, () -> Eq.loud, v -> Eq.loud = (int) v, () -> String.format("+%.1f dB", Eq.loud / 100f)));


        col.addView(section("TIME"), mt(14));
        col.addView(slider("SPEED", 100, () -> Math.round((Eq.speed - 0.5f) * 100), v -> Eq.speed = 0.5f + v / 100f,
                () -> String.format("%.2fx", Eq.speed)));
        col.addView(slider("PITCH", 100, () -> Math.round((Eq.pitch - 0.5f) * 100), v -> Eq.pitch = 0.5f + v / 100f,
                () -> String.format("%.2fx", Eq.pitch)));

        col.addView(section("PLAYBACK"), mt(14));
        col.addView(slider("CROSSFADE", 12, () -> Eq.crossfade, v -> Eq.crossfade = (int) v,
                () -> Eq.crossfade == 0 ? "OFF" : Eq.crossfade + " s"));
        levelPill = Ui.pill(this, "VOLUME LEVELING");
        levelPill.setOnClickListener(v -> { Eq.level = !Eq.level; eqChanged(); eqSync(); });
        LinearLayout lvRow = new LinearLayout(this);
        lvRow.addView(levelPill);
        col.addView(lvRow, mt(8));

        col.addView(section("DYNAMICS"), mt(14));
        LinearLayout dyn = new LinearLayout(this);
        compPill = Ui.pill(this, "COMPRESSOR");
        compPill.setOnClickListener(v -> { Eq.comp = !Eq.comp; eqChanged(); eqSync(); });
        limPill = Ui.pill(this, "LIMITER");
        limPill.setOnClickListener(v -> { Eq.limiter = !Eq.limiter; eqChanged(); eqSync(); });
        dyn.addView(compPill);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-2, -2);
        lp2.leftMargin = Ui.dp(8);
        dyn.addView(limPill, lp2);
        col.addView(dyn, mt(8));

        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        cl.setMargins(Ui.dp(10), Ui.dp(60), Ui.dp(10), Ui.dp(40));
        eqCard.setVisibility(View.GONE);
        root.addView(eqCard, cl);
        eqSync();
    }

    private static LinearLayout.LayoutParams mt(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(dp);
        return lp;
    }

    private TextView section(String s) {
        TextView t = Ui.text(this, s, 10, 0xFF6A6A6A, Ui.mono());
        t.setLetterSpacing(0.2f);
        return t;
    }

    /** A sideways-scrolling row of pills; pick(k) on tap. If `keep` is given the pills are collected there. */
    private View pillRow(String[] names, java.util.function.IntConsumer pick, ArrayList<TextView> keep) {
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout row = new LinearLayout(this);
        for (int k = 0; k < names.length; k++) {
            TextView p = Ui.pill(this, names[k]);
            int which = k;
            p.setOnClickListener(v -> pick.accept(which));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(6);
            row.addView(p, lp);
            if (keep != null) keep.add(p);
        }
        hs.addView(row);
        return hs;
    }

    /** Label, value and a slider; get / set convert between the slider (0..max) and the setting. */
    private View slider(String label, int max, java.util.function.IntSupplier get, java.util.function.LongConsumer set,
                        java.util.function.Supplier<String> shown) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, Ui.dp(6), 0, 0);
        LinearLayout top = new LinearLayout(this);
        TextView l = Ui.text(this, label, 11, Ui.WHITE, Ui.mono());
        l.setLetterSpacing(0.1f);
        top.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
        TextView val = Ui.text(this, "", 11, Ui.DIM, Ui.mono());
        top.addView(val);
        box.addView(top);
        SeekLine sl = new SeekLine(this);
        SeekLine.OnSeek on = v -> { set.accept(v); val.setText(shown.get()); eqChanged(); };
        sl.onMove = on;
        sl.onSeek = on;
        box.addView(sl, new LinearLayout.LayoutParams(-1, -2));   // inside the row: the knob shows in full at both ends
        eqRefresh.add(() -> { sl.set(get.getAsInt(), max); val.setText(shown.get()); });
        return box;
    }

    /** Settings -> controls. */
    private void eqSync() {
        Ui.setPill(eqOnPill, Eq.on);
        eqOnPill.setText(Eq.on ? "ON" : "OFF");
        Ui.setPill(compPill, Eq.comp);
        Ui.setPill(limPill, Eq.limiter);
        Ui.setPill(levelPill, Eq.level);
        for (int k = 0; k < roomPills.size(); k++) Ui.setPill(roomPills.get(k), k == Eq.room);
        for (int k = 0; k < outPills.size(); k++) Ui.setPill(outPills.get(k), k == Output.mode);
        if (outStatus != null) outStatus.setText(Output.status());
        for (Runnable r : eqRefresh) r.run();
        eqView.invalidate();
    }

    private void eq(boolean open) {
        if (open == eqOpen) return;
        eqOpen = open;
        Eq.session(this);                         // make sure the effects exist even before the first song
        eqCard.animate().cancel();
        eqScrim.animate().cancel();
        if (open) {
            eqSync();
            eqScrim.setVisibility(View.VISIBLE);
            eqScrim.setAlpha(0f);
            eqScrim.animate().alpha(1f).setDuration(250).start();
            eqCard.setVisibility(View.VISIBLE);
            eqCard.setAlpha(0f);
            eqCard.setTranslationY(Ui.dp(120));
            eqCard.animate().alpha(1f).translationY(0).setDuration(380).setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f)).start();
        } else {
            eqScrim.animate().alpha(0f).setDuration(200).withEndAction(() -> eqScrim.setVisibility(View.GONE)).start();
            eqCard.animate().alpha(0f).translationY(Ui.dp(120)).setDuration(220).setInterpolator(new PathInterpolator(0.4f, 0f, 1f, 1f))
                    .withEndAction(() -> eqCard.setVisibility(View.GONE)).start();
        }
    }

    // ---------------------------------------------------------------- song info / delete

    // the song info card: glass, slides up like the EQ panel
    private View infoScrim;
    private FrameLayout infoCard;
    private LinearLayout infoBody;
    private boolean infoOpen;

    private void buildInfo(FrameLayout root) {
        infoScrim = new View(this);
        infoScrim.setBackgroundColor(0x80000000);
        infoScrim.setOnClickListener(v -> info(false));
        infoScrim.setVisibility(View.GONE);
        root.addView(infoScrim, new FrameLayout.LayoutParams(-1, -1));
        infoCard = new FrameLayout(this);
        GradientDrawable base = new GradientDrawable();
        base.setColor(0xEB000000);
        base.setCornerRadius(Ui.dp(28));
        Glass g = Glass.clear(28);
        g.setEdge(0.6f);
        infoCard.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base, g}));
        infoCard.setClickable(true);
        android.widget.ScrollView sc = new android.widget.ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        sc.setOverScrollMode(View.OVER_SCROLL_NEVER);
        infoBody = new LinearLayout(this);
        infoBody.setOrientation(LinearLayout.VERTICAL);
        infoBody.setPadding(Ui.dp(20), Ui.dp(20), Ui.dp(20), Ui.dp(18));
        sc.addView(infoBody);
        infoCard.addView(sc, new FrameLayout.LayoutParams(-1, -2));
        infoCard.setVisibility(View.GONE);
        root.addView(infoCard, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    }

    private void songInfo() {
        PlayerService s = PlayerService.I;
        Song cur = s == null ? null : s.current();
        if (cur == null) return;
        infoBody.removeAllViews();

        // cover + title / artist
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        round(art, 14);
        art.setImageBitmap(s.art());
        top.addView(art, new LinearLayout.LayoutParams(Ui.dp(84), Ui.dp(84)));
        LinearLayout tcol = new LinearLayout(this);
        tcol.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(this, cur.title, 17, Ui.WHITE, null);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setSingleLine(false);
        t.setMaxLines(3);
        TextView ar = Ui.text(this, cur.artistLine().toUpperCase(), 11, Ui.DIM, Ui.mono());
        ar.setLetterSpacing(0.08f);
        ar.setPadding(0, Ui.dp(6), 0, 0);
        tcol.addView(t);
        tcol.addView(ar);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1);
        tl.leftMargin = Ui.dp(16);
        top.addView(tcol, tl);
        infoBody.addView(top);

        // the facts
        java.io.File f = new java.io.File(cur.path);
        String br = null, mime = null, rate = null, ch = null;
        try {
            android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
            r.setDataSource(cur.path);
            br = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_BITRATE);
            mime = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_MIMETYPE);
            if (Build.VERSION.SDK_INT >= 31) rate = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_SAMPLERATE);
            r.release();
        } catch (Exception ignored) {}
        try {
            android.media.MediaExtractor ex = new android.media.MediaExtractor();
            ex.setDataSource(cur.path);
            android.media.MediaFormat mf = ex.getTrackFormat(0);
            if (mf.containsKey(android.media.MediaFormat.KEY_CHANNEL_COUNT))
                ch = mf.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT) == 1 ? "MONO" : "STEREO";
            if (rate == null && mf.containsKey(android.media.MediaFormat.KEY_SAMPLE_RATE))
                rate = String.valueOf(mf.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE));
            ex.release();
        } catch (Exception ignored) {}

        infoBody.addView(section("SONG"), mt(20));
        infoRow("LENGTH", Ui.time(cur.duration));
        if (cur.album != null && !cur.album.isEmpty() && !cur.album.equals(Library.folderName(cur.folder))) infoRow("ALBUM", cur.album);
        int plays = Store.plays(cur);
        infoRow("PLAYS", plays == 0 ? "—" : plays + (plays == 1 ? " TIME" : " TIMES"));
        infoRow("LIKED", Store.isLiked(cur) ? "YES  ♥" : "NO");

        infoBody.addView(section("AUDIO"), mt(16));
        infoRow("FORMAT", mime == null ? "—" : mime.replace("audio/", "").replace("mpeg", "MP3").toUpperCase());
        if (br != null) infoRow("BITRATE", (Integer.parseInt(br) / 1000) + " KBPS");
        if (rate != null) infoRow("SAMPLE RATE", String.format("%.1f KHZ", Integer.parseInt(rate) / 1000f));
        if (ch != null) infoRow("CHANNELS", ch);
        if (Eq.on && (Eq.room > 0 || Eq.level || Eq.speed != 1f || Eq.pitch != 1f || Eq.bass > 0))
            infoRow("EFFECTS", "EQ ON" + (Eq.room > 0 ? " · REVERB" : "") + (Eq.level ? " · LEVELING" : "")
                    + (Eq.speed != 1f ? String.format(" · %.2fx", Eq.speed) : ""));

        infoBody.addView(section("FILE"), mt(16));
        infoRow("SIZE", String.format("%.1f MB", f.length() / 1048576f));
        infoRow("FOLDER", Library.folderName(cur.folder).toUpperCase());
        if (cur.added > 0) infoRow("ADDED", new java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale.US)
                .format(new java.util.Date(cur.added * 1000)).toUpperCase());
        TextView name = Ui.text(this, f.getName(), 11, 0xFF7A7A7A, Ui.mono());
        name.setSingleLine(false);
        name.setPadding(0, Ui.dp(10), 0, 0);
        infoBody.addView(name);
        info(true);
    }

    private void infoRow(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(9), 0, Ui.dp(9));
        TextView l = Ui.text(this, label, 11, 0xFF7A7A7A, Ui.mono());
        l.setLetterSpacing(0.1f);
        row.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
        TextView v = Ui.text(this, value, 13, Ui.WHITE, Ui.mono());
        v.setLetterSpacing(0.04f);
        v.setGravity(Gravity.END);
        row.addView(v, new LinearLayout.LayoutParams(0, -2, 1.6f));
        infoBody.addView(row);
        View line = new View(this);
        line.setBackgroundColor(0x14FFFFFF);
        infoBody.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(0.7f))));
    }

    private void info(boolean open) {
        if (open == infoOpen) return;
        infoOpen = open;
        infoCard.animate().cancel();
        infoScrim.animate().cancel();
        if (open) {
            infoScrim.setVisibility(View.VISIBLE);
            infoScrim.setAlpha(0f);
            infoScrim.animate().alpha(1f).setDuration(250).start();
            infoCard.setVisibility(View.VISIBLE);
            infoCard.setAlpha(0f);
            infoCard.setTranslationY(Ui.dp(140));
            infoCard.animate().alpha(1f).translationY(0).setDuration(380).setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f)).start();
        } else {
            infoScrim.animate().alpha(0f).setDuration(200).withEndAction(() -> infoScrim.setVisibility(View.GONE)).start();
            infoCard.animate().alpha(0f).translationY(Ui.dp(140)).setDuration(220).setInterpolator(new PathInterpolator(0.4f, 0f, 1f, 1f))
                    .withEndAction(() -> infoCard.setVisibility(View.GONE)).start();
        }
    }

    private Song deleting;

    /** Android asks the user to confirm deleting the file; afterDelete() runs when they agree. */
    private void deleteSong() {
        PlayerService s = PlayerService.I;
        Song cur = s == null ? null : s.current();
        if (cur == null) return;
        deleting = cur;
        try {
            android.app.PendingIntent pi = android.provider.MediaStore.createDeleteRequest(getContentResolver(),
                    java.util.Collections.singletonList(cur.uri()));
            startIntentSenderForResult(pi.getIntentSender(), REQ_DEL, null, 0, 0, 0);
        } catch (Exception e) {
            toast("CAN'T DELETE: " + e.getMessage());
        }
    }

    private void afterDelete() {
        Song gone = deleting;
        deleting = null;
        PlayerService s = PlayerService.I;
        if (s != null && gone != null && s.current() != null && s.current().id == gone.id) s.next(true);
        toast("DELETED");
        new Thread(() -> { Library.load(this); h.post(this::refreshKeepScroll); }).start();
    }

    // ---------------------------------------------------------------- search

    private LinearLayout searchBar;
    private android.widget.EditText searchField;
    private String query;
    private View headTitle, headTabs, headSearchBtn;

    private void search(boolean open) {
        android.view.inputmethod.InputMethodManager im =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (open) {
            query = "";
            searchField.setText("");
            searchBar.setVisibility(View.VISIBLE);
            searchBar.setAlpha(0f);
            searchBar.setScaleX(0.6f);
            searchBar.setPivotX(searchBar.getWidth());
            searchBar.animate().alpha(1f).scaleX(1f).setDuration(260).setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f)).start();
            headTitle.animate().alpha(0f).setDuration(150).start();
            headTabs.animate().alpha(0f).setDuration(150).start();
            headSearchBtn.setVisibility(View.INVISIBLE);
            searchField.requestFocus();
            im.showSoftInput(searchField, 0);
        } else {
            query = null;
            im.hideSoftInputFromWindow(searchField.getWindowToken(), 0);
            searchBar.animate().alpha(0f).scaleX(0.6f).setDuration(180).withEndAction(() -> searchBar.setVisibility(View.GONE)).start();
            headTitle.animate().alpha(1f).setDuration(200).start();
            headTabs.animate().alpha(1f).setDuration(200).start();
            headSearchBtn.setVisibility(View.VISIBLE);
            refresh();
        }
    }

    private boolean imeShown;

    /** Keyboard up: only the search results above it (the mini player and ☰ tuck away); down: they come back. */
    private void keyboard(boolean shown) {
        if (shown == imeShown) return;
        imeShown = shown;
        float a = shown ? 0f : 1f;
        // fade only (no sliding): they never end up out of place if something interrupts the fade
        shuffleBtn.setTranslationY(0);
        mini.setTranslationY(0);
        shuffleBtn.animate().cancel();
        shuffleBtn.animate().alpha(nowOpen ? 0f : a).setDuration(180).start();
        shuffleBtn.setClickable(!shown);
        mini.animate().cancel();
        if (!nowOpen && morph == null) mini.animate().alpha(a).setDuration(180).start();
        else mini.setAlpha(1f);                   // the player is open / opening: its own state hides the mini
        mini.setClickable(!shown);
        if (shown && menuOpen) menu(false);
        if (!shown && query != null) search(false);   // keyboard gone: the search bar folds back into the 🔍 button
        padList();
    }

    /** A tap anywhere outside the search bar closes the keyboard (and so the search). */
    // A tap that only closes the keyboard does nothing else: the whole gesture is swallowed (no song gets picked).
    private boolean swallow;

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        int act = e.getActionMasked();
        if (act == android.view.MotionEvent.ACTION_DOWN && imeShown && query != null && searchBar.getVisibility() == View.VISIBLE) {
            int[] p = new int[2];
            searchBar.getLocationOnScreen(p);
            boolean inside = e.getRawX() >= p[0] && e.getRawX() <= p[0] + searchBar.getWidth()
                    && e.getRawY() >= p[1] && e.getRawY() <= p[1] + searchBar.getHeight();
            if (!inside) { hideKeyboard(); searchField.clearFocus(); swallow = true; return true; }
        }
        if (swallow) {
            if (act == android.view.MotionEvent.ACTION_UP || act == android.view.MotionEvent.ACTION_CANCEL) swallow = false;
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    private void hideKeyboard() {
        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(getWindow().getDecorView().getWindowToken(), 0);
    }

    void onQuery(String q) {
        if (query == null) return;
        query = q.trim();
        refresh();
        list.setSelection(0);
    }

    private static boolean matches(Song s, String q) {
        String t = (s.title + " " + s.artistLine() + " " + (s.album == null ? "" : s.album)).toLowerCase();
        for (String w : q.toLowerCase().split("\\s+")) if (!w.isEmpty() && !t.contains(w)) return false;
        return true;
    }

    private View tabGlass;
    private boolean tabGlassPlaced;

    /** Slide the glass pill under the current page's label (first time: just put it there). */
    private void placeTabGlass() {
        int[] ids = {FOLDERS, LIKED, ALL, HISTORY};
        View on = null;
        for (int k = 0; k < 4; k++) if (ids[k] == tab) on = tabsRow.getChildAt(k);
        if (on == null || on.getWidth() == 0) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) tabGlass.getLayoutParams();
        int top = tabsRow.getTop() + on.getTop();
        if (lp.width != on.getWidth() || lp.height != on.getHeight() || lp.topMargin != top) {
            lp.width = on.getWidth(); lp.height = on.getHeight(); lp.topMargin = top;
            tabGlass.setLayoutParams(lp);
        }
        float x = tabsRow.getLeft() + on.getLeft();
        if (!tabGlassPlaced) { tabGlass.setTranslationX(x); tabGlassPlaced = true; }
        else tabGlass.animate().translationX(x).setDuration(320)
                .setInterpolator(new android.view.animation.OvershootInterpolator(0.9f)).start();
    }

    private View menuCatcher;
    private LinearLayout menuCard;

    /** The ☰ menu: a small glass card that grows out of the button, with the list's buttons in it. */
    private void buildMenu(FrameLayout area) {
        menuCatcher = new View(this);                       // tap anywhere else: close
        menuCatcher.setOnClickListener(v -> menu(false));
        menuCatcher.setVisibility(View.GONE);
        area.addView(menuCatcher, new FrameLayout.LayoutParams(-1, -1));
        menuCard = new LinearLayout(this);
        menuCard.setOrientation(LinearLayout.VERTICAL);
        menuCard.setPadding(Ui.dp(6), Ui.dp(8), Ui.dp(6), Ui.dp(8));
        GradientDrawable base = new GradientDrawable();
        base.setColor(0xC8000000);
        base.setCornerRadius(Ui.dp(22));
        menuCard.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base, Glass.clear(22)}));
        String[] names = {"PLAY ALL", "SHUFFLE", "FILES", "LIKED", "HISTORY", "EQUALIZER", SORTS[sort]};
        int[] icons = {R.drawable.ic_play, R.drawable.ic_shuffle, R.drawable.ic_folder, R.drawable.ic_heart, R.drawable.ic_repeat, R.drawable.ic_eq, R.drawable.ic_sort};
        for (int k = 0; k < names.length; k++) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(12), Ui.dp(11), Ui.dp(16), Ui.dp(11));
            ImageView ic = Ui.icon(this, icons[k], 20, 0);
            row.addView(ic, new LinearLayout.LayoutParams(Ui.dp(20), Ui.dp(20)));
            TextView t = Ui.text(this, names[k], 12, Ui.WHITE, Ui.mono());
            t.setLetterSpacing(0.12f);
            t.setPadding(Ui.dp(14), 0, 0, 0);
            row.addView(t);
            int which = k;
            if (k == 6) {                                   // sort: tap cycles the order, the menu stays open
                sortLabel = t;
                row.setOnClickListener(v -> { sort = (sort + 1) % SORTS.length; Store.prefs().edit().putInt("sort", sort).apply();
                    t.setText(SORTS[sort]); refresh(); });
            } else
            row.setOnClickListener(v -> { menu(false); menuPick(which); });
            Press.on(row);
            menuCard.addView(row);
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        lp.setMargins(Ui.dp(12), 0, 0, Ui.dp(10 + 54 + 10));
        menuCard.setVisibility(View.GONE);
        area.addView(menuCard, lp);
    }

    private void menuPick(int k) {
        switch (k) {
            case 0: playAllHere(false); break;
            case 1: playAllHere(true); break;
            case 2: goTab(FOLDERS, 0); break;
            case 3: goTab(LIKED, 0); break;
            case 4: goTab(HISTORY, 0); break;
            default: eq(true);
        }
    }

    /** Play / shuffle what is on screen (the whole library on the Files page). */
    private void playAllHere(boolean shuffle) {
        List<Song> pool = shown;
        if (pool == null || pool.isEmpty()) pool = Library.all;
        if (pool.isEmpty()) return;
        play(pool, shuffle ? -1 : 0, shuffle);
        showNow(true);
    }

    private boolean menuOpen;
    static final String[] SORTS = {"SORT · NAME A–Z", "SORT · NAME Z–A", "SORT · NEWEST", "SORT · OLDEST"};
    private int sort;
    private TextView sortLabel;

    /** The current list in the chosen order (a copy: the library / liked / history lists stay as they are). */
    private List<Song> sorted(List<Song> in) {
        ArrayList<Song> out = new ArrayList<>(in);
        java.util.Comparator<Song> c;
        if (sort <= 1) c = (a, b) -> a.title.compareToIgnoreCase(b.title);
        else c = (a, b) -> Long.compare(a.added, b.added);
        if (sort == 1 || sort == 2) c = c.reversed();
        java.util.Collections.sort(out, c);
        return out;
    }

    private long newest(List<Song> f) { long m = 0; for (Song s : f) m = Math.max(m, s.added); return m; }

    private void menu(boolean open) {
        if (open == menuOpen) return;
        menuOpen = open;
        menuCatcher.setVisibility(open ? View.VISIBLE : View.GONE);
        menuCard.animate().cancel();
        if (open) {
            menuCard.setVisibility(View.VISIBLE);
            menuCard.post(() -> {                           // grow out of the ☰ button (bottom-left corner)
                menuCard.setPivotX(0);
                menuCard.setPivotY(menuCard.getHeight() + Ui.dp(10 + 27));
                menuCard.setScaleX(0.2f); menuCard.setScaleY(0.2f); menuCard.setAlpha(0f);
                menuCard.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(320)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start();
            });
        } else {
            menuCard.animate().scaleX(0.2f).scaleY(0.2f).alpha(0f).setDuration(180)
                    .setInterpolator(new PathInterpolator(0.4f, 0f, 1f, 1f))
                    .withEndAction(() -> menuCard.setVisibility(View.GONE)).start();
        }
    }

    private static void round(View v, int dp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF0D0D0D);
        g.setCornerRadius(Ui.dp(dp));
        v.setBackground(g);
        v.setClipToOutline(true);
    }

    private void refresh() {
        int[] ids = {FOLDERS, LIKED, ALL, HISTORY};
        for (int k = 0; k < 4; k++) {
            TextView p = (TextView) tabsRow.getChildAt(k);
            p.setTextColor(ids[k] == tab ? Ui.WHITE : 0xFF6A6A6A);
            if (ids[k] == HISTORY) p.setVisibility(tab == HISTORY ? View.VISIBLE : View.GONE);
        }
        tabsRow.post(this::placeTabGlass);
        ArrayList<Row> rows = adapter.rows;
        rows.clear();
        boolean inFolder = tab == FOLDERS && openFolder != null;
        ((View) crumb.getParent()).setVisibility(inFolder ? View.VISIBLE : View.GONE);
        shown = new ArrayList<>();
        if (!hasAudioPerm()) {
            rows.add(Row.of(Row.EMPTY, "NO ACCESS TO MUSIC.\n\nALLOW \"MUSIC AND AUDIO\" FOR OPTIC MUSIC IN SETTINGS > APPS, THEN REOPEN.", null));
        } else if (!Library.loaded) {
            rows.add(Row.of(Row.EMPTY, "READING LIBRARY...", null));
        } else if (query != null && !query.isEmpty()) {
            for (Song s : Library.all) if (matches(s, query)) shown.add(s);
            shown = sorted(shown);
            if (shown.isEmpty()) rows.add(Row.of(Row.EMPTY, "NOTHING MATCHES \"" + query.toUpperCase() + "\".", null));
            for (Song s : shown) {
                Row r = Row.of(Row.SONG, s.title, s.artistLine().toUpperCase() + "  ·  " + Ui.time(s.duration));
                r.song = s;
                rows.add(r);
            }
        } else if (tab == FOLDERS && openFolder == null) {
            ArrayList<String> fs = new ArrayList<>(Library.folders.keySet());
            if (sort == 1) java.util.Collections.reverse(fs);
            else if (sort >= 2) {
                java.util.Collections.sort(fs, (a, b) -> Long.compare(newest(Library.folders.get(a)), newest(Library.folders.get(b))));
                if (sort == 2) java.util.Collections.reverse(fs);
            }
            for (String f : fs) {
                Row r = Row.of(Row.FOLDER, Library.folderName(f), Library.folders.get(f).size() + " SONGS  ·  " + Library.folderShort(f));
                r.folder = f;
                rows.add(r);
            }
            if (rows.isEmpty()) rows.add(Row.of(Row.EMPTY, "NO MUSIC FOUND ON THIS PHONE.", null));
        } else {
            if (inFolder) {
                crumb.setText(Library.folderName(openFolder).toUpperCase());
                List<Song> f = Library.folders.get(openFolder);
                if (f != null) shown = f;
            } else if (tab == ALL) shown = Library.all;
            else shown = Store.songs(tab == LIKED ? Store.liked : Store.history);
            shown = sorted(shown);
            if (shown.isEmpty()) {
                rows.add(Row.of(Row.EMPTY, tab == LIKED ? "NO LIKED SONGS YET.\n\nTAP THE HEART ON THE PLAYER, OR USE IMPORT TO BRING THEM OVER FROM 8BIT PLAYER."
                        : tab == HISTORY ? "NOTHING PLAYED YET." : "EMPTY FOLDER.", null));
            } else {
                for (Song s : shown) {
                    Row r = Row.of(Row.SONG, s.title, s.artistLine().toUpperCase() + "  ·  " + Ui.time(s.duration));
                    r.song = s;
                    rows.add(r);
                }
            }
        }
        Song cur = PlayerService.I == null ? null : PlayerService.I.current();
        adapter.currentId = cur == null ? -1 : cur.id;
        adapter.notifyDataSetChanged();
    }

    private void click(Row r) {
        if (r.type == Row.FOLDER) {
            folderScroll = list.getFirstVisiblePosition();
            openFolder = r.folder;
            refresh();
            list.setSelection(0);
        } else if (r.type == Row.SONG) {
            play(shown, shown.indexOf(r.song), PlayerService.I != null && PlayerService.I.shuffle);
            showNow(true);
        }
    }

    /** Shuffle the songs on screen, or the whole library when a list of folders is showing. */
    private void shuffleAll() {
        List<Song> pool = shown;
        if (pool == null || pool.isEmpty()) {
            pool = new ArrayList<>();
            for (List<Song> f : Library.folders.values()) pool.addAll(f);
        }
        if (pool.isEmpty()) return;
        play(pool, -1, true);
        showNow(true);
    }

    @Override public void playAll(boolean shuffle) {
        play(shown, shuffle ? -1 : 0, shuffle);
        showNow(true);
    }

    private void play(List<Song> songs, int index, boolean shuffle) {
        ArrayList<Song> q = new ArrayList<>(songs);
        PlayerService.with(this, s -> s.playQueue(q, index, shuffle));
    }

    // ---------------------------------------------------------------- now playing page

    private void buildNow() {
        nowPage = new LinearLayout(this);
        nowPage.setOrientation(LinearLayout.VERTICAL);
        // (no background of its own: the veil and the glass sheet behind it are separate views, see onCreate)
        nowPage.setFitsSystemWindows(false);      // the card's margins keep it clear of the bars
        nowPage.setClickable(true);
        nowPage.setOnTouchListener(new SwipeDown(this));   // pull down to minimise, the transition follows the finger
        int m = Ui.dp(20);

        LinearLayout top = topRow = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(20), Ui.dp(6));
        ImageView down = Ui.icon(this, R.drawable.ic_down, 44, 10);
        down.setOnClickListener(v -> showNow(false));
        top.addView(down, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44)));
        nowFrom = Ui.text(this, "NOW PLAYING", 11, Ui.DIM, Ui.mono());
        nowFrom.setLetterSpacing(0.14f);
        nowFrom.setGravity(Gravity.END);
        top.addView(nowFrom, new LinearLayout.LayoutParams(0, -2, 1));
        nowPage.addView(top);
        top.setVisibility(View.GONE);             // no down arrow / "n / total": swipe down or tap outside to minimise
        nowPage.setPadding(0, Ui.dp(14), 0, 0);   // the art's breathing room at the top of the card

        nowPage.addView(new View(this), new LinearLayout.LayoutParams(-1, Ui.dp(4)));
        int side = getResources().getDisplayMetrics().widthPixels - Ui.dp(20) - 2 * Ui.dp(16);   // big art: card width less 16dp each side
        nowArt = new ImageView(this);
        nowArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        round(nowArt, 18);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(side, side);
        ap.gravity = Gravity.CENTER_HORIZONTAL;
        nowPage.addView(nowArt, ap);
        nowPage.addView(new View(this), new LinearLayout.LayoutParams(-1, Ui.dp(4)));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(m, 0, m - Ui.dp(12), 0);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        nowTitle = Ui.text(this, "", 21, Ui.WHITE, null);
        nowTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        nowTitle.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
        nowTitle.setMarqueeRepeatLimit(-1);
        nowTitle.setSelected(true);
        nowArtist = Ui.text(this, "", 13, Ui.DIM, Ui.mono());
        nowArtist.setLetterSpacing(0.06f);
        nowArtist.setPadding(0, Ui.dp(5), 0, 0);
        col.addView(nowTitle);
        col.addView(nowArtist);
        titleRow.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        btnInfo = Ui.icon(this, R.drawable.ic_info, 44, 12);
        btnInfo.setColorFilter(0xFF9A9A9A);
        btnInfo.setOnClickListener(v -> songInfo());
        Press.on(btnInfo);
        titleRow.addView(btnInfo, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44)));
        btnDel = Ui.icon(this, R.drawable.ic_delete, 44, 12);
        btnDel.setColorFilter(0xFF9A9A9A);
        btnDel.setOnClickListener(v -> deleteSong());
        Press.on(btnDel);
        titleRow.addView(btnDel, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44)));
        btnLike = Ui.icon(this, R.drawable.ic_heart, 52, 12);
        btnLike.setOnClickListener(v -> PlayerService.with(this, PlayerService::toggleLike));
        titleRow.addView(btnLike, new LinearLayout.LayoutParams(Ui.dp(52), Ui.dp(52)));
        nowPage.addView(titleRow);

        seek = new SeekLine(this);
        seek.onSeek = ms -> PlayerService.with(this, s -> s.seek(ms));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.setMargins(m - Ui.dp(8), Ui.dp(14), m - Ui.dp(8), 0);
        nowPage.addView(seek, sp);

        LinearLayout times = timesRow = new LinearLayout(this);
        times.setPadding(m, 0, m, 0);
        timeA = Ui.text(this, "0:00", 11, Ui.DIM, Ui.mono());
        timeB = Ui.text(this, "0:00", 11, Ui.DIM, Ui.mono());
        timeB.setGravity(Gravity.END);
        times.addView(timeA, new LinearLayout.LayoutParams(0, -2, 1));
        times.addView(timeB, new LinearLayout.LayoutParams(0, -2, 1));
        nowPage.addView(times);

        LinearLayout ctl = ctlRow = new LinearLayout(this);
        ctl.setGravity(Gravity.CENTER);
        ctl.setPadding(Ui.dp(8), Ui.dp(16), Ui.dp(8), Ui.dp(8));
        btnShuffle = Ui.icon(this, R.drawable.ic_shuffle, 52, 14);
        btnShuffle.setOnClickListener(v -> PlayerService.with(this, s -> s.setShuffle(!s.shuffle)));
        ImageView prev = Ui.icon(this, R.drawable.ic_prev, 60, 14);
        prev.setOnClickListener(v -> PlayerService.with(this, PlayerService::prev));
        btnPlay = Ui.icon(this, R.drawable.ic_play, 76, 22);
        btnPlay.setBackground(new Glass(-1, 0x22FFFFFF));     // liquid glass play button, white icon
        btnPlay.setOnClickListener(v -> PlayerService.with(this, PlayerService::toggle));
        ImageView next = Ui.icon(this, R.drawable.ic_next, 60, 14);
        next.setOnClickListener(v -> PlayerService.with(this, s -> s.next(true)));
        btnRepeat = Ui.icon(this, R.drawable.ic_repeat, 52, 14);
        btnRepeat.setOnClickListener(v -> PlayerService.with(this, PlayerService::cycleRepeat));
        ImageView[] bs = {btnShuffle, prev, btnPlay, next, btnRepeat};
        for (ImageView bv : bs) Press.on(bv);
        Press.on(btnLike);
        Press.on(down);
        int[] sz = {52, 60, 76, 60, 52};
        for (int k = 0; k < 5; k++) {
            if (k > 0) ctl.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            ctl.addView(bs[k], new LinearLayout.LayoutParams(Ui.dp(sz[k]), Ui.dp(sz[k])));
        }
        nowPage.addView(ctl);

        // more controls: volume, and what plays next
        LinearLayout vol = volRow = new LinearLayout(this);
        vol.setGravity(Gravity.CENTER_VERTICAL);
        vol.setPadding(m - Ui.dp(4), 0, m - Ui.dp(8), 0);
        ImageView spk = Ui.icon(this, R.drawable.ic_vol, 20, 0);
        spk.setColorFilter(Ui.DIM);
        vol.addView(spk, new LinearLayout.LayoutParams(Ui.dp(20), Ui.dp(20)));
        volSeek = new SeekLine(this);
        volSeek.onSeek = v -> audio().setStreamVolume(Output.stream(), (int) v, 0);
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(0, -2, 1);
        vp.leftMargin = Ui.dp(6);
        vol.addView(volSeek, vp);
        vol.setVisibility(View.GONE);             // volume removed from the card (hardware keys do it)
        nowPage.addView(vol);
        upNext = Ui.text(this, "", 11, Ui.DIM, Ui.mono());
        upNext.setLetterSpacing(0.08f);
        upNext.setPadding(m, Ui.dp(8), m, Ui.dp(18));
        nowPage.addView(upNext);
        upNext.setVisibility(View.GONE);          // removed from the card (kept for the code that updates it)
        ctl.setPadding(Ui.dp(8), Ui.dp(16), Ui.dp(8), Ui.dp(18));   // room under the controls instead
    }

    private void showNow(boolean on) {
        if (on) hideKeyboard();
        if (on && (PlayerService.I == null || PlayerService.I.current() == null) && PlayerService.I != null) on = false;
        boolean was = nowOpen;
        nowOpen = on;
        applyLock();
        sync();
        if (on == was && morph == null) { if (!dragging) endMorph(on); return; }
        morph(on);
    }

    // ---------------------------------------------------------------- expand / minimise animation

    private ValueAnimator morph;
    private float morphT;                    // 0 = mini player, 1 = full player page
    private Flight[] flights;
    private float handover = 0.01f;          // the last bit of t in which flyers and mini crossfade: ~8 px of travel
    private View nowScrim;
    private GlassSheet sheet;
    private final android.graphics.Rect miniRect = new android.graphics.Rect(), cardRect = new android.graphics.Rect();
    static final float CARD_R = 28, CARD_EDGE = 0.55f;
    static final int CARD_TINT = 0xC8;               // the open card's dark tint (alpha of black under the glass)   // the open card: corner radius (dp), how strong its rim stays

    /**
     * Shared-element transition between the mini player and the player page: the cover art, title, artist
     * and play button leave their places in the mini player and grow / glide to theirs on the page (and back),
     * the page's other controls fade in as they arrive, the page's veil fades in and the song list fades out.
     */
    private void morph(boolean open) {
        if (morph != null) morph.cancel();
        boolean fresh = morph == null && !dragging;
        if (fresh && !prepareMorph()) { endMorph(open); return; }
        if (!fresh && flights == null) { endMorph(open); return; }
        float start = fresh ? (open ? 0f : 1f) : morphT;
        dragging = false;
        animateMorph(start, open);
    }

    private boolean dragging;

    /** Measure where everything rests (page and mini player) and set the flyers up. */
    private boolean prepareMorph() {
        boolean can = nowPage.getWidth() > 0 && mini.getVisibility() == View.VISIBLE && mini.getWidth() > 0;
        if (!can) return false;
        nowPage.setTranslationY(0);
        mini.animate().cancel(); mini.setScaleX(1f); mini.setScaleY(1f);       // press bounce would skew the measure
        mini.setTranslationY(0); mini.setAlpha(1f);
        miniPlay.animate().cancel(); miniPlay.setScaleX(1f); miniPlay.setScaleY(1f);
        if (flights != null) for (Flight f : flights) f.reset();
        // let the flyers draw outside their rows while they travel (otherwise the text gets cut off)
        for (View fv : new View[]{nowTitle, nowArtist, btnPlay, nowArt})
            for (android.view.ViewParent pv = fv.getParent(); pv instanceof android.view.ViewGroup && pv != nowPage.getParent(); pv = pv.getParent()) {
                ((android.view.ViewGroup) pv).setClipChildren(false);
                ((android.view.ViewGroup) pv).setClipToPadding(false);
            }
        flights = new Flight[]{
                new Flight(nowArt, Flight.rect(miniArt), Flight.rect(nowArt), false),
                new Flight(nowTitle, miniTitle),
                new Flight(btnPlay, Flight.rect(miniPlay), Flight.rect(btnPlay), false)};
        int[] mr = Flight.rect(mini), rr = Flight.rect((View) sheet.getParent()), nr = Flight.rect(nowPage);
        miniRect.set(mr[0] - rr[0], mr[1] - rr[1], mr[2] - rr[0], mr[3] - rr[1]);
        cardRect.set(nr[0] - rr[0], nr[1] - rr[1], nr[2] - rr[0], nr[3] - rr[1]);
        sheet.setVisibility(View.VISIBLE);
        nowScrim.setVisibility(View.VISIBLE);
        nowTitle.setSelected(false);              // stop the marquee: the title must fly from / to its start, like the mini one
        float travel = 1f;
        for (Flight f : flights) travel = Math.max(travel, (float) Math.hypot(f.dx, f.dy));
        handover = Math.max(0.002f, Math.min(0.05f, Ui.dp(3) / travel));
        nowPage.setVisibility(View.VISIBLE);
        listPage.setVisibility(View.VISIBLE);
        return true;
    }

    private void animateMorph(float start, boolean open) {
        morph = ValueAnimator.ofFloat(start, open ? 1f : 0f);
        morph.setDuration(Math.max(240, Math.round(480 * Math.abs((open ? 1f : 0f) - start))));   // never a snap
        morph.setInterpolator(new PathInterpolator(0.3f, 0f, 0f, 1f));
        morph.addUpdateListener(an -> morphAt((float) an.getAnimatedValue()));
        morph.addListener(new MorphEnd(this, open));
        morphAt(start);
        morph.start();
    }

    // pull-down on the player page drives the same transition under the finger
    void dragStart() {
        if (!nowOpen) return;
        if (morph != null) { morph.cancel(); morph = null; }
        else if (!prepareMorph()) return;
        dragging = true;
    }

    void dragTo(float pulled) {             // pulled: 0..1 of the way to the mini player
        if (dragging) morphAt(1f - Math.max(0f, Math.min(1f, pulled)));
    }

    void dragEnd(boolean close) {
        if (!dragging) return;
        if (close) { nowOpen = false; applyLock(); }
        morph(!close);
    }

    private void morphAt(float t) {
        morphT = t;
        for (Flight f : flights) f.at(t);
        // the twins in the mini player are "in flight": hide them; the mini's glass card fades out
        // over the last few % of the way the flyers + sheet crossfade into the real mini player (by then they sit
        // on it), so the hand-over never pops or flashes and both copies never show at full strength together
        float away = 1f - Math.max(0f, Math.min(1f, t / handover));
        nowPage.setAlpha(1f - away);
        // the glass sheet hands over to the mini card more gently (it is a touch brighter than the small card)
        float glassAway = 1f - Math.max(0f, Math.min(1f, t / 0.18f));
        sheet.setAlpha(1f - glassAway);
        miniArt.setAlpha(away); miniTitle.setAlpha(away); miniSub.setAlpha(away); miniPlay.setAlpha(away);
        // the card itself grows: the glass sheet starts exactly on the mini card and stretches to the full page
        mini.getBackground().setAlpha(Math.round(255 * glassAway));
        sheet.set(lerp(miniRect.left, cardRect.left, t), lerp(miniRect.top, cardRect.top, t),
                lerp(miniRect.right, cardRect.right, t), lerp(miniRect.bottom, cardRect.bottom, t),
                Ui.dp(18) + (Ui.dp(CARD_R) - Ui.dp(18)) * t, 1f - (1f - CARD_EDGE) * t);
        sheet.setTint(((int) (0xA6 + (CARD_TINT - 0xA6) * t) << 24));
        // the page's own controls fade in as the flyers land (and out first on the way back)
        float rest = Math.max(0f, Math.min(1f, (t - 0.45f) / 0.55f));
        topRow.setAlpha(rest); btnLike.setAlpha(rest); seek.setAlpha(rest); timesRow.setAlpha(rest);
        volRow.setAlpha(rest); upNext.setAlpha(rest); nowArtist.setAlpha(rest);   // (no artist in the mini player to fly from)
        // the info / delete / heart buttons ride along with the title and fade with the rest of the page
        for (View b : new View[]{btnInfo, btnDel, btnLike}) {
            b.setAlpha(rest);
            b.setTranslationX(flights[1].dx * (1f - t) * 0.5f);
            b.setTranslationY(flights[1].dy * (1f - t));
        }
        for (int i = 0; i < ctlRow.getChildCount(); i++) { View c = ctlRow.getChildAt(i); if (c != btnPlay) c.setAlpha(rest); }
        btnPlay.getBackground().setAlpha(Math.round(255 * Math.min(1f, t * 1.5f)));
        nowScrim.setAlpha(t);
        listPage.setAlpha(1f - 0.6f * t);         // the list stays, dimmed, around the floating card
        shuffleBtn.setAlpha(1f - Math.min(1f, t * 2.5f));
    }

    /** Called when the morph ends (or straight away when it can't run). */
    void endMorph(boolean open) {
        morph = null;
        morphT = open ? 1f : 0f;
        if (flights != null) for (Flight f : flights) f.reset();
        // while the card is open the mini player stays hidden (it would show through the card's glass)
        float m = open ? 0f : 1f;
        miniArt.setAlpha(m); miniTitle.setAlpha(m); miniSub.setAlpha(m); miniPlay.setAlpha(m);
        if (mini.getBackground() != null) mini.getBackground().setAlpha(open ? 0 : 255);
        topRow.setAlpha(1f); btnLike.setAlpha(1f); seek.setAlpha(1f); timesRow.setAlpha(1f);
        volRow.setAlpha(1f); upNext.setAlpha(1f); nowArtist.setAlpha(1f);
        for (View b : new View[]{btnInfo, btnDel, btnLike}) { b.setAlpha(1f); b.setTranslationX(0); b.setTranslationY(0); }
        for (int i = 0; i < ctlRow.getChildCount(); i++) ctlRow.getChildAt(i).setAlpha(1f);
        if (btnPlay.getBackground() != null) btnPlay.getBackground().setAlpha(255);
        nowScrim.setAlpha(1f);
        nowPage.setAlpha(1f);
        sheet.setAlpha(1f);
        nowTitle.setSelected(open);               // marquee again once the page is open
        nowScrim.setVisibility(open ? View.VISIBLE : View.INVISIBLE);
        sheet.setVisibility(open ? View.VISIBLE : View.INVISIBLE);
        if (open) {                               // the open player stays a floating glass card
            int[] nr = Flight.rect(nowPage), rr = Flight.rect(sheet);
            sheet.set(nr[0] - rr[0], nr[1] - rr[1], nr[2] - rr[0], nr[3] - rr[1], Ui.dp(CARD_R), CARD_EDGE);
            sheet.setTint(CARD_TINT << 24);
        }
        shuffleBtn.setAlpha(open ? 0f : 1f);
        listPage.setAlpha(open ? 0.4f : 1f);
        nowPage.setVisibility(open ? View.VISIBLE : View.INVISIBLE);
        listPage.setVisibility(View.VISIBLE);
    }

    private static int lerp(int a, int b, float t) { return Math.round(a + (b - a) * t); }

    /** The player page may be shown over the lock screen (opened from the lock-screen card); the library may not. */
    // never over the lock screen: waking the phone must land on the lock screen
    private void applyLock() { setShowWhenLocked(false); }

    /** Pull the service state into both pages. */
    private void sync() {
        PlayerService s = PlayerService.I;
        Song cur = s == null ? null : s.current();
        boolean miniWas = mini.getVisibility() == View.VISIBLE;
        mini.setVisibility(cur == null ? View.GONE : View.VISIBLE);
        padList();
        if (!miniWas && cur != null && !nowOpen) {        // the mini player rises in the first time a song is there
            mini.setTranslationY(Ui.dp(90));
            mini.setAlpha(0f);
            mini.animate().translationY(0).alpha(1f).setDuration(420)
                    .setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f)).start();
        }
        if (adapter.currentId != (cur == null ? -1 : cur.id) || tab != FOLDERS) refreshKeepScroll();
        if (cur == null) { if (nowOpen && s != null) showNow(false); return; }
        miniTitle.setText(cur.shortTitle());
        miniSub.setText(cur.artistLine().toUpperCase());
        miniPlay.setImageResource(s.playing ? R.drawable.ic_pause : R.drawable.ic_play);
        spectrum.setPlaying(s.playing);
        btnPlay.setImageResource(s.playing ? R.drawable.ic_pause : R.drawable.ic_play);
        if (!cur.title.contentEquals(nowTitle.getText())) nowTitle.setText(cur.title);
        nowArtist.setText(cur.artistLine().toUpperCase());
        nowFrom.setText((s.queue.size() > 0 ? (s.queue.indexOf(cur) + 1) + " / " + s.queue.size() : "NOW PLAYING"));
        Bitmap a = s.art();
        if (a != shownArt) {
            shownArt = a; nowArt.setImageBitmap(a); miniArt.setImageBitmap(a);
            if (a != null) { Thumbs.put(cur.id, a); adapter.notifyDataSetChanged(); }   // the list row shows it too
        }
        boolean liked = Store.isLiked(cur);
        btnLike.setImageResource(liked ? R.drawable.ic_heart_on : R.drawable.ic_heart);
        btnLike.setColorFilter(liked ? Ui.WHITE : 0xFF9A9A9A);
        btnShuffle.setColorFilter(s.shuffle ? Ui.WHITE : 0xFF555555);
        btnShuffle.setImageResource(s.shuffle ? R.drawable.ic_shuffle_on : R.drawable.ic_shuffle);
        btnRepeat.setColorFilter(s.repeat > 0 ? Ui.WHITE : 0xFF555555);
        btnRepeat.setImageResource(s.repeat == 2 ? R.drawable.ic_repeat_one : R.drawable.ic_repeat);
        progress();
    }

    private void refreshKeepScroll() {
        int first = list.getFirstVisiblePosition();
        View v = list.getChildAt(0);
        int top = v == null ? 0 : v.getTop();
        refresh();
        list.setSelectionFromTop(first, top);
    }

    private void progress() {
        PlayerService s = PlayerService.I;
        if (s == null || s.current() == null) return;
        long pos = s.position(), dur = s.duration();
        seek.set(pos, dur);
        android.media.AudioManager am = audio();
        volSeek.set(am.getStreamVolume(Output.stream()), am.getStreamMaxVolume(Output.stream()));
        java.util.List<Song> nx = s.upNext(1);
        upNext.setText(nx.isEmpty() ? "END OF QUEUE" : "UP NEXT  ·  " + nx.get(0).shortTitle().toUpperCase());
        timeA.setText(Ui.time(seek.dragging ? seek.value : pos));
        timeB.setText(Ui.time(dur));
    }

    private void tick() {
        if (nowOpen) progress();
        h.postDelayed(ticker, 500);
    }

    // ---------------------------------------------------------------- import

    private void importMenu() {
        ArrayList<String> items = new ArrayList<>();
        items.add("8Bit Player: liked + history");
        items.add("Playlist file (.m3u / .m3u8) to Liked");
        ArrayList<String[]> pls = M3u.playlists(this);
        for (String[] p : pls) items.add("Phone playlist \"" + p[1] + "\" to Liked");
        boolean cover = Store.prefs().getBoolean("lock_cover", false);
        int last = items.size();
        items.add("Cover on lock-screen card: " + (cover ? "ON (tap for never)" : "NEVER (tap to show)"));
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Import / settings")
                .setItems(items.toArray(new String[0]), (d, w) -> {
                    if (w == last) {
                        Store.prefs().edit().putBoolean("lock_cover", !cover).apply();
                        if (PlayerService.I != null) PlayerService.I.reloadArt();
                        toast(cover ? "Lock screen: never show covers" : "Lock screen card shows covers");
                    } else if (w == 0) { toast("Asking 8Bit Player..."); new Import8Bit(this, this::imported).start(); }
                    else if (w == 1) startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_M3U);
                    else {
                        M3u r = M3u.playlist(this, Long.parseLong(pls.get(w - 2)[0]));
                        imported(r.songs.size() + " of " + r.lines + " songs found, " + Store.addLiked(r.songs) + " new in Liked.");
                    }
                }).show();
    }

    @Override protected void onActivityResult(int rc, int result, Intent data) {
        if (rc == REQ_DEL) { if (result == RESULT_OK) afterDelete(); return; }
        if (rc != REQ_M3U || result != RESULT_OK || data == null) return;
        Uri u = data.getData();
        try (InputStream in = getContentResolver().openInputStream(u)) {
            importStream(in);
        } catch (Exception e) {
            toast("Could not read that file.");
        }
    }

    private void importStream(InputStream in) throws Exception {
        M3u r = M3u.parse(in);
        imported(r.songs.size() + " of " + r.lines + " songs found, " + Store.addLiked(r.songs) + " new in Liked.");
    }

    private void imported(String report) { toast(report); refresh(); }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    // ---------------------------------------------------------------- lifecycle

    @Override protected void onResume() {
        super.onResume();
        Tilt.I.start(this);                       // glass highlights follow the tilt while the app is open
        Thumbs.retryMisses();
        spectrumOn();
        resumed = true;
        PlayerService.onChange = this::sync;
        if (Library.loaded) wakeService();
        sync();
        h.removeCallbacks(ticker);
        h.post(ticker);
    }

    @Override protected void onPause() {
        super.onPause();
        Tilt.I.stop();
        spectrum.detach();
        resumed = false;
        h.removeCallbacks(ticker);
    }

    @Override protected void onDestroy() {
        PlayerService.onChange = null;
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (menuOpen) { menu(false); return; }
        if (query != null && !nowOpen) { search(false); return; }
        if (eqOpen) { eq(false); return; }
        if (infoOpen) { info(false); return; }
        if (nowOpen) showNow(false);
        else if (tab == FOLDERS && openFolder != null) {
            openFolder = null;
            refresh();
            list.setSelection(folderScroll);
        } else super.onBackPressed();
    }
}
