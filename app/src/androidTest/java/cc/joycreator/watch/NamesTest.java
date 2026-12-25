package cc.joycreator.watch;

import static org.junit.Assert.assertEquals;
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


import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Smart Detection's object detector, end to end on a device: a camera-shaped YUV frame goes in, named boxes come out
 * (SHOW-1). The picture is drawn here (a road stop sign, a COCO class), so no photo of anyone is needed.
 *
 * <p>Run: {@code .\tools\cloud-build.ps1 avatar-emu <branch> cc.joycreator.watch.NamesTest}</p>
 */
@RunWith(AndroidJUnit4.class)
public class NamesTest {
    private static final String TAG = "AvatarEmu"; // the tag the emulator workflow keeps
    private static final int W = 640;
    private static final int H = 360;
    private static final float CX = 400f;
    private static final float CY = 180f;
    private static final float R = 120f;

    @Test
    public void namesADrawnStopSignWhereItIs() throws Exception {
        Names detector = detector();
        Bitmap scene = scene(true);
        List<Thing> found = detector.in(frame(scene));
        String report = report(found);
        Log.i(TAG, "detector stop sign: " + report);
        keep("stop-sign", scene, report);
        for (Thing d : found) {
            if ("stop sign".equals(d.name) && d.sure >= 0.30f) {
                assertEquals("coarse type", "OBJECT", d.kind);
                assertEquals("box centre x", CX / W, d.x, 0.06f);
                assertEquals("box centre y", CY / H, d.y, 0.08f);
                assertEquals("box width", 2 * R / W, d.width, 0.10f);
                return;
            }
        }
        fail("no stop sign found: " + report);
    }

    @Test
    public void namesNoStopSignOnAnEmptyRoad() throws Exception {
        List<Thing> found = detector().in(frame(scene(false)));
        Log.i(TAG, "detector empty scene: " + report(found));
        for (Thing d : found) {
            assertTrue("a stop sign out of nothing: " + report(found), !"stop sign".equals(d.name));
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

    private static Names detector() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Names detector = new Names(context);
        assertTrue("the detector did not load its model", detector.works());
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

    /** The picture as the camera hands it over: brightness, and colour at half the size. */
    private static CameraPicture frame(Bitmap b) {
        byte[] all = new byte[W * H * 3 / 2];
        for (int row = 0; row < H; row++) {
            for (int col = 0; col < W; col++) {
                int px = b.getPixel(col, row), r = Color.red(px), g = Color.green(px), bl = Color.blue(px);
                all[row * W + col] = clamp(0.299f * r + 0.587f * g + 0.114f * bl);
                if ((row & 1) == 0 && (col & 1) == 0) {
                    int i = W * H + row / 2 * W + col;
                    all[i] = clamp(128 + 0.5f * r - 0.418688f * g - 0.081312f * bl);
                    all[i + 1] = clamp(128 - 0.168736f * r - 0.331264f * g + 0.5f * bl);
                }
            }
        }
        return new CameraPicture(W, H, all);
    }

    @Test
    public void theCopyKeepsTheColoursAtEverySize() {
        Bitmap scene = scene(true);
        CameraPicture copy = frame(scene);
        for (int longest : new int[]{640, 320}) {
            Bitmap back = copy.bitmap(longest);
            assertEquals("width", longest, back.getWidth());
            int k = W / longest;
            for (int[] at : new int[][]{{20, 20}, {100, 300}, {320, 180}}) {
                int was = scene.getPixel(at[0], at[1]), is = back.getPixel(at[0] / k, at[1] / k);
                assertEquals("red", Color.red(was), Color.red(is), 4);
                assertEquals("green", Color.green(was), Color.green(is), 4);
                assertEquals("blue", Color.blue(was), Color.blue(is), 4);
            }
        }
        byte[] jpeg = copy.jpeg(90);
        Bitmap opened = android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
        assertEquals("the JPEG is whole", W, opened.getWidth());
        assertEquals("and in colour", Color.blue(scene.getPixel(20, 20)), Color.blue(opened.getPixel(20, 20)), 8);
    }

    private static byte clamp(float value) {
        return (byte) Math.max(0, Math.min(255, Math.round(value)));
    }

    private static String report(List<Thing> found) {
        StringBuilder s = new StringBuilder(found.size() + " found");
        for (int i = 0; i < Math.min(8, found.size()); i++) {
            Thing d = found.get(i);
            s.append(String.format(java.util.Locale.US, "; %s %.2f at %.2f,%.2f size %.2f x %.2f",
                    d.name, d.sure, d.x, d.y, d.width, d.height));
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
