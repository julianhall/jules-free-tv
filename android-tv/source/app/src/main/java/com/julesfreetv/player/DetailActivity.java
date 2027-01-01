package com.julesfreetv.player;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.julesfreetv.player.core.Item;

import java.util.ArrayList;
import java.util.List;

/** Details of a movie, or a series with its seasons and episodes. */
public class DetailActivity extends Activity {
    private Item item;
    private LinearLayout buttons;
    private TextView info, plot, note;
    private ListPane<String[]> seasons;
    private ListPane<Item> episodes;
    private List<Item> all = new ArrayList<>();
    private final List<Integer> numbers = new ArrayList<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        item = App.repo.selected;
        if (item == null || App.repo.source == null) { finish(); return; }
        LinearLayout root = Ui.row(this);
        root.setGravity(Gravity.TOP);
        root.setPadding(Ui.dp(this, 40), Ui.dp(this, 32), Ui.dp(this, 40), Ui.dp(this, 20));
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackground(Ui.box(this, Ui.PANEL, 8));
        Ui.image(img, item.logo);
        boolean show = item.type == Item.SERIES;
        root.addView(img, Ui.lp(Ui.dp(this, show ? 160 : 240), Ui.dp(this, show ? 240 : 360)));

        LinearLayout col = Ui.column(this);
        TextView t = Ui.text(this, 30, Ui.TEXT, true);
        t.setText(item.name);
        t.setMaxLines(2);
        col.addView(t);
        col.addView(info = Ui.line(this, 15, Ui.ACCENT, false), Ui.gap(this, Ui.FILL, Ui.WRAP, 0, 8));
        plot = Ui.text(this, 15, Ui.TEXT, false);
        plot.setLineSpacing(0, 1.3f);
        plot.setMaxLines(show ? 3 : 8);
        plot.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(plot, Ui.gap(this, Ui.FILL, Ui.WRAP, 0, 12));
        buttons = Ui.row(this);
        col.addView(buttons, Ui.gap(this, Ui.FILL, Ui.WRAP, 0, 18));
        col.addView(note = Ui.text(this, 15, Ui.MUTED, false), Ui.gap(this, Ui.FILL, Ui.WRAP, 0, 12));
        if (show) {
            LinearLayout lists = Ui.row(this);
            lists.setGravity(Gravity.TOP);
            seasons = new ListPane<>(this, 1, new Rows.Label(44));
            seasons.onFocus = (s, i) -> season(i);
            seasons.onClick = (s, i) -> { season(i); episodes.post(episodes::focus); };
            lists.addView(seasons, Ui.lp(Ui.dp(this, 170), Ui.FILL));
            episodes = new ListPane<>(this, 1, new Rows.Channel());
            episodes.onClick = (i, p) -> MainActivity.play(this, all, i, true);
            LinearLayout.LayoutParams ep = Ui.lp(0, Ui.FILL, 1);
            ep.leftMargin = Ui.dp(this, 12);
            lists.addView(episodes, ep);
            LinearLayout.LayoutParams lp = Ui.lp(Ui.FILL, 0, 1);
            lp.topMargin = Ui.dp(this, 14);
            col.addView(lists, lp);
        }
        LinearLayout.LayoutParams cp = Ui.lp(0, Ui.FILL, 1);
        cp.leftMargin = Ui.dp(this, 28);
        root.addView(col, cp);
        setContentView(root);
        text(item.info, item.plot);
        if (show) loadEpisodes();
        else App.repo.movieInfo(item, (r, e) -> { if (r != null) text(r[1].isEmpty() ? item.info : r[1], r[0].isEmpty() ? item.plot : r[0]); });
    }

    private void text(String i, String p) {
        info.setText(i.isEmpty() ? item.category : i);
        plot.setText(p);
        plot.setVisibility(p.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void loadEpisodes() {
        note.setText("Loading episodes…");
        App.repo.episodes(item, (l, e) -> {
            if (isDestroyed()) return;
            note.setText(e != null ? "Could not load episodes. " + e : l.isEmpty() ? "No episodes listed." : "");
            note.setVisibility(note.length() == 0 ? View.GONE : View.VISIBLE);
            if (l == null) return;
            all = l;
            List<String[]> rows = new ArrayList<>();
            for (Item i : l) if (!numbers.contains(i.season)) { numbers.add(i.season); rows.add(new String[]{i.season == 0 ? "Specials" : "Season " + i.season}); }
            seasons.setItems(rows);
            if (!numbers.isEmpty()) { season(0); episodes.post(episodes::focus); }
        });
    }

    private void season(int i) {
        seasons.choose(i);
        List<Item> l = new ArrayList<>();
        for (Item e : all) if (e.season == numbers.get(i)) l.add(e);
        if (l.equals(episodes.items())) return;
        episodes.setItems(l);
        episodes.jump(0);
    }

    /** Rebuilt each time, because the resume point changes after watching. */
    @Override protected void onStart() {
        super.onStart();
        if (item == null || isFinishing()) return;
        if (item.type == Item.SERIES) { build(null); return; }
        String src = App.repo.source.id;
        App.repo.background(() -> App.repo.store.progress(src, item.key()), (p, e) -> { if (!isDestroyed()) build(p); });
    }

    private void build(long[] progress) {
        boolean had = buttons.hasFocus();
        buttons.removeAllViews();
        if (item.type == Item.MOVIE) {
            List<Item> one = new ArrayList<>();
            one.add(item);
            if (progress != null) buttons.addView(Ui.button(this, "Resume from " + Ui.length(progress[0]), v -> MainActivity.play(this, one, item, true)));
            buttons.addView(Ui.button(this, progress != null ? "Start over" : "Play", v -> MainActivity.play(this, one, item, false)), Ui.gap(this, Ui.WRAP, Ui.WRAP, progress != null ? 8 : 0, 0));
        }
        TextView[] fav = new TextView[1];
        fav[0] = Ui.button(this, favLabel(), v -> { App.repo.toggleFavourite(item); fav[0].setText(favLabel()); });
        buttons.addView(fav[0], Ui.gap(this, Ui.WRAP, Ui.WRAP, item.type == Item.MOVIE ? 8 : 0, 0));
        if (item.type == Item.MOVIE || had) buttons.getChildAt(0).requestFocus();
    }

    private String favLabel() { return App.repo.isFavourite(item) ? "★ In favourites" : "Add to favourites"; }
}
