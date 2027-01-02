package com.fadcam.looks;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.SystemClock;
import android.view.TextureView;
import android.view.View;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.player.FaditorPlayerManager;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Locale;

/**
 * STU-openblack: Studio opened, and the preview watched from the first moment for ten seconds, nothing touched. Three things are
 * told apart: what the film's own file has for its first picture, what reached the preview's video view, and what the screen shows.
 */
final class StateWalkOpenHand {
    static final long WATCH = 10_000;
    /** A picture counts as the film when this share of it is not black. */
    private static final double FILM = 0.5;

    final StateWalkMaskHand h;
    private final ProjectStorage storage = new ProjectStorage(Look.app());
    private String id;

    StateWalkOpenHand(StateWalkMaskHand h) { this.h = h; }

    static Clip clip(File film, long ms) {
        Clip c = new Clip(Uri.fromFile(film), ms);
        c.setOutPointMs(ms);
        return c;
    }

    /** The share of a picture that is not black. */
    static double lit(Bitmap b) {
        if (b == null) return -1;
        Bitmap s = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), 96, 54, true);
        int n = 0;
        for (int x = 0; x < 96; x++) for (int y = 0; y < 54; y++) {
            int p = s.getPixel(x, y);
            if (Math.max(Color.red(p), Math.max(Color.green(p), Color.blue(p))) > 32) n++;
        }
        return n / (96.0 * 54);
    }

    /** Whether the file's own first picture has the film in it; the first six are told. */
    boolean firstPicture(File film) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        StringBuilder s = new StringBuilder();
        double first = -1;
        try {
            r.setDataSource(film.getPath());
            for (int i = 0; i < 6; i++) {
                double is = lit(r.getFrameAtIndex(i));
                if (i == 0) first = is;
                s.append(String.format(Locale.US, " %.2f", is));
            }
        } finally { r.release(); }
        h.look.info("FILE " + film.getName() + ": not black in its first six pictures:" + s);
        return first > FILM;
    }

    void save(FaditorProject p) {
        if (!storage.save(p)) throw new AssertionError("the TEST project did not save");
        id = p.getId();
    }

    void delete() { if (id != null) storage.delete(id); }

    void leave() {
        Activity was = h.a;
        h.look.tap(h.a.findViewById(R.id.btn_close));
        for (int i = 0; i < 100 && !was.isDestroyed(); i++) Look.sleep(100);
        if (!was.isFinishing()) throw new AssertionError("the button at the top did not leave Studio");
        Look.sleep(1000);
    }

    /** Opens the project and watches: ms from the editor being there to the film on the screen, or -1 when it did not come. */
    long open(String name) throws Exception {
        Activity old = h.a;
        long asked = SystemClock.uptimeMillis();
        Look.app().startActivity(new Intent(Look.app(), FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        h.a = null;
        while (h.a == null) {
            if (SystemClock.uptimeMillis() - asked > 60_000) throw new AssertionError("the editor did not open");
            Activity r = Look.resumed();
            if (r instanceof FaditorEditorActivity && r != old && !r.isFinishing()) h.a = (FaditorEditorActivity) r;
            else Look.sleep(30);
        }
        long there = SystemClock.uptimeMillis();
        h.look.info(name + ": the editor was there " + (there - asked) + " ms after it was asked for");
        return watch(name, there);
    }

    long watch(String name, long from) throws Exception {
        long came = -1, saved = -1;
        double last = -1;
        StringBuilder row = new StringBuilder();
        for (long at; (at = SystemClock.uptimeMillis() - from) < WATCH; ) {
            Bitmap taken = Look.ins().getUiAutomation().takeScreenshot();
            Rect c = canvas();
            if (taken == null || c == null) { Look.sleep(100); continue; }
            Bitmap screen = taken.copy(Bitmap.Config.ARGB_8888, false);
            Bitmap b = Bitmap.createBitmap(screen, c.left, c.top, c.width(), c.height());
            double is = lit(b);
            row.append(String.format(Locale.US, " %d:%.2f/%s", at, is, view()));
            boolean now = is > FILM && came < 0;
            if (now) came = at;
            // Every second a picture is kept, and each time it goes from black to the film or back.
            if (now || at / 1000 != saved || last >= 0 && (is > FILM) != (last > FILM)) {
                saved = at / 1000;
                Bitmap small = Bitmap.createScaledBitmap(screen, screen.getWidth() / 2, screen.getHeight() / 2, true);
                try (FileOutputStream o = new FileOutputStream(new File(h.look.dir, String.format(Locale.US, "%s-%05d.png", name, at)))) {
                    small.compress(Bitmap.CompressFormat.PNG, 100, o);
                }
            }
            last = is;
            Look.sleep(150);
        }
        h.look.info(name + ": ms:share of the screen's picture not black/of the video view's:" + row);
        h.look.info(name + ": " + (came < 0 ? "BLACK for all of " + WATCH + " ms" : "the film showed at " + came + " ms") + "; at the end " + (last > FILM ? "the film" : "black"));
        return last > FILM ? came : -1;
    }

    /** Where the film's canvas is on the screen; null before it has been laid out. */
    private Rect canvas() {
        View layer = (View) Look.get(h.a, "overlayLayer");
        if (layer == null) return null;
        Rect at = Look.placeNow(layer);
        RectF r = (RectF) Look.call(h.a, "computeCanvasRect");
        if (r == null || r.width() < 10 || r.height() < 10) return null;
        Rect c = new Rect(at.left + Math.round(r.left), at.top + Math.round(r.top), at.left + Math.round(r.right), at.top + Math.round(r.bottom));
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        h.a.getWindowManager().getDefaultDisplay().getRealMetrics(m);
        return c.intersect(0, 0, m.widthPixels, m.heightPixels) ? c : null;
    }

    /** What the preview's own video view holds, and whether a picture ever came to it. */
    private String view() {
        String[] s = {"-"};
        Look.main(() -> {
            FaditorPlayerManager m = (FaditorPlayerManager) Look.get(h.a, "playerManager");
            TextureView v = m == null ? null : m.playerVideoTextureView();
            SurfaceTexture t = v == null ? null : v.getSurfaceTexture();
            if (t == null) return;
            s[0] = String.format(Locale.US, "%.2f%s%s", v.isAvailable() ? lit(v.getBitmap(96, 54)) : -1, t.getTimestamp() == 0 ? " none came" : "",
                    m.activeVideoPlayer() == null ? " no player" : " state " + m.activeVideoPlayer().getPlaybackState());
        });
        return s[0];
    }

    /** The film must be there within this time. */
    void shows(String name, long came, long within) {
        if (came < 0) throw new AssertionError(name + ": the preview stayed black");
        if (came > within) throw new AssertionError(name + ": the film came only after " + came + " ms");
    }
}
