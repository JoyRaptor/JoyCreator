package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.crop.CropOverlayView;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.function.Supplier;

/**
 * Crop, and taking the sound out of a film, in the real editor by its own buttons: what Done, Cancel, Reset, a shape and Undo
 * leave in the clip; and a sound that lies where the film plays it, drawn as it sounds, with the film gone quiet.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioCropAndTakeSoundTest {
    private static final int W = 1280, H = 720;
    private FaditorEditorActivity a;

    @Test public void cropKeepsWhatDoneSaysAndCancelPutsBack() throws Exception {
        FaditorProject p = new FaditorProject("TEST crop");
        File film = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST-crop.mp4");
        MotionFootageTransitionTest.film(film, W, H, 90);
        p.getTimeline().addClip(new Clip(Uri.fromFile(film), 3000));
        File shots = MotionEmu.dir("crop-tool");
        try (ActivityScenario<FaditorEditorActivity> sc = StudioSoundOnlyTest.open(p)) {
            sc.onActivity(x -> a = x);
            Thread.sleep(5000);
            int before = steps();

            // Done on an untouched frame is no step, and no crop.
            open();
            assertCrop("the frame starts as the whole picture", 0, 0, 1, 1);
            tap(R.id.crop_btn_done);
            shut();
            assertEquals("none", preset());
            assertEquals("nothing drawn is no step", before, steps());
            open();
            chip("1:1");
            tap(R.id.crop_btn_cancel);
            shut();
            assertEquals("Cancel leaves a whole picture whole", "none", preset());
            assertCrop("all of it", 0, 0, 1, 1);
            assertEquals(before, steps());

            // A square of a wide film.
            open();
            chip("1:1");
            Clip c = clip();
            float shape = (c.getCropRight() - c.getCropLeft()) * W / ((c.getCropBottom() - c.getCropTop()) * H);
            assertEquals("a square", 1f, shape, 0.02f);
            shot(shots, "1-square");
            // Dragged by its middle, it stays a square and moves.
            float left = c.getCropLeft();
            drag(0.5f, 0.5f, 0.1f);
            assertTrue("it moved: " + left + " to " + c.getCropLeft(), c.getCropLeft() > left + 0.05f);
            assertEquals("still a square", 1f, (c.getCropRight() - c.getCropLeft()) * W / ((c.getCropBottom() - c.getCropTop()) * H), 0.02f);
            float[] drawn = {c.getCropLeft(), c.getCropTop(), c.getCropRight(), c.getCropBottom()};
            tap(R.id.crop_btn_done);
            shut();
            shot(shots, "2-done");
            assertEquals("custom", preset());
            assertEquals("one step", before + 1, steps());

            // Opened again it stands where it was, also with the middle catching it, and after a new layout.
            open();
            assertCrop("the frame as it was left", drawn);
            assertFrame("and drawn so", drawn);
            tap(R.id.crop_btn_snap_center);
            Thread.sleep(300);
            float[] now = crop();
            onMain(() -> {
                View v = a.findViewById(R.id.player_view);
                v.layout(v.getLeft(), v.getTop(), v.getRight() - 40, v.getBottom() - 20);
            });
            Thread.sleep(600);
            assertCrop("a new layout changes no crop", now);
            // Everything undone by Cancel, whatever was tried in between.
            tap(R.id.crop_btn_reset);
            assertCrop("Reset frames everything", 0, 0, 1, 1);
            chip("9:16");
            tap(R.id.crop_btn_cancel);
            shut();
            assertCrop("Cancel puts back what was there", drawn);
            assertEquals("custom", preset());
            assertEquals("and is no step", before + 1, steps());

            // Back is Cancel.
            open();
            tap(R.id.crop_btn_reset);
            onMain(() -> a.getOnBackPressedDispatcher().onBackPressed());
            shut();
            assertCrop("Back is Cancel", drawn);
            assertFalse("and the editor stays", a.isFinishing());

            call("performUndo");
            Thread.sleep(700);
            assertEquals("none", preset());
            assertCrop("Undo gives the whole picture", 0, 0, 1, 1);
            call("performRedo");
            Thread.sleep(700);
            assertCrop("Redo the crop", drawn);
        }
    }

    @Test public void aFilmsSoundComesOutInStep() throws Exception {
        File dir = MotionEmu.ins().getTargetContext().getCacheDir();
        File film = new File(dir, "TEST-heard.mp4"), mute = new File(dir, "TEST-unheard.mp4");
        MotionFootageTransitionTest.film(mute, 320, 180, 120);   // four seconds
        withSound(mute, film);
        FaditorProject p = new FaditorProject("TEST sound out");
        p.getTimeline().addClip(new Clip(Uri.fromFile(mute), 2000));
        Clip heard = new Clip(Uri.fromFile(film), 4000);
        heard.setInPointMs(1000);   // from the middle of the loud part
        p.getTimeline().addClip(heard);
        try (ActivityScenario<FaditorEditorActivity> sc = StudioSoundOnlyTest.open(p)) {
            sc.onActivity(x -> a = x);
            Thread.sleep(5000);
            int before = steps();

            select(0);   // a film without sound has none to give
            call("extractAudioFromCurrentClip");
            Thread.sleep(4000);
            assertEquals("no sound from a silent film", 0, (int) get(() -> timeline().getAudioClipCount()));
            assertFalse("which is left alone", get(() -> timeline().getClip(0).isAudioMuted()));
            assertEquals(before, steps());

            select(1);
            call("extractAudioFromCurrentClip");
            long until = SystemClock.uptimeMillis() + 30_000;
            while (get(() -> timeline().getAudioClipCount()) == 0 && SystemClock.uptimeMillis() < until) Thread.sleep(200);
            assertEquals("one sound", 1, (int) get(() -> timeline().getAudioClipCount()));
            AudioClip s = get(() -> timeline().getAudioClip(0));
            Clip from = get(() -> timeline().getClip(1));
            assertEquals("where the film plays it", get(() -> timeline().getClipStartMs(1)), (Long) s.getOffsetMs());
            assertEquals("as long as the film plays", from.getTrimmedDurationMs(), s.getTrimmedDurationMs(), 60);
            assertTrue("the film is quiet now", from.isAudioMuted() && from.getVolumeLevel() == 0f);
            assertFalse("the sound is not", s.isMuted());
            int[] line = s.getWaveform();
            assertNotNull("its line", line);
            double loud = part(line, 0.05, 0.45), quiet = part(line, 0.6, 0.95);
            assertTrue("loud at first and then not: " + loud + ", " + quiet, loud > 40 && quiet < loud / 5);
            File kept = new File(s.getSourceUri().getPath());
            assertTrue("in the project's keeping, not in a cache: " + kept,
                    kept.length() > 1000 && kept.getPath().startsWith(a.getFilesDir().getPath()));
            assertEquals("one step", before + 1, steps());

            // cut in two at the playhead, and back
            onMain(() -> {
                EditorTimelineView v = (EditorTimelineView) field("editorTimeline");
                v.seekToTimelineMs(s.getOffsetMs() + 1000);
                v.selectLayerItemById(s.getId());
            });
            Thread.sleep(700);
            call("splitAtPlayhead");
            Thread.sleep(700);
            assertEquals("two halves", 2, (int) get(() -> timeline().getAudioClipCount()));
            assertEquals("that together last as long", s.getTrimmedDurationMs(),
                    get(() -> timeline().getAudioClip(0).getTrimmedDurationMs() + timeline().getAudioClip(1).getTrimmedDurationMs()), 5);
            call("performUndo");
            Thread.sleep(700);
            assertEquals("whole again", 1, (int) get(() -> timeline().getAudioClipCount()));
            call("performUndo");
            Thread.sleep(700);
            assertEquals("and gone", 0, (int) get(() -> timeline().getAudioClipCount()));
            assertFalse("with the film heard again", get(() -> timeline().getClip(1).isAudioMuted()));
            assertEquals(1f, get(() -> timeline().getClip(1).getVolumeLevel()), 0f);

            // the film itself: cut, joined, copied, and back
            onMain(() -> ((EditorTimelineView) field("editorTimeline")).seekToTimelineMs(3000));
            select(1);
            onMain(() -> ((EditorTimelineView) field("editorTimeline")).seekToTimelineMs(3000));
            Thread.sleep(700);
            call("splitAtPlayhead");
            Thread.sleep(700);
            assertEquals("three clips", 3, (int) get(() -> timeline().getClipCount()));
            assertEquals("cut where the playhead stood", 2000, get(() -> timeline().getClip(1).getOutPointMs()), 60);
            assertEquals("nothing lost between them", get(() -> timeline().getClip(1).getOutPointMs()), get(() -> timeline().getClip(2).getInPointMs()));
            call("performUndo");
            Thread.sleep(700);
            assertEquals(2, (int) get(() -> timeline().getClipCount()));
            select(1);
            call("duplicateSelectedSegment");
            Thread.sleep(700);
            assertEquals("a copy", 3, (int) get(() -> timeline().getClipCount()));
            assertEquals("right after it", get(() -> timeline().getClip(1).getSourceUri()), get(() -> timeline().getClip(2).getSourceUri()));
            call("performUndo");
            Thread.sleep(700);
            assertEquals(2, (int) get(() -> timeline().getClipCount()));
        }
    }

    // ---- a film with a sound: loud for two and a half seconds, then silent

    private static void withSound(File picture, File out) throws Exception {
        int rate = 44100;
        MediaExtractor x = new MediaExtractor();
        x.setDataSource(picture.getPath());
        x.selectTrack(0);
        MediaFormat f = MediaFormat.createAudioFormat("audio/mp4a-latm", rate, 1);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 96000);
        MediaCodec c = MediaCodec.createEncoderByType("audio/mp4a-latm");
        MediaMuxer m = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        try {
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            c.start();
            long n = 0, all = rate * 4L;
            int film = m.addTrack(x.getTrackFormat(0)), sound = -1;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            for (boolean fed = false; ; ) {
                int in = fed ? -1 : c.dequeueInputBuffer(5000);
                if (in >= 0) {
                    ByteBuffer b = c.getInputBuffer(in);
                    long from = n;
                    while (b.remaining() >= 2 && n < all) {
                        double t = n++ / (double) rate;
                        int v = t < 2.5 ? (int) (20000 * Math.sin(2 * Math.PI * 440 * t)) : 0;
                        b.put((byte) v).put((byte) (v >> 8));
                    }
                    fed = n >= all;
                    c.queueInputBuffer(in, 0, b.position(), from * 1_000_000 / rate, fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                }
                int o = c.dequeueOutputBuffer(info, 5000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    sound = m.addTrack(c.getOutputFormat());
                    m.start();
                } else if (o >= 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) m.writeSampleData(sound, c.getOutputBuffer(o), info);
                    c.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            ByteBuffer b = ByteBuffer.allocate(4 << 20);
            for (int size; (size = x.readSampleData(b, 0)) >= 0; x.advance()) {
                info.set(0, size, x.getSampleTime(), (x.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                m.writeSampleData(film, b, info);
            }
            m.stop();
        } finally {
            c.release();
            m.release();
            x.release();
        }
    }

    /** How loud the line is on average between two places, of those the clip plays (a second in, to the end). */
    private static double part(int[] line, double from, double to) {
        double sum = 0;
        int n = 0;
        for (int i = 0; i < line.length; i++) {
            double at = (i + 0.5) / line.length * 4 - 1;   // seconds into the clip
            if (at < from * 3 || at >= to * 3) continue;
            sum += line[i];
            n++;
        }
        return n == 0 ? 0 : sum / n;
    }

    // ---- the crop tool

    private void open() throws Exception {
        assertNotNull(clip());
        onMain(() -> ((View) field("toolCrop")).performClick());
        Thread.sleep(1500);
        assertTrue("the frame is up", get(() -> frame().isActive()));
        assertEquals("its bar", View.VISIBLE, (int) get(() -> a.findViewById(R.id.crop_toolbar).getVisibility()));
        assertEquals("instead of the tools", View.GONE, (int) get(() -> a.findViewById(R.id.controls_section).getVisibility()));
    }

    private void shut() throws Exception {
        Thread.sleep(1200);
        assertFalse("the frame is gone", get(() -> frame().isActive()));
        assertEquals(View.GONE, (int) get(() -> a.findViewById(R.id.crop_toolbar).getVisibility()));
        assertEquals(View.VISIBLE, (int) get(() -> a.findViewById(R.id.controls_section).getVisibility()));
    }

    private CropOverlayView frame() { return a.findViewById(R.id.crop_overlay); }

    private void tap(int id) throws Exception {
        onMain(() -> a.findViewById(id).performClick());
        Thread.sleep(300);
    }

    private void chip(String text) throws Exception {
        onMain(() -> {
            ViewGroup row = a.findViewById(R.id.crop_presets_row);
            for (int i = 0; i < row.getChildCount(); i++) {
                if (text.contentEquals(((TextView) row.getChildAt(i)).getText())) {
                    row.getChildAt(i).performClick();
                    return;
                }
            }
            throw new AssertionError("no chip " + text);
        });
        Thread.sleep(300);
    }

    /** A finger on the frame, {@code fx} and {@code fy} of the picture in, moved {@code by} of its width to the right. */
    private void drag(float fx, float fy, float by) throws Exception {
        float[] at = crop();
        View player = a.findViewById(R.id.player_view);
        float wide = player.getWidth();
        float x = player.getLeft() + wide * (at[0] + (at[2] - at[0]) * fx), y = player.getTop() + player.getHeight() * fy;
        long t = SystemClock.uptimeMillis();
        for (int i = 0; i <= 11; i++) {
            int act = i == 0 ? MotionEvent.ACTION_DOWN : i == 11 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
            float to = x + wide * by * Math.min(i, 10) / 10f;
            onMain(() -> {
                MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), act, to, y, 0);
                frame().dispatchTouchEvent(e);
                e.recycle();
            });
            Thread.sleep(30);
        }
        Thread.sleep(300);
    }

    private float[] crop() {
        return get(() -> new float[]{clip().getCropLeft(), clip().getCropTop(), clip().getCropRight(), clip().getCropBottom()});
    }

    private void assertCrop(String what, float... want) {
        float[] is = crop();
        for (int i = 0; i < 4; i++) assertEquals(what + ", side " + i, want[i], is[i], 0.005f);
    }

    private void assertFrame(String what, float... want) {
        float[] is = get(() -> frame().getNormalisedCropBounds());
        for (int i = 0; i < 4; i++) assertEquals(what + ", side " + i, want[i], is[i], 0.005f);
    }

    private String preset() { return get(() -> clip().getCropPreset()); }

    private static void shot(File dir, String name) throws Exception {
        MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(), new File(dir, name + ".png"));
    }

    // ---- the editor

    private Timeline timeline() { return ((FaditorProject) field("project")).getTimeline(); }

    private Clip clip() { return timeline().getClip(0); }

    private int steps() { return get(() -> ((UndoManager) field("undoManager")).getUndoCount()); }

    private void select(int i) throws Exception {
        onMain(() -> {
            try {
                Method m = FaditorEditorActivity.class.getDeclaredMethod("selectSegment", int.class);
                m.setAccessible(true);
                m.invoke(a, i);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("selectSegment", e);
            }
        });
        Thread.sleep(700);
    }

    private static void onMain(Runnable r) { MotionEmu.ins().runOnMainSync(r); }

    private static <T> T get(Supplier<T> s) {
        Object[] out = new Object[1];
        onMain(() -> out[0] = s.get());
        @SuppressWarnings("unchecked") T t = (T) out[0];
        return t;
    }

    private Object field(String name) {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(a);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(name, e);
        }
    }

    private void call(String name) {
        onMain(() -> {
            try {
                Method m = FaditorEditorActivity.class.getDeclaredMethod(name);
                m.setAccessible(true);
                m.invoke(a);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(name, e);
            }
        });
    }
}
