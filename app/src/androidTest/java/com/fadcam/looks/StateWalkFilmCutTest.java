package com.fadcam.looks;

import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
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
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STATE walk, the finished film at a cut (STU-framewrong): the same two clips (A 0 to 2500, B 0 to 2000) exported twice by Studio and
 * once by a bare Media3 Transformer with nothing of ours in it. Of every film: how many pictures it has, the times where one is
 * missing, and which picture stands where round the cut. The films themselves lie beside the pictures, to be read on a PC.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFilmCutTest {
    private static final int CUT = 75, ALL = 135;

    private StateWalkMaskHand h;

    @Test public void theFilmHasEveryPictureAtTheCut() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-film-cut")) {
            h = hand;
            StateWalkEditHand e = new StateWalkEditHand(h);
            new StateWalkShapeHand(h).ownFilms();
            h.open(StateWalkShapeHand.films("the film at a cut", "A2500 B2000"));
            h.letGo();
            for (char f : new char[]{'A', 'B'}) h.look.step("own-" + f, () -> {
                File at = own(f);
                keep(Uri.fromFile(at), "own-" + f);
                List<Long> times = times(at);
                h.look.info("own film " + f + ": " + times.size() + " pictures" + gaps(times));
            });
            // The bare ones first: whatever they lose, Studio's export has no part in.
            h.look.step("bare-whole-B", () -> reads("bare-whole-B", bare("bare-whole-B", ImmutableList.of(MediaItem.fromUri(Uri.fromFile(own('B'))))), 0, StateWalkShapeHand.LONG * 30 / 1000));
            h.look.step("bare-cut", () -> reads("bare-cut", bare("bare-cut", ImmutableList.of(piece('A', 2500), piece('B', 2000))), CUT, ALL));
            for (int i = 1; i <= 2; i++) {
                String name = "studio-" + i;
                h.look.step(name, () -> reads(name, keep(Uri.parse(e.exportFilm(name)), name), CUT, ALL));
            }
            h.end();
        }
    }

    private static File own(char film) { return new File(Look.app().getFilesDir(), "TEST_walk_shape_" + film + "2.mp4"); }

    private static MediaItem piece(char film, long ms) {
        return new MediaItem.Builder().setUri(Uri.fromFile(own(film))).setClippingConfiguration(
                new MediaItem.ClippingConfiguration.Builder().setStartPositionMs(0).setEndPositionMs(ms).build()).build();
    }

    /** The film, copied beside the pictures. */
    private File keep(Uri film, String name) throws Exception {
        File out = new File(h.look.dir, name + ".mp4");
        try (InputStream in = film.getScheme() == null ? new java.io.FileInputStream(film.getPath()) : Look.app().getContentResolver().openInputStream(film);
             FileOutputStream o = new FileOutputStream(out)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
        return out;
    }

    private File bare(String name, List<MediaItem> pieces) throws Exception {
        File out = new File(h.look.dir, name + ".mp4");
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> trouble = new AtomicReference<>();
        Look.main(() -> {
            EditedMediaItemSequence.Builder film = new EditedMediaItemSequence.Builder();
            for (MediaItem m : pieces) film.addItem(new EditedMediaItem.Builder(m).setRemoveAudio(true).setEffects(new Effects(ImmutableList.of(),
                    ImmutableList.<Effect>of(new RgbFilterNone()))).build());
            new Transformer.Builder(Look.app()).addListener(new Transformer.Listener() {
                @Override public void onCompleted(Composition c, ExportResult r) { done.countDown(); }

                @Override public void onError(Composition c, ExportResult r, ExportException x) { trouble.set(x); done.countDown(); }
            }).build().start(new Composition.Builder(film.build()).build(), out.getAbsolutePath());
        });
        if (!done.await(300, TimeUnit.SECONDS)) throw new AssertionError(name + " was not finished in five minutes");
        if (trouble.get() != null) throw trouble.get();
        return out;
    }

    /** Says what the film holds, and fails when a picture's time is empty or another picture stands there. */
    private void reads(String name, File film, int cut, int all) throws Exception {
        List<Long> times = times(film);
        h.look.info(name + ": " + times.size() + " pictures of " + all + ", " + ms(times.get(0)) + " to " + ms(times.get(times.size() - 1)) + gaps(times));
        StringBuilder near = new StringBuilder();
        for (int i = 0; i < times.size(); i++) {
            double n = times.get(i) * 30 / 1e6;
            if (Math.abs(n - cut) > 12) continue;
            near.append(' ').append(ms(times.get(i)));
        }
        h.look.info(name + ", the times round " + cut + ":" + near);
        List<String> wrong = new ArrayList<>();
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(film.getPath());
            StringBuilder said = new StringBuilder();
            for (int i = 0; i < times.size(); i++) {
                int n = (int) Math.round(times.get(i) * 30 / 1e6);
                if (Math.abs(n - cut) > 12) continue;
                Bitmap b = r.getFrameAtIndex(i);
                StateWalkShapeHand.Frame is = StateWalkShapeHand.read(b);
                StateWalkShapeHand.Frame due = cut > 0 && n < cut ? new StateWalkShapeHand.Frame('A', n) : new StateWalkShapeHand.Frame('B', n - cut);
                said.append(" ").append(n).append("=").append(is.film).append(Math.round(is.number));
                if (!is.is(due, 0.6)) wrong.add(ms(times.get(i)) + " shows " + is + ", due " + due);
            }
            h.look.info(name + ", what stands there:" + said);
        } finally { r.release(); }
        if (times.size() != all) wrong.add(times.size() + " pictures of " + all);
        if (!wrong.isEmpty()) throw new AssertionError(name + ": " + wrong);
    }

    private static String ms(long us) { return String.format(Locale.US, "%.1f", us / 1000.0); }

    private static String gaps(List<Long> times) {
        StringBuilder s = new StringBuilder(", missing between:");
        int had = s.length();
        for (int i = 1; i < times.size(); i++) if (times.get(i) - times.get(i - 1) > 45_000) s.append(' ').append(ms(times.get(i - 1))).append('-').append(ms(times.get(i)));
        return s.length() == had ? ", none missing between" : s.toString();
    }

    private static List<Long> times(File f) throws Exception {
        MediaExtractor x = new MediaExtractor();
        List<Long> at = new ArrayList<>();
        try {
            x.setDataSource(f.getAbsolutePath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                if (x.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME).startsWith("video/")) { x.selectTrack(i); break; }
            }
            for (; x.getSampleTime() >= 0; x.advance()) at.add(x.getSampleTime());
        } finally { x.release(); }
        Collections.sort(at);
        return at;
    }

    /** Changes nothing, but keeps the pictures going through the graphics chip, as Studio's do. */
    private static final class RgbFilterNone implements androidx.media3.effect.RgbMatrix {
        @Override public float[] getMatrix(long us, boolean hdr) { return new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}; }
    }
}
