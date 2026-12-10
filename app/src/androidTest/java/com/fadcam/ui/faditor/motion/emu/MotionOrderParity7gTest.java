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
import com.fadcam.ui.faditor.model.TextOverlayItem;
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
 * STU-7g, the rest: a per-letter animated title, a visualizer and a sprite playing a preset, each
 * once UNDER {@link MotionOrderParityTest}'s Invert layer (lane z 1, beside the green picture) and
 * once OVER it (lane z 7, under the magenta picture at 9), draw in true layer order in the export
 * and in the paused editor preview. Under the layer true order inverts the item, which the old
 * order never does, so the two exports must differ there; over it both orders leave it plain.
 * Every project is named "TEST ..." (the Note 9 queue check runs this class too).
 *
 * <p>Fails first on the rule that refused true order for a title with a letter animation
 * ("title ..."), a project with any visualizer ("waveforms") or a sprite with a preset
 * ("sprite ..."): the true-order export then equalled the old one. {@code -e fault legacy} draws
 * the preview in the old order and must fail the UNDER cases.</p>
 *
 * <p>Run: {@code .\tools\cloud-build.ps1 avatar-emu <ref> com.fadcam.ui.faditor.motion.emu.MotionOrderParity7gTest}</p>
 */
@RunWith(AndroidJUnit4.class)
public final class MotionOrderParity7gTest {
    private static final String UNDER = "below", OVER = "over";

