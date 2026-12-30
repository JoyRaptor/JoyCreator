package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * A sprite sheet from a real video (P059), as a person makes it: a new sheet, a video picked, the front end of the strip dragged to
 * the middle, eight frames, one tapped away, Import. The video is two seconds of a red square crossing a green page, so every cell of
 * the sheet says which moment it is. Then the whole clip as it was before, a video nobody can read, and Cancel.
 * Pictures and log.txt: files/avatar-emu/sprite-from-video/.
 */
@RunWith(AndroidJUnit4.class)
public class SpriteFromVideoTest extends ImpatientChecks {
    private static final int W = 320, H = 240, FRAMES = 60, SIDE = 50;

    /** The square's middle at this moment. */
    private static double middle(double seconds) { return 10 + SIDE / 2.0 + 125 * seconds; }

    private static void paint(Image im, int left) {
        for (int p = 0; p < 3; p++) {
            Image.Plane pl = im.getPlanes()[p];
            ByteBuffer b = pl.getBuffer();
            int step = p == 0 ? 1 : 2;
            for (int y = 0; y < H / step; y++) for (int x = 0; x < W / step; x++) {
                int px = x * step, py = y * step;
                boolean red = px >= left && px < left + SIDE && py >= 90 && py < 90 + SIDE;
                int v = p == 0 ? (red ? 81 : 145) : p == 1 ? (red ? 90 : 54) : (red ? 240 : 34);      // pure red and pure green in the film's colours
                b.put(y * pl.getRowStride() + x * pl.getPixelStride(), (byte) v);
            }
        }
    }

