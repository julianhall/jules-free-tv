package com.julesfreetv.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.julesfreetv.player.core.Item;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The home screen: a menu on the left and the chosen page beside it. */
public class MainActivity extends Activity implements Repo.Listener {
    interface Page {
        View view();
        void update();
        /** Called when the page comes on screen. */
        void shown();
        /** Takes focus when the viewer moves here from the menu. */
        default void focus() { view().requestFocus(); }
    }

    static final String[] PAGES = {"Live", "Guide", "Movies", "Series", "Search", "Settings"};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Page[] pages = new Page[PAGES.length];
    private FrameLayout body;
    private TextView clock;
    private ListPane<String[]> menu;
    private int page = -1;

    private final Runnable minute = new Runnable() {
        @Override public void run() {
            clock.setText(Ui.clock(MainActivity.this, System.currentTimeMillis()));
            App.repo.refreshNow();
            handler.postDelayed(this, 60_000 - System.currentTimeMillis() % 60_000);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = Ui.row(this);
        root.setGravity(Gravity.TOP);
        root.setPadding(Ui.dp(this, 28), Ui.dp(this, 24), Ui.dp(this, 32), Ui.dp(this, 16));

        LinearLayout side = Ui.column(this);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.wordmark);
        logo.setAdjustViewBounds(true);
        logo.setContentDescription(getString(R.string.app_name));
        side.addView(logo, Ui.lp(Ui.dp(this, 136), Ui.WRAP));
        menu = new ListPane<>(this, 1, new Rows.Label(44));
        List<String[]> names = new ArrayList<>();
        for (String p : PAGES) names.add(new String[]{p});
        menu.setItems(names);
        menu.onClick = (s, i) -> { open(i); focusBody(); };
        side.addView(menu, Ui.gap(this, Ui.FILL, 0, 0, 20));
        ((LinearLayout.LayoutParams) menu.getLayoutParams()).weight = 1;
        clock = Ui.text(this, 18, Ui.MUTED, false);
        clock.setPadding(Ui.dp(this, 14), 0, 0, Ui.dp(this, 8));
        side.addView(clock);
        root.addView(side, Ui.lp(Ui.dp(this, 144), Ui.FILL));

        body = new FrameLayout(this);
        LinearLayout.LayoutParams bp = Ui.lp(0, Ui.FILL, 1);
        bp.leftMargin = Ui.dp(this, 20);
        root.addView(body, bp);
        setContentView(root);

        open(b == null ? 0 : b.getInt("page"));
        menu.focus();
        App.repo.listen(this);
        App.repo.start();
        if (App.repo.sources.isEmpty()) startActivity(new Intent(this, SourceActivity.class));
    }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt("page", page); }
    @Override protected void onStart() { super.onStart(); handler.post(minute); onRepoChanged(); }
    @Override protected void onStop() { super.onStop(); handler.removeCallbacks(minute); }
    @Override protected void onDestroy() { super.onDestroy(); App.repo.unlisten(this); }

    void open(int i) {
        if (pages[i] == null) {
            switch (i) {
                case 0: pages[i] = new BrowsePage(this, Item.LIVE); break;
                case 1: pages[i] = new GuidePage(this); break;
                case 2: pages[i] = new BrowsePage(this, Item.MOVIE); break;
                case 3: pages[i] = new BrowsePage(this, Item.SERIES); break;
                case 4: pages[i] = new SearchPage(this); break;
                default: pages[i] = new SettingsPage(this);
            }
        }
        if (page != i) {
            page = i;
            body.removeAllViews();
            body.addView(pages[i].view(), Ui.at(Ui.FILL, Ui.FILL, Gravity.TOP));
            menu.choose(i);
        }
        pages[i].shown();
        pages[i].update();
    }

    private void focusBody() {
        body.post(() -> pages[page].focus());
    }

    @Override public void onRepoChanged() { if (page >= 0) pages[page].update(); }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        // Left from the first column always reaches the menu, even while lists are still loading.
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT && menu.hasFocus()) {
            if (menu.current() != page) open(menu.current());
            focusBody();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (!menu.hasFocus() && !Ui.isTouch(this)) { menu.jump(page); menu.focus(); } else super.onBackPressed();
    }

    /** Opens an item the right way: channels and episodes play, movies and series show their details. */
    static void openItem(Activity a, List<Item> list, Item i) {
        if (i.type == Item.MOVIE || i.type == Item.SERIES) {
            App.repo.selected = i;
            a.startActivity(new Intent(a, DetailActivity.class));
        } else play(a, list, i, true);
    }

    static void play(Activity a, List<Item> list, Item i, boolean resume) {
        List<Item> q = new ArrayList<>();
        for (Item x : list) if (x.type == i.type) q.add(x);
        int at = q.indexOf(i);
        App.repo.queue = at < 0 ? new ArrayList<>(Arrays.asList(i)) : q;
        App.repo.queueIndex = Math.max(0, at);
        a.startActivity(new Intent(a, PlayerActivity.class).putExtra("resume", resume));
    }

    static void itemMenu(Activity a, List<Item> list, Item i) {
        String fav = App.repo.isFavourite(i) ? "Remove from favourites" : "Add to favourites";
        new AlertDialog.Builder(a).setTitle(i.name)
                .setItems(new String[]{i.type == Item.LIVE ? "Watch" : "Open", fav}, (d, w) -> {
                    if (w == 0) openItem(a, list, i); else App.repo.toggleFavourite(i);
                }).show();
    }
}
