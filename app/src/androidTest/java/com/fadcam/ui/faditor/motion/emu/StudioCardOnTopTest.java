package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.slides.GeneratedSlideView;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.tools.DrawerOwner;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** P124: a card that lies on top of the video, changed by hand: a tap selects it, two open its drawer, one change is one Undo. */
@RunWith(AndroidJUnit4.class)
public final class StudioCardOnTopTest {
    private FaditorEditorActivity a;
    private FaditorProject p;

    @Test public void changedByHand() throws Exception {
        p = new FaditorProject("TEST card on top");
        File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_card_red.png");
        Bitmap b = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFFC81E1E);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        Clip film = new Clip(Uri.fromFile(f), 3_600_000);
        film.setImageClip(true);
        film.setOutPointMs(5000);
        p.getTimeline().addClip(film);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            EditorTimelineView t = (EditorTimelineView) get(a, "editorTimeline");
            Thread.sleep(5000);
            onMain(() -> invoke(a, "importSlideHtml", new Class<?>[]{String.class, String.class, boolean.class}, page("HELLO", "transparent"), "test", true));
            until("the card is in the preview", () -> view() != null);
            Bitmap plain = drawn(null);   // the screen stalls until then, and a stalled tap is a hold
            onMain(() -> t.selectLayerItemById(null));
            Thread.sleep(3000);

            tap();
            Thread.sleep(700);
            onMain(() -> assertEquals("a tap selects it", card().getId(), t.getSelectedLayerItemId()));
            if (owner() != null) shot("0-one-tap");
            assertNull("and opens nothing", owner());
            onMain(() -> t.selectLayerItemById(null));
            Thread.sleep(700);
            tap();
            Thread.sleep(90);
            tap();
            until("two taps open its drawer", () -> DrawerOwner.CARD.equals(owner()));
            Thread.sleep(700);
            shot("1-drawer");
            onMain(() -> assertNull("no words are typed in the picture", get(a, "textDrawerItemId")));

            // Its words, in the sheet a full-screen card has.
            String[] was = {null, null, null};
            onMain(() -> { was[0] = card().getGeneratedSource().htmlUri; was[1] = card().getStartMs() + " " + card().getEndMs(); });
            int steps = steps();
            chip("Change its words");
            until("its page opens", () -> sheet("slideCode") != null);
            onMain(() -> {
                EditText box = (EditText) get(sheet("slideCode"), "codeBox");
                assertTrue("its own page", box.getText().toString().contains("HELLO"));
                box.setText(page("GOODBYE", "#1ec81e"));
                press(sheet("slideCode").requireView(), "Apply");
            });
            until("the sheet goes", () -> sheet("slideCode") == null);
            says("GOODBYE");
            shot("2-other-words");
            assertEquals("one step", steps + 1, steps());
            onMain(() -> was[2] = card().getStartMs() + " " + card().getEndMs());
            assertEquals("it keeps its place and length", was[1], was[2]);
            Bitmap green = drawn(was[0]);
            assertTrue("the film gets the new one", green(green) && !green(plain));

            undo("performUndo");
            says("HELLO");
            onMain(() -> assertEquals("Undo has its old page", was[0], card().getGeneratedSource().htmlUri));
            undo("performRedo");
            says("GOODBYE");
            shot("3-redone");

            // Straight to My online library; what comes back from it goes in the same way.
            onMain(() -> { if (owner0() == null) invoke(a, "showTextOverlayEditor", new Class<?>[]{TextOverlayItem.class}, card()); });
            Thread.sleep(900);
            steps = steps();
            chip("Style, picture, font");
            until("My online library opens", () -> sheet("onlineLibrary") != null);
            Thread.sleep(900);
            shot("4-library");
            onMain(() -> {
                Object back = get(sheet("onlineLibrary"), "callback");
                try {
                    java.lang.reflect.Method m = back.getClass().getDeclaredMethods()[0];
                    for (java.lang.reflect.Method x : back.getClass().getMethods()) if (x.getDeclaringClass() != Object.class) m = x;
                    m.setAccessible(true);
                    m.invoke(back, page("PICKED", "#1ec81e"));
                } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
                ((DialogFragment) sheet("onlineLibrary")).dismiss();
            });
            says("PICKED");
            assertEquals("one step", steps + 1, steps());
            undo("performUndo");
            says("GOODBYE");