    private static File film(File f) throws Exception {
        MediaFormat fmt = MediaFormat.createVideoFormat("video/avc", W, H);
        fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, 2_000_000);
        fmt.setInteger(MediaFormat.KEY_FRAME_RATE, 30);
        fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        MediaCodec enc = MediaCodec.createEncoderByType("video/avc");
        MediaMuxer mux = new MediaMuxer(f.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        try {
            enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            enc.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int sent = 0, track = -1;
            long end = System.currentTimeMillis() + 60_000;
            while (System.currentTimeMillis() < end) {
                int in = sent <= FRAMES ? enc.dequeueInputBuffer(10_000) : -1;
                if (in >= 0) {
                    long at = sent * 1_000_000L / 30;
                    if (sent == FRAMES) enc.queueInputBuffer(in, 0, 0, at, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    else {
                        int size = enc.getInputBuffer(in).capacity();
                        paint(enc.getInputImage(in), (int) Math.round(middle(at / 1e6) - SIDE / 2.0));
                        enc.queueInputBuffer(in, 0, size, at, 0);
                    }
                    sent++;
                }
                int o = enc.dequeueOutputBuffer(info, 10_000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = mux.addTrack(enc.getOutputFormat());
                    mux.start();
                } else if (o >= 0) {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) mux.writeSampleData(track, enc.getOutputBuffer(o), info);
                    enc.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            mux.stop();
        } finally {
            enc.release();
            mux.release();
        }
        return f;
    }

    /** Where the red is in every cell of the sheet, in the film's own pixels; -1: a cell with none. */
    private static List<Double> reds(SpriteSheet s) {
        Bitmap b = BitmapFactory.decodeFile(Uri.parse(s.getSheetUri()).getPath());
        int cw = b.getWidth() / s.getCols(), ch = b.getHeight() / s.getRows();
        List<Double> out = new ArrayList<>();
        for (int i = 0; i < s.getCols() * s.getRows(); i++) {
            long sum = 0;
            int n = 0;
            for (int y = 0; y < ch; y += 2) for (int x = 0; x < cw; x++) {
                int p = b.getPixel(i % s.getCols() * cw + x, i / s.getCols() * ch + y);
                if (Color.alpha(p) > 200 && Color.red(p) > 150 && Color.green(p) < 100) { sum += x; n++; }
            }
            out.add(n < 100 ? -1 : sum / (double) n * W / cw);
        }
        return out;
    }

    private static View byClass(View v, String name) {
        if (v.getClass().getSimpleName().equals(name)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View r = byClass(((ViewGroup) v).getChildAt(i), name);
            if (r != null) return r;
        }
        return null;
    }

    private static List<ImageView> frames(View v, List<ImageView> out) {
        if (v instanceof ImageView && v.getContentDescription() != null && v.getContentDescription().toString().startsWith("Frame ")) out.add((ImageView) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) frames(((ViewGroup) v).getChildAt(i), out);
        return out;
    }

    private static View root(SpriteSheetEditorActivity a) throws Exception { return ((Dialog) get(a, "videoAsk")).getWindow().getDecorView(); }

    private static void touch(View v, int action, float x) throws Exception {
        ui(() -> {
            long t = SystemClock.uptimeMillis();
            MotionEvent e = MotionEvent.obtain(t, t, action, x, v.getHeight() / 2f, 0);
            v.dispatchTouchEvent(e);
            e.recycle();
            return null;
        });
        Emu.sleep(60);
    }

    private static SpriteSheet sheet(SpriteSheetEditorActivity a) throws Exception { return (SpriteSheet) get(a, "sheet"); }

    private static boolean made(SpriteSheetEditorActivity a) {
        return until(60_000, () -> { try { return !sheet(a).getSheetUri().isEmpty(); } catch (Exception e) { return false; } });
    }

    private void close(SpriteSheetEditorActivity a) throws Exception {
        ui(() -> { a.finish(); return null; });
        Emu.sleep(2000);
    }

    @Test
    public void framesArePicked() throws Exception {
        out = Emu.dir("sprite-from-video");
        Emu.turn();
        File clip = film(new File(Emu.dir("sprite-from-video-in"), "TEST square.mp4"));
        step("a part of it, one frame left out", () -> part(clip));
        step("the whole of it, as it was", () -> whole(clip));
        step("a video nobody can read", this::broken);
        assertEquals("a sheet from a video:\n" + log, 0, fails);
    }

    private void part(File clip) throws Exception {
        SpriteSheetEditorActivity a = SpriteLabEdgeTest.newOne(app, clip);
        check(until(15_000, () -> { try { return get(a, "videoAsk") != null && frames(root(a), new ArrayList<>()).size() == 12; } catch (Exception e) { return false; } }),
                "a video picked for a new sheet asks which frames, twelve shown");
        View strip = byClass(root(a), "ClipPartView");
        Emu.sleep(4000);
        shot("1-asked");
        boolean seen = true;
        for (ImageView v : frames(root(a), new ArrayList<>())) seen &= v.getDrawable() != null;
        check(seen, "each with its picture");

        float x0 = (Float) call(strip, "xOf", 0L), mid = (Float) call(strip, "xOf", 1000L);
        touch(strip, MotionEvent.ACTION_DOWN, x0 - 4);
        for (int i = 1; i <= 8; i++) touch(strip, MotionEvent.ACTION_MOVE, x0 + (mid - x0) * i / 8);
        touch(strip, MotionEvent.ACTION_UP, mid);
        ui(() -> { find(root(a), v -> v instanceof android.widget.TextView && "8".contentEquals(((android.widget.TextView) v).getText())).performClick(); return null; });
        Emu.sleep(500);
        List<ImageView> eight = frames(root(a), new ArrayList<>());
        check(eight.size() == 8, "eight frames of the second half (" + eight.size() + ")");
        ui(() -> { eight.get(2).performClick(); return null; });
        Emu.sleep(4000);
        shot("2-picked");
        check(find(root(a), v -> v instanceof android.widget.TextView && ((android.widget.TextView) v).getText().toString().startsWith("7 frames, from 1")) != null, "it says seven frames, from one second");
        Emu.tapText("=Import", 6000);
        check(made(a), "Import makes the sheet");
        Emu.sleep(2500);
        shot("3-sheet");
        SpriteSheet s = sheet(a);
        List<Double> at = reds(s);
        StringBuilder far = new StringBuilder();
        for (int i = 0, n = 0; i < 8; i++) {
            if (i == 2) continue;
            double want = middle(1 + (i + 0.5) / 8), is = n < at.size() ? at.get(n) : -1;
            if (Math.abs(is - want) > 8) far.append(' ').append(n).append(": ").append(is).append(" not ").append(want);
            n++;
        }
        check(far.length() == 0, "each cell is its own moment of the second half, without the one tapped away " + at + far);
        SpriteSheet.Preset p = s.getPresets().get(0);
        check(p.frames.size() == 7 && at.subList(0, 7).indexOf(-1.0) < 0, "a clip plays the seven, none empty (" + p.frames + ")");
        check(Math.abs(s.getFps() - 8) < 0.6, "at the video's own speed (" + s.getFps() + ")");
        int key = s.getBgKeyColor();
        check(Color.green(key) > 150 && Color.red(key) < 90, "the green page is taken away (" + Integer.toHexString(key) + ")");
        close(a);
    }

    private void whole(File clip) throws Exception {
        SpriteSheetEditorActivity a = SpriteLabEdgeTest.newOne(app, clip);
        Emu.tapText("=Import", 15_000);
        check(made(a), "Import at once makes the sheet");
        List<Double> at = reds(sheet(a));
        boolean right = at.size() == 12;
        for (int i = 0; right && i < 12; i++) right = Math.abs(at.get(i) - middle((i + 0.5) / 6)) <= 8;
        check(right, "twelve frames along the whole clip " + at);
        close(a);
    }

    private void broken() throws Exception {
        File f = new File(Emu.dir("sprite-from-video-in"), "TEST broken.mp4");
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) { o.write(new byte[5000]); }
        SpriteSheetEditorActivity a = SpriteLabEdgeTest.newOne(app, f);
        Emu.sleep(1500);
        shot("4-broken");
        Emu.tapText("=Import", 8000);
        check(until(20_000, () -> { try { return ui(a::isFinishing); } catch (Exception e) { return false; } }), "a video that cannot be read closes the empty sheet and says so, no crash");
    }
}
