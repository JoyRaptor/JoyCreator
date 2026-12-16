package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.ParcelFileDescriptor;
import android.system.Os;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.MediaProjectionHelper;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Owner, 12-16: a screen recording started upright and then turned sideways was saved upright, with the sideways
 * screen shrunk to the file's width and huge black bars above and below. Here the real screen recorder records the
 * emulator for 3 s upright and 9 s turned sideways (Settings on screen, which turns with the screen). The file must be
 * tagged to play turned (mostly sideways) and the sideways part must fill the file, not sit in a band between bars.
 * Uses only platform calls and the recorder's own start/stop, so it runs unchanged on the app from before (the control).
 */
@RunWith(AndroidJUnit4.class)
public class ScreenTurnRecordingTest {

    @Test
    public void turnedScreenFillsTheFileAndIsTaggedToPlayTurned() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        UiAutomation ui = MotionEmu.ins().getUiAutomation();
        File dir = MotionEmu.dir("screenturn");
        StringBuilder log = new StringBuilder();
        String pkg = app.getPackageName();
        sh(ui, "appops set " + pkg + " PROJECT_MEDIA allow");   // the consent screen answers itself
        sh(ui, "pm grant " + pkg + " android.permission.RECORD_AUDIO");
        long t0 = System.currentTimeMillis();
        MediaProjectionHelper helper = new MediaProjectionHelper(app);
        // A real phone's own rotation settings are put back exactly as they were (never left on auto-rotate).
        String savedAuto = out(ui, "settings get system accelerometer_rotation").trim();
        String savedUser = out(ui, "settings get system user_rotation").trim();
        try {
            ui.setRotation(UiAutomation.ROTATION_FREEZE_0);
            sh(ui, "am start -a android.settings.SETTINGS");
            Thread.sleep(2000);
            // The app's own consent screen (transparent), told to start the recording itself once allowed; with the
            // PROJECT_MEDIA permission set it is allowed without a dialog, and Settings stays on screen behind it.
            Intent ask = new Intent(app, com.fadcam.fadrec.ui.TransparentPermissionActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(com.fadcam.fadrec.ui.TransparentPermissionActivity.EXTRA_START_HERE, true)
                    .putExtra(com.fadcam.Constants.EXTRA_SCREEN_RECORDING_FORCE_NO_AUDIO, true);
            app.startActivity(ask);
            Thread.sleep(2500);                                  // consent, service start, first frames
            Thread.sleep(3000);                                  // upright
            ui.setRotation(UiAutomation.ROTATION_FREEZE_90);     // the screen turns sideways
            Thread.sleep(2500);
            Bitmap screen = ui.takeScreenshot();
            if (screen != null) MotionEmu.save(screen, new File(dir, "screen-sideways.png"));
            Thread.sleep(6500);                                  // sideways for most of the recording
            helper.stopScreenRecording();
            Thread.sleep(4000);                                  // the file is finished and tagged
        } finally {
            ui.setRotation(UiAutomation.ROTATION_FREEZE_0);
            if (savedAuto.matches("[01]") && savedUser.matches("[0-3]")) {
                sh(ui, "settings put system user_rotation " + savedUser);
                sh(ui, "settings put system accelerometer_rotation " + savedAuto);
            } else {
                ui.setRotation(UiAutomation.ROTATION_UNFREEZE);   // an emulator with nothing saved
            }
            sh(ui, "input keyevent KEYCODE_HOME");
        }

        File f = newestVideo(app, t0);
        String shared = null;
        if (f == null) {
            // A real phone saves into the person's chosen folder: find this run's file there and read it through the shell.
            shared = new String(script(ui, "find /sdcard/ /storage/ -name 'Screen recording*.mp4' -mmin -2 2>/dev/null | tail -1"),
                    java.nio.charset.StandardCharsets.UTF_8).trim();
            if (!shared.isEmpty()) {
                f = new File(app.getCacheDir(), "screen-turn-copy.mp4");
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) {
                    o.write(script(ui, "cat '" + shared + "'"));
                }
                log.append("shared file ").append(shared).append("; ");
                script(ui, "rm '" + shared + "'");                     // this run's own recording only
            }
        }
        assertTrue("no screen recording was saved", f != null && f.length() > 0);
        log.append("file ").append(f.getName()).append(' ').append(f.length() / 1024).append(" KB; ");