            // A page that isn't a card changes nothing.
            steps = steps();
            onMain(() -> invoke(a, "applyCardOnTop", new Class<?>[]{TextOverlayItem.class, String.class, String.class, boolean.class},
                    card(), "x", "<html>nothing</html>", false));
            Thread.sleep(700);
            says("GOODBYE");
            assertEquals("no step", steps, steps());
            onMain(() -> invoke(a, "saveProjectNow", new Class<?>[0]));
            Thread.sleep(1500);
            String[] now = {null};
            onMain(() -> now[0] = card().getGeneratedSource().htmlUri);
            for (TextOverlayItem o : new ProjectStorage(a).load(p.getId()).getTimeline().getTextOverlays()) {
                if (o.isGeneratedSlide()) assertEquals("it is saved", now[0], o.getGeneratedSource().htmlUri);
            }
        }
    }

    private static String page(String words, String ground) {
        return "<!doctype html><!-- faditor-slide-contract v1 --><html><head><meta charset=\"utf-8\"><style>html,body{margin:0;background:" + ground + ";color:#fff}"
                + "#stage{width:1080px;height:1920px;position:relative;overflow:hidden}#label{font-size:160px;padding:300px 60px}</style></head><body><div id=\"stage\">"
                + "<div id=\"label\">" + words + "</div></div><script src=\"gsap.min.js\"></script><script src=\"faditor_runtime.js\"></script><script>"
                + "const tl = gsap.timeline({ paused: true });tl.to('#label', { x: 40, duration: 1 });Faditor.register(tl, 1000);</script></body></html>";
    }

    // ── what there is ────────────────────────────────────────────────────────

    private TextOverlayItem card() {
        for (TextOverlayItem o : timeline(a).getTextOverlays()) if (o.isGeneratedSlide()) return o;
        throw new AssertionError("no card");
    }

    private String owner0() {
        ObjectDrawer d = (ObjectDrawer) get(a, "objectDrawer");
        Object o = d == null ? null : d.owner();
        return o == null ? null : ((DrawerOwner) o).kind;
    }

    private String owner() {
        String[] k = {null};
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return owner0();
        onMain(() -> k[0] = owner0());
        return k[0];
    }

    private Fragment sheet(String tag) { return a.getSupportFragmentManager().findFragmentByTag(tag); }

    private GeneratedSlideView view() { return look((ViewGroup) get(a, "overlayLayer")); }

    private static GeneratedSlideView look(ViewGroup g) {
        for (int i = 0; g != null && i < g.getChildCount(); i++) if (g.getChildAt(i) instanceof GeneratedSlideView) return (GeneratedSlideView) g.getChildAt(i);
        return null;
    }

    private int steps() {
        int[] n = {0};
        onMain(() -> n[0] = ((UndoManager) get(a, "undoManager")).getUndoCount());
        return n[0];
    }

    /** What the card in the preview reads. */
    private void says(String words) throws Exception {
        String[] said = {null};
        for (int i = 0; i < 40; i++, Thread.sleep(250)) {
            CountDownLatch done = new CountDownLatch(1);
            onMain(() -> {
                GeneratedSlideView v = view();
                if (v == null) done.countDown();
                else v.evaluateJavascript("document.getElementById('label')?document.getElementById('label').textContent:''", x -> { said[0] = x; done.countDown(); });
            });
            done.await(10, TimeUnit.SECONDS);
            if (("\"" + words + "\"").equals(said[0])) return;
        }
        shot("never-said-" + words);
        throw new AssertionError("the preview says " + said[0] + ", not " + words);
    }

    /** The card as it is drawn for the film, once its page is no longer {@code old}. */
    private Bitmap drawn(String old) throws Exception {
        for (int i = 0; i < 240; i++, Thread.sleep(500)) {
            String[] dir = {null};
            onMain(() -> { if (!card().getGeneratedSource().htmlUri.equals(old)) dir[0] = card().getGeneratedSource().renderSequenceDir; });
            File one = dir[0] == null ? null : new File(Uri.parse(dir[0]).getPath(), "frame0010.png");
            Bitmap b = one == null || !one.isFile() ? null : BitmapFactory.decodeFile(one.getPath());
            if (b != null) return b;
        }
        throw new AssertionError("the card was never drawn for the film");
    }

    private static boolean green(Bitmap b) {
        int c = b.getPixel(b.getWidth() / 2, b.getHeight() * 3 / 4);
        return Color.alpha(c) > 200 && Color.green(c) > 150 && Color.red(c) < 90;
    }

    // ── the hand ─────────────────────────────────────────────────────────────

    private void chip(String says) { onMain(() -> press((View) get(a, "objectDrawer"), says)); }

    private static void press(View in, String says) {
        View v = named(in, says);
        assertTrue("\"" + says + "\" is there", v != null && v.isShown());
        while (!v.hasOnClickListeners() && v.getParent() instanceof View) v = (View) v.getParent();
        v.performClick();
    }

    private static View named(View v, String says) {
        if (v instanceof TextView && !(v instanceof EditText) && says.contentEquals(((TextView) v).getText())) return v;
        for (int i = 0; v instanceof ViewGroup && i < ((ViewGroup) v).getChildCount(); i++) {
            View n = named(((ViewGroup) v).getChildAt(i), says);
            if (n != null) return n;
        }
        return null;
    }

    private void undo(String which) throws Exception {
        onMain(() -> invoke(a, which, new Class<?>[0]));
        Thread.sleep(1000);
    }

    /** Where the preview is, low down, where no drawer lies over it. */
    private void tap() {
        int[] at = new int[2];
        onMain(() -> {
            View v = view();
            v.getLocationOnScreen(at);
            at[0] += v.getWidth() / 2;
            at[1] += v.getHeight() * 4 / 5;
        });
        // 60 ms of finger by the events' own times, both sent at once: waiting for the app between them made it a hold.
        long t = SystemClock.uptimeMillis() - 60;
        for (int what : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent e = MotionEvent.obtain(t, what == MotionEvent.ACTION_DOWN ? t : t + 60, what, at[0], at[1], 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            MotionEmu.ins().getUiAutomation().injectInputEvent(e, false);
            e.recycle();
        }
    }

    private void until(String what, BooleanSupplier is) throws Exception {
        boolean[] yes = {false};
        for (int i = 0; i < 100; i++, Thread.sleep(100)) {
            onMain(() -> yes[0] = is.getAsBoolean());
            if (yes[0]) return;
        }
        shot("never");
        throw new AssertionError(what + ": never");
    }

    private void shot(String called) throws Exception { StudioSoundOnlyTest.shot(p, called); }

    private static Object get(Object of, String name) {
        try {
            Field f = of.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(of);
        } catch (ReflectiveOperationException e) { throw new AssertionError("could not read " + name, e); }
    }
}
