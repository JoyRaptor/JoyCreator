package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * STATE walk, "an edit made while paused shows at once": every slider of an open drawer, tab by tab. One is pulled with the playhead
 * standing and the picture read; then the playhead goes away and comes back to the same moment. What that changes in the picture, the
 * pull had not shown. The drawer stays open, as closing it may draw the picture anew: the picture is put together from its own views,
 * as an upright drawer lies over it on the screen.
 */
final class StateWalkPausedHand {
    private static final int W = StateWalkMaskHand.W, H = StateWalkMaskHand.H;
    /** Where the playhead stands, and where it goes in between. */
    static final long AT = 1500, AWAY = 2400;
    /** Mean difference of two pictures in levels of 255: under this nothing is told apart. */
    private static final double NOTHING = 0.15;

    private final StateWalkMaskHand h;
    private final List<String> still = new ArrayList<>();
    private int looked, shown;

    StateWalkPausedHand(StateWalkMaskHand h) { this.h = h; }

    /** A picture with something in it, half red and half green with a white bar across, so that a place, a turn and a key all show. */
    static TextOverlayItem picture(FaditorProject p) throws Exception {
        File f = new File(Look.app().getCacheDir(), "TEST-walk-halves.png");
        Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(StateWalkMaskHand.RED);
        Paint paint = new Paint();
        paint.setColor(0xFF10E010);
        c.drawRect(320, 0, 640, 360, paint);
        paint.setColor(0xFFFFFFFF);
        c.drawRect(0, 150, 640, 200, paint);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        TextOverlayItem o = TextOverlayItem.createImage(android.net.Uri.fromFile(f).toString(), 0.5f, 0.5f, 0.4f);
        o.setName("halves");
        o.setLayerId("halves");
        o.setTimeRange(0, 4000);
        o.setCenter(0.5f, 0.5f);
        p.getTimeline().addTextOverlay(o);
        p.getTimeline().getOrCreateTrackFlags("halves").zIndex = 3;
        return o;
    }

    private ObjectDrawer drawer() { return (ObjectDrawer) Look.get(h.a, "objectDrawer"); }

    private List<String> tabs() {
        List<String> names = new ArrayList<>();
        List<?> tabs = (List<?>) Look.get(drawer(), "tabs");
        for (Object t : tabs) names.add(String.valueOf(Look.call(t, "pillLabel")));
        return names;
    }

    private List<SeekBar> sliders() {
        List<SeekBar> all = new ArrayList<>();
        Look.main(() -> gather(drawer(), all));
        return all;
    }

