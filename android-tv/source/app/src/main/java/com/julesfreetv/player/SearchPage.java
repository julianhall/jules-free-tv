package com.julesfreetv.player;

import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.julesfreetv.player.core.Catalog;
import com.julesfreetv.player.core.Item;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** One box that searches channels, what is on them now, movies and series. */
final class SearchPage implements MainActivity.Page {
    private static final int MAX = 150;
    private final LinearLayout root;
    private final EditText box;
    private final TextView note;
    private final ListPane<Item> list;
    private final Runnable search = this::search;
    private List<Item> results = Collections.emptyList();

    SearchPage(MainActivity a) {
        root = Ui.column(a);
        box = field(a, "Channels, movies or series");
        box.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { box.removeCallbacks(search); box.postDelayed(search, 250); }
        });
        root.addView(box, Ui.lp(Ui.FILL, Ui.WRAP));
        root.addView(note = Ui.text(a, 14, Ui.MUTED, false), Ui.gap(a, Ui.FILL, Ui.WRAP, 12, 14));
        list = new ListPane<>(a, 1, new Rows.Channel());
        list.onClick = (i, p) -> MainActivity.openItem(a, results, i);
        list.onLong = (i, p) -> MainActivity.itemMenu(a, results, i);
        root.addView(list, Ui.gap(a, Ui.FILL, 0, 0, 12));
        ((LinearLayout.LayoutParams) list.getLayoutParams()).weight = 1;
        box.setOnEditorActionListener((v, act, e) -> {
            if (e != null && e.getAction() != android.view.KeyEvent.ACTION_DOWN) return true;
            box.removeCallbacks(search);
            search();
            ((InputMethodManager) a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(box.getWindowToken(), 0);
            list.post(list::focus);
            return true;
        });
    }

    static EditText field(android.content.Context c, String hint) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextSize(17);
        e.setTypeface(Ui.font(c, false));
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.MUTED);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setPadding(Ui.dp(c, 16), Ui.dp(c, 12), Ui.dp(c, 16), Ui.dp(c, 12));
        android.graphics.drawable.GradientDrawable on = Ui.box(c, Ui.PANEL, 8), off = Ui.box(c, Ui.PANEL, 8);
        on.setStroke(Ui.dp(c, 2), Ui.ACCENT);
        off.setStroke(Ui.dp(c, 2), Ui.RAISED);
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[]{}, off);
        e.setBackground(s);
        return e;
    }

    @Override public View view() { return root; }
    @Override public void shown() { App.repo.load(Item.MOVIE, false); App.repo.load(Item.SERIES, false); }

    @Override public void update() {
        if (box.length() >= 2 && results.isEmpty()) search(); else { list.rebind(); note(); }
    }

    private void note() {
        boolean loading = App.repo.isLoading(0) || App.repo.isLoading(1) || App.repo.isLoading(2);
        note.setText(box.length() < 2 ? "Type at least two letters." + (loading ? " Movies and series are still loading." : "")
                : results.isEmpty() ? (loading ? "Still loading…" : "Nothing found for “" + box.getText() + "”.")
                : results.size() >= MAX ? "Showing the first " + MAX + " results." : results.size() + (results.size() == 1 ? " result" : " results"));
    }

    private void search() {
        String q = box.getText().toString().trim().toLowerCase(Locale.getDefault());
        List<Item> starts = new ArrayList<>(), rest = new ArrayList<>();
        if (q.length() >= 2) for (Catalog c : App.repo.catalogs) {
            if (c == null) continue;
            for (Item i : c.items) {
                String n = i.name.toLowerCase(Locale.getDefault());
                int at = n.indexOf(q);
                if (at == 0) starts.add(i);
                else if (at > 0) rest.add(i);
                else if (i.type == Item.LIVE) {
                    Store.Programme p = App.repo.onNow(i);
                    if (p != null && p.title.toLowerCase(Locale.getDefault()).contains(q)) rest.add(i);
                }
            }
        }
        starts.addAll(rest);
        results = starts.size() > MAX ? new ArrayList<>(starts.subList(0, MAX)) : starts;
        list.setItems(results);
        list.jump(0);
        note();
    }
}
