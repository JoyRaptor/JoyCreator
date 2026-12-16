package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.export.ExportManager;
import androidx.media3.transformer.ExportResult;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STU-8p, a sound clip's own speed (owner, 12-12: "the audio clip would not sound faster and appear same length"), in
 * Studio's real exporter. A 6 s TEST sound, silent but for two short clicks at 3.0 s and 4.5 s of its source, laid on
 * a sound lane at 1.5x: its clicks are heard at 2.0 s and 3.0 s and nothing after 4 s, where it ends on the timeline.
 * The same sound at 1x (the sanity check: the project tests the speed) has them at 3.0 s and 4.5 s.
 *
 * <p>The preview plays the same clip through its lane player at the same speed (AudioClipPreviewPlayer); its timing on
 * the phone is the Note 9 check. Before STU-8p the model had no speed, so the export laid the clip at 1x.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class SoundSpeedExportTest {
    private static final int RATE = 44100;
    private static final long TOL_MS = 60;

    @Test public void aSoundClipAt1point5xIsHeardFasterAndEndsSooner() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File wav = new File(app.getCacheDir(), "TEST_soundspeed_clicks.wav");
        writeClicks(wav, 6000, new long[]{3000, 4500});

        List<Long> fast = clicksIn(export(app, project(wav, 1.5f), "x1.5"));
        List<Long> plain = clicksIn(export(app, project(wav, 1f), "x1"));
        String line = "clicks at 1.5x " + fast + " ms, at 1x " + plain + " ms";
        MotionEmu.log("soundspeed: " + line);

        assertTrue("the project tests the speed (at 1x the clicks are at 3.0 s and 4.5 s): " + line,
                plain.size() == 2 && near(plain.get(0), 3000) && near(plain.get(1), 4500));
        assertTrue("at 1.5x the clicks are heard at 2.0 s and 3.0 s: " + line,
                fast.size() == 2 && near(fast.get(0), 2000) && near(fast.get(1), 3000));
    }

    private static boolean near(long got, long want) { return Math.abs(got - want) <= TOL_MS; }

    private static FaditorProject project(File wav, float speed) {
        FaditorProject p = new FaditorProject("motion-emu-soundspeed-x" + speed);
        AudioClip a = new AudioClip(Uri.fromFile(wav), 6000);
        a.setInPointMs(0);
        a.setOutPointMs(6000);
        a.setOffsetMs(0);
        a.setSpeed(speed);
        p.getTimeline().addAudioClip(a);
        return p;
    }

    /** A mono 16-bit TEST sound: silence with a 40 ms 1 kHz click at each of {@code clicksMs}. */
    private static void writeClicks(File out, long durMs, long[] clicksMs) throws Exception {
        int n = (int) (durMs * RATE / 1000);
        short[] s = new short[n];
        for (long c : clicksMs) {
            int from = (int) (c * RATE / 1000), len = 40 * RATE / 1000;
            for (int i = 0; i < len && from + i < n; i++) {
                s[from + i] = (short) (20000 * Math.sin(2 * Math.PI * 1000 * i / (double) RATE));
            }
        }
        ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes("US-ASCII")).putInt(36 + n * 2).put("WAVE".getBytes("US-ASCII"));
        b.put("fmt ".getBytes("US-ASCII")).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16);
        b.put("data".getBytes("US-ASCII")).putInt(n * 2);
        for (short v : s) b.putShort(v);
        try (FileOutputStream o = new FileOutputStream(out)) { o.write(b.array()); }
    }

    /** The project through Studio's own sound-only export, to a file this test names. */
    private static File export(Context app, FaditorProject p, String tag) throws Exception {
        File out = new File(app.getCacheDir(), "TEST_soundspeed_" + tag + ".m4a");
        if (out.exists()) out.delete();
        HandlerThread thread = new HandlerThread("soundspeed-export");
        thread.start();
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> path = new AtomicReference<>();
        AtomicReference<Exception> error = new AtomicReference<>();
        ExportManager.ExportListener l = new ExportManager.ExportListener() {
            @Override public void onExportStarted(@NonNull String outputPath) {}
            @Override public void onExportProgress(float progress) {}
            @Override public void onExportProgressDetailed(float pr, int ii, int ic, long b, long e) {}
            @Override public void onExportFinalizing() {}
            @Override public void onChunkPhase(@NonNull String phase) {}
            @Override public void onExportCompleted(@NonNull String outputPath, @NonNull ExportResult result) {
                path.set(outputPath);
                done.countDown();
            }
            @Override public void onExportError(@NonNull Exception e) {
                error.set(e);
                done.countDown();
            }
        };
        try {
            new Handler(thread.getLooper()).post(() -> {
                ExportManager m = new ExportManager(app, SharedPreferencesManager.getInstance(app));
                m.setExportListener(l);
                m.exportAudioOnly(p, out.getAbsolutePath(), l);
            });
            assertTrue("the export finishes in time", done.await(240, TimeUnit.SECONDS));
        } finally {
            thread.quitSafely();
        }
        if (error.get() != null) throw error.get();
        assertNotNull("the export names its file", path.get());
        String q = path.get().startsWith("file://") ? Uri.parse(path.get()).getPath() : path.get();
        File f = new File(q);
        assertTrue("the exported sound is a file: " + q, f.isFile() && f.length() > 0);
        return f;
    }

    /** Where the clicks are heard in {@code f}, ms from its start: the starts of loud runs of 10 ms windows. */
    private static List<Long> clicksIn(File f) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        ex.setDataSource(f.getAbsolutePath());
        int track = -1;
        MediaFormat fmt = null;
        for (int i = 0; i < ex.getTrackCount(); i++) {
            MediaFormat t = ex.getTrackFormat(i);
            String mime = t.getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("audio/")) { track = i; fmt = t; break; }
        }
        assertTrue("the export has a sound track", track >= 0);
        ex.selectTrack(track);
        MediaCodec dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
        dec.configure(fmt, null, null, 0);
        dec.start();
        int rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        int ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
        int win = rate / 100;                       // 10 ms
        List<Long> clicks = new ArrayList<>();
        long winSum = 0, winFill = 0, winStartUs = -1;
        boolean loud = false, inEos = false;
        long firstUs = -1;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            if (!inEos) {
                int ib = dec.dequeueInputBuffer(10_000);
                if (ib >= 0) {
                    int sz = ex.readSampleData(dec.getInputBuffer(ib), 0);
                    if (sz < 0) {
                        dec.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inEos = true;
                    } else {
                        dec.queueInputBuffer(ib, 0, sz, ex.getSampleTime(), 0);
                        ex.advance();
                    }
                }
            }
            int ob = dec.dequeueOutputBuffer(info, 10_000);
            if (ob >= 0) {
                if (firstUs < 0 && info.size > 0) firstUs = info.presentationTimeUs;
                ByteBuffer buf = dec.getOutputBuffer(ob).order(ByteOrder.nativeOrder());
                int frames = info.size / 2 / ch;
                for (int i = 0; i < frames; i++) {
                    if (winFill == 0) winStartUs = info.presentationTimeUs + (long) i * 1_000_000L / rate;
                    int v = buf.getShort(info.offset + i * 2 * ch);
                    winSum += (long) v * v;
                    if (++winFill == win) {
                        double rms = Math.sqrt(winSum / (double) win);
                        boolean now = rms > 2000;
                        if (now && !loud) clicks.add((winStartUs - Math.max(0, firstUs)) / 1000);
                        loud = now;
                        winSum = 0;
                        winFill = 0;
                    }
                }
                dec.releaseOutputBuffer(ob, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
            }
        }
        dec.stop();
        dec.release();
        ex.release();
        return clicks;
    }
}