    private static void gather(View v, List<SeekBar> all) {
        if (!v.isShown()) return;
        if (v instanceof SeekBar) { if (v.isEnabled()) all.add((SeekBar) v); return; }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) gather(((ViewGroup) v).getChildAt(i), all);
    }

    /** Every tab of the open drawer, and every slider in it. What opens a tab's sliders is pressed first. */
    void everySlider() throws Exception {
        List<String> names = tabs();
        h.look.info("the drawer's tabs: " + names);
        for (String tab : names) h.look.step("tab-" + tab, () -> tab(tab));
        h.look.info(looked + " sliders pulled, " + shown + " changed the picture; no difference made by " + still);
        h.look.step("most-sliders-change-the-picture", () -> {
            if (shown < 4) throw new AssertionError("only " + shown + " of " + looked + " sliders changed the picture: this test looked at nothing");
        });
    }

    private void tab(String tab) throws Exception {
        h.tab(tab);
        Look.sleep(800);
        String key = Look.app().getString(R.string.faditor_key_enable);
        boolean keyed = tab.equals(Look.app().getString(R.string.faditor_key_section));
        if (tab.equals(Look.app().getString(R.string.faditor_mask_title))) {
            h.pressInDrawer("Add a mask shape");
            Look.sleep(700);
            h.tick(StateWalkMaskHand.INSIDE, true);
        } else if (keyed) h.tick(key, true);
        else if (tab.equals(Look.app().getString(R.string.drawer_tab_effects))) new StateWalkEditHand(h).addEffect("Invert");
        h.look.shot("tab-" + tab);
        int n = sliders().size();
        h.look.info(tab + " has " + n + " sliders");
        for (int i = 0; i < n; i++) {
            List<SeekBar> now = sliders();
            if (i >= now.size()) { h.look.info(tab + ": " + now.size() + " sliders now, there were " + n); break; }
            CharSequence says = now.get(i).getContentDescription();
            String name = tab + "-" + (i + 1) + "-" + (says == null ? "no-name" : says);
            int k = i;
            h.look.step(name, () -> one(name, k));
        }
        if (keyed) h.tick(key, false);
    }

    private void one(String name, int i) throws Exception {
        Bitmap before = seen();
        SeekBar b = sliders().get(i);
        int was = b.getProgress();
        float share = was / (float) b.getMax();
        pull(b, share < 0.6f ? share + 0.2f : share - 0.2f);
        int is = b.getProgress();
        if (is == was) throw new AssertionError("the slider did not move from " + was + " of " + b.getMax());
        Look.sleep(800);
        Bitmap now = seen();
        h.playhead(AWAY);
        h.playhead(AT);
        Bitmap due = seen();
        if (!drawerUp()) throw new AssertionError("the drawer closed as the playhead moved");
        double made = apart(before, due), late = apart(now, due);
        looked++;
        h.look.info(String.format(Locale.US, "%s: %d to %d of %d; the scrubbed picture is %.2f from the one before the pull, %.2f from the one right after it", name, was, is, b.getMax(), made, late));
        boolean bad = late > NOTHING && late > 0.2 * made;
        if (made > NOTHING) shown++; else still.add(name);
        if (bad) { save(before, name + "-a-before"); save(now, name + "-b-pulled"); save(due, name + "-c-scrubbed"); }
        List<SeekBar> after = sliders();
        if (i < after.size()) pull(after.get(i), share);
        if (bad) throw new AssertionError(String.format(Locale.US, "after the pull the picture stood %.2f from what a scrub then showed (the whole change is %.2f)", late, made));
    }

    private boolean drawerUp() {
        boolean[] up = {false};
        Look.main(() -> up[0] = drawer() != null && drawer().isShowing());
        return up[0];
    }

    private static void pull(SeekBar b, float to) {
        Look.main(() -> b.requestRectangleOnScreen(new Rect(0, 0, b.getWidth(), b.getHeight()), true));
        Look.sleep(600);
        Rect r = Look.placeNow(b);
        float from = r.left + b.getPaddingLeft(), wide = r.width() - b.getPaddingLeft() - b.getPaddingRight();
        Look.swipe(from + wide * b.getProgress() / b.getMax(), r.exactCenterY(), from + wide * to, r.exactCenterY(), 600);
        Look.sleep(700);
    }

    /** The picture once two looks agree, six at most. */
    private Bitmap seen() {
        Bitmap last = null;
        for (int i = 0; i < 6; i++) {
            Look.sleep(500);
            Bitmap now = together();
            if (last != null && apart(last, now) < 0.02) return now;
            last = now;
        }
        return last;
    }

    /** The film's part of the screen as its own views draw it, without what lies over them. */
    private Bitmap together() {
        Bitmap[] out = {null};
        RectF film = (RectF) Look.call(h.a, "computeCanvasRect");
        Look.main(() -> {
            View over = (View) Look.get(h.a, "overlayLayer"), group = h.a.findViewById(R.id.fx_below_group);
            out[0] = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out[0]);
            c.drawColor(Color.BLACK);
            c.scale(W / film.width(), H / film.height());
            c.translate(-film.left, -film.top);
            Rect zero = Look.place(over);
            for (View v : new View[]{group, over}) {
                Rect at = Look.place(v);
                int all = c.save();
                c.translate(at.left - zero.left, at.top - zero.top);
                draw(v, c);
                c.restoreToCount(all);
            }
        });
        return out[0];
    }

    /** A view drawn by software leaves its TextureViews out: their own pictures are put where they stand. */
    private static void draw(View v, Canvas c) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() == 0 || v.getWidth() == 0 || v.getHeight() == 0) return;
        if (v instanceof TextureView) {
            Bitmap b = ((TextureView) v).isAvailable() ? ((TextureView) v).getBitmap() : null;
            if (b != null) c.drawBitmap(b, null, new Rect(0, 0, v.getWidth(), v.getHeight()), alpha(v));
            return;
        }
        if (!holdsTexture(v)) {
            int all = c.saveLayerAlpha(0, 0, v.getWidth(), v.getHeight(), Math.round(v.getAlpha() * 255));
            v.draw(c);
            c.restoreToCount(all);
            return;
        }
        ViewGroup g = (ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) {
            View k = g.getChildAt(i);
            int all = c.save();
            c.translate(k.getLeft(), k.getTop());
            Matrix m = k.getMatrix();
            if (!m.isIdentity()) c.concat(m);
            draw(k, c);
            c.restoreToCount(all);
        }
    }

    private static Paint alpha(View v) {
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setAlpha(Math.round(v.getAlpha() * 255));
        return p;
    }

    private static boolean holdsTexture(View v) {
        if (v instanceof TextureView) return true;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (holdsTexture(((ViewGroup) v).getChildAt(i))) return true;
        return false;
    }

    private static double apart(Bitmap a, Bitmap b) {
        int[] p = new int[W * H], q = new int[W * H];
        a.getPixels(p, 0, W, 0, 0, W, H);
        b.getPixels(q, 0, W, 0, 0, W, H);
        long sum = 0;
        for (int i = 0; i < p.length; i++) {
            sum += Math.abs(Color.red(p[i]) - Color.red(q[i])) + Math.abs(Color.green(p[i]) - Color.green(q[i])) + Math.abs(Color.blue(p[i]) - Color.blue(q[i]));
        }
        return sum / (3.0 * p.length);
    }

    /** The reading itself: it shows the object, and a scrub with no edit changes nothing in it. */
    void theEyeIsRight() throws Exception {
        Bitmap one = seen();
        save(one, "0-read-under-the-drawer");
        h.playhead(AWAY);
        h.playhead(AT);
        Bitmap two = seen();
        double off = apart(one, two);
        h.look.info(String.format(Locale.US, "a scrub with no edit changes the picture by %.3f", off));
        h.look.step("0-a-scrub-alone-changes-nothing", () -> {
            if (off > NOTHING) { save(two, "0-read-after-a-scrub"); throw new AssertionError("a scrub alone changes the picture by " + off); }
        });
    }

    private void save(Bitmap b, String name) throws Exception {
        try (FileOutputStream o = new FileOutputStream(new File(h.look.dir, name.replaceAll("[^A-Za-z0-9]+", "-") + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }
}