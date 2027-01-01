package com.julesfreetv.player;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.bumptech.glide.Glide;

import java.util.Date;

/** Small toolkit that keeps every screen on the same colours, sizes and focus style. */
final class Ui {
    static final int BG = 0xFF0C1A1C, PANEL = 0xFF13272A, RAISED = 0xFF1D383C, ACCENT = 0xFFFFB627,
            TEXT = 0xFFF5EFE0, MUTED = 0xFF9DB3B2, LIVE = 0xFFFF5A4E, INK = 0xFF0C1A1C;

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static boolean isTouch(Context c) {
        PackageManager pm = c.getPackageManager();
        return !pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) && pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN);
    }

    private static Typeface regular, semibold;

    /** Barlow, the same family the Samsung version uses. */
    static Typeface font(Context c, boolean bold) {
        if (regular == null) {
            regular = Typeface.createFromAsset(c.getAssets(), "barlow-400.ttf");
            semibold = Typeface.createFromAsset(c.getAssets(), "barlow-600.ttf");
        }
        return bold ? semibold : regular;
    }

    static TextView text(Context c, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setTypeface(font(c, bold));
        return t;
    }

    static TextView line(Context c, float sp, int color, boolean bold) {
        TextView t = text(c, sp, color, bold);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    static GradientDrawable box(Context c, int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radius));
        return g;
    }

    /** Marigold when focused, a quiet panel when chosen, otherwise the resting colour. */
    static Drawable focusable(Context c, int rest) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, box(c, ACCENT, 8));
        s.addState(new int[]{android.R.attr.state_pressed}, box(c, ACCENT, 8));
        s.addState(new int[]{android.R.attr.state_activated}, box(c, RAISED, 8));
        s.addState(new int[]{}, box(c, rest, 8));
        return s;
    }

    static TextView button(Context c, String label, View.OnClickListener l) {
        TextView b = line(c, 16, TEXT, true);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 20), dp(c, 12), dp(c, 20), dp(c, 12));
        b.setBackground(focusable(c, RAISED));
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnFocusChangeListener((v, f) -> b.setTextColor(f ? INK : TEXT));
        b.setOnClickListener(l);
        return b;
    }

    static LinearLayout column(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    static LinearLayout row(Context c) { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l; }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }
    static LinearLayout.LayoutParams gap(Context c, int w, int h, float left, float top) {
        LinearLayout.LayoutParams p = lp(w, h);
        p.leftMargin = dp(c, left);
        p.topMargin = dp(c, top);
        return p;
    }
    static FrameLayout.LayoutParams at(int w, int h, int gravity) { return new FrameLayout.LayoutParams(w, h, gravity); }

    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT, FILL = ViewGroup.LayoutParams.MATCH_PARENT;

    static String clock(Context c, long t) { return DateFormat.getTimeFormat(c).format(new Date(t)); }

    static String length(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }

    static void image(ImageView v, String url) {
        if (url == null || !url.startsWith("http")) { Glide.with(v.getContext().getApplicationContext()).clear(v); v.setImageDrawable(null); return; }
        Glide.with(v.getContext().getApplicationContext()).load(url).into(v);
    }

    private Ui() { }
}
