package com.fadcam.looks;

import android.net.Uri;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * STATE walk, the scissors 0.2 s after a cut of the film. A title, a picture, a video overlay and a sound, each chosen in turn: the
 * button shows the scissors and cuts what is chosen, the film's clips stay as they are, one Undo each. With none of them chosen the
 * same button offers to join the film's two pieces, and does.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkSplitLayersTest {
    private static final long CUT = 2000, HEAD = 2200;

    private StateWalkMaskHand h;
    private StateWalkTitleHand t;

    private interface Count { int of(Timeline t); }

    private static Uri quiet() throws Exception {
        File f = new File(Look.app().getCacheDir(), "TEST-walk-quiet.wav");
        int rate = 8000, bytes = rate * 2 * 5;
        ByteBuffer b = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + bytes).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(bytes);
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b.array()); }
        return Uri.fromFile(f);
    }

    private static FaditorProject project() throws Exception {
        FaditorProject p = StateWalkTitleHand.films("split layers", 0.8f, 0.16f, 500, 3500);
        StateWalkTitleHand.title(p, "WORDS", 0.2f, 0.12f, 500, 3500);
        Clip v = new Clip(p.getTimeline().getClip(1).getSourceUri(), 3000);
        v.setOutPointMs(3000);
        v.setAudioMuted(true);
        v.setLayerId("video");
        v.setOverlayStartMs(500);
        KeyframeSet place = new KeyframeSet();
        place.getOrCreate(KeyframeSet.X).put(0, 0.8f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.Y).put(0, 0.5f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.SCALE).put(0, 0.3f, Easing.LINEAR);
        v.setOverlayTransform(place);
        p.getTimeline().addOverlayClip(v);
        p.getTimeline().getOrCreateTrackFlags("video").zIndex = 3;
        AudioClip s = new AudioClip(quiet(), 5000);
        s.setOutPointMs(3000);
        s.setLabel("quiet");
        s.setLayerId("audio");
        s.setOffsetMs(500);
        p.getTimeline().addAudioClip(s, false);
        return p;
    }

    private String icon() {
        String[] is = {null};
        Look.main(() -> is[0] = String.valueOf(((TextView) Look.get(h.a, "toolSplitIcon")).getText()));
        return is[0];
    }

    private void cuts(String what, String id, Count count, int steps) {
        h.look.step(what, () -> {
            h.letGo();
            h.playhead(HEAD);
            int had = count.of(t.f.timeline()), clips = t.f.clips();
            Look.main(() -> t.f.strip().selectLayerItemById(id));
            Look.sleep(1200);
            if (!id.equals(h.chosen())) throw new AssertionError("chosen is " + h.chosen());
            String shows = icon();
            h.look.shot(what);
            t.s.tool(R.id.tool_split);
            h.look.shot(what + "-after");
            String line = what + ": the button showed " + shows + "; pieces " + had + " to " + count.of(t.f.timeline()) + ", clips of the film " + clips
                    + " to " + t.f.clips() + ", steps " + steps + " to " + h.steps();
            h.look.info(line);
            if (!"content_cut".equals(shows) || count.of(t.f.timeline()) != had + 1 || t.f.clips() != clips || h.steps() != steps + 1) throw new AssertionError(line);
        });
        h.undoTo(steps);
    }

    @Test public void theScissorsCutWhatIsChosen() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-split-layers")) {
            h = hand;
            t = new StateWalkTitleHand(h);
            h.open(project());
            t.f.split(CUT, 0);
            int steps = h.steps(), clips = t.f.clips();
            cuts("title", h.item("WORDS").getId(), x -> x.getTextOverlays().size(), steps);
            cuts("picture", h.item("still").getId(), x -> x.getTextOverlays().size(), steps);
            cuts("video-overlay", t.f.timeline().getOverlayClips().get(0).getId(), x -> x.getOverlayClips().size(), steps);
            cuts("sound", t.f.timeline().getAudioClips().get(0).getId(), x -> x.getAudioClips().size(), steps);
            h.look.step("nothing-chosen-joins", () -> {
                h.film(1);
                h.playhead(HEAD);
                String shows = icon();
                h.look.shot("nothing-chosen");
                t.s.tool(R.id.tool_split);
                String line = "no layer chosen: the button showed " + shows + "; clips of the film " + clips + " to " + t.f.clips();
                h.look.info(line);
                if (!"healing".equals(shows) || t.f.clips() != clips - 1) throw new AssertionError(line);
            });
            h.end();
        }
    }
}
