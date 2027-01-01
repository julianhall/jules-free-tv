package com.julesfreetv.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import com.julesfreetv.player.core.Item;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The time grid, drawn by hand. Only the rows on screen are drawn and looked up, so it stays quick
 * with thousands of channels. Selection is a channel plus a moment in time.
 */
final class GuideView extends View {
    interface Select { void on(Item ch, Store.Programme p); }
    interface Long { void on(Item ch); }
    Select onSelect, onOpen;
    Long onLong;

    private static final long MIN = 60_000, STEP = 30 * MIN, PAST = 3 * 60 * MIN, AHEAD = 72 * 60 * MIN;
    private static final int CACHE = 200;

    private final int rowH, nameW, headH, gap;
    private final float pxPerMs;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Typeface regular, bold;
    private final GestureDetector touch;

    private List<Item> channels = Collections.emptyList();
    private final Map<Item, List<Store.Programme>> listings = new HashMap<>();
    private final Set<Item> wanted = new HashSet<>();
    private int generation, sel;
    private long left, cursor;
    private float top;
    private boolean longPressed;

    GuideView(Context c) {
        super(c);
        regular = Ui.font(c, false);
        bold = Ui.font(c, true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setContentDescription("Channel guide");
        setDefaultFocusHighlight(c);
        rowH = Ui.dp(c, 50); nameW = Ui.dp(c, 170); headH = Ui.dp(c, 28); gap = Ui.dp(c, 3);
        pxPerMs = Ui.dp(c, 200) / (float) STEP;
        toNow();
        touch = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                getParent().requestDisallowInterceptTouchEvent(true);
                left = clampLeft(left + (long) (dx / pxPerMs));
                top = Math.max(0, Math.min(top + dy, maxTop()));
                invalidate();
                return true;
            }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                if (!hit(e)) return true;
                select();
                open();
                return true;
            }
            @Override public void onLongPress(MotionEvent e) { if (hit(e)) { select(); if (onLong != null) onLong.on(channels.get(sel)); } }
        });
    }

    private void setDefaultFocusHighlight(Context c) { if (android.os.Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false); }

    List<Item> channels() { return channels; }

    void setChannels(List<Item> l) { channels = l; sel = 0; top = 0; reload(); }

    void reload() { generation++; listings.clear(); wanted.clear(); invalidate(); if (!channels.isEmpty()) select(); }

    void toNow() {
        cursor = System.currentTimeMillis();
        left = cursor / STEP * STEP;
        invalidate();
        if (!channels.isEmpty()) select();
    }

    private float maxTop() { return Math.max(0, channels.size() * (float) rowH - (getHeight() - headH)); }
    private long span() { return (long) (Math.max(1, getWidth() - nameW) / pxPerMs); }
    private long clampLeft(long t) { long n = System.currentTimeMillis(); return Math.max(n - PAST, Math.min(t, n + AHEAD - span())); }

    private boolean hit(MotionEvent e) {
        if (e.getY() < headH || channels.isEmpty()) return false;
        int r = (int) ((e.getY() - headH + top) / rowH);
        if (r >= channels.size()) return false;
        sel = r;
        cursor = e.getX() < nameW ? System.currentTimeMillis() : left + (long) ((e.getX() - nameW) / pxPerMs);
        return true;
    }

    /** Listings for a row, or null while they are being looked up. */
    private List<Store.Programme> row(Item ch) {
        List<Store.Programme> l = listings.get(ch);
        if (l != null || !wanted.add(ch) || App.repo.source == null) return l;
        final int g = generation;
        final long n = System.currentTimeMillis();
        final String src = App.repo.source.id;
        App.repo.background(() -> App.repo.store.listings(src, ch, n - PAST, n + AHEAD), (r, e) -> {
            if (g != generation) return;
            if (listings.size() > CACHE) { listings.clear(); wanted.clear(); }
            listings.put(ch, r == null ? Collections.emptyList() : r);
            if (sel < channels.size() && channels.get(sel) == ch) select();
            invalidate();
        });
        return null;
    }

    private Store.Programme at(Item ch, long t) {
        List<Store.Programme> l = row(ch);
        if (l != null) for (Store.Programme p : l) if (p.start <= t && p.stop > t) return p;
        return null;
    }

    private boolean onNow() {
        Store.Programme p = at(channels.get(sel), cursor);
        return (p != null ? p.start : cursor) <= System.currentTimeMillis();
    }

    private void select() { invalidate(); if (onSelect != null) onSelect.on(channels.get(sel), at(channels.get(sel), cursor)); }
    private void open() { if (onOpen != null) onOpen.on(channels.get(sel), at(channels.get(sel), cursor)); }

    private boolean vertical(int by) {
        int to = Math.max(0, Math.min(channels.size() - 1, sel + by));
        if (to == sel) return false;
        sel = to;
        float y = sel * (float) rowH, h = getHeight() - headH;
        if (y < top + rowH) top = Math.max(0, y - rowH);
        if (y + 2 * rowH > top + h) top = Math.min(maxTop(), y + 2 * rowH - h);
        select();
        return true;
    }

    private boolean horizontal(int dir) {
        Store.Programme p = at(channels.get(sel), cursor);
        long t;
        if (dir > 0) t = p != null ? p.stop : (cursor / STEP + 1) * STEP;
        else t = (p != null ? p.start : cursor / STEP * STEP) - 1;
        long now = System.currentTimeMillis();
        if (t < now / STEP * STEP - PAST + STEP) return false; // leaves the grid towards the menu
        if (t > now + AHEAD - STEP) return true;
        // Going back from a future programme lands on its start, so the cursor is never off screen.
        if (dir < 0) { Store.Programme q = at(channels.get(sel), t); if (q != null && q.start > left) t = q.start; }
        cursor = t;
        if (cursor < left) left = clampLeft(cursor / STEP * STEP);
        else if (cursor > left + span() * 3 / 4) left = clampLeft(cursor / STEP * STEP - STEP);
        select();
        return true;
    }

    @Override public boolean onKeyDown(int k, KeyEvent e) {
        if (channels.isEmpty()) return super.onKeyDown(k, e);
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_DOWN: vertical(1); return true;
            case KeyEvent.KEYCODE_DPAD_UP: return vertical(-1) || e.getRepeatCount() > 0 || super.onKeyDown(k, e);
            case KeyEvent.KEYCODE_CHANNEL_DOWN: case KeyEvent.KEYCODE_PAGE_DOWN: vertical(7); return true;
            case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_PAGE_UP: vertical(-7); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return horizontal(1);
            case KeyEvent.KEYCODE_DPAD_LEFT:
                // From what is on now, one more left goes to the menu instead of into the past.
                if (onNow()) return e.getRepeatCount() > 0 || super.onKeyDown(k, e);
                horizontal(-1);
                return true;
            case KeyEvent.KEYCODE_MENU: if (onLong != null) onLong.on(channels.get(sel)); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_BUTTON_A:
                if (e.getRepeatCount() == 0) { longPressed = false; e.startTracking(); }
                return true;
            default: return super.onKeyDown(k, e);
        }
    }

    @Override public boolean onKeyLongPress(int k, KeyEvent e) {
        longPressed = true;
        if (onLong != null && !channels.isEmpty()) onLong.on(channels.get(sel));
        return true;
    }

    @Override public boolean onKeyUp(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_BUTTON_A) {
            if (!longPressed && e.isTracking() && !e.isCanceled() && !channels.isEmpty()) open();
            return true;
        }
        return super.onKeyUp(k, e);
    }

    @Override protected void onFocusChanged(boolean f, int d, android.graphics.Rect r) { super.onFocusChanged(f, d, r); invalidate(); }
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { top = Math.min(top, maxTop()); }

    @SuppressWarnings("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) { return touch.onTouchEvent(e); }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        long now = System.currentTimeMillis();
        float sp = getResources().getDisplayMetrics().scaledDensity;
        c.save();
        c.clipRect(0, headH, w, h);
        int first = (int) (top / rowH);
        for (int i = first; i < channels.size() && headH + i * rowH - top < h; i++) {
            Item ch = channels.get(i);
            float y = headH + i * rowH - top;
            boolean selRow = i == sel;
            c.save();
            c.clipRect(nameW, headH, w, h);
            List<Store.Programme> l = row(ch);
            long right = left + span();
            if (l != null) {
                long edge = left;
                for (Store.Programme p : l) {
                    if (p.stop <= left || p.start >= right) continue;
                    if (p.start > edge + MIN) cell(c, edge, p.start, y, "", selRow && cursor >= edge && cursor < p.start, false, sp);
                    boolean on = selRow && cursor >= p.start && cursor < p.stop;
                    cell(c, p.start, p.stop, y, p.title, on, p.start <= now && p.stop > now, sp);
                    edge = p.stop;
                }
                if (edge < right) cell(c, edge, right + STEP, y, l.isEmpty() ? "No guide listing" : "", selRow && cursor >= edge, false, sp);
            }
            c.restore();
            text.setTypeface(bold);
            text.setTextSize(14 * sp);
            text.setColor(selRow ? Ui.ACCENT : Ui.TEXT);
            String n = (ch.number > 0 ? ch.number + "  " : "") + ch.name;
            label(c, n, Ui.dp(getContext(), 4), y, nameW - Ui.dp(getContext(), 14));
        }
        c.restore();

        // Time header and the line for this moment.
        text.setTypeface(regular);
        text.setTextSize(13 * sp);
        text.setColor(Ui.MUTED);
        for (long t = (left + STEP - 1) / STEP * STEP; t < left + span(); t += STEP)
            c.drawText(Ui.clock(getContext(), t), nameW + (t - left) * pxPerMs + gap * 2, headH * 0.6f, text);
        float x = nameW + (now - left) * pxPerMs;
        if (x >= nameW && x < w) {
            fill.setColor(Ui.LIVE);
            c.drawRect(x - gap / 3f, headH - gap * 2, x + gap / 3f, h, fill);
            c.drawCircle(x, headH - gap * 2, gap * 1.3f, fill);
        }
    }

    private void cell(Canvas c, long a, long b, float y, String s, boolean on, boolean live, float sp) {
        float x1 = nameW + (a - left) * pxPerMs, x2 = nameW + (b - left) * pxPerMs;
        boolean focus = on && isFocused();
        box.set(x1, y, x2 - gap, y + rowH - gap);
        fill.setColor(focus ? Ui.ACCENT : on || live ? Ui.RAISED : Ui.PANEL);
        c.drawRoundRect(box, gap * 1.5f, gap * 1.5f, fill);
        if (s.isEmpty()) return;
        text.setTypeface(regular);
        text.setTextSize(14 * sp);
        text.setColor(focus ? Ui.INK : live || on ? Ui.TEXT : Ui.MUTED);
        float tx = Math.max(x1, nameW) + gap * 3;
        label(c, s, tx, y, x2 - gap * 3 - tx);
    }

    private void label(Canvas c, String s, float x, float y, float room) {
        if (room < gap * 5) return;
        String fit = TextUtils.ellipsize(s, text, room, TextUtils.TruncateAt.END).toString();
        c.drawText(fit, x, y + (rowH - gap) / 2f - (text.ascent() + text.descent()) / 2, text);
    }
}
