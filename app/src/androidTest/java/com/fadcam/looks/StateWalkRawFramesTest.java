package com.fadcam.looks;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Set;

/**
 * STATE walk (STU-undotitle): what only the effects chain can draw right, a picture with a green screen or something with a mask, is never shown
 * by its own view: as it comes in while the film plays, as the playhead is put on it, in no frame of the app. As Undo brings back what was deleted
 * it is, for one frame: Undo shows its view anew before the chain is planned. That is older and not mended; here it may not grow.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkRawFramesTest {
    private static final long FROM = 2000, TO = 4000;

    /** A green picture with a green screen: seen at all, it is raw. */
    private static FaditorProject project(String name) throws Exception {
        FaditorProject p = StateWalkMaskHand.film("raw frames " + name, 5000);
        TextOverlayItem o = StateWalkMaskHand.picture(p, "keyed", StateWalkMaskHand.GREEN, 0.5f, 0.5f, 0.5f, 3, FROM, TO);
        CompositingSpec key = o.getOrCreateCompositing();
        key.keyEnabled = true;
        key.keyColor = StateWalkMaskHand.GREEN & 0xFFFFFF;
        TextOverlayItem by = StateWalkMaskHand.picture(p, "plain", StateWalkMaskHand.YELLOW, 0.5f, 0.1f, 0.12f, 4, 0, 5000);
        by.setOverlayBlendMode(com.fadcam.ui.faditor.model.BlendModes.LIGHTEN);      // the chain runs all along
        return p;
    }

    private static boolean chainHas(StateWalkMaskHand h, String id) { return ((Set<?>) Look.get(h.a, "compositeOverlays")).contains(id); }

    private interface Does { void run() throws Exception; }

    private static void never(StateWalkMaskHand h, String name, String id, long rest, Does does) { atMost(0, h, name, id, rest, does); }

    private static void atMost(int frames, StateWalkMaskHand h, String name, String id, long rest, Does does) {
        h.look.step(name, () -> {
            StateWalkTitleFramesTest.Frames f = new StateWalkTitleFramesTest.Frames(h, id, 1, 0f, 0f);
            View all = h.a.getWindow().getDecorView();
            Bitmap[] raw = {null};
            f.whenOwn = () -> {
                raw[0] = Bitmap.createBitmap(all.getWidth(), all.getHeight(), Bitmap.Config.ARGB_8888);
                PixelCopy.request(h.a.getWindow(), raw[0], done -> h.look.info(name + ": the raw frame's picture: " + done), new Handler(Looper.getMainLooper()));
            };
            f.start();
            does.run();
            Look.sleep(rest);
            f.stop(h, name);
            if (raw[0] != null) h.save(raw[0], name + "-raw");
            h.save(h.glance(), name);
            if (!chainHas(h, id)) throw new AssertionError("NOT TRIED: the chain does not have it");
            if (f.own + f.both > frames) throw new AssertionError("its own view was seen in " + (f.own + f.both) + " frames: " + f.said);
        });
    }

    /** Studio asks first. */
    private static void delete(StateWalkMaskHand h) {
        int before = h.steps();
        h.tool("Delete");
        if (h.steps() == before) h.look.tap(h.look.waitFor("Remove", v -> Look.says(v, "Remove", true), 5000));
        Look.sleep(3000);
    }

    private static void play(StateWalkMaskHand h) {
        h.playhead(1000);
        View b = h.a.findViewById(R.id.btn_play_pause);
        Look.main(b::performClick);
        long until = SystemClock.uptimeMillis() + 20_000;
        while ((Long) Look.get(h.a, "lastPlayheadAbsoluteMs") < FROM + 600 && SystemClock.uptimeMillis() < until) Look.sleep(20);
        Look.main(b::performClick);
    }

    /** In a project nobody has changed, and again after a change. */
    @Test public void aGreenScreenComesIn() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-raw-key")) {
            h.open(project("key"));
            String id = h.item("keyed").getId();
            never(h, "1-played-in", id, 4000, () -> play(h));
            h.playhead(500);
            never(h, "2-playhead-put-on-it", id, 5000, () -> h.playhead(3000));
            h.choose(h.item("plain").getId(), 0.5f, 0.1f);
            delete(h);
            h.look.step("3-changed", () -> { if (h.steps() == 0) throw new AssertionError("NOT TRIED: nothing was changed"); });
            h.look.tap(h.a.findViewById(R.id.btn_undo));
            Look.sleep(3000);
            h.letGo();
            never(h, "4-played-in-after-a-change", id, 4000, () -> play(h));
            h.playhead(500);
            never(h, "5-playhead-put-on-it-after-a-change", id, 5000, () -> h.playhead(3000));
            h.end();
        }
    }

    /** Deleted, and brought back by Undo with the playhead on it. */
    @Test public void undoBringsAGreenScreenBack() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-raw-undo")) {
            h.open(project("undo"));
            String id = h.item("keyed").getId();
            h.playhead(3000);
            h.choose(id, 0.5f, 0.5f);
            delete(h);
            h.look.step("1-deleted", () -> { if (chainHas(h, id)) throw new AssertionError("NOT TRIED: it is still there"); });
            atMost(1, h, "2-undo", id, 6000, () -> h.look.tap(h.a.findViewById(R.id.btn_undo)));
            h.end();
        }
    }

    /** A title with a mask, the same; then its mask taken off by Undo and given back by Redo while it stands there. */
    @Test public void undoBringsAMaskedTitleBack() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-raw-mask")) {
            FaditorProject p = project("mask");
            StateWalkTitleHand.title(p, "MMMMM", 0.5f, 0.2f, 0, 5000);
            h.open(p);
            String id = h.item("MMMMM").getId();
            h.playhead(1000);
            h.maskTab(id, 0.5f, 0.5f, true);
            int before = h.steps();
            h.addMask(50, 50, 24, 60);
            h.letGo();
            Look.sleep(3000);
            int masked = h.steps();
            h.look.step("1-masked", () -> {
                if (masked <= before || !CompositingSpec.masked(h.item("MMMMM").getCompositing())) throw new AssertionError("NOT TRIED: it has no mask");
            });
            h.undoTo(before);
            Look.sleep(4000);
            never(h, "2-redo-gives-the-mask-back", id, 6000, () -> h.redoTo(masked));
            h.choose(id, 0.5f, 0.5f);
            delete(h);
            h.look.step("3-deleted", () -> { if (chainHas(h, id)) throw new AssertionError("NOT TRIED: it is still there"); });
            atMost(1, h, "3-undo-brings-it-back", id, 6000, () -> h.look.tap(h.a.findViewById(R.id.btn_undo)));
            h.end();
        }
    }
}
