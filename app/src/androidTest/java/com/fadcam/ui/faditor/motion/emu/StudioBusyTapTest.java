package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

import cc.joycreator.fingers.FingerTime;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

/** A quick tap is a tap however busy the app is, and drawing a card's own film does not keep it busy for long. */
@RunWith(AndroidJUnit4.class)
public final class StudioBusyTapTest {
    private FaditorEditorActivity a;
    private EditorTimelineView t;
    private FaditorProject p;

    /** On a title in the preview: 60 ms of finger, the app busy before it hears of it, or right after the press. */
    @Test public void aQuickTapIsNoHold() throws Exception {
        p = project("TEST busy tap");
        TextOverlayItem title = new TextOverlayItem("HELLO", 0xFFFFFFFF, 0.5f, 0.5f, 0.12f, 0f);
        title.setTimeRange(0, 5000);
        p.getTimeline().addTextOverlay(title);
        StringBuilder wrong = new StringBuilder();
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            t = (EditorTimelineView) field(a, "editorTimeline");
            Thread.sleep(6000);
            for (int round = 0; round < 3; round++) for (int[] busy : new int[][]{{0, 0}, {900, 0}, {0, 900}}) {
                onMain(() -> t.selectLayerItemById(null));
                Thread.sleep(700);
                assertFalse("closed before the tap", showing());
                tap(busy[0], busy[1], 60);
                Thread.sleep(1800);
                String[] picked = {null};
                onMain(() -> picked[0] = t.getSelectedLayerItemId());
                boolean open = showing(), good = !open && title.getId().equals(picked[0]);
                MotionEmu.log((good ? "PASS" : "FAIL") + "  busy tap " + round + ", " + busy[0] + " ms before and " + busy[1] + " after the press: drawer "
                        + (open ? "open" : "closed") + ", " + (picked[0] == null ? "nothing picked" : "picked"));
                if (!good) wrong.append("; ").append(busy[0]).append('/').append(busy[1]).append(open ? " held" : " not picked");
                onMain(() -> { if (open) ((ObjectDrawer) field(a, "objectDrawer")).hide(); });
                Thread.sleep(700);
            }
            onMain(() -> t.selectLayerItemById(null));
            Thread.sleep(700);
            tap(0, 0, 60);
            Thread.sleep(1500);
            tap(0, 0, 60);
            Thread.sleep(1500);
            assertTrue("a tap on what is selected already has its drawer back", showing());
            onMain(() -> { ((ObjectDrawer) field(a, "objectDrawer")).hide(); t.selectLayerItemById(null); });
            Thread.sleep(900);
            int[] at = title();
            FingerTime told = new FingerTime("busy tap, two quick ones");
            long first = SystemClock.uptimeMillis();
            press(at, first, 60, told);
            press(at, first + 140, 60, told);
            told.done();
            Thread.sleep(1500);
            assertTrue("two quick taps open it", showing());
            onMain(() -> { ((ObjectDrawer) field(a, "objectDrawer")).hide(); t.selectLayerItemById(null); });
            Thread.sleep(900);
            tap(0, 0, 900);
            Thread.sleep(1500);
            StudioSoundOnlyTest.shot(p, "held");
            assertTrue("a finger held for 900 ms is a hold", showing());
        }
        assertEquals("every quick tap picks and opens nothing", "", wrong.toString());
    }

    /** How long the screen stood still while a card's film was drawn, and whether every frame is there. */
    @Test public void aCardIsDrawnWithoutStalls() throws Exception {
        p = project("TEST busy card");
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            Thread.sleep(9000);   // what opening the editor does by itself is not measured
            Handler main = new Handler(Looper.getMainLooper());
            long[] beat = {SystemClock.uptimeMillis(), 0, 0, 0};   // last, longest, over 100 ms, their sum
            boolean[] on = {true};
            Runnable tick = new Runnable() {
                @Override public void run() {
                    long now = SystemClock.uptimeMillis(), gap = now - beat[0];
                    beat[0] = now;
                    beat[1] = Math.max(beat[1], gap);
                    if (gap > 100) { beat[2]++; beat[3] += gap; }
                    if (on[0]) main.postDelayed(this, 8);
                }
            };
            onMain(() -> invoke(a, "importSlideHtml", new Class<?>[]{String.class, String.class, boolean.class}, page(), "test", true));
            Thread.sleep(2500);   // putting it on the film is not the drawing
            File dir = new File(a.getFilesDir(), "faditor/projects/" + p.getId());
            onMain(() -> { beat[0] = SystemClock.uptimeMillis(); tick.run(); });
            long from = SystemClock.uptimeMillis();
            File made = null;
            for (int i = 0; i < 480 && made == null; i++) {
                Thread.sleep(250);
                String[] at = {null};
                onMain(() -> { for (TextOverlayItem o : timeline(a).getTextOverlays()) if (o.isGeneratedSlide()) at[0] = o.getGeneratedSource().renderSequenceDir; });
                if (at[0] != null) made = new File(Uri.parse(at[0]).getPath());
            }
            on[0] = false;
            assertTrue("the card was drawn in " + dir, made != null);
            MotionEmu.log("INFO  drawing the card: " + (SystemClock.uptimeMillis() - from) + " ms; the screen stood still " + beat[1] + " ms at the longest, "
                    + beat[2] + " times over 100 ms, " + beat[3] + " ms of it in all");
            File[] frames = made.listFiles((d, n) -> n.endsWith(".png"));
            assertEquals("4 seconds of 30 frames", 120, frames.length);
            int[] seen = new int[120];
            for (int i = 0; i < 120; i++) {
                Bitmap b = BitmapFactory.decodeFile(new File(made, String.format(java.util.Locale.US, "frame%04d.png", i)).getPath());
                assertTrue("frame " + i + " is whole", b != null && b.getWidth() == 1080);
                int x = 0;
                while (x < b.getWidth() && android.graphics.Color.alpha(b.getPixel(x, 960)) < 128) x++;
                seen[i] = x;
                b.recycle();
            }
            // The bar goes from 0 to 720 in 4 s: 6 pixels a frame, and no frame shows another one's moment.
            StringBuilder off = new StringBuilder();
            for (int i = 0; i < 120; i++) if (Math.abs(seen[i] - i * 6) > 3) off.append(' ').append(i).append(':').append(seen[i]);
            MotionEmu.log((off.length() == 0 ? "PASS" : "FAIL") + "  every frame shows its own moment" + off);
            assertEquals("every frame shows its own moment", "", off.toString());
        }
    }

    private static String page() {
        return "<!doctype html><!-- faditor-slide-contract v1 --><html><head><meta charset=\"utf-8\"><style>html,body{margin:0;background:transparent}"
                + "#stage{width:1080px;height:1920px;position:relative;overflow:hidden}#bar{position:absolute;left:0;top:860px;width:300px;height:200px;background:#1ec81e}"
                + ".soft{position:absolute;width:500px;height:500px;border-radius:250px;filter:blur(30px);background:linear-gradient(#f0f8,#0ff8)}</style></head><body><div id=\"stage\">"
                + "<div class=\"soft\" style=\"left:80px;top:100px\"></div><div class=\"soft\" style=\"left:500px;top:1300px\"></div>"
                + "<div id=\"bar\"></div></div><script src=\"gsap.min.js\"></script><script src=\"faditor_runtime.js\"></script><script>"
                + "const tl = gsap.timeline({ paused: true });tl.to('#bar', { x: 720, duration: 4, ease: 'none' });Faditor.register(tl, 4000);</script></body></html>";
    }

    private static FaditorProject project(String name) throws Exception {
        FaditorProject p = new FaditorProject(name);
        File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_busy.png");
        Bitmap b = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFFC81E1E);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        Clip c = new Clip(Uri.fromFile(f), 3_600_000);
        c.setImageClip(true);
        c.setOutPointMs(6000);
        p.getTimeline().addClip(c);
        return p;
    }

    private boolean showing() {
        boolean[] is = {false};
        onMain(() -> { ObjectDrawer d = drawer(); is[0] = d != null && d.isShowing(); });
        return is[0];
    }

    private ObjectDrawer drawer() {
        try {
            java.lang.reflect.Field f = FaditorEditorActivity.class.getDeclaredField("objectDrawer");   // null until the first one opens
            f.setAccessible(true);
            return (ObjectDrawer) f.get(a);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    /** The middle of the title in the preview. */
    private int[] title() {
        int[] at = new int[2];
        onMain(() -> {
            ViewGroup layer = (ViewGroup) field(a, "overlayLayer");
            for (int i = 0; i < layer.getChildCount(); i++) {
                View v = layer.getChildAt(i);
                if (!v.isShown() || v.getWidth() == 0 || v.getWidth() >= layer.getWidth()) continue;
                v.getLocationOnScreen(at);
                at[0] += v.getWidth() / 2;
                at[1] += v.getHeight() / 2;
            }
        });
        assertTrue("the title is in the preview", at[0] > 0);
        return at;
    }

    /** One tap, not waiting for the app. */
    private static void press(int[] at, long down, long finger, FingerTime told) {
        put(down, down, MotionEvent.ACTION_DOWN, at, false, told);
        put(down, down + finger, MotionEvent.ACTION_UP, at, false, told);
    }

    private void tap(long busyBefore, long busyAfter, long finger) throws Exception {
        int[] at = title();
        Handler main = new Handler(Looper.getMainLooper());
        FingerTime told = new FingerTime("busy tap, the app busy " + busyBefore + " ms before and " + busyAfter + " after the press");
        if (busyBefore > 0) { main.postAtFrontOfQueue(() -> SystemClock.sleep(busyBefore)); Thread.sleep(40); }
        long down = SystemClock.uptimeMillis();
        put(down, down, MotionEvent.ACTION_DOWN, at, busyBefore == 0, told);
        if (busyAfter > 0) main.postAtFrontOfQueue(() -> SystemClock.sleep(busyAfter));
        put(down, down + finger, MotionEvent.ACTION_UP, at, false, told);
        told.done();
    }

    /** The event carries the finger's own time, however late the test sends it or the app hears of it; never sent before that time. */
    private static void put(long down, long when, int action, int[] at, boolean wait, FingerTime told) {
        SystemClock.sleep(Math.max(0, when - SystemClock.uptimeMillis()));
        MotionEvent e = MotionEvent.obtain(down, when, action, at[0], at[1], 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        told.sending(e);
        assertTrue("the touch is taken", MotionEmu.ins().getUiAutomation().injectInputEvent(e, wait));
        e.recycle();
    }
}