    /** "HELLO" whose letters scatter in (UNSCRAMBLE, per letter), at 400 ms: some landed, some flying. */
    @Test public void aLetterAnimatedTitleDrawsInTrueOrder() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        Assets a = assets(app, false);
        StringBuilder log = new StringBuilder();
        for (String lane : new String[] {UNDER, OVER}) {
            Bitmap still = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app,
                    letterProject(a, true, lane, false), 400));
            Bitmap export = check(app, "letter-title", lane, 400, letterProject(a, true, lane, true),
                    letterProject(a, false, lane, true), log);
            double moving = MotionFootageTransitionTest.differs(export, still);
            log.append(" animated vs still letters ").append(pct(moving)).append("%;");
            assertTrue("a letter-animated title " + lane + ": the letters are mid-animation: " + log, moving > 0.005);
        }
    }

    /** A Filled Wave visualizer of the film's own 440 Hz tone across the lower middle, at 1 s. */
    @Test public void aVisualizerDrawsInTrueOrder() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        Assets a = assets(app, true);
        StringBuilder log = new StringBuilder();
        FaditorProject bare = base(a, true, "visualizer-none");
        Bitmap without = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, bare, 1000));
        for (String lane : new String[] {UNDER, OVER}) {
            Bitmap export = check(app, "visualizer", lane, 1000, visualizerProject(a, true, lane),
                    visualizerProject(a, false, lane), log);
            double drawn = MotionFootageTransitionTest.differs(export, without);
            log.append(" the visualizer covers ").append(pct(drawn)).append("%;");
            assertTrue("a visualizer " + lane + ": the export draws it: " + log, drawn > 0.03);
        }
    }

    /** A two-cell sprite (orange; cyan with a white bar) playing a 4 fps preset, at 400 ms: cell 1. */
    @Test public void aPresetSpriteDrawsInTrueOrder() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        Assets a = assets(app, false);
        StringBuilder log = new StringBuilder();
        for (String lane : new String[] {UNDER, OVER}) {
            Bitmap first = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app,
                    spriteProject(a, true, lane, false), 400));
            Bitmap export = check(app, "preset-sprite", lane, 400, spriteProject(a, true, lane, true),
                    spriteProject(a, false, lane, true), log);
            double cell = MotionFootageTransitionTest.differs(export, first);
            log.append(" cell 1 vs cell 0 ").append(pct(cell)).append("%;");
            assertTrue("a preset sprite " + lane + ": the export shows the preset's cell at 400 ms: " + log, cell > 0.01);
        }
    }

    /**
     * Export both orders and pause the editor on the true-order project; saves the three pictures in
     * {@code files/motion-emu/order-parity-<kind>-<under|over>/} and asserts the order (under only) and
     * the preview. Returns the true-order export.
     */
    private static Bitmap check(Context app, String kind, String lane, long at, FaditorProject trueOrder,
                                FaditorProject oldOrder, StringBuilder log) throws Exception {
        String where = lane.equals(UNDER) ? "under" : "over";
        File dir = MotionEmu.dir("order-parity-" + kind + "-" + where);
        Bitmap export = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, trueOrder, at));
        Bitmap old = MotionOrderParityTest.small(MotionFootageTransitionTest.render(app, oldOrder, at));
        Bitmap preview = MotionOrderParityTest.pausedPreview(app, trueOrder, at);
        MotionEmu.save(export, new File(dir, "export-true.png"));
        MotionEmu.save(old, new File(dir, "export-legacy.png"));
        MotionEmu.save(preview, new File(dir, "preview.png"));
        double orders = MotionFootageTransitionTest.differs(export, old);
        double off = MotionFootageTransitionTest.differs(preview, export);
        log.append(" order-parity-").append(kind).append('-').append(where).append(" at ").append(at)
                .append(" ms: true vs old export differ on ").append(pct(orders))
                .append("%; preview vs true export ").append(pct(off)).append("% (fault ")
                .append(MotionEmu.fault()).append(");");
        MotionEmu.log(log.toString());
        String what = "a " + kind + " " + where + " the layer: ";
        if (lane.equals(UNDER)) {
            assertTrue(what + "the export draws true order (it differs from the old order): " + log, orders > 0.03);
        }
        assertTrue(what + "the paused preview draws the true-order export: " + log, off < 0.03);
        return export;
    }

    // ---- projects -------------------------------------------------------------------------

    private static FaditorProject base(Assets a, boolean trueOrder, String name) {
        FaditorProject p = MotionOrderParityTest.project(a.film, a.green, a.magenta, trueOrder, 1f, false);
        p.setName("TEST motion-emu-7g-" + name + "-" + (trueOrder ? "true" : "old"));
        p.getTimeline().getOrCreateTrackFlags(OVER).zIndex = 7;   // over the Invert layer (5), under magenta (9)
        return p;
    }

    private static FaditorProject letterProject(Assets a, boolean trueOrder, String lane, boolean animated) {
        FaditorProject p = base(a, trueOrder, "letter-title-" + lane + (animated ? "" : "-still"));
        TextOverlayItem title = new TextOverlayItem("HELLO", Color.WHITE, 0.5f, 0.78f, 0.2f, 0f);
        title.setLayerId(lane);
        title.setTimeRange(0, 1900);
        title.setTextAnimPreset(animated ? "UNSCRAMBLE" : "NONE");
        title.setTextAnimGranularity("LETTER");
        title.setTextAnimZonePct(0.5f, 0f);
        p.getTimeline().addTextOverlay(title);
        return p;
    }

    private static FaditorProject visualizerProject(Assets a, boolean trueOrder, String lane) {
        FaditorProject p = base(a, trueOrder, "visualizer-" + lane);
        Clip clip = p.getTimeline().getClips().get(0);
        WaveformOverlayInstance wf = new WaveformOverlayInstance("filled_wave");
        wf.setAudioSourceRef(clip.getId());
        wf.setTimeRange(0, 1900);
        wf.setCenter(0.5f, 0.72f);
        wf.setSize(0.8f, 0.35f);
        p.getTimeline().addWaveformOverlay(wf);
        // Each visualizer is its own lane: placed beside "below" (1) or "over" (7).
        p.getTimeline().getOrCreateTrackFlags("viz:" + wf.getId()).zIndex = lane.equals(UNDER) ? 1 : 7;
        return p;
    }

    private static FaditorProject spriteProject(Assets a, boolean trueOrder, String lane, boolean preset) {
        FaditorProject p = base(a, trueOrder, "preset-sprite-" + lane + (preset ? "" : "-cell0"));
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
        sprite.setLayerId(lane);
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
