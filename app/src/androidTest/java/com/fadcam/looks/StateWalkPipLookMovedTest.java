package com.fadcam.looks;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/**
 * STATE walk (STU-pipfilter), the second half of {@link StateWalkPipLookTest}, whose eyes it uses: the look of a small video that moves
 * with blur or has effect cards, of a clip lifted onto a layer, and what a look costs while the film plays.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPipLookMovedTest {
    private final StateWalkPipLookTest looks = new StateWalkPipLookTest();

    @Test public void movingWithBlurAndCards() throws Exception { looks.looks("walk-small-looks-3", StateWalkPipLookTest.THIRD); }

    /**
     * What a look costs while the film plays: a small masked video, which the GL preview draws either way, without a look, with Warm, and with Warm on the main clip in its place. Told, not
     * judged: how many frames a second that preview drew and how long one took it. Each is played twice, in turns.
     */
    @Test public void whatALookCostsWhilePlaying() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-small-look-cost")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            for (int round = 1; round <= 2; round++) for (String on : new String[]{"none", "small", "main"}) {
                FaditorProject p = StateWalkMaskHand.film("look cost " + on, 4000);
                StateWalkPipLookTest.small(p, "masked", 0, on.equals("small"));
                if (on.equals("main")) StateWalkPipLookTest.warm(p.getTimeline().getClip(0));
                Clip c = p.getTimeline().getOverlayClips().get(0);
                c.setOutPointMs(4000);
                h.open(p);
                e.see(200, "cost-" + on + "-" + round);
                com.fadcam.ui.faditor.compositor.FxPreviewTextureView v = h.a.findViewById(com.fadcam.R.id.fx_preview_view);
                android.view.View play = h.a.findViewById(com.fadcam.R.id.btn_play_pause);
                Look.main(play::performClick);
                Look.sleep(1000);
                long frames = v.getPilotFrameCount(), from = System.nanoTime(), ns = ((Number) Look.get(v, "pilotTotalFrameNs")).longValue();
                Look.sleep(2500);
                long drew = v.getPilotFrameCount() - frames, took = ((Number) Look.get(v, "pilotTotalFrameNs")).longValue() - ns;
                double s = (System.nanoTime() - from) / 1e9;
                Look.main(play::performClick);
                h.look.info(String.format(Locale.ROOT, "cost, round %d, Warm on %s: %.1f frames a second, %.1f ms to draw one (%d frames)", round, on, drew / s, took / 1e6 / Math.max(1, drew), drew));
                if (drew < 2) throw new AssertionError("NOT TRIED: the preview drew " + drew + " frames in " + s + " seconds");
            }
            h.end();
        }
    }

    /** A clip of the main track that has a look is lifted onto a layer: the look goes with it, saved and opened anew too. */
    @Test public void aLiftedClipKeepsItsLook() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-lifted-look")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            Bitmap[] seen = new Bitmap[2], film = new Bitmap[2];
            for (int i = 0; i < 2; i++) {
                FaditorProject p = StateWalkMaskHand.film("lifted " + i, 3000);
                Clip c = StateWalkShapeHand.clip('A', 2000);
                if (i == 1) StateWalkPipLookTest.warm(c);
                p.getTimeline().addClip(c);
                h.open(p);
                Look.call(h.a, "selectSegment", 1);
                Look.sleep(1200);
                Look.call(h.a, "moveSelectedClipToLayer");
                Look.sleep(1500);
                if (h.project().getTimeline().getOverlayClips().size() != 1) throw new AssertionError("the clip was not lifted");
                Clip up = h.project().getTimeline().getOverlayClips().get(0);
                h.look.info("lifted, it starts at " + up.getOverlayStartMs() + " ms, look " + up.getEffectStack().getLutId());
                Look.main(() -> up.moveOverlayTo(500));      // over the blue film, where the film cannot end under it
                Look.call(h.a, "refreshOverlayPreview");
                Look.call(h.a, "scheduleAutoSave");
                Look.sleep(3000);
                h.open(new ProjectStorage(Look.app()).load(p.getId()));
                seen[i] = e.see(1500, i == 0 ? "0-plain" : "1-warm");
                film[i] = StateWalkPipLookTest.frames(h, h.export(), i == 0 ? "0-plain" : "1-warm", new long[]{1500})[0];
                Look.sleep(8000);
            }
            h.look.step("in-the-preview", () -> looks.shows(h, "lifted, preview", "lifted", seen[0], seen[1], StateWalkMaskHand.BLUE));
            h.look.step("in-the-film", () -> looks.shows(h, "lifted, film", "lifted", film[0], film[1], StateWalkMaskHand.BLUE));
            h.look.step("alike", () -> looks.alike(h, "lifted", film[1], seen[1], film[0], seen[0]));
            h.end();
        }
    }
}