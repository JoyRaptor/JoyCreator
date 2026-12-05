package com.fadcam.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.motion.domain.detector.EfficientDetLite1Detector;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Smart Detection's object detector, end to end on a device: a camera-shaped YUV frame goes in, named boxes come out
 * (SHOW-1). The picture is drawn here (a road stop sign, a COCO class), so no photo of anyone is needed.
 *
 * <p>Run: {@code .\tools\cloud-build.ps1 avatar-emu <branch> com.fadcam.motion.emu.DetectorEmuTest}</p>
 */
@RunWith(AndroidJUnit4.class)
public class DetectorEmuTest {
    private static final String TAG = "AvatarEmu"; // the tag the emulator workflow keeps
    private static final int W = 640;
    private static final int H = 360;
    private static final float CX = 400f;
    private static final float CY = 180f;
    private static final float R = 120f;

    @Test
    public void namesADrawnStopSignWhereItIs() throws Exception {
        EfficientDetLite1Detector detector = detector();
        Bitmap scene = scene(true);
        List<EfficientDetLite1Detector.DetectionResult> found = detector.detect(frame(scene));
        String report = report(found);
        Log.i(TAG, "detector stop sign: " + report);
        keep("stop-sign", scene, report);
        for (EfficientDetLite1Detector.DetectionResult d : found) {
            if ("stop sign".equals(d.className) && d.confidence >= 0.30f) {
                assertEquals("coarse type", "OBJECT", d.coarseType);
                assertEquals("box centre x", CX / W, d.centerX, 0.06f);
                assertEquals("box centre y", CY / H, d.centerY, 0.08f);
                assertEquals("box width", 2 * R / W, d.width, 0.10f);
                return;
            }
        }
        fail("no stop sign found: " + report);
    }

    @Test
    public void namesNoStopSignOnAnEmptyRoad() throws Exception {
        List<EfficientDetLite1Detector.DetectionResult> found = detector().detect(frame(scene(false)));
        Log.i(TAG, "detector empty scene: " + report(found));
        for (EfficientDetLite1Detector.DetectionResult d : found) {
            assertTrue("a stop sign out of nothing: " + report(found), !"stop sign".equals(d.className));
        }
    }

    /** The library whose native file is not 16 KB page-aligned (Google Play refuses it) must not be in the app. */
    @Test
    public void theUnalignedTaskVisionLibraryIsGone() {
        try {
            Class.forName("org.tensorflow.lite.task.vision.detector.ObjectDetector");
            fail("tensorflow-lite-task-vision is still in the app");
        } catch (ClassNotFoundException expected) {
            // gone
        }
    }

    private static EfficientDetLite1Detector detector() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        EfficientDetLite1Detector detector = new EfficientDetLite1Detector(context);
        assertTrue("the detector did not load its model", detector.isAvailable());
        return detector;
    }

    private static Bitmap scene(boolean withSign) {
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawColor(Color.rgb(150, 190, 225));             // sky
        p.setColor(Color.rgb(90, 90, 92));
        c.drawRect(0, H * 0.72f, W, H, p);                 // road
        if (!withSign) return b;
        p.setColor(Color.rgb(120, 120, 120));
        c.drawRect(CX - 8, CY, CX + 8, H, p);              // post
        p.setColor(Color.WHITE);
        c.drawPath(octagon(R), p);
        p.setColor(Color.rgb(190, 20, 30));
        c.drawPath(octagon(R - 8), p);
        p.setColor(Color.WHITE);
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(R * 0.72f);
        c.drawText("STOP", CX, CY + R * 0.26f, p);
        return b;
    }

    private static Path octagon(float radius) {
        Path path = new Path();
        for (int i = 0; i < 8; i++) {
            double a = Math.PI / 8 + i * Math.PI / 4;
            float x = CX + (float) (radius * Math.cos(a));
            float y = CY + (float) (radius * Math.sin(a));
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
        return path;
    }

    /** The picture as the camera hands it over: planar YUV 4:2:0, the inverse of the detector's own conversion. */
    private static EfficientDetLite1Detector.FramePacket frame(Bitmap b) throws Exception {
        byte[] y = new byte[W * H];
        byte[] u = new byte[(W / 2) * (H / 2)];
        byte[] v = new byte[(W / 2) * (H / 2)];
        for (int row = 0; row < H; row++) {
            for (int col = 0; col < W; col++) {
                int px = b.getPixel(col, row);
                int r = Color.red(px);
                int g = Color.green(px);
                int bl = Color.blue(px);
                y[row * W + col] = clamp(0.299f * r + 0.587f * g + 0.114f * bl);
                if ((row & 1) == 0 && (col & 1) == 0) {
                    int i = (row / 2) * (W / 2) + col / 2;
                    u[i] = clamp(128 - 0.168736f * r - 0.331264f * g + 0.5f * bl);
                    v[i] = clamp(128 + 0.5f * r - 0.418688f * g - 0.081312f * bl);
                }
            }
        }
        Constructor<?> make = EfficientDetLite1Detector.FramePacket.class.getDeclaredConstructors()[0];
        make.setAccessible(true);
        Object packet = make.newInstance(W, H, W, 1, W / 2, 1, y, u, v);
        assertNotNull(packet);
        return (EfficientDetLite1Detector.FramePacket) packet;
    }

    private static byte clamp(float value) {
        return (byte) Math.max(0, Math.min(255, Math.round(value)));
    }

    private static String report(List<EfficientDetLite1Detector.DetectionResult> found) {
        StringBuilder s = new StringBuilder(found.size() + " found");
        for (int i = 0; i < Math.min(8, found.size()); i++) {
            EfficientDetLite1Detector.DetectionResult d = found.get(i);
            s.append(String.format(java.util.Locale.US, "; %s %.2f at %.2f,%.2f size %.2f x %.2f",
                    d.className, d.confidence, d.centerX, d.centerY, d.width, d.height));
        }
        return s.toString();
    }

    private static void keep(String name, Bitmap picture, String report) throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File dir = new File(new File(context.getFilesDir(), "avatar-emu"), "detector");
        dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            picture.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".txt"))) {
            o.write(report.getBytes(StandardCharsets.UTF_8));
        }
    }
}
