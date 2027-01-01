package com.julesfreetv.player;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.julesfreetv.player.core.Item;

/** The row designs used in lists. */
final class Rows {
    static RecyclerView.LayoutParams size(Context c, float h) {
        RecyclerView.LayoutParams p = new RecyclerView.LayoutParams(Ui.FILL, Ui.dp(c, h));
        p.bottomMargin = Ui.dp(c, 4);
        return p;
    }

    /** {title, detail}: categories, menus and settings. An empty detail is hidden. */
    static final class Label implements ListPane.Row<String[]> {
        final float height;
        Label(float height) { this.height = height; }
        @Override public View create(ViewGroup p) {
            Context c = p.getContext();
            LinearLayout l = Ui.row(c);
            l.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 14), 0);
            l.setBackground(Ui.focusable(c, 0));
            l.addView(Ui.line(c, 16, Ui.TEXT, true), Ui.lp(0, Ui.WRAP, 1));
            l.addView(Ui.line(c, 13, Ui.MUTED, false), Ui.gap(c, Ui.WRAP, Ui.WRAP, 10, 0));
            l.setLayoutParams(size(c, height));
            return l;
        }
        @Override public void bind(View v, String[] s, int i, boolean f) {
            LinearLayout l = (LinearLayout) v;
            TextView a = (TextView) l.getChildAt(0), b = (TextView) l.getChildAt(1);
            a.setText(s[0]);
            a.setTextColor(f ? Ui.INK : Ui.TEXT);
            b.setText(s.length > 1 ? s[1] : "");
            b.setTextColor(f ? Ui.INK : Ui.MUTED);
            v.setContentDescription(s.length > 1 && !s[1].isEmpty() ? s[0] + ", " + s[1] : s[0]);
        }
    }

    /** A channel, search result or episode: number, logo, name and what is on. */
    static final class Channel implements ListPane.Row<Item> {
        @Override public View create(ViewGroup p) {
            Context c = p.getContext();
            LinearLayout l = Ui.row(c);
            l.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 14), 0);
            l.setBackground(Ui.focusable(c, Ui.PANEL));
            TextView n = Ui.line(c, 14, Ui.MUTED, false);
            n.setGravity(Gravity.END);
            l.addView(n, Ui.lp(Ui.dp(c, 42), Ui.WRAP));
            ImageView img = new ImageView(c);
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            l.addView(img, Ui.gap(c, Ui.dp(c, 56), Ui.dp(c, 40), 12, 0));
            LinearLayout t = Ui.column(c);
            t.addView(Ui.line(c, 16, Ui.TEXT, true));
            t.addView(Ui.line(c, 13, Ui.MUTED, false), Ui.gap(c, Ui.FILL, Ui.WRAP, 0, 5));
            LinearLayout.LayoutParams tp = Ui.lp(0, Ui.WRAP, 1);
            tp.leftMargin = Ui.dp(c, 14);
            l.addView(t, tp);
            l.addView(Ui.line(c, 16, Ui.ACCENT, false), Ui.gap(c, Ui.WRAP, Ui.WRAP, 8, 0));
            l.setLayoutParams(size(c, 60));
            return l;
        }
        @Override public void bind(View v, Item i, int pos, boolean f) {
            LinearLayout l = (LinearLayout) v, t = (LinearLayout) l.getChildAt(2);
            TextView n = (TextView) l.getChildAt(0), name = (TextView) t.getChildAt(0), sub = (TextView) t.getChildAt(1), star = (TextView) l.getChildAt(3);
            ImageView img = (ImageView) l.getChildAt(1);
            int num = i.type == Item.EPISODE ? i.episode : i.number;
            n.setText(num > 0 ? "" + num : "");
            name.setText(i.name);
            String s;
            if (i.type == Item.LIVE) { Store.Programme p = App.repo.onNow(i); s = p == null ? "" : p.title; }
            else if (i.type == Item.EPISODE) s = i.info;
            else s = (i.type == Item.MOVIE ? "Movie" : "Series") + "  ·  " + i.category;
            sub.setText(s);
            sub.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
            star.setText(App.repo.isFavourite(i) ? "★" : "");
            n.setTextColor(f ? Ui.INK : Ui.MUTED);
            name.setTextColor(f ? Ui.INK : Ui.TEXT);
            sub.setTextColor(f ? Ui.INK : Ui.MUTED);
            star.setTextColor(f ? Ui.INK : Ui.ACCENT);
            if (!i.logo.equals(img.getTag())) { img.setTag(i.logo); Ui.image(img, i.logo); }
            v.setContentDescription(i.name + (s.isEmpty() ? "" : ", " + s));
        }
    }

    /** A movie or series poster with its title underneath. */
    static final class Poster implements ListPane.Row<Item> {
        @Override public View create(ViewGroup p) {
            Context c = p.getContext();
            LinearLayout l = Ui.column(c);
            int pad = Ui.dp(c, 6);
            l.setPadding(pad, pad, pad, pad);
            l.setBackground(Ui.focusable(c, 0));
            ImageView img = new ImageView(c);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackground(Ui.box(c, Ui.PANEL, 4));
            l.addView(img, Ui.lp(Ui.FILL, 0, 1));
            TextView t = Ui.text(c, 13, Ui.TEXT, true);
            t.setLines(2);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            l.addView(t, Ui.gap(c, Ui.FILL, Ui.WRAP, 0, 6));
            RecyclerView.LayoutParams lp = size(c, 212);
            lp.rightMargin = Ui.dp(c, 6);
            l.setLayoutParams(lp);
            return l;
        }
        @Override public void bind(View v, Item i, int pos, boolean f) {
            LinearLayout l = (LinearLayout) v;
            ImageView img = (ImageView) l.getChildAt(0);
            TextView t = (TextView) l.getChildAt(1);
            t.setText((App.repo.isFavourite(i) ? "★ " : "") + i.name);
            t.setTextColor(f ? Ui.INK : Ui.TEXT);
            if (!i.logo.equals(img.getTag())) { img.setTag(i.logo); Ui.image(img, i.logo); }
            v.setContentDescription(i.name);
        }
    }

    private Rows() { }
}
