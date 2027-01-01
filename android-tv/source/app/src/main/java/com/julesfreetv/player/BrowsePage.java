package com.julesfreetv.player;

import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.julesfreetv.player.core.Catalog;
import com.julesfreetv.player.core.Item;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Categories on the left, then channels with what is on, or a wall of posters. */
final class BrowsePage implements MainActivity.Page {
    private static final int FAV = 0, RECENT = 1, ALL = 2;

    private final MainActivity a;
    private final int type;
    private final FrameLayout root;
    private final LinearLayout content;
    private final ListPane<String[]> cats;
    private final ListPane<Item> list;
    private final TextView empty;
    private final Message message;
    private TextView dName, dTime, dTitle, dDesc, dNext;
    private Catalog shown;
    private List<Item> current = Collections.emptyList();
    private int cat = ALL;
    private Item detail;

    BrowsePage(MainActivity a, int type) {
        this.a = a;
        this.type = type;
        root = new FrameLayout(a);
        content = Ui.row(a);
        content.setGravity(Gravity.TOP);

        cats = new ListPane<>(a, 1, new Rows.Label(44));
        content.addView(cats, Ui.lp(Ui.dp(a, 210), Ui.FILL));

        FrameLayout mid = new FrameLayout(a);
        list = new ListPane<>(a, type == Item.LIVE ? 1 : 5, type == Item.LIVE ? new Rows.Channel() : new Rows.Poster());
        cats.onClick = (s, i) -> { pick(i); list.post(list::focus); };
        list.onClick = (i, p) -> MainActivity.openItem(a, current, i);
        list.onLong = (i, p) -> MainActivity.itemMenu(a, current, i);
        mid.addView(list);
        empty = Ui.text(a, 16, Ui.MUTED, false);
        empty.setPadding(Ui.dp(a, 12), Ui.dp(a, 14), 0, 0);
        mid.addView(empty);
        LinearLayout.LayoutParams mp = Ui.lp(0, Ui.FILL, 1);
        mp.leftMargin = Ui.dp(a, 12);
        content.addView(mid, mp);

        if (type == Item.LIVE) {
            LinearLayout d = Ui.column(a);
            d.addView(dName = Ui.text(a, 14, Ui.ACCENT, true));
            d.addView(dTitle = Ui.text(a, 22, Ui.TEXT, true), Ui.gap(a, Ui.FILL, Ui.WRAP, 0, 10));
            d.addView(dTime = Ui.text(a, 14, Ui.MUTED, false), Ui.gap(a, Ui.FILL, Ui.WRAP, 0, 8));
            d.addView(dDesc = Ui.text(a, 14, Ui.TEXT, false), Ui.gap(a, Ui.FILL, Ui.WRAP, 0, 12));
            dDesc.setLineSpacing(0, 1.25f);
            dDesc.setMaxLines(8);
            dDesc.setEllipsize(android.text.TextUtils.TruncateAt.END);
            d.addView(dNext = Ui.text(a, 14, Ui.MUTED, false), Ui.gap(a, Ui.FILL, Ui.WRAP, 0, 16));
            dNext.setLineSpacing(Ui.dp(a, 5), 1);
            ScrollView s = new ScrollView(a);
            s.setFocusable(false);
            s.addView(d);
            content.addView(s, Ui.gap(a, Ui.dp(a, 220), Ui.FILL, 20, 4));
            list.onFocus = (i, p) -> showDetail(i);
        }
        root.addView(content);
        message = new Message(a);
        root.addView(message.view, Ui.at(Ui.FILL, Ui.FILL, Gravity.TOP));
    }

    @Override public View view() { return root; }

    @Override public void focus() { if (message.visible()) message.view.requestFocus(); else cats.focus(); }

    @Override public void shown() {
        App.repo.load(type, false);
        if (cat == RECENT) pick(RECENT);
    }

    @Override public void update() {
        Repo r = App.repo;
        Catalog c = r.catalogs[type];
        boolean fresh = c != shown;
        if (fresh) { shown = c; detail = null; cat = ALL; if (c != null) pick(ALL); }
        else if (cat == FAV && c != null) {
            List<Item> f = c.pick(keys(r.favourites));
            if (!f.equals(current)) show(f);
        }
        String what = type == Item.LIVE ? "channels" : type == Item.MOVIE ? "movies" : "series";
        if (r.source == null) message.show("No playlist yet", "Add your provider's login or M3U link to start watching.", "Add playlist",
                () -> a.startActivity(new Intent(a, SourceActivity.class)));
        else if (c == null && r.hold) message.show("Connecting to the VPN…", "Channels load once it is on.", null, null);
        else if (c == null && r.errors[type] != null) message.show("Could not load " + what, r.errors[type], "Try again", () -> r.load(type, true));
        else if (c == null) message.show("Loading " + what + "…", "", null, null);
        else if (c.items.isEmpty()) message.show("No " + what + " in this playlist", "", null, null);
        else message.hide();
        content.setVisibility(message.visible() ? View.GONE : View.VISIBLE);
        if (c == null) return;
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"Favourites", "★"});
        rows.add(new String[]{"Recently watched"});
        rows.add(new String[]{"All " + what, "" + c.items.size()});
        for (String s : c.categories()) rows.add(new String[]{s, "" + c.in(s).size()});
        if (fresh) { cats.setItems(rows); cats.jump(ALL); }
        cats.choose(cat);
        list.rebind();
        if (type == Item.LIVE && detail != null) showDetail(detail);
    }

    /** Favourites hold channels, movies and series together; this keeps the ones for this page. */
    private List<String> keys(List<String> all) {
        List<String> out = new ArrayList<>();
        for (String k : all) if (k.startsWith(type + ":")) out.add(k);
        return out;
    }

    private void pick(int i) {
        cat = i;
        cats.choose(i);
        Catalog c = shown;
        if (c == null) return;
        if (i == FAV) show(c.pick(keys(App.repo.favourites)));
        else if (i == ALL) show(c.items);
        else if (i == RECENT) {
            String src = App.repo.source.id;
            App.repo.background(() -> App.repo.store.marks(src, "recent"), (k, e) -> {
                if (k != null && cat == RECENT && shown == c) show(c.pick(keys(k)));
            });
        } else show(c.in(c.categories().get(i - 3)));
    }

    private void show(List<Item> l) {
        current = l;
        list.setItems(l);
        list.jump(0);
        empty.setText(!l.isEmpty() ? "" : cat == FAV ? "Hold OK on something to add it to favourites." : cat == RECENT ? "Things you watch will show up here." : "Nothing here.");
        if (type == Item.LIVE && !l.isEmpty()) showDetail(l.get(0));
    }

    private void showDetail(Item i) {
        boolean same = i == detail;
        detail = i;
        Store.Programme p = App.repo.onNow(i);
        dName.setText(i.name);
        dTitle.setText(p != null ? p.title : App.repo.guideLoading ? "Loading the guide…" : "No guide listing");
        dTime.setText(p == null ? "" : Ui.clock(a, p.start) + " – " + Ui.clock(a, p.stop));
        dDesc.setText(p == null ? "" : p.desc);
        if (same && dNext.length() > 0) return;
        dNext.setText("");
        long now = System.currentTimeMillis();
        String src = App.repo.source.id;
        dNext.postDelayed(() -> {
            if (detail != i) return; // still scrolling past
            App.repo.background(() -> App.repo.store.listings(src, i, now, now + 8 * 3600_000L), (l, e) -> {
                if (detail != i || l == null) return;
                StringBuilder b = new StringBuilder();
                int n = 0;
                for (Store.Programme x : l) if (x.start > now && n++ < 4) b.append(b.length() > 0 ? "\n" : "").append(Ui.clock(a, x.start)).append("   ").append(x.title);
                dNext.setText(b);
            });
        }, 200);
    }

    /** A centred note with one button, used for loading, empty and error states. */
    static final class Message {
        final LinearLayout view;
        private final TextView title, text, button;
        Message(android.content.Context c) {
            view = Ui.column(c);
            view.setGravity(Gravity.CENTER);
            view.addView(title = Ui.text(c, 24, Ui.TEXT, true), Ui.lp(Ui.WRAP, Ui.WRAP));
            text = Ui.text(c, 16, Ui.MUTED, false);
            text.setGravity(Gravity.CENTER);
            text.setMaxWidth(Ui.dp(c, 460));
            LinearLayout.LayoutParams p = Ui.lp(Ui.WRAP, Ui.WRAP);
            p.topMargin = Ui.dp(c, 10);
            view.addView(text, p);
            LinearLayout.LayoutParams q = Ui.lp(Ui.WRAP, Ui.WRAP);
            q.topMargin = Ui.dp(c, 20);
            view.addView(button = Ui.button(c, "", null), q);
            hide();
        }
        void show(String t, String s, String b, Runnable r) {
            view.setVisibility(View.VISIBLE);
            title.setText(t);
            text.setText(s);
            button.setVisibility(b == null ? View.GONE : View.VISIBLE);
            button.setText(b);
            button.setOnClickListener(v -> r.run());
        }
        void hide() { view.setVisibility(View.GONE); }
        boolean visible() { return view.getVisibility() == View.VISIBLE; }
    }
}
