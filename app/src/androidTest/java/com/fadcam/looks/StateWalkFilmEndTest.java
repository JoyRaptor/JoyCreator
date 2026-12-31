package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.view.View;
import android.widget.TextView;

import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.player.FaditorPlayerManager;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * STATE walk, the film's end (STU-pauseshift): when the film has run out, and after a jump to its end, the playhead and the clock
 * stand at the end, the picture is the last frame, and a frame saved there is that one. With other kinds of last clip, with layers
 * that last to the end, and with a longer sound. And a pause past a cut inside one recording.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFilmEndTest {
    private StateWalkMaskHand h;
    private StateWalkEditHand e;
    private View play;

    private StateWalkMaskHand hand(String group) {
        h = new StateWalkMaskHand(group);
        e = new StateWalkEditHand(h);
        return h;
    }

    private void open(FaditorProject p) {
        h.open(p);
        h.letGo();
        play = h.a.findViewById(R.id.btn_play_pause);
    }

    private long total() { return h.project().getTimeline().getTotalDurationMs(); }

    private boolean rolls() {
        boolean[] r = {false};
        Look.main(() -> r[0] = "pause".contentEquals(((TextView) play).getText()));
        return r[0];
    }

    /** Played from here until it stops by itself. */
    private void playedOut(long from) {
        h.playhead(from);
        Look.sleep(2000);
        long head = 0;
        Look.main(play::performClick);
        for (int k = 0; k < 600 && (rolls() || k < 25); k++) { Look.sleep(20); head = e.s.head(); }
        h.look.info("played from " + from + ", it stopped with the playhead at " + head + " of " + total());
        if (rolls()) throw new AssertionError("still playing, the playhead at " + e.s.head() + " of " + total());
        // Until the last frame is decoded, the one that played last stands.
        FaditorPlayerManager m = (FaditorPlayerManager) Look.get(h.a, "playerManager");
        long stopped = android.os.SystemClock.elapsedRealtime();
        boolean[] drawn = {false};
        while (!drawn[0] && android.os.SystemClock.elapsedRealtime() < stopped + 12_000) { Look.sleep(20); Look.main(() -> drawn[0] = m.frameDrawnSinceSeek()); }
        h.look.info("ENDED: the last picture " + (drawn[0] ? "stood " + (android.os.SystemClock.elapsedRealtime() - stopped) + " ms after the film had run out" : "was not told in 12 s"));
        Look.sleep(3000);
    }

    private void standsAtTheEnd(String name) {
        String[] clock = {""}, due = {""};
        Look.main(() -> {
            clock[0] = ((TextView) Look.get(h.a, "timeCurrent")).getText().toString();
            due[0] = com.fadcam.ui.faditor.util.TimeFormatter.formatAuto(total());
        });
        h.look.info(name + ": the playhead stands at " + e.s.head() + " of " + total() + ", the clock says " + clock[0]);
        if (e.s.head() != total() || !clock[0].equals(due[0])) throw new AssertionError(name + ": the playhead at " + e.s.head() + " of " + total() + ", the clock " + clock[0]);
    }

    /** The very last frame, no slack for the one before it. */
    private Bitmap lastFrame(String name) throws Exception {
        long last = total() - 3;   // at half speed, 1 ms before the end is rounded to the frame after the last
        Bitmap b = e.s.settled(e.s.now(name), name, last, 0.6);
        h.look.shot(name);
        e.s.isDue(name, b, last, 0.6);
        return b;
    }

    private interface Change { void to(FaditorProject p) throws Exception; }

    private void ends(String name, String clips, Change change) throws Exception {
        FaditorProject p = StateWalkShapeHand.films("end " + name, clips);
        change.to(p);
        for (Clip c : p.getTimeline().getClips()) if (c.getLoopMode() == Clip.LOOP_MODE_PING_PONG) StateWalkShapeHand.backwardCopy(c);
        open(p);
        h.look.step(name + "-played-out", () -> { playedOut(Math.max(0, total() - 1200)); standsAtTheEnd(name); lastFrame(name + "-played-out"); });
        h.look.step(name + "-jumped", () -> { h.playhead(300); h.playhead(total()); Look.sleep(2500); standsAtTheEnd(name); lastFrame(name + "-jumped"); });
    }

    /** What the emulator's player itself draws for an exact seek to these places near a film's end: asked, not judged. */
    @Test public void whatAnExactSeekToTheEndDraws() throws Exception {
        try (StateWalkMaskHand hand = hand("walk-end-seek")) {
            open(StateWalkShapeHand.films("end seek", "A2000"));
            for (String way : new String[]{"cut at 2000", "to the file's end"}) {
                if (way.startsWith("to")) open(StateWalkShapeHand.films("end seek whole", "A4000"));
                FaditorPlayerManager m = (FaditorPlayerManager) Look.get(h.a, "playerManager");
                for (long before : new long[]{0, 1, 34, 300}) h.look.step(way + "-" + before + "-before", () -> {
                    h.playhead(500);
                    Look.sleep(1500);
                    String was = StateWalkShapeHand.read(e.s.now("seek-was")).toString();
                    Look.main(() -> {
                        ExoPlayer x = m.activeVideoPlayer();
                        x.setSeekParameters(SeekParameters.EXACT);
                        x.seekTo(x.getDuration() - before);
                    });
                    long asked = android.os.SystemClock.elapsedRealtime();   // near its file's end a paused player goes on only once a second
                    boolean[] drawn = {false};
                    while (!drawn[0] && android.os.SystemClock.elapsedRealtime() < asked + 15_000) { Look.sleep(100); Look.main(() -> drawn[0] = m.frameDrawnSinceSeek()); }
                    long took = android.os.SystemClock.elapsedRealtime() - asked;
                    Look.sleep(500);
                    String[] at = {""};
                    Look.main(() -> { ExoPlayer x = m.activeVideoPlayer(); at[0] = "state " + x.getPlaybackState() + " at " + x.getCurrentPosition() + " of " + x.getDuration()
                            + ", drawn " + m.frameDrawnSinceSeek() + ", rate " + (x.getVideoFormat() == null ? "none" : x.getVideoFormat().frameRate); });
                    h.look.info("MEASURED " + way + ", " + before + " ms before the end: " + StateWalkShapeHand.read(e.s.now("seek-" + before)) + " (before it: " + was + ") after " + took + " ms; " + at[0]);
                });
            }
            h.end();
        }
    }

    @Test public void lastClipsOfOtherKinds() throws Exception {
        try (StateWalkMaskHand hand = hand("walk-end-kinds")) {
            ends("trimmed", "A1500 B2000", p -> { });
            h.look.step("trimmed-saved", () -> {
                Bitmap screen = e.s.now("trimmed-screen");
                Bitmap saved = e.picture(e.exportFrame("end-saved", false), "end-saved");
                standsAtTheEnd("after saving");
                e.s.isDue("end-saved", saved, total() - 1, 0.6);
                h.same("end-saved", saved, screen);
            });
            h.look.step("trimmed-plays-anew", () -> {
                h.playhead(total());
                Look.sleep(1500);
                Look.main(play::performClick);
                Look.sleep(500);
                long at = e.s.head();
                for (int k = 0; k < 100 && at >= total(); k++) { Look.sleep(20); at = e.s.head(); }
                Look.main(play::performClick);
                if (at > 1500) throw new AssertionError("play at the end went on from " + at);
            });
            ends("fast", "A1500 B4000", p -> p.getTimeline().getClip(1).setSpeedMultiplier(2f));
            ends("slow", "A1500 B1000", p -> p.getTimeline().getClip(1).setSpeedMultiplier(0.5f));
            h.end();
        }
    }

    @Test public void lastClipsThatLoop() throws Exception {
        try (StateWalkMaskHand hand = hand("walk-end-loops")) {
            ends("loop", "A1500 B1500", p -> loops(p.getTimeline().getClip(1), Clip.LOOP_MODE_NORMAL, 1500));
            ends("there-and-back", "A1500 B1500", p -> loops(p.getTimeline().getClip(1), Clip.LOOP_MODE_PING_PONG, 1500));
            h.end();
        }
    }

    private static void loops(Clip c, int mode, long after) {
        c.setLoopMode(mode);
        c.setLoopAfterMs(after);
    }

    /** No film frame is drawn there: nothing to step back to, and nothing waits for one. */
    @Test public void aPictureLast() throws Exception {
        try (StateWalkMaskHand hand = hand("walk-end-picture")) {
            pictureLast("photo", StateWalkMaskHand.flat("end-green", StateWalkMaskHand.GREEN));
            int[] green = new int[64 * 36];
            java.util.Arrays.fill(green, StateWalkMaskHand.GREEN);
            File gif = new File(Look.app().getCacheDir(), "TEST-walk-end-green.gif");
            try (FileOutputStream o = new FileOutputStream(gif)) {
                o.write(com.fadcam.ui.faditor.gif.GifEncoder.encode(java.util.List.of(green, green.clone()), java.util.List.of(200, 200), 64, 36, 0));
            }
            pictureLast("gif", gif);   // only jumped to: a GIF on the film's own track stops the player, which is STU-giftrack's
            h.end();
        }
    }

    private void pictureLast(String name, File file) {
        h.look.step(name + "-open", () -> {
            FaditorProject p = StateWalkShapeHand.films("end " + name, "A1500");
            Clip photo = new Clip(Uri.fromFile(file), 3_600_000);
            photo.setImageClip(true);
            photo.setOutPointMs(1500);
            p.getTimeline().addClip(photo);
            open(p);
        });
        if (!name.equals("gif")) h.look.step(name + "-played-out", () -> { playedOut(800); standsAtTheEnd("a " + name + " last"); green(name + "-played-out"); });
        h.look.step(name + "-jumped", () -> { h.playhead(300); h.playhead(total()); Look.sleep(2500); standsAtTheEnd("a " + name + " last"); green(name + "-jumped"); });
    }
    private void green(String name) throws Exception {
        int c = e.s.now(name).getPixel(StateWalkMaskHand.W / 2, StateWalkMaskHand.H / 2);
        h.look.shot(name);
        if (Color.green(c) < 150 || Color.red(c) > 120) throw new AssertionError(name + ": the picture's middle is " + Integer.toHexString(c));
    }

    /** At the end the picture is that of 20 ms before it: the same last frame, with everything that lasts to the end, and no effect that starts there. */
    @Test public void layersAtTheEnd() throws Exception {
        try (StateWalkMaskHand hand = hand("walk-end-layers")) {
            final long end = 2000;
            FaditorProject bare = StateWalkShapeHand.films("end bare", "A2000");
            open(bare);
            Bitmap film = h.preview(end, "0-bare");
            layer("picture", film, p -> StateWalkMaskHand.picture(p, "still", StateWalkMaskHand.YELLOW, 0.12f, 0.2f, 0.2f, 1, 500, end));
            layer("title", film, p -> title(p, 500, end));
            layer("small-video", film, p -> {
                Clip small = StateWalkShapeHand.clip('B', (int) (end - 500));
                small.setAudioMuted(true);
                small.setLayerId("video");
                small.setOverlayStartMs(500);
                KeyframeSet place = new KeyframeSet();
                place.getOrCreate(KeyframeSet.X).put(0, 0.2f, Easing.LINEAR);
                place.getOrCreate(KeyframeSet.Y).put(0, 0.85f, Easing.LINEAR);
                place.getOrCreate(KeyframeSet.SCALE).put(0, 0.25f, Easing.LINEAR);
                small.setOverlayTransform(place);
                p.getTimeline().addOverlayClip(small);
            });
            layer("caption", film, p -> {
                Transcript words = new Transcript();
                words.words.add(new TranscriptWord("river", 1200, end));
                Clip spoken = p.getTimeline().getClip(0);
                spoken.addTranscript(new NamedTranscript("TEST", "test", words));
                spoken.setCaptionsEnabled(true);
            });
            layer("look", film, p -> p.getTimeline().addAdjustmentLayer(invert(500, end - 500)));
            startsThere("look", film, p -> p.getTimeline().addAdjustmentLayer(invert(end, 0)));
            h.end();
        }
    }

    private static void title(FaditorProject p, long from, long to) {
        TextOverlayItem title = new TextOverlayItem("title", Color.WHITE, 0.5f, 0.2f, 0.15f, 0f);
        title.setName("title");
        title.setLayerId("title");
        title.setTimeRange(from, to);
        p.getTimeline().addTextOverlay(title);
    }

    /** One layer at a time, and measured by its own size: a caption is a small part of the film. */
    private void layer(String name, Bitmap bare, Change change) {
        h.look.step(name + "-lasts-to-the-end", () -> {
            FaditorProject p = StateWalkShapeHand.films("end " + name, "A2000");
            change.to(p);
            open(p);
            Bitmap before = h.preview(total() - 20, name), at = h.preview(total(), name);
            double told = StateWalkMaskHand.off(before, bare), off = StateWalkMaskHand.off(at, before);
            h.look.info(name + ": changes " + StateWalkEditHand.pct(told) + " of the film's picture; at the end differs on " + StateWalkEditHand.pct(off));
            if (told < 0.002) throw new AssertionError(name + " is not to be seen before the end either");
            if (off > told / 4) throw new AssertionError(name + " at the end differs on " + StateWalkEditHand.pct(off));
        });
    }

    /** Open to the end, or under 100 ms: any longer and Studio makes the film longer with black. */
    private void startsThere(String name, Bitmap bare, Change change) {
        h.look.step(name + "-that-starts-there-is-off", () -> {
            FaditorProject p = StateWalkShapeHand.films("end later " + name, "A2000");
            change.to(p);
            open(p);
            long film = e.s.timeline().getVideoTrackDurationMs();
            h.look.info("the clips are " + film + " long, all of it " + total());
            double off = StateWalkMaskHand.off(h.preview(2000, "later-" + name), bare);
            h.look.info(name + " that starts there: differs from the bare film on " + StateWalkEditHand.pct(off));
            if (off > 0.004) throw new AssertionError(name + " that starts there is on: " + StateWalkEditHand.pct(off));
        });
    }
    private static AdjustmentLayer invert(long from, long lasts) {
        AdjustmentLayer l = new AdjustmentLayer();
        l.setLayerId("effect");
        l.setStartMs(from);
        l.setDurationMs(lasts);
        l.getFx().add("invert");
        return l;
    }

    /** The film is black there for as long as the sound lasts, and so is the preview. */
    @Test public void aLongerSound() throws Exception {
        try (StateWalkMaskHand hand = hand("walk-end-sound")) {
            FaditorProject p = StateWalkShapeHand.films("end sound", "A1500");
            AudioClip sound = new AudioClip(Uri.fromFile(tone(3000)), 3000);
            sound.setLayerId("sound");
            sound.setOffsetMs(0);
            p.getTimeline().addAudioClip(sound, false);
            open(p);
            h.look.info("the clips: " + e.s.told());
            h.look.step("during-the-tail", () -> {
                h.playhead(800);
                Look.sleep(2000);
                Look.main(play::performClick);
                long at = 0;
                for (int k = 0; k < 600 && at < 2200; k++) { Look.sleep(10); at = e.s.head(); }
                h.look.info("in the tail the playhead was seen at " + at + ", rolling " + rolls());
                black("tail-playing");
                if (at < 2200) throw new AssertionError("the playhead stayed at " + at);
            });
            h.look.step("after-the-tail", () -> {
                for (int k = 0; k < 400 && rolls(); k++) Look.sleep(20);
                Look.sleep(2000);
                standsAtTheEnd("after the sound");
                if (total() != 3000) throw new AssertionError("the project is " + total() + " long");
                black("tail-over");
            });
            h.look.step("jumped-into-it", () -> { h.playhead(300); h.playhead(2200); Look.sleep(2500); black("tail-jumped"); });
            h.look.step("the-film-is-black-there", () -> {
                h.playhead(2200);
                black(e.picture(e.exportFrame("tail-saved", false), "tail-saved"), "tail-saved");
                String film = e.exportFilm("tail-film");
                long is = StateWalkMaskHand.length(film);
                h.look.info("the film is " + is + " ms long");
                if (Math.abs(is - total()) > 100) throw new AssertionError("the film is " + is + " long, the project " + total());
            });
            h.end();
        }
    }

    private void black(String name) throws Exception { h.look.shot(name); black(e.s.now(name), name); }

    private void black(Bitmap b, String name) {
        int lit = 0, all = b.getWidth() * b.getHeight();
        int[] p = new int[all];
        b.getPixels(p, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        for (int c : p) if (Math.max(Color.red(c), Math.max(Color.green(c), Color.blue(c))) > 40) lit++;
        h.look.info(name + ": lit on " + StateWalkEditHand.pct(lit / (double) all));
        if (lit > all / 50) throw new AssertionError(name + " is not black: lit on " + StateWalkEditHand.pct(lit / (double) all));
    }

    /** One recording with half a second taken out: the player's frames can come with the first piece's time, and seem half a second early. */
    @Test public void aPauseInsideOneRecording() throws Exception {
        try (StateWalkMaskHand hand = hand("walk-end-one-recording")) {
            FaditorProject p = StateWalkShapeHand.films("one recording", "A1500 A4000");
            p.getTimeline().getClip(1).setInPointMs(2000);
            open(p);
            for (long past : new long[]{1500, 1700, 2100, 2600}) h.look.step("past-" + past, () -> {
                h.playhead(500);
                Look.sleep(2000);
                Look.main(play::performClick);
                long seen = e.s.head();
                for (int k = 0; k < 1600 && seen <= past; k++) { Look.sleep(5); seen = e.s.head(); }
                Look.main(play::performClick);
                Look.sleep(3000);
                String name = "past-" + past;
                long at = e.s.head();
                for (int k = 0; k < 10; k++) { Look.sleep(1000); long now = e.s.head(); if (now == at && k > 5) break; at = now; }   // it rests on its frame once that is decoded
                h.look.info(name + ": paused when the playhead was seen at " + seen + ", it rests at " + at);
                Bitmap b = e.s.settled(e.s.now(name), name, at + 2, 0.6);
                h.look.shot(name);
                e.s.isDue(name, b, at + 2, 0.6);
                if (at < seen - 700 && at < 1500) throw new AssertionError(name + ": seen at " + seen + ", it rests at " + at);
            });
            h.end();
        }
    }

    private static File tone(int ms) throws Exception {
        File f = new File(Look.app().getFilesDir(), "TEST_walk_end_" + ms + ".wav");
        int rate = 44100, n = rate * ms / 1000;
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
}