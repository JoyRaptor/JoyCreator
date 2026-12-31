package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * STATE walk, the line about the layers after a length change: a picture, a moving picture mixed in with Multiply, a title, an effect
 * layer, a sound and a video lie over the second clip. The first clip is trimmed, sped up, looped and deleted. Each time the line says
 * how many layers went along and by how much, "Leave them" puts them back at their time, and one Undo takes all of it back.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkMovedLineTest {
    private static final int LAYERS = 6;
    private static final long FROM = 3600, TO = 4800;

    private interface Edit { void run() throws Exception; }

    private StateWalkMaskHand h;
    private StateWalkShapeHand s;

    private static FaditorProject project() throws Exception {
        FaditorProject p = StateWalkShapeHand.films("moved line", "A3000 B3000");
        Timeline t = p.getTimeline();
        StateWalkMaskHand.picture(p, "still", StateWalkMaskHand.YELLOW, 0.12f, 0.8f, 0.2f, 1, FROM, TO);
        TextOverlayItem moving = StateWalkMaskHand.picture(p, "moving", StateWalkMaskHand.GREEN, 0.4f, 0.8f, 0.15f, 9, FROM, TO);
        StateWalkMaskHand.slides(moving, StateWalkMaskHand.X, 0.4f, 0.6f);
        moving.setOverlayBlendMode(com.fadcam.ui.faditor.model.BlendModes.MULTIPLY);
        TextOverlayItem title = new TextOverlayItem("title", Color.WHITE, 0.5f, 0.6f, 0.1f, 0f);
        title.setName("title");
        title.setLayerId("title");
        title.setTimeRange(FROM, TO);
        t.addTextOverlay(title);
        t.getOrCreateTrackFlags("title").zIndex = 7;
        AdjustmentLayer effect = new AdjustmentLayer();
        effect.setLayerId("effect");
        effect.setStartMs(FROM);
        effect.setDurationMs(TO - FROM);
        effect.getFx().add("invert");
        t.addAdjustmentLayer(effect);
        t.getOrCreateTrackFlags("effect").zIndex = 0;
        AudioClip sound = new AudioClip(android.net.Uri.fromFile(tone()), 1200);
        sound.setLayerId("sound");
        sound.setOffsetMs(FROM);
        t.addAudioClip(sound, false);
        Clip video = StateWalkShapeHand.clip('A', (int) (TO - FROM));
        video.setAudioMuted(true);
        video.setLayerId("video");
        video.setOverlayStartMs(FROM);
        KeyframeSet place = new KeyframeSet();
        place.getOrCreate(KeyframeSet.X).put(0, 0.85f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.Y).put(0, 0.8f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.SCALE).put(0, 0.25f, Easing.LINEAR);
        video.setOverlayTransform(place);
        t.addOverlayClip(video);
        t.getOrCreateTrackFlags("video").zIndex = 5;
        return p;
    }

    private static File tone() throws Exception {
        File f = new File(Look.app().getFilesDir(), "TEST_walk_moved.wav");
        int rate = 44100, n = rate * 12 / 10;
        ByteBuffer b = ByteBuffer.allocate(44 + n * 4).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * 4).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 2)
                .putInt(rate).putInt(rate * 4).putShort((short) 4).putShort((short) 16).put("data".getBytes()).putInt(n * 4);
        for (int i = 0; i < n; i++) {
            short v = (short) (6000 * Math.sin(2 * Math.PI * 440 * i / rate));
            b.putShort(v).putShort(v);
        }
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b.array()); }
        return f;
    }

    /** Where every layer starts, by its kind. */
    private Map<String, Long> starts() {
        Map<String, Long> m = new TreeMap<>();
        Look.main(() -> {
            Timeline t = s.timeline();
            for (TextOverlayItem o : t.getTextOverlays()) m.put("picture or title " + o.getName(), o.getStartMs());
            for (AdjustmentLayer l : t.getAdjustmentLayers()) m.put("effect", l.getStartMs());
            for (AudioClip c : t.getAudioClips()) m.put("sound", c.getOffsetMs());
            for (Clip c : t.getOverlayClips()) m.put("video", c.getOverlayStartMs());
        });
        return m;
    }

    private void all(String what, long at) {
        Map<String, Long> is = starts();
        h.look.info(what + ": " + is + ", all should be at " + at);
        if (is.size() != LAYERS) throw new AssertionError(is.size() + " layers: " + is);
        for (long v : is.values()) if (Math.abs(v - at) > 2) throw new AssertionError(what + ": " + is + ", should be " + at);
    }

    private String line(String part) {
        View v = h.look.wantPart(part, 5000);
        return ((TextView) v).getText().toString();
    }

    /** The edit; the line's words and its "Leave them"; one Undo; one Redo; Undo again. */
    private void walk(String name, long about, Edit edit) {
        int before = h.steps();
        h.look.step(name, () -> {
            s.choose(0);
            double was = s.startOf(s.clips());
            long stood = s.head();
            h.look.info(name + ": before it the preview at " + stood + " ms is " + StateWalkShapeHand.read(s.settled(s.now(name + "-before"), name + "-before", stood, 2.5)) + ", due " + s.due(stood));
            edit.run();
            String moved = line("with the clips");
            View leave = h.look.want("Leave them", 3000);
            double change = s.startOf(s.clips()) - was;
            h.look.info(name + ": \"" + moved + "\"; the clips are " + Math.round(change) + " ms longer; " + s.told());
            Map<String, Long> then = starts();
            h.look.tap(leave);
            String left = line("at their time");
            h.look.shot(name + "-left");
            h.look.info(name + ": after Leave them: \"" + left + "\", " + starts());
            String by = String.format(Locale.getDefault(), "%.1f", Math.abs(change) / 1000) + " s " + (change < 0 ? "shorter" : "longer");
            if (Math.abs(change - about) > 300) throw new AssertionError("the clips changed by " + Math.round(change) + " ms, about " + about + " was meant");
            for (long v : then.values()) if (Math.abs(v - FROM - change) > 2) throw new AssertionError("before the tap: " + then + ", all should be at " + (FROM + Math.round(change)));
            if (!moved.equals("Moved " + LAYERS + " layers with the clips \u00b7 " + by)) throw new AssertionError("the line says \"" + moved + "\", should name " + LAYERS + " layers and " + by);
            if (!left.equals("Left " + LAYERS + " layers at their time \u00b7 " + by)) throw new AssertionError("after the tap the line says \"" + left + "\"");
            all(name + " and left", FROM);
        });
        h.look.step(name + "-the-picture-is-the-playheads", () -> {
            View shut = h.a.findViewById(R.id.loop_drawer_close);
            if (shut.isShown()) { h.look.tap(shut); Look.sleep(1200); }     // it lies over the picture
            long head = s.head();
            Bitmap is = s.settled(s.now(name + "-picture"), name + "-picture", head, 2.5);
            if (!StateWalkShapeHand.read(is).is(s.due(head), 2.5)) {
                h.playhead(head + 200);
                Look.sleep(2000);
                long next = s.head();
                h.look.info(name + ": the playhead moved to " + next + " ms, the preview is " + StateWalkShapeHand.read(s.settled(s.now(name + "-moved-on"), name + "-moved-on", next, 2.5)) + ", due " + s.due(next));
            }
            s.isDue(name + "-picture", is, head, 2.5);
        });
        h.look.step(name + "-one-undo", () -> {
            int after = h.steps();
            if (after != before + 1) throw new AssertionError((after - before) + " steps");
            h.undoTo(before);
            all(name + " undone", FROM);
            if (s.clips() != 2 || Math.abs(s.startOf(2) - 6000) > 2) throw new AssertionError("Undo left " + s.told());
            h.redoTo(after);
            all(name + " done again, still left", FROM);
        });
        h.undoTo(before);
    }

    /** The first clip's end pulled one second to the left by its handle; what follows is looked for at once, the line does not stay. */
    private void trim() {
        RectF r = s.bar(0);
        for (int go = 0; go < 3 && r.right > Look.app().getResources().getDisplayMetrics().widthPixels - 40 * StateWalkShapeHand.dp(); go++) {
            h.playhead(2300);
            r = s.bar(0);
        }
        float x = r.right - 5.5f * StateWalkShapeHand.dp();
        Look.swipe(x, r.centerY(), x - r.width() / 3, r.centerY(), 900);
    }

    @Test public void theLineSaysWhatMoved() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-moved-line")) {
            h = hand;
            s = new StateWalkShapeHand(h);
            s.ownFilms();
            h.open(project());
            all("opened", FROM);
            Bitmap over = h.preview(4200, "0-over-the-second-clip");

            walk("1-trim", -1000, this::trim);
            walk("2-speed", -1500, () -> s.speed(0, "2x", 2f));
            walk("3-loop", 1000, () -> { s.tool(R.id.tool_loop); h.press(h.a.findViewById(R.id.loop_mode_normal)); });
            walk("4-delete", -3000, () -> h.tool("Delete"));

            // Not answered, the layers go along: the same picture a second earlier. Then the same with them left, opened again and in the film.
            int before = h.steps();
            s.choose(0);
            trim();
            Look.sleep(7000);
            long change = Math.round(s.startOf(2) - 6000);
            h.look.step("5-unanswered-they-went-along", () -> {
                all("unanswered", FROM + change);
                h.same("the same picture", h.preview(4200 + change, "5-along"), over);
            });
            h.undoTo(before);
            s.choose(0);
            trim();
            h.look.step("6-left", () -> { h.look.tap(h.look.want("Leave them", 5000)); all("left", FROM); });
            long[] at = {1000, 3000, 4200, 4600};
            Bitmap[] left = h.previews("6-left", at);
            h.leaveAndReopen();
            h.look.step("7-reopened", () -> {
                all("reopened", FROM);
                h.same("reopened", h.preview(at[2], "7-reopened"), left[2]);
            });
            h.look.step("8-the-film-is-the-preview", () -> h.filmIsThePreview(h.export(), "8-film", at, left));
            h.look.info("times looked at: " + Arrays.toString(at));
            h.end();
        }
    }
}