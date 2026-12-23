package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.media.MediaExtractor;
import android.net.Uri;
import android.view.Surface;

import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.effect.RgbFilter;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.Transformer;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.common.collect.ImmutableList;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 12-23 (STU-1tm): a film whose frames are stored out of order (B-frames: iPhones, downloaded films) keeps the last frames
 * before a cut. The player and the export stopped reading at the first frame past the cut, and lost those stored after it:
 * up to four, so a picture that stood still at every cut. The film: 90 frames, 30 a second, 3 B-frames, a key frame a second.
 */
@RunWith(AndroidJUnit4.class)
public final class ClipLastFramesTest {

    private static final int FRAMES = 90;

    /** Paused 1 ms before the cut: the frame that is there. */
    @Test public void aPausedPlayerShowsTheLastFrameBeforeTheCut() throws Exception {
        Uri film = film();
        List<String> wrong = new ArrayList<>();
        for (int last = 40; last <= 48; last++) {
            Shown s = new Shown(ImmutableList.of(piece(film, 0, cut(last))));
            try {
                s.seek(cut(last) - 1);
                assertTrue("the first picture came", s.pictured.await(20, TimeUnit.SECONDS));
                Thread.sleep(700);
                int got = s.frames.isEmpty() ? -1 : s.frames.get(s.frames.size() - 1);
                MotionEmu.log("paused before the cut after frame " + last + ": shows " + got);
                if (got != last) wrong.add(last + " shows " + got);
            } finally {
                s.close();
            }
        }
        assertTrue("wrong last frames: " + wrong, wrong.isEmpty());
    }

    /** Played over cuts: every frame once, nothing of what was cut away. (A slow machine may drop some; not the ones shown.) */
    @Test public void playingOverACutShowsNothingPastItsEnd() throws Exception {
        Uri film = film();
        // The second piece starts where the first ends, as after a split; the third is from before.
        Shown s = new Shown(ImmutableList.of(piece(film, 0, cut(41)), piece(film, cut(41), cut(66)), piece(film, cut(20), cut(30))));
        try {
            s.play();
            assertTrue("it played to its end", s.ended.await(40, TimeUnit.SECONDS));
            MotionEmu.log("played: " + s.frames);
            List<Integer> want = new ArrayList<>();
            for (int i = 0; i <= 66; i++) want.add(i);
            for (int i = 21; i <= 30; i++) want.add(i);
            int at = 0;
            for (int f : s.frames) {
                while (at < want.size() && want.get(at) != f) at++;
                assertTrue("frame " + f + " is not part of the pieces, or out of order: " + s.frames, at < want.size());
                at++;
            }
            assertTrue("most frames were shown (" + s.frames.size() + ")", s.frames.size() > want.size() / 2);
            assertEquals("the very last frame", 30, (int) s.frames.get(s.frames.size() - 1));
        } finally {
            s.close();
        }
    }

    /** Exported in pieces: every frame of the film is there. */
    @Test public void anExportInPiecesHasEveryFrame() throws Exception {
        Uri film = film();
        Context app = MotionEmu.ins().getTargetContext();
        List<String> wrong = new ArrayList<>();
        // The whole film first: what this device's decoder gives when nothing is cut.
        File whole = new File(app.getCacheDir(), "TEST_clip_whole.mp4");
        export(app, ImmutableList.of(MediaItem.fromUri(film)), whole);
        boolean exact = times(whole).size() == FRAMES;   // the emulator drops the first frames of every piece, cut or not
        MotionEmu.log("exported whole: " + times(whole).size() + " frames, ends " + Collections.max(times(whole)) / 1000);
        whole.delete();
        for (int last = 40; last <= 44; last++) {
            File out = new File(app.getCacheDir(), "TEST_clip_out.mp4");
            export(app, ImmutableList.of(piece(film, 0, cut(last)), piece(film, cut(last), cut(FRAMES - 1))), out);
            List<Long> at = times(out);
            long widest = 0;
            StringBuilder gaps = new StringBuilder();
            for (int i = 1; i < at.size(); i++) {
                long gap = at.get(i) - at.get(i - 1);
                widest = Math.max(widest, gap);
                if (gap > 50_000) gaps.append(" ").append(at.get(i - 1) / 1000).append("-").append(at.get(i) / 1000);
            }
            MotionEmu.log("exported, cut after frame " + last + ": " + at.size() + " frames, gaps (ms):" + gaps + ", ends " + at.get(at.size() - 1) / 1000);
            for (int f = last - 3; f <= last; f++) {
                long due = f * 1_000_000L / 30;
                if (at.stream().noneMatch(t -> Math.abs(t - due) < 12_000)) wrong.add("cut after " + last + ": frame " + f + " is missing");
            }
            if (exact && (at.size() != FRAMES || widest > 50_000)) wrong.add("cut after " + last + ": " + at.size() + " frames, gap " + widest / 1000 + " ms");
            out.delete();
        }
        assertTrue("" + wrong, wrong.isEmpty());
    }

    // ── the pieces ───────────────────────────────────────────────────────

    /** Just after frame {@code last}, in ms: between it and the next one. */
    private static long cut(int last) { return Math.round((last + 0.5) * 1000 / 30); }

    private static MediaItem piece(Uri film, long from, long to) {
        return new MediaItem.Builder().setUri(film).setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(from).setEndPositionMs(to).build()).build();
    }

    private static Uri film() throws Exception {
        File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_bframes.mp4");
        try (InputStream in = MotionEmu.ins().getContext().getAssets().open("clip/bframes.mp4");
             FileOutputStream out = new FileOutputStream(f)) {
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
        return Uri.fromFile(f);
    }

    /** A player and the numbers of the film's frames it puts on its surface. */
    private static final class Shown {
        final List<Integer> frames = Collections.synchronizedList(new ArrayList<>());
        final CountDownLatch ended = new CountDownLatch(1), pictured = new CountDownLatch(1);
        private final SurfaceTexture texture = new SurfaceTexture(false);
        private final Surface surface = new Surface(texture);
        private ExoPlayer player;

        Shown(List<MediaItem> pieces) {
            MotionEmu.ins().runOnMainSync(() -> {
                texture.setDefaultBufferSize(320, 180);
                player = new ExoPlayer.Builder(MotionEmu.ins().getTargetContext()).build();
                player.setSeekParameters(SeekParameters.EXACT);
                player.setVideoSurface(surface);
                player.setVideoFrameMetadataListener((us, ns, format, media) -> frames.add(frameOf(us)));
                player.addListener(new Player.Listener() {
                    @Override public void onPlaybackStateChanged(int state) {
                        MotionEmu.log("state " + state + " at " + player.getCurrentPosition());
                        if (state == Player.STATE_ENDED) ended.countDown();
                    }

                    @Override public void onRenderedFirstFrame() { pictured.countDown(); }

                    @Override public void onPlayerError(PlaybackException e) { MotionEmu.log("player error " + e); }
                });
                player.setMediaItems(pieces);
                player.prepare();
            });
        }

        /** The time given is the film's own (a clip's stream keeps its file's times). */
        private static int frameOf(long us) { return (int) Math.round(us * 30 / 1_000_000.0); }

        void seek(long ms) { MotionEmu.ins().runOnMainSync(() -> player.seekTo(ms)); }

        void play() { MotionEmu.ins().runOnMainSync(() -> player.play()); }

        void close() {
            MotionEmu.ins().runOnMainSync(() -> player.release());
            surface.release();
            texture.release();
        }
    }

    private static void export(Context app, List<MediaItem> pieces, File out) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> trouble = new AtomicReference<>();
        MotionEmu.ins().runOnMainSync(() -> {
            EditedMediaItemSequence.Builder film = new EditedMediaItemSequence.Builder();
            for (MediaItem m : pieces) {
                film.addItem(new EditedMediaItem.Builder(m).setRemoveAudio(true).setEffects(new Effects(ImmutableList.of(),
                        ImmutableList.<Effect>of(RgbFilter.createGrayscaleFilter()))).build());
            }
            new Transformer.Builder(app).addListener(new Transformer.Listener() {
                @Override public void onCompleted(Composition c, ExportResult r) { done.countDown(); }

                @Override public void onError(Composition c, ExportResult r, ExportException e) {
                    trouble.set(e);
                    done.countDown();
                }
            }).build().start(new Composition.Builder(film.build()).build(), out.getAbsolutePath());
        });
        assertTrue("the export ended", done.await(120, TimeUnit.SECONDS));
        if (trouble.get() != null) throw trouble.get();
    }

    private static List<Long> times(File f) throws Exception {
        MediaExtractor x = new MediaExtractor();
        List<Long> at = new ArrayList<>();
        try {
            x.setDataSource(f.getAbsolutePath());
            x.selectTrack(0);
            for (; x.getSampleTime() >= 0; x.advance()) at.add(x.getSampleTime());
        } finally {
            x.release();
        }
        Collections.sort(at);
        return at;
    }
}
