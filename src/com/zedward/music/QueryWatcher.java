package com.zedward.music;

import android.text.Editable;
import android.text.TextWatcher;

/** Live search: every keystroke filters the list (top-level: the by-hand dex build dislikes inner classes). */
final class QueryWatcher implements TextWatcher {
    private final MainActivity a;
    QueryWatcher(MainActivity a) { this.a = a; }
    @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
    @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
    @Override public void afterTextChanged(Editable e) { a.onQuery(e.toString()); }
}
