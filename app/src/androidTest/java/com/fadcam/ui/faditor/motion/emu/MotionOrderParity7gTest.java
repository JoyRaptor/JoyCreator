package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.sprite.FrameTrack;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * STU-7g, the rest: a visualizer and a sprite playing a preset, on the lane beneath the Invert
 * layer of {@link MotionOrderParityTest}'s order project, draw in true layer order in the export
 * and in the paused editor preview. (The per-letter title case is
 * {@link MotionOrderParityTest#aLetterAnimatedTitleDrawsInTrueOrder}.)
 *
 * <p>Fails first on the rule that refused true order for a project with any visualizer
 * ("waveforms") or a sprite with a preset ("sprite ..."): the true-order export then equalled the
 * old one. {@code -e fault legacy} draws the preview in the old order and must fail.</p>
 *
 * <p>Run: {@code .\tools\cloud-build.ps1 avatar-emu <ref> com.fadcam.ui.faditor.motion.emu.MotionOrderParity7gTest}</p>
 */
@RunWith(AndroidJUnit4.class)
public final class MotionOrderParity7gTest {
    private static final int CW = 320, CH = 180;

    /**
     * A Filled Wave visualizer of the film's own 440 Hz tone, across the lower middle of the frame,
     * at 1 s. True order inverts it with the green picture.
     */
    @Test public void aVisualizerDrawsInTrueOrder() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        Assets a = assets(app, true);
        File dir = MotionEmu.dir("order-parity-visualizer");
        long at = 1000;
        FaditorProject p = visualizerProject(a, true);
        Bitmap export = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, p, at));
        Bitmap old = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, visualizerProject(a, false), at));
        FaditorProject bare = MotionOrderParityTest.project(a.film, a.green, a.magenta, true, 1f, false);
        bare.setName("motion-emu-order-visualizer-bare");
        Bitmap without = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, bare, at));
        Bitmap preview = MotionOrderParityTest.pausedPreview(app, p, at);
        MotionEmu.save(export, new File(dir, "export-true.png"));
        MotionEmu.save(old, new File(dir, "export-legacy.png"));
        MotionEmu.save(without, new File(dir, "export-no-visualizer.png"));
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double orders = MotionFootageTransitionTest.differs(export, old);
        double drawn = MotionFootageTransitionTest.differs(export, without);
        double off = MotionFootageTransitionTest.differs(preview, export);
        String line = "order-parity-visualizer at " + at + " ms: true vs old export differ on " + pct(orders)
                + "%; the visualizer covers " + pct(drawn) + "%; preview vs true export " + pct(off)
                + "% (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("a visualizer: the export draws it: " + line, drawn > 0.03);
        assertTrue("a visualizer: the export draws true order (it differs from the old order): " + line, orders > 0.03);
        assertTrue("a visualizer: the paused preview draws the true-order export: " + line, off < 0.03);
    }

    /**
     * A two-cell sprite (orange, then cyan with a white bar) playing a 4 fps preset, at 400 ms: the
     * preset shows cell 1. True order inverts it with the green picture; the preview must draw
     * cell 1, as the export does.
     */
    @Test public void aPresetSpriteDrawsInTrueOrder() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        Assets a = assets(app, false);
        File dir = MotionEmu.dir("order-parity-preset-sprite");
        long at = 400;
        FaditorProject p = spriteProject(a, true, true);
        Bitmap export = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, p, at));
        Bitmap old = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, spriteProject(a, false, true), at));
        Bitmap first = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, spriteProject(a, true, false), at));
        Bitmap preview = MotionOrderParityTest.pausedPreview(app, p, at);
        MotionEmu.save(export, new File(dir, "export-true.png"));
        MotionEmu.save(old, new File(dir, "export-legacy.png"));
        MotionEmu.save(first, new File(dir, "export-true-cell0.png"));
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double orders = MotionFootageTransitionTest.differs(export, old);
        double cell = MotionFootageTransitionTest.differs(export, first);
        double off = MotionFootageTransitionTest.differs(preview, export);
        String line = "order-parity-preset-sprite at " + at + " ms: true vs old export differ on " + pct(orders)
                + "%; cell 1 vs cell 0 " + pct(cell) + "%; preview vs true export " + pct(off)
                + "% (fault " + MotionEmu.fault() + ")";
        MotionEmu.log(line);
        assertTrue("a preset sprite: the export draws true order (it differs from the old order): " + line, orders > 0.03);
        assertTrue("a preset sprite: the export shows the preset's cell at 400 ms: " + line, cell > 0.01);
        assertTrue("a preset sprite: the paused preview draws the true-order export: " + line, off < 0.03);
    }

    // ---- projects -------------------------------------------------------------------------

    private static FaditorProject visualizerProject(Assets a, boolean trueOrder) {
        FaditorProject p = MotionOrderParityTest.project(a.film, a.green, a.magenta, trueOrder, 1f, false);
        p.setName("motion-emu-order-visualizer-" + (trueOrder ? "true" : "old"));
        Clip clip = p.getTimeline().getClips().get(0);
        WaveformOverlayInstance wf = new WaveformOverlayInstance("filled_wave");
        wf.setAudioSourceRef(clip.getId());
        wf.setTimeRange(0, 1900);
        wf.setCenter(0.5f, 0.72f);
        wf.setSize(0.8f, 0.35f);
        p.getTimeline().addWaveformOverlay(wf);
        p.getTimeline().getOrCreateTrackFlags("viz:" + wf.getId()).zIndex = 1;   // beside "below", under the layer
        return p;
    }

    private static FaditorProject spriteProject(Assets a, boolean trueOrder, boolean preset) {
        FaditorProject p = MotionOrderParityTest.project(a.film, a.green, a.magenta, trueOrder, 1f, false);
        p.setName("motion-emu-order-preset-sprite-" + (trueOrder ? "true" : "old") + (preset ? "" : "-cell0"));
        SpriteSheet sheet = new SpriteSheet("motion-emu-7g-sheet", "Two cells", Uri.fromFile(a.sheet).toString());
        sheet.setGrid(2, 1);
        sheet.setFps(4f);
        SpriteSheet.Preset walk = new SpriteSheet.Preset("walk", "Walk");
        walk.fps = 4f;
        walk.frames.add(0);
        walk.frames.add(1);
        sheet.getPresets().add(walk);
        p.getSpriteSheets().add(sheet);
        SpriteOverlayItem sprite = SpriteOverlayItem.create(sheet.getId());
        sprite.getFrameTrack().put(preset ? FrameTrack.Key.ofPreset(0, "walk") : FrameTrack.Key.ofCell(0, 0));
        sprite.setTimeRange(0, 1900);
        sprite.setSizeFraction(0.4f);
        sprite.setCenter(0.5f, 0.75f);
        sprite.setLayerId("below");
        p.getTimeline().addSpriteOverlay(sprite);
        return p;
    }

    // ---- assets ---------------------------------------------------------------------------

    private record Assets(File film, File green, File magenta, File sheet) {}

    private static Assets assets(Context app, boolean tone) throws Exception {
        File plain = new File(app.getCacheDir(), "motion-emu-7g-slide.mp4");
        if (!plain.exists()) MotionFootageTransitionTest.film(plain);
        File film = plain;
        if (tone) {
            film = new File(app.getCacheDir(), "motion-emu-7g-slide-tone.mp4");
            if (!film.exists()) withTone(plain, film);
        }
        File green = new File(app.getCacheDir(), "motion-emu-7g-green.png");
        File magenta = new File(app.getCacheDir(), "motion-emu-7g-magenta.png");
        File sheet = new File(app.getCacheDir(), "motion-emu-7g-sheet.png");
        solid(green, Color.GREEN);
        solid(magenta, Color.MAGENTA);
        Bitmap b = Bitmap.createBitmap(256, 128, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint paint = new Paint();
        paint.setColor(0xFFFF8800);
        c.drawRect(0, 0, 128, 128, paint);
        paint.setColor(Color.CYAN);
        c.drawRect(128, 0, 256, 128, paint);
        paint.setColor(Color.WHITE);
        c.drawRect(128, 48, 256, 80, paint);
        write(b, sheet);
        return new Assets(film, green, magenta, sheet);
    }

    private static void solid(File out, int colour) throws Exception {
        Bitmap b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        new Canvas(b).drawColor(colour);
        write(b, out);
    }

    private static void write(Bitmap b, File out) throws Exception {
        try (FileOutputStream s = new FileOutputStream(out)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, s);
        }
    }

    /** {@code video} with a steady 440 Hz AAC tone beside it, two seconds, so a visualizer has sound. */
    private static void withTone(File video, File out) throws Exception {
        final int rate = 44100;
        final long total = 2L * rate;
        MediaFormat format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1);
        format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        format.setInteger(MediaFormat.KEY_BIT_RATE, 96_000);
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384);
        MediaCodec encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        encoder.start();
        List<byte[]> samples = new ArrayList<>();
        List<MediaCodec.BufferInfo> infos = new ArrayList<>();
        MediaFormat audioFormat = null;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long fed = 0;
        boolean inputDone = false, outputDone = false;
        try {
            while (!outputDone) {
                if (!inputDone) {
                    int in = encoder.dequeueInputBuffer(10_000);
                    if (in >= 0) {
                        ByteBuffer buf = encoder.getInputBuffer(in);
                        buf.clear();
                        buf.order(ByteOrder.LITTLE_ENDIAN);
                        int n = (int) Math.min(Math.min(buf.remaining() / 2, 1024), total - fed);
                        long pts = fed * 1_000_000L / rate;
                        if (n <= 0) {
                            encoder.queueInputBuffer(in, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            for (int k = 0; k < n; k++) {
                                buf.putShort((short) (Math.sin(2 * Math.PI * 440 * (fed + k) / rate) * 0.8 * 32767));
                            }
                            encoder.queueInputBuffer(in, 0, n * 2, pts, 0);
                            fed += n;
                        }
                    }
                }
                int o = encoder.dequeueOutputBuffer(info, 10_000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    audioFormat = encoder.getOutputFormat();
                } else if (o >= 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) {
                        ByteBuffer ob = encoder.getOutputBuffer(o);
                        byte[] d = new byte[info.size];
                        ob.position(info.offset);
                        ob.get(d);
                        samples.add(d);
                        MediaCodec.BufferInfo copy = new MediaCodec.BufferInfo();
                        copy.set(0, info.size, info.presentationTimeUs, 0);
                        infos.add(copy);
                    }
                    encoder.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true;
                }
            }
        } finally {
            encoder.stop();
            encoder.release();
        }
        assertTrue("the tone encoded", audioFormat != null && !samples.isEmpty());

        MediaExtractor extractor = new MediaExtractor();
        extractor.setDataSource(video.getPath());
        extractor.selectTrack(0);
        MediaMuxer muxer = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        try {
            int videoTrack = muxer.addTrack(extractor.getTrackFormat(0));
            int audioTrack = muxer.addTrack(audioFormat);
            muxer.start();
            ByteBuffer buf = ByteBuffer.allocate(1 << 20);
            MediaCodec.BufferInfo vi = new MediaCodec.BufferInfo();
            while (true) {
                int n = extractor.readSampleData(buf, 0);
                if (n < 0) break;
                boolean sync = (extractor.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0;
                vi.set(0, n, extractor.getSampleTime(), sync ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                muxer.writeSampleData(videoTrack, buf, vi);
                extractor.advance();
            }
            for (int i = 0; i < samples.size(); i++) {
                muxer.writeSampleData(audioTrack, ByteBuffer.wrap(samples.get(i)), infos.get(i));
            }
            muxer.stop();
        } finally {
            muxer.release();
            extractor.release();
        }
    }

    private static double pct(double share) { return Math.round(share * 10000) / 100.0; }
}
