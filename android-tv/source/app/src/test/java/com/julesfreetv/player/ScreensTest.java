package com.julesfreetv.player;

import static org.junit.Assert.*;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.KeyEvent;
import android.view.View;

import com.julesfreetv.player.core.Item;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Loads a small made-up provider through the real app and walks the screens with remote keys. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w960dp-h540dp-land-television-xhdpi")
public class ScreensTest {
    private MockWebServer server;
    private Activity a;

    @Before public void setUp() throws Exception {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false); // a TV has a remote
        Shadows.shadowOf(androidx.test.core.app.ApplicationProvider.<android.app.Application>getApplicationContext().getPackageManager())
                .setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK, true);
        server = new MockWebServer();
        server.setDispatcher(new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest r) { return new MockResponse().setBody(answer(r.getPath())); }
        });
        server.start();
        Repo.Source s = new Repo.Source();
        s.id = "t"; s.name = "Test provider"; s.server = "http://127.0.0.1:" + server.getPort(); s.user = "u"; s.pass = "p";
        App.repo.save(s);
        until(() -> App.repo.catalogs[0] != null && !App.repo.guideLoading && !App.repo.now.isEmpty());
    }

    @After public void tearDown() throws Exception { server.shutdown(); }

    private static String answer(String q) {
        String[] shows = {"Morning Report", "The Long Way Home", "Harbour Lights", "Match of the Day", "Quiz Night", "Coast to Coast", "Late Film"};
        StringBuilder b = new StringBuilder();
        if (q.startsWith("/xmltv")) {
            SimpleDateFormat f = new SimpleDateFormat("yyyyMMddHHmmss '+0000'", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            b.append("<tv>");
            long base = System.currentTimeMillis() / 3600_000L * 3600_000L - 4 * 3600_000L;
            for (int c = 1; c <= 60; c++) {
                long t = base;
                for (int k = c; t < base + 30 * 3600_000L; k++) {
                    long d = new long[]{30, 60, 90, 45}[k % 4] * 60_000;
                    b.append("<programme start=\"").append(f.format(new Date(t))).append("\" stop=\"").append(f.format(new Date(t + d)))
                            .append("\" channel=\"c").append(c).append("\"><title>").append(shows[k % 7])
                            .append("</title><desc>A short description that runs to a couple of lines so the layout can be checked properly.</desc></programme>");
                    t += d;
                }
            }
            return b.append("</tv>").toString();
        }
        if (q.contains("categories")) return "[{\"category_id\":1,\"category_name\":\"News\"},{\"category_id\":2,\"category_name\":\"Sports\"}]";
        if (q.contains("get_series_info")) return "{\"episodes\":{\"1\":[{\"id\":1,\"episode_num\":1,\"title\":\"Part 1\"},{\"id\":2,\"episode_num\":2,\"title\":\"Part 2\"}],\"2\":[{\"id\":3,\"episode_num\":1,\"title\":\"Return\"}]}}";
        if (q.contains("get_vod_info")) return "{\"info\":{\"plot\":\"A lighthouse keeper finds a boat.\",\"genre\":\"Drama\"}}";
        String id = q.contains("get_series") ? "series_id" : "stream_id";
        b.append("[");
        for (int i = 1; i <= 60; i++) b.append(i > 1 ? "," : "").append("{\"num\":").append(i).append(",\"name\":\"").append(q.contains("live") ? "Channel " : "Title ").append(i)
                .append("\",\"").append(id).append("\":").append(i).append(",\"epg_channel_id\":\"c").append(i).append("\",\"category_id\":").append(i % 2 + 1).append("}");
        return b.append("]").toString();
    }

    private interface Check { boolean ok(); }
    private static void until(Check c) throws Exception {
        for (int i = 0; i < 400; i++) { ShadowLooper.idleMainLooper(); if (c.ok()) return; Thread.sleep(25); }
        fail("timed out");
    }
    private void settle() throws Exception { for (int i = 0; i < 12; i++) { ShadowLooper.idleMainLooper(60, java.util.concurrent.TimeUnit.MILLISECONDS); Thread.sleep(15); } }

    private void key(int... ks) throws Exception {
        for (int k : ks) {
            View d = a.getWindow().getDecorView();
            boolean used = a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, k));
            a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, k));
            if (!used) {
                int dir = k == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT : k == KeyEvent.KEYCODE_DPAD_RIGHT ? View.FOCUS_RIGHT
                        : k == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : k == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN : 0;
                View f = focus();
                View n = dir == 0 || f == null ? null : f.focusSearch(dir);
                if (n != null) n.requestFocus(dir);
            }
            settle();
        }
    }

    private void shot(String name) throws Exception {
        settle();
        View d = a.getWindow().getDecorView();
        Bitmap b = Bitmap.createBitmap(d.getWidth(), d.getHeight(), Bitmap.Config.ARGB_8888);
        d.draw(new Canvas(b));
        File f = new File("build/screens/" + name + ".png");
        f.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 90, o); }
    }

    private <T extends Activity> void launch(Class<T> c) throws Exception {
        ActivityController<T> k = Robolectric.buildActivity(c);
        a = k.setup().windowFocusChanged(true).get();
        settle();
    }

    private static final int L = KeyEvent.KEYCODE_DPAD_LEFT, R = KeyEvent.KEYCODE_DPAD_RIGHT, U = KeyEvent.KEYCODE_DPAD_UP, D = KeyEvent.KEYCODE_DPAD_DOWN, OK = KeyEvent.KEYCODE_DPAD_CENTER;

    private View focus() { return a.getWindow().getDecorView().findFocus(); }
    private String focused() { View v = focus(); return v == null ? "none" : "" + v.getContentDescription(); }

    @Test public void livePage() throws Exception {
        launch(MainActivity.class);
        assertEquals("Live", focused());
        key(R);
        assertTrue(focused(), focused().startsWith("All channels"));
        key(R);
        assertTrue(focused(), focused().startsWith("Channel 1,"));
        for (int i = 0; i < 30; i++) key(D);
        assertTrue(focused(), focused().startsWith("Channel 31,"));
        shot("live");
        key(L);
        assertTrue(focused(), focused().startsWith("All channels"));
        key(D);
        focus().performClick();
        settle();
        key(D);
        assertTrue(focused(), focused().startsWith("Channel 3,"));
        key(L, L);
        assertEquals("Live", focused());
    }

    @Test public void guidePage() throws Exception {
        launch(MainActivity.class);
        key(D);
        focus().performClick();
        settle();
        assertEquals("Channel guide", focused());
        key(D, D, R, R);
        shot("guide"); // drawing asks for the rows it needs, so the second picture has them
        shot("guide");
        for (int i = 0; i < 4; i++) key(U);
        assertFalse(focused(), focused().equals("Channel guide"));
        key(D);
        key(L, L, L);
        assertEquals("Guide", focused());
    }

    @Test public void moviesAndSearchAndSettings() throws Exception {
        launch(MainActivity.class);
        key(D, D);
        focus().performClick();
        until(() -> App.repo.catalogs[1] != null);
        settle();
        key(R, R, D);
        shot("movies");
        assertEquals("Title 6", focused());
        key(L, L);
        assertEquals("Movies", focused());
        key(D, D, R);
        ((android.widget.EditText) focus()).setText("quiz");
        ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS);
        key(D, D); // the first press only moves the text cursor to the end
        shot("search");
        assertTrue("" + focused(), focused().contains("Quiz Night"));
        a.onBackPressed();
        settle();
        key(D, R);
        assertEquals("Test provider, Playlist in use", focused());
        shot("settings");
    }

    @Test public void seriesDetail() throws Exception {
        App.repo.load(Item.SERIES, false);
        until(() -> App.repo.catalogs[2] != null);
        App.repo.selected = App.repo.catalogs[2].items.get(0);
        launch(DetailActivity.class);
        until(() -> focused().startsWith("Part 1"));
        shot("series");
        key(L, D);
        key(R);
        assertTrue(focused(), focused().startsWith("Return"));
    }

    @Test public void movieDetailAndAddPlaylist() throws Exception {
        App.repo.load(Item.MOVIE, false);
        until(() -> App.repo.catalogs[1] != null);
        App.repo.selected = App.repo.catalogs[1].items.get(0);
        launch(DetailActivity.class);
        until(() -> focus() != null);
        shot("movie");
        launch(SourceActivity.class);
        shot("addplaylist");
    }
}
