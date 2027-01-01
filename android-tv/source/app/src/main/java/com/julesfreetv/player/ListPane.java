package com.julesfreetv.player;

import android.content.Context;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A list or grid made for a remote. It moves focus itself, so holding a key down in a list of
 * thousands never loses focus, and it remembers its place when focus leaves and comes back.
 */
class ListPane<T> extends RecyclerView {
    interface Row<T> {
        View create(ViewGroup parent);
        void bind(View v, T item, int position, boolean focused);
    }
    interface On<T> { void on(T item, int position); }

    private final GridLayoutManager lm;
    private final Row<T> row;
    private List<T> items = Collections.emptyList();
    private int current, pending = NO_POSITION, chosen = NO_POSITION;
    On<T> onClick, onLong, onFocus;

    ListPane(Context c, int span, Row<T> row) {
        super(c);
        this.row = row;
        lm = new GridLayoutManager(c, span);
        setLayoutManager(lm);
        setItemAnimator(null);
        setHasFixedSize(true);
        setClipToPadding(false);
        setVerticalScrollBarEnabled(false);
        setAdapter(new Rows());
    }

    void setItems(List<T> l) {
        boolean focused = hasFocus();
        items = new ArrayList<>(l);
        if (current >= items.size()) current = Math.max(0, items.size() - 1);
        getAdapter().notifyDataSetChanged();
        if (focused && !items.isEmpty()) moveTo(current);
    }

    void setSpan(int n) { lm.setSpanCount(n); }
    List<T> items() { return items; }
    int current() { return current; }
    T currentItem() { return current < items.size() ? items.get(current) : null; }

    /** Marks one row as the chosen one, for example the open category. */
    void choose(int p) {
        int old = chosen;
        chosen = p;
        if (old >= 0) getAdapter().notifyItemChanged(old, this);
        if (p >= 0) getAdapter().notifyItemChanged(p, this);
    }

    void jump(int p) {
        current = Math.max(0, Math.min(p, items.size() - 1));
        if (current < 4 * lm.getSpanCount()) lm.scrollToPositionWithOffset(0, 0); // keep the top rows whole
        else lm.scrollToPositionWithOffset(current, getHeight() / 3);
    }

    void rebind() { if (!items.isEmpty()) getAdapter().notifyItemRangeChanged(0, items.size(), this); }

    void focus() { if (!items.isEmpty()) moveTo(current); }

    private void moveTo(int p) {
        current = p;
        ViewHolder h = findViewHolderForAdapterPosition(p);
        View v = h == null ? null : h.itemView;
        if (v != null && !isLayoutRequested() && v.getTop() >= getPaddingTop() && v.getBottom() <= getHeight() - getPaddingBottom()) {
            v.requestFocus();
            return;
        }
        pending = p;
        int size = v != null ? v.getHeight() : getChildCount() > 0 ? getChildAt(0).getHeight() : 0;
        lm.scrollToPositionWithOffset(p, Math.max(0, (getHeight() - getPaddingTop() - getPaddingBottom() - size) / 2));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (pending == NO_POSITION) return;
        ViewHolder h = findViewHolderForAdapterPosition(pending);
        pending = NO_POSITION;
        if (h != null) h.itemView.requestFocus();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode(), n = items.size(), span = lm.getSpanCount();
        if (hasFocus() && n > 0 && e.getAction() == KeyEvent.ACTION_DOWN) {
            int to = NO_POSITION;
            if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
                to = current + span < n ? current + span : current / span < (n - 1) / span ? n - 1 : NO_POSITION;
                if (to == NO_POSITION) return true;
            } else if (k == KeyEvent.KEYCODE_DPAD_UP) {
                if (current - span >= 0) to = current - span;
                else if (e.getRepeatCount() > 0) return true;
            } else if (k == KeyEvent.KEYCODE_DPAD_RIGHT && span > 1) {
                if (current % span < span - 1 && current + 1 < n) to = current + 1; else return true;
            } else if (k == KeyEvent.KEYCODE_DPAD_LEFT && span > 1 && current % span > 0) {
                to = current - 1;
            } else if (k == KeyEvent.KEYCODE_CHANNEL_DOWN || k == KeyEvent.KEYCODE_PAGE_DOWN) {
                to = Math.min(n - 1, current + 8 * span);
            } else if (k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_PAGE_UP) {
                to = Math.max(0, current - 8 * span);
            } else if (k == KeyEvent.KEYCODE_MENU && onLong != null) {
                onLong.on(items.get(current), current);
                return true;
            }
            if (to != NO_POSITION) { moveTo(to); return true; }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override protected boolean onRequestFocusInDescendants(int direction, android.graphics.Rect r) {
        if (items.isEmpty()) return false;
        moveTo(current);
        return true;
    }

    /** From outside, only the remembered row can take focus. */
    @Override public void addFocusables(ArrayList<View> views, int direction, int mode) {
        if (hasFocus() || items.isEmpty()) { super.addFocusables(views, direction, mode); return; }
        ViewHolder h = findViewHolderForAdapterPosition(current);
        if (h != null) views.add(h.itemView); else super.addFocusables(views, direction, mode);
    }

    private final class Rows extends Adapter<ViewHolder> {
        @NonNull @Override public ViewHolder onCreateViewHolder(@NonNull ViewGroup p, int t) {
            View v = row.create(p);
            v.setFocusable(true);
            ViewHolder h = new ViewHolder(v) { };
            v.setOnClickListener(x -> { int i = h.getBindingAdapterPosition(); if (i >= 0 && onClick != null) { current = i; onClick.on(items.get(i), i); } });
            v.setOnLongClickListener(x -> {
                int i = h.getBindingAdapterPosition();
                if (i < 0 || onLong == null) return false;
                onLong.on(items.get(i), i);
                return true;
            });
            v.setOnFocusChangeListener((x, f) -> {
                int i = h.getBindingAdapterPosition();
                if (i < 0 || i >= items.size()) return;
                if (f) current = i;
                row.bind(v, items.get(i), i, f);
                if (f && onFocus != null) onFocus.on(items.get(i), i);
            });
            return h;
        }
        @Override public void onBindViewHolder(@NonNull ViewHolder h, int i) {
            h.itemView.setActivated(i == chosen);
            row.bind(h.itemView, items.get(i), i, h.itemView.isFocused());
        }
        @Override public int getItemCount() { return items.size(); }
    }
}