        MediaExtractor ex = new MediaExtractor();
        ex.setDataSource(f.getAbsolutePath());
        int w = 0, h = 0, rot = 0;
        for (int i = 0; i < ex.getTrackCount(); i++) {
            MediaFormat fmt = ex.getTrackFormat(i);
            String mime = fmt.getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("video/")) {
                w = fmt.getInteger(MediaFormat.KEY_WIDTH);
                h = fmt.getInteger(MediaFormat.KEY_HEIGHT);
                if (fmt.containsKey("rotation-degrees")) rot = fmt.getInteger("rotation-degrees");
            }
        }
        ex.release();
        log.append("stored ").append(w).append('x').append(h).append(", rotation tag ").append(rot).append("; ");

        // The sideways stretch, as stored (before any turn a player applies): bars would be black rows at top and bottom.
        // Decoded forward from the start: the recording is a fragmented file, and a seek in it lands on its first frame.
        long[] lastUs = new long[1];
        Bitmap up = frameAt(f, 1_000_000L, lastUs);
        Bitmap side = frameAt(f, 6_000_000L, lastUs);
        String durMs = String.valueOf(lastUs[0] / 1000L);
        assertTrue("could not read a sideways frame", side != null);
        if (up != null) MotionEmu.save(up, new File(dir, "file-upright-part.png"));
        MotionEmu.save(side, new File(dir, "file-sideways-part.png"));
        double bars = blackBandShare(side);
        log.append("last frame decoded at ").append(durMs).append(" ms; black top/bottom rows in the sideways part ")
                .append(Math.round(bars * 100)).append('%');

        // A descriptor handed to a stream that is then closed stays usable (the recorder tags the Joy folder's files
        // through the service's descriptor after the muxer's stream on it has closed).
        File probe = new File(dir, "fd-probe.bin");
        boolean fdKept;
        try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(probe,
                ParcelFileDescriptor.MODE_READ_WRITE | ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE)) {
            FileOutputStream os = new FileOutputStream(pfd.getFileDescriptor());
            os.write(new byte[] {1, 2, 3});
            os.close();
            boolean ok;
            try { Os.fstat(pfd.getFileDescriptor()); ok = true; } catch (Exception e) { ok = false; }
            fdKept = ok;
        }
        log.append("; descriptor kept after its stream closed ").append(fdKept);
        MotionEmu.log("screenturn: " + log);

        assertTrue("a descriptor closed with its stream: the Joy folder's files could not be tagged (" + log + ")", fdKept);
        assertTrue("the file is not stored upright (" + log + ")", h > w);
        assertTrue("a recording sideways for 9 of its 12 s is not tagged to play turned (" + log + ")", rot == 90);
        assertTrue("the sideways part sits between black bars instead of filling the file (" + log + ")", bars < 0.10);
    }

    /** The share of rows in the top and bottom thirds of a frame that are almost black from edge to edge. */
    private static double blackBandShare(Bitmap b) {
        Bitmap s = Bitmap.createScaledBitmap(b, 54, 96, true);
        int rows = 0, black = 0;
        for (int y = 0; y < 96; y++) {
            if (y >= 32 && y < 64) continue;
            rows++;
            int dark = 0;
            for (int x = 0; x < 54; x++) {
                int p = s.getPixel(x, y);
                int l = ((p >> 16) & 255) + ((p >> 8) & 255) + (p & 255);
                if (l < 96) dark++;          // video black is 16 of 255 in each channel
            }
            if (dark >= 50) black++;
        }
        return black / (double) rows;
    }

    /**
     * The first frame at or after {@code atUs}, decoded forward from the file's start, as a grey picture of its brightness
     * (enough to see black bars). {@code lastUs[0]} gets the time of the last frame decoded.
     */
    private static Bitmap frameAt(File f, long atUs, long[] lastUs) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        ex.setDataSource(f.getAbsolutePath());
        MediaFormat fmt = null;
        for (int i = 0; i < ex.getTrackCount(); i++) {
            MediaFormat t = ex.getTrackFormat(i);
            String mime = t.getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("video/")) { ex.selectTrack(i); fmt = t; break; }
        }
        if (fmt == null) { ex.release(); return null; }
        android.media.MediaCodec dec = android.media.MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
        fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        dec.configure(fmt, null, null, 0);
        dec.start();
        android.media.MediaCodec.BufferInfo info = new android.media.MediaCodec.BufferInfo();
        Bitmap out = null;
        boolean inputDone = false;
        long deadline = System.currentTimeMillis() + 60_000L;
        try {
            while (out == null && System.currentTimeMillis() < deadline) {
                if (!inputDone) {
                    int in = dec.dequeueInputBuffer(10_000L);
                    if (in >= 0) {
                        int n = ex.readSampleData(dec.getInputBuffer(in), 0);
                        if (n < 0) {
                            dec.queueInputBuffer(in, 0, 0, 0L, android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            dec.queueInputBuffer(in, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int o = dec.dequeueOutputBuffer(info, 10_000L);
                if (o < 0) continue;
                boolean eos = (info.flags & android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                if (info.size > 0) lastUs[0] = info.presentationTimeUs;
                if (info.size > 0 && info.presentationTimeUs >= atUs) {
                    android.media.Image img = dec.getOutputImage(o);
                    if (img != null) {
                        out = grey(img);
                        img.close();
                    }
                }
                dec.releaseOutputBuffer(o, false);
                if (eos) break;
            }
        } finally {
            dec.stop();
            dec.release();
            ex.release();
        }
        return out;
    }

    /** The brightness plane of a decoded frame as a grey picture. */
    private static Bitmap grey(android.media.Image img) {
        android.graphics.Rect crop = img.getCropRect();
        android.media.Image.Plane yp = img.getPlanes()[0];
        java.nio.ByteBuffer buf = yp.getBuffer();
        int w = crop.width(), h = crop.height(), rs = yp.getRowStride(), ps = yp.getPixelStride();
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int v = buf.get((crop.top + y) * rs + (crop.left + x) * ps) & 255;
                px[y * w + x] = 0xff000000 | (v << 16) | (v << 8) | v;
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
    }

    /** Runs a line in a real shell (fed on its input, so quotes and spaces work) and returns what it printed. */
    private static byte[] script(UiAutomation ui, String line) throws Exception {
        ParcelFileDescriptor[] io = ui.executeShellCommandRw("sh");
        try (java.io.OutputStream w = new ParcelFileDescriptor.AutoCloseOutputStream(io[1])) {
            w.write((line + "\nexit\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        try (java.io.InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(io[0])) {
            byte[] buf = new byte[1 << 16]; int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        }
        return b.toByteArray();
    }

    private static String out(UiAutomation ui, String cmd) throws Exception {
        StringBuilder b = new StringBuilder();
        try (ParcelFileDescriptor pfd = ui.executeShellCommand(cmd);
             java.io.InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
            byte[] buf = new byte[4096]; int n;
            while ((n = in.read(buf)) > 0) b.append(new String(buf, 0, n, java.nio.charset.StandardCharsets.UTF_8));
        }
        return b.toString();
    }

    private static void sh(UiAutomation ui, String cmd) throws Exception {
        try (ParcelFileDescriptor out = ui.executeShellCommand(cmd);
             java.io.InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(out)) {
            byte[] buf = new byte[4096];
            while (in.read(buf) >= 0) { /* drain until the command ends */ }
        }
    }

    /** The newest .mp4 the app wrote after {@code since}, anywhere in its own storage. */
    private static File newestVideo(Context c, long since) {
        List<File> roots = new ArrayList<>();
        File ext = c.getExternalFilesDir(null);
        if (ext != null) roots.add(ext);
        roots.add(c.getFilesDir());
        File best = null;
        for (File r : roots) best = newer(best, scan(r, since));
        return best;
    }

    private static File scan(File d, long since) {
        File best = null;
        File[] kids = d.listFiles();
        if (kids == null) return null;
        for (File k : kids) {
            if (k.isDirectory()) best = newer(best, scan(k, since));
            else if (k.getName().endsWith(".mp4") && k.lastModified() >= since - 2000 && k.length() > 0) best = newer(best, k);
        }
        return best;
    }

    private static File newer(File a, File b) {
        if (a == null) return b;
        if (b == null) return a;
        return b.lastModified() > a.lastModified() ? b : a;
    }
}
