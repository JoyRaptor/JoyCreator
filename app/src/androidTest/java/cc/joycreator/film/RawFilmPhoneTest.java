package cc.joycreator.film;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

import androidx.core.content.FileProvider;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A recording in pieces with the real player and the real FFmpeg: it knows its length, jumps to any place, as a file and as a
 * link from another app; and its flat copy holds the very same frames. Silent, shows nothing.
 */
@RunWith(AndroidJUnit4.class)
public final class RawFilmPhoneTest {
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private File film, copy;
    private ExoPlayer player;

    @Before public void film() throws Exception {
        film = new File(app.getFilesDir(), "TEST \"raw\" film.mp4");
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("oldfilm/still_screen_before_1224.mp4");
             FileOutputStream out = new FileOutputStream(film)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
    }

    @After public void tidy() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> { if (player != null) player.release(); });
        if (copy != null) copy.delete();
        film.delete();
    }

    @Test public void jumpsInAFile() { jumps(Uri.fromFile(film)); }

    @Test public void jumpsInALink() { jumps(FileProvider.getUriForFile(app, app.getPackageName() + ".provider", film)); }

    private void jumps(Uri link) {
        long ms = PieceScan.of(film).durationUs / 1000;
        AtomicReference<String> wrong = new AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            RawFilm raw = new RawFilm(app);
            assertTrue("known for what it is", raw.inPieces(link));
            player = new ExoPlayer.Builder(app).build();
            player.setVolume(0);
            player.addListener(new Player.Listener() {
                @Override public void onPlayerError(PlaybackException e) { wrong.set(e.toString()); }
            });
            player.setMediaSource(raw.source(MediaItem.fromUri(link)));
            player.prepare();
        });
        settle(wrong);
        long[] at = new long[2];
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            at[0] = player.getDuration();
            assertTrue("it can jump", player.isCurrentMediaItemSeekable());
            player.seekTo(ms * 2 / 3);
        });
        settle(wrong);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> at[1] = player.getCurrentPosition());
        Log.i("RawFilmPhone", link.getScheme() + ": " + at[0] + " of " + ms + " ms, jumped to " + at[1]);
        assertEquals("its length", ms, at[0], 2);
        assertEquals("where the jump landed", ms * 2 / 3, at[1], 2);
    }

    private void settle(AtomicReference<String> wrong) {
        boolean[] ready = new boolean[1];
        for (int i = 0; i < 100 && !ready[0]; i++) {
            SystemClock.sleep(200);
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> ready[0] = player.getPlaybackState() == Player.STATE_READY);
            assertEquals(null, wrong.get());
        }
        assertTrue("the player got ready", ready[0]);
    }

    @Test public void theCopyIsTheSameFilm() throws Exception {
        Assume.assumeFalse("SKIPPED: our FFmpeg does not run here", android.os.Build.SUPPORTED_ABIS[0].startsWith("x86"));
        FlatCopies copies = new FlatCopies(app);
        assertTrue(FlatCopies.needed(film));
        copy = copies.make(film);
        assertNotNull("a copy, with quotes in the name too", copy);
        assertTrue(copies.ready(film));
        assertFalse("not in pieces any more", RawFilm.inPieces(copy));
        assertEquals("the same frames", frames(film), frames(copy));
        assertEquals("nothing half done left", 0, copy.getParentFile().list((d, n) -> n.endsWith(".part.mp4") && n.contains("TEST")).length);
        Log.i("RawFilmPhone", "copied: " + film.length() + " -> " + copy.length() + " bytes, " + frames(copy));
    }

    /** Of each track: what it is, how many frames, and what all their bytes add up to. */
    private static String frames(File f) throws Exception {
        MediaExtractor x = new MediaExtractor();
        x.setDataSource(f.getPath());
        String[] all = new String[x.getTrackCount()];
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(4 << 20);
        for (int t = 0; t < all.length; t++) {
            x.selectTrack(t);
            x.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
            java.util.zip.CRC32 sum = new java.util.zip.CRC32();
            int n = 0;
            for (int size; (size = x.readSampleData(b, 0)) >= 0; n++, x.advance()) {
                b.position(0).limit(size);
                sum.update(b);
                b.clear();
            }
            all[t] = x.getTrackFormat(t).getString(MediaFormat.KEY_MIME) + " " + n + " " + Long.toHexString(sum.getValue());
            x.unselectTrack(t);
        }
        x.release();
        Arrays.sort(all);
        return Arrays.toString(all);
    }
}
