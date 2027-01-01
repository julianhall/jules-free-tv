package com.julesfreetv.player;

import android.app.AlertDialog;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.julesfreetv.player.core.Catalog;
import com.julesfreetv.player.core.Item;

import java.util.ArrayList;
import java.util.List;

/** The channel guide: details of the highlighted programme above a time grid. */
final class GuidePage implements MainActivity.Page {
    private final MainActivity a;
    private final FrameLayout root;
    private final LinearLayout content;
    private final TextView title, when, desc, status, group, refresh;
    private final GuideView grid;
    private final BrowsePage.Message message;
    private Catalog shown;
    private String category;
    private boolean wasLoading;

    GuidePage(MainActivity a) {
        this.a = a;
        root = new FrameLayout(a);
        content = Ui.column(a);
        LinearLayout top = Ui.row(a);
        top.setGravity(Gravity.TOP);
        LinearLayout info = Ui.column(a);
        info.addView(title = Ui.line(a, 24, Ui.TEXT, true));
        info.addView(when = Ui.line(a, 14, Ui.ACCENT, false), Ui.gap(a, Ui.FILL, Ui.WRAP, 0, 8));
        desc = Ui.text(a, 14, Ui.MUTED, false);
        desc.setLines(3);
        desc.setLineSpacing(0, 1.2f);
        desc.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(desc, Ui.gap(a, Ui.FILL, Ui.WRAP, 0, 8));
        top.addView(info, Ui.lp(0, Ui.WRAP, 1));
        LinearLayout side = Ui.column(a);
        LinearLayout buttons = Ui.row(a);
        buttons.addView(group = Ui.button(a, "All channels", v -> chooseGroup()));
        group.setMaxWidth(Ui.dp(a, 220));
        buttons.addView(refresh = Ui.button(a, "Update", v -> App.repo.loadGuide(true)), Ui.gap(a, Ui.WRAP, Ui.WRAP, 8, 0));
        side.addView(buttons, Ui.lp(Ui.WRAP, Ui.WRAP));
        side.addView(status = Ui.text(a, 13, Ui.MUTED, false), Ui.gap(a, Ui.WRAP, Ui.WRAP, 0, 8));
        status.setMaxWidth(Ui.dp(a, 300));
        top.addView(side, Ui.gap(a, Ui.WRAP, Ui.WRAP, 20, 0));
        content.addView(top, Ui.lp(Ui.FILL, Ui.dp(a, 116)));

        grid = new GuideView(a);
        grid.onSelect = this::describe;
        grid.onOpen = (ch, p) -> {
            if (p != null && p.start > System.currentTimeMillis())
                new AlertDialog.Builder(a).setTitle(p.title).setMessage(when.getText() + "\n\n" + p.desc)
                        .setPositiveButton("Watch channel now", (d, w) -> MainActivity.play(a, grid.channels(), ch, true))
                        .setNegativeButton("Close", null).show();
            else MainActivity.play(a, grid.channels(), ch, true);
        };
        grid.onLong = ch -> MainActivity.itemMenu(a, grid.channels(), ch);
        content.addView(grid, Ui.gap(a, Ui.FILL, 0, 0, 10));
        ((LinearLayout.LayoutParams) grid.getLayoutParams()).weight = 1;
        root.addView(content);
        message = new BrowsePage.Message(a);
        root.addView(message.view, Ui.at(Ui.FILL, Ui.FILL, Gravity.TOP));
    }

    @Override public View view() { return root; }
    @Override public void shown() { App.repo.load(Item.LIVE, false); grid.toNow(); }
    @Override public void focus() { if (message.visible()) message.view.requestFocus(); else grid.requestFocus(); }

    @Override public void update() {
        Repo r = App.repo;
        Catalog c = r.catalogs[0];
        if (c != shown) { shown = c; category = null; group.setText("All channels"); if (c != null) grid.setChannels(c.items); }
        if (r.source == null) message.show("No playlist yet", "Add a playlist and its guide will show up here.", "Add playlist",
                () -> a.startActivity(new android.content.Intent(a, SourceActivity.class)));
        else if (c == null && r.hold) message.show("Connecting to the VPN…", "", null, null);
        else if (c == null) message.show(r.errors[0] == null ? "Loading channels…" : "Could not load channels", r.errors[0] == null ? "" : r.errors[0],
                r.errors[0] == null ? null : "Try again", () -> r.load(0, true));
        else if (c.items.isEmpty()) message.show("No channels in this playlist", "", null, null);
        else message.hide();
        content.setVisibility(message.visible() ? View.GONE : View.VISIBLE);
        status.setText(r.guideLoading && !r.guideStatus.isEmpty() ? "Downloading listings…" : r.guideStatus);
        if (wasLoading && !r.guideLoading) grid.reload();
        wasLoading = r.guideLoading;
        grid.invalidate();
    }

    private void chooseGroup() {
        if (shown == null) return;
        List<String> names = new ArrayList<>();
        names.add("All channels");
        names.add("Favourites");
        names.addAll(shown.categories());
        new AlertDialog.Builder(a).setItems(names.toArray(new String[0]), (d, w) -> {
            List<Item> l = w == 0 ? shown.items : w == 1 ? shown.pick(App.repo.favourites) : shown.in(names.get(w));
            if (l.isEmpty()) { status.setText("There are no favourite channels yet."); return; }
            group.setText(names.get(w));
            grid.setChannels(l);
            grid.requestFocus();
        }).show();
    }

    private void describe(Item ch, Store.Programme p) {
        title.setText(p == null ? ch.name : p.title);
        when.setText(p == null ? "No guide listing" : ch.name + "  ·  " + day(p.start) + Ui.clock(a, p.start) + " – " + Ui.clock(a, p.stop));
        desc.setText(p == null ? "" : p.desc);
    }

    private static String day(long t) {
        return android.text.format.DateUtils.isToday(t) ? "" : new java.text.SimpleDateFormat("EEE ", java.util.Locale.getDefault()).format(new java.util.Date(t));
    }
}
