package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertTrue;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Every drawer, used by someone who does not wait: a slider is pulled half way and, the finger still down, Undo is pressed,
 * or Back, or something else is chosen on the timeline, or Studio is left; or a button is tapped and Undo follows at once.
 * Whatever came of it is one step or nothing; Undo puts back exactly what was there and never takes an earlier step with
 * it; and what is saved on leaving is what is there.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioInAHurryTest {
    private static final int UNDO = 0, BACK = 1, OTHER = 2, HOME = 3, LIFT_UNDO = 4, WAYS = 5;
    private static final String[] WAY = {"Undo while held", "Back while held", "another thing chosen while held", "Home while held", "lift and Undo at once"};

    /** Buttons that lead out of the drawer's own work: a file, another room, a machine that thinks for minutes. */
    private static final String[] LEADS_AWAY = {"joybrush", "textlab", "vislab", "spritelab", "avatar", "record", "choose", "pick", "import",
            "export", "share", "replace", "browse", "save", "joybot", "clean", "noise", "echo", "do it all", "transcri", "delete", "close", "download",
            "detect", "act ", "perform", "edit in", "files", "library", "relink", "settings", "find", "add picture", "add image", "stem", "voice", "font",
            "ping-pong", "loudness", "normali", "fix "};   // these make a copy with FFmpeg, which the emulator cannot run (an instruction it lacks)

    @Test public void title() throws Exception { walk("title", () -> invoke(a, "showTextOverlayEditor", new Class<?>[]{TextOverlayItem.class}, words())); }
    @Test public void layer() throws Exception { walk("layer", () -> invoke(a, "showPipDrawerForObject", new Class<?>[]{Clip.class}, timeline(a).getOverlayClips().get(0))); }
    @Test public void film() throws Exception { walk("film", () -> { film(1); invoke(a, "showMasterFxDrawer", new Class<?>[]{Clip.class}, timeline(a).getClip(1)); }); }
    @Test public void effect() throws Exception { walk("effect", () -> invoke(a, "showAdjustmentDrawer", new Class<?>[]{AdjustmentLayer.class}, timeline(a).getAdjustmentLayers().get(0))); }
    @Test public void sound() throws Exception { walk("sound", () -> invoke(a, "showAudioDrawer", new Class<?>[]{AudioClip.class}, timeline(a).getAudioClips().get(0))); }
    @Test public void sprite() throws Exception { walk("sprite", () -> invoke(a, "showSpriteDrawer", new Class<?>[]{SpriteOverlayItem.class, boolean.class}, timeline(a).getSpriteOverlays().get(0), false)); }
    @Test public void visualizer() throws Exception { walk("visualizer", () -> invoke(a, "showVisualizerObjectDrawer", new Class<?>[]{WaveformOverlayInstance.class}, timeline(a).getWaveformOverlays().get(0))); }
    @Test public void captions() throws Exception { walk("captions", () -> { film(1); invoke(a, "showCaptionDrawer", new Class<?>[]{boolean.class}, true); }); }
    @Test public void captionColour() throws Exception {
        start("caption-colour");
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            here(sc);
            onMain(() -> { film(1); invoke(a, "showCaptionDrawer", new Class<?>[]{boolean.class}, true); });
            Thread.sleep(1200);
            Map<String, String> was = StudioMessyFilmTest.state(a);
            int steps = undos();
            View[] v = {null};
            onMain(() -> { List<View> can = new ArrayList<>(); collect((View) get("objectDrawer"), can); for (int i = 0; i < can.size(); i++) if (named(can.get(i), i).equals("button Text")) v[0] = can.get(i); });
            assertTrue("the colour is there", v[0] != null);
            onMain(() -> v[0].performClick());
            Thread.sleep(1200);
            List<Rect> bars = new ArrayList<>();
            bars(MotionEmu.ins().getUiAutomation().getRootInActiveWindow(), bars);
            check("the picker has sliders", -1, bars.size() >= 2, "" + bars.size());
            for (Rect r : bars) {
                long down = SystemClock.uptimeMillis();
                put(down, MotionEvent.ACTION_DOWN, r.left + r.width() * 0.5f, r.centerY());
                for (int i = 1; i <= 8; i++) { Thread.sleep(16); put(down, MotionEvent.ACTION_MOVE, r.left + r.width() * (0.5f - i * 0.03f), r.centerY()); }
                put(down, MotionEvent.ACTION_UP, r.left + r.width() * 0.26f, r.centerY());
                Thread.sleep(1100);
            }
            shot("picker");
            MotionEmu.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            Thread.sleep(900);
            check("it changed", -1, undos() > steps, "no step");
            judge("two colours in one visit", -1, was, steps);
        }
        end();
    }
    private static void bars(android.view.accessibility.AccessibilityNodeInfo n, List<Rect> out) {
        if (n == null) return;
        if ("android.widget.SeekBar".contentEquals(n.getClassName() == null ? "" : n.getClassName()) && n.isVisibleToUser()) { Rect r = new Rect(); n.getBoundsInScreen(r); out.add(r); }
        for (int i = 0; i < n.getChildCount(); i++) bars(n.getChild(i), out);
    }
    @Test public void picture() throws Exception { walk("picture", () -> invoke(a, "showImageOverlayDrawer", new Class<?>[]{TextOverlayItem.class}, aPicture())); }
    @Test public void document() throws Exception { walk("document", () -> invoke(a, "showDocumentDrawer", new Class<?>[]{TextOverlayItem.class}, one(o -> o.getDocObject() != null))); }
    @Test public void standIn() throws Exception { walk("stand-in", () -> invoke(a, "showProxyDrawer", new Class<?>[]{TextOverlayItem.class}, one(TextOverlayItem::isProxy))); }
    @Test public void transition() throws Exception {
        start("transition");
        p.getTimeline().setClipsOverlapAtTransitions(true);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            here(sc);
            all(sc, "transition", () -> { t.setSelectedTransitionIndex(1); invoke(a, "openTransitionCard", new Class<?>[]{int.class}, 1); }, () -> (View) get("transitionPanel"));
            aNewLength();
        }
        end();
    }
    /** A row of an open list, pressed. */
    private void press(String row) {
        android.view.accessibility.AccessibilityNodeInfo list = MotionEmu.ins().getUiAutomation().getRootInActiveWindow(), n = null;
        if (list != null) for (android.view.accessibility.AccessibilityNodeInfo x : list.findAccessibilityNodeInfosByText(row)) {
            if (row.contentEquals(String.valueOf(x.getText()))) n = x;
        }
        while (n != null && !n.isClickable()) n = n.getParent();
        check(row + " can be picked", -1, n != null && n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK), "no such row");
    }

    /** Another blend picked: one step, and Undo with the drawer still open takes back the blend and nothing before it. */
    @Test public void blends() throws Exception {
        start("blend");
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            here(sc);
            Runnable[] opens = {
                    () -> invoke(a, "showPipDrawerForObject", new Class<?>[]{Clip.class}, timeline(a).getOverlayClips().get(0)),
                    () -> invoke(a, "showImageOverlayDrawer", new Class<?>[]{TextOverlayItem.class}, aPicture()),
                    () -> invoke(a, "showAdjustmentDrawer", new Class<?>[]{AdjustmentLayer.class}, timeline(a).getAdjustmentLayers().get(0))};
            String[] of = {"layer", "picture", "effect"};
            String tab = a.getString(com.fadcam.R.string.faditor_blend_title);
            for (int k = 0; k < opens.length; k++) {
                for (boolean closes : new boolean[]{false, true}) {
                    onMain(opens[k]);
                    Thread.sleep(1200);
                    onMain(() -> ((ObjectDrawer) get("objectDrawer")).showTabTitled(tab));   // one tab at a time: it slides in
                    Thread.sleep(900);
                    onMain(() -> assertTrue("no Blend tab", tab.contentEquals(String.valueOf(((ObjectDrawer) get("objectDrawer")).currentTabTitle()))));
                    Map<String, String> was = StudioMessyFilmTest.state(a);
                    int steps = undos();
                    onMain(() -> {
                        List<View> can = new ArrayList<>();
                        collect((View) get("objectDrawer"), can);
                        for (View v : can) if (said(v).endsWith("▾")) { v.performClick(); return; }
                        throw new AssertionError("no blend to change");
                    });
                    Thread.sleep(900);
                    if (!closes) shot("list-" + of[k]);
                    press(a.getString(com.fadcam.ui.faditor.tools.BlendPickerPopover.labelRes("MULTIPLY")));
                    Thread.sleep(700);
                    if (closes) { judge(of[k], -1, was, steps); continue; }
                    check(of[k] + " has another blend", -1, !StudioMessyFilmTest.differ(was, StudioMessyFilmTest.state(a)).isEmpty(), "nothing changed");
                    undo();
                    Thread.sleep(500);
                    List<String> off = StudioMessyFilmTest.differ(was, StudioMessyFilmTest.state(a));
                    check(of[k] + ", Undo with the drawer open", -1, off.isEmpty() && undos() == steps, (undos() - steps) + " steps, " + StudioMessyFilmTest.few(off));
                    back(was, steps);
                }
            }
        }
        end();
    }

    private boolean showing() { ObjectDrawer o = (ObjectDrawer) get("objectDrawer"); return o != null && o.isShowing(); }

    private String whose() {
        com.fadcam.ui.faditor.tools.DrawerOwner o = (com.fadcam.ui.faditor.tools.DrawerOwner) ((ObjectDrawer) get("objectDrawer")).owner();
        return o == null ? "nobody's" : o.kind + " " + o.id;
    }

    /** As when Undo puts a new project in place: the clip the sound's drawer showed is not the one there is now. */
    private void forgetSoundClip() {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField("audioDrawerClip");
            f.setAccessible(true);
            f.set(a, null);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private void closeAll() throws Exception {
        onMain(() -> { invoke(a, "closeAllTopPanels", new Class<?>[0]); if (showing()) ((ObjectDrawer) get("objectDrawer")).hide(); });
        Thread.sleep(700);
    }

    /**
     * Something changed in one drawer, and another opened over it without closing the first, as a tap on another lane does:
     * each keeps its own step, whichever closes first, and Undo takes back both.
     */
    @Test public void oneOverAnother() throws Exception {
        start("over");
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            here(sc);
            TextOverlayItem other = null;
            for (TextOverlayItem o : timeline(a).getTextOverlays()) if (other == null && !o.getId().equals(words().getId()) && !o.isImage() && !o.isDocument() && !o.isProxy()) other = o;
            final String otherId = other.getId();
            Runnable mask = () -> {   // what a row of the Mask tab does: the drawer's own spec, then its own apply
                try {
                    Object s = get("compSession");
                    Field spec = s.getClass().getDeclaredField("spec"), apply = s.getClass().getDeclaredField("apply");
                    spec.setAccessible(true);
                    apply.setAccessible(true);
                    ((com.fadcam.ui.faditor.model.CompositingSpec) spec.get(s)).addShape();
                    ((Runnable) apply.get(s)).run();
                } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            };
            // Asked for by id each time: Undo may put a new object in place of the one there was.
            java.util.function.Supplier<TextOverlayItem> second = () -> one(o -> o.getId().equals(otherId));
            String[] of = {"title", "other title", "layer", "picture", "effect", "opacity", "sound", "captions", "document", "stand-in", "sprite", "visualizer", "film"};
            Runnable[] opens = {
                    () -> invoke(a, "showTextOverlayEditor", new Class<?>[]{TextOverlayItem.class}, words()),
                    () -> invoke(a, "showTextOverlayEditor", new Class<?>[]{TextOverlayItem.class}, second.get()),
                    () -> invoke(a, "showPipDrawerForObject", new Class<?>[]{Clip.class}, timeline(a).getOverlayClips().get(0)),
                    () -> invoke(a, "showImageOverlayDrawer", new Class<?>[]{TextOverlayItem.class}, aPicture()),
                    () -> invoke(a, "showAdjustmentDrawer", new Class<?>[]{AdjustmentLayer.class}, timeline(a).getAdjustmentLayers().get(0)),
                    () -> { film(1); invoke(a, "openOpacityDrawer", new Class<?>[0]); },
                    () -> invoke(a, "showAudioDrawer", new Class<?>[]{AudioClip.class}, timeline(a).getAudioClips().get(0)),
                    () -> { film(1); invoke(a, "showCaptionDrawer", new Class<?>[]{boolean.class}, true); },
                    () -> invoke(a, "showDocumentDrawer", new Class<?>[]{TextOverlayItem.class}, one(o -> o.getDocObject() != null)),
                    () -> invoke(a, "showProxyDrawer", new Class<?>[]{TextOverlayItem.class}, one(TextOverlayItem::isProxy)),
                    () -> invoke(a, "showSpriteDrawer", new Class<?>[]{SpriteOverlayItem.class, boolean.class}, timeline(a).getSpriteOverlays().get(0), false),
                    () -> invoke(a, "showVisualizerObjectDrawer", new Class<?>[]{WaveformOverlayInstance.class}, timeline(a).getWaveformOverlays().get(0)),
                    () -> { film(1); invoke(a, "showMasterFxDrawer", new Class<?>[]{Clip.class}, timeline(a).getClip(1)); }};
            int[] nth = {0};   // always something new, whatever a pair before left behind
            Runnable[] changes = {
                    () -> words().setText("typed " + ++nth[0]), () -> second.get().setText("typed too " + ++nth[0]), mask, mask, mask,
                    () -> timeline(a).getClip(1).addOrUpdateOpacityKeyframe(900, 0.2f + 0.01f * (++nth[0] % 60))};   // the rest write each step at once
            for (int i = 0; i < of.length; i++) {
                for (int k = 0; k < of.length; k++) {
                    if (i == k || i >= changes.length && k >= changes.length && i != 6 && i != 7) continue;
                    String what = of[k] + " over " + of[i];
                    closeAll();
                    Map<String, String> was = StudioMessyFilmTest.state(a);
                    int steps = undos(), want = (i < changes.length ? 1 : 0) + (k < changes.length ? 1 : 0);
                    onMain(opens[i]);
                    Thread.sleep(500);
                    if (i < changes.length) onMain(changes[i]);
                    Thread.sleep(150);
                    onMain(opens[k]);
                    Thread.sleep(700);
                    String title = (String) get("textDrawerItemId"), its = k == 0 ? words().getId() : k == 1 ? otherId : null;
                    check(what + ", which title is open", -1, java.util.Objects.equals(title, its), title + " instead of " + its);
                    if (k != 5) check(what + ", captions open", -1, (Boolean) get("captionDrawerOpen") == (k == 7), String.valueOf(get("captionDrawerOpen")));
                    if (k < changes.length) onMain(changes[k]);
                    Thread.sleep(150);
                    closeAll();
                    check(what, -1, undos() - steps == want, (undos() - steps) + " steps instead of " + want);
                    back(was, steps);
                    Thread.sleep(200);
                    List<String> left = StudioMessyFilmTest.differ(was, StudioMessyFilmTest.state(a));
                    check(what + ", Undo puts it back", -1, left.isEmpty(), StudioMessyFilmTest.few(left));
                }
            }
            // A sound's drawer, a picture's over it, the sound again: it opens; and Undo with the picture's open leaves the picture's.
            closeAll();
            onMain(opens[6]);
            Thread.sleep(700);
            onMain(opens[3]);
            Thread.sleep(700);
            String[] pictures = {null}, now = {null};
            onMain(() -> { pictures[0] = whose(); forgetSoundClip(); invoke(a, "rebindAudioDrawerToModel", new Class<?>[0]); });
            Thread.sleep(700);
            onMain(() -> now[0] = whose());
            check("the picture's drawer stays", -1, pictures[0].equals(now[0]) && pictures[0].startsWith("image"), pictures[0] + " became " + now[0]);
            onMain(opens[6]);
            Thread.sleep(700);
            onMain(() -> now[0] = showing() ? whose() : "closed");
            check("the sound again", -1, now[0].startsWith("audio"), now[0]);
        }
        end();
    }

    /** A length from the card's list: later clips and what lies over them move, all of it saved at once, one Undo. */
    private void aNewLength() throws Exception {
        onMain(() -> { t.setSelectedTransitionIndex(1); invoke(a, "openTransitionCard", new Class<?>[]{int.class}, 1); });
        Thread.sleep(800);
        Map<String, String> was = StudioMessyFilmTest.state(a);
        int steps = undos();
        onMain(() -> a.findViewById(com.fadcam.R.id.transition_inspector_duration).performClick());
        Thread.sleep(1200);
        shot("lengths");
        press(a.getString(com.fadcam.R.string.transition_length, "1"));
        Thread.sleep(1500);    // before the save that comes 3 s after any edit
        List<String> off = StudioMessyFilmTest.differ(StudioMessyFilmTest.state(a), StudioMessyFilmTest.saved(p.getId()));
        check("the new length is saved whole", -1, off.isEmpty(), StudioMessyFilmTest.few(off));
        check("and it is a change", -1, timeline(a).getTransitions().get(1).durationMs == 1000, timeline(a).getTransitions().get(1).durationMs + " ms");
        judge("a new length", -1, was, steps);
    }
    @Test public void smallDrawers() throws Exception {
        start("small");
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            here(sc);
            for (String[] d : new String[][]{{"openVolumeDrawer", "volumeDrawer"}, {"openOpacityDrawer", "opacityDrawer"}, {"showLoopDrawer", "loopDrawer"}, {"openMoveDrawer", "moveDrawer"}}) {
                Runnable go = () -> { film(1); invoke(a, d[0], new Class<?>[0]); };
                all(sc, d[0], go, () -> (View) get(d[1]));
            }
            all(sc, "speed", () -> { film(1); invoke(a, "showSpeedSlider", new Class<?>[0]); }, this::sheet);
            all(sc, "filters", () -> { film(1); invoke(a, "openFilterSheet", new Class<?>[0]); }, this::sheet);
            all(sc, "canvas", () -> invoke(a, "showCanvasPicker", new Class<?>[0]), this::sheet);
        }
        end();
    }

    /** Words retyped, a title just made and one thrown away, each with Undo pressed while its drawer is still there. */
    @Test public void titleWords() throws Exception {
        start("words");
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            here(sc);
            TextOverlayItem it = words();
            Runnable opens = () -> invoke(a, "showTextOverlayEditor", new Class<?>[]{TextOverlayItem.class}, it);
            String said = it.getText();
            for (boolean closes : new boolean[]{false, true}) {
                onMain(opens);
                Thread.sleep(1500);
                Map<String, String> was = StudioMessyFilmTest.state(a);
                int steps = undos();
                onMain(() -> {
                    android.widget.EditText words = editor((ViewGroup) a.getWindow().getDecorView(), it.getText());
                    if (words == null) throw new AssertionError("no words to type in");
                    words.getText().insert(words.length(), " more");
                });
                Thread.sleep(400);
                if (closes) { onMain(() -> ((ObjectDrawer) get("objectDrawer")).hide()); Thread.sleep(700); }
                check(closes ? "typed, closed" : "typed", -1, it.getText().equals(said + " more"), it.getText());
                undo();
                Thread.sleep(700);
                List<String> off = StudioMessyFilmTest.differ(was, StudioMessyFilmTest.state(a));
                check(closes ? "typed, closed, Undo" : "typed, Undo with the drawer open", -1, off.isEmpty() && undos() == steps && words().getText().equals(said),
                        (undos() - steps) + " steps, says '" + words().getText() + "', " + StudioMessyFilmTest.few(off));
                shot("typed-undone-" + closes);
                onMain(() -> invoke(a, "performRedo", new Class<?>[0]));
                Thread.sleep(700);
                check("Redo of the words", -1, words().getText().equals(said + " more"), words().getText());
                back(was, steps);
                onMain(() -> { ObjectDrawer o = (ObjectDrawer) get("objectDrawer"); if (o.isShowing()) o.hide(); });
                Thread.sleep(700);
                check("closing after it makes no step", -1, undos() == steps, (undos() - steps) + " steps");
                back(was, steps);
            }

            Map<String, String> was = StudioMessyFilmTest.state(a);
            int steps = undos(), titles = timeline(a).getTextOverlays().size();
            onMain(() -> invoke(a, "addTextOverlay", new Class<?>[0]));
            Thread.sleep(2000);
            int made = timeline(a).getTextOverlays().size() - titles;
            undo();
            Thread.sleep(900);
            check("a new title, Undo with its drawer open", -1, made == 1 && timeline(a).getTextOverlays().size() == titles && undos() == steps,
                    made + " made, " + (timeline(a).getTextOverlays().size() - titles) + " left, " + (undos() - steps) + " steps");
            shot("new-undone");
            back(was, steps);

            onMain(opens);
            Thread.sleep(1200);
            Map<String, String> before = StudioMessyFilmTest.state(a);
            Object session = get("textSession");
            onMain(() -> invoke(a, "deleteTextOverlayNow", new Class<?>[]{TextOverlayItem.class, session.getClass()}, it, session));
            Thread.sleep(900);
            check("a title thrown away", -1, timeline(a).getTextOverlays().size() == titles - 1 && undos() == steps + 1, (undos() - steps) + " steps");
            undo();
            Thread.sleep(700);
            List<String> off = StudioMessyFilmTest.differ(before, StudioMessyFilmTest.state(a));
            check("and Undo brings it back", -1, off.isEmpty() && timeline(a).getTextOverlays().size() == titles, StudioMessyFilmTest.few(off));
        }
        end();
    }

    private static android.widget.EditText editor(ViewGroup g, String says) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof android.widget.EditText && v.isShown() && ((TextView) v).getText().toString().equals(says)) return (android.widget.EditText) v;
            if (v instanceof ViewGroup) { android.widget.EditText e = editor((ViewGroup) v, says); if (e != null) return e; }
        }
        return null;
    }

    private interface Root { View now(); }

    private FaditorEditorActivity a;
    private EditorTimelineView t;
    private FaditorProject p;
    private String name;
    private float d;
    private int turn;
    private final List<String> wrong = new ArrayList<>();

    /** The main thread answers every few seconds, or everybody says where they stand and the run ends. */
    private void watch() {
        Thread w = new Thread(() -> {
            android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
            String on = name;
            while (on.equals(name)) {
                java.util.concurrent.CountDownLatch said = new java.util.concurrent.CountDownLatch(1);
                main.post(said::countDown);
                try {
                    if (!said.await(60, java.util.concurrent.TimeUnit.SECONDS)) {
                        MotionEmu.log("FAIL  " + on + ": Studio stands still");
                        for (Map.Entry<Thread, StackTraceElement[]> t : Thread.getAllStackTraces().entrySet()) {
                            if (t.getValue().length == 0) continue;
                            StringBuilder where = new StringBuilder();
                            for (int i = 0; i < Math.min(14, t.getValue().length); i++) where.append(" < ").append(t.getValue()[i]);
                            MotionEmu.log("INFO  STILL " + t.getKey().getName() + " " + t.getKey().getState() + where);
                        }
                        Thread.sleep(2000);
                        android.os.Process.killProcess(android.os.Process.myPid());
                    }
                    Thread.sleep(3000);
                } catch (InterruptedException e) { return; }
            }
        }, "still?");
        w.setDaemon(true);
        w.start();
    }

    private void start(String called) throws Exception {
        name = called;
        watch();
        p = StudioMessyFilmTest.film(false, false);
        SpriteSheet sheet = new SpriteSheet("cells", "cells", p.getTimeline().getClip(0).getSourceUri().toString());
        sheet.setGrid(3, 1);
        p.getSpriteSheets().add(sheet);
        SpriteOverlayItem cells = SpriteOverlayItem.create(sheet.getId());
        cells.setLayerId(p.getTimeline().createLayerTrack(TrackKind.SPRITE, "Sprite"));
        cells.setTimeRange(2000, 6000);
        p.getTimeline().addSpriteOverlay(cells);
        Clip said = p.getTimeline().getClip(1);
        com.fadcam.ui.faditor.transcript.Transcript words = new com.fadcam.ui.faditor.transcript.Transcript();
        for (int i = 0; i < 12; i++) words.words.add(new com.fadcam.ui.faditor.transcript.TranscriptWord("word" + i, 500 + i * 330L, 780 + i * 330L));
        String id = said.addTranscript(new com.fadcam.ui.faditor.transcript.NamedTranscript("words", "vosk", words)).id;
        said.addCaptionBinding(new Clip.CaptionBinding(id, "pop", true, 0.5f, 0.82f, 0.06f, "Captions"));
        TextOverlayItem still = TextOverlayItem.createImage(p.getTimeline().getClip(0).getSourceUri().toString(), 0.6f, 0.6f, 0.3f);
        still.setTimeRange(2500, 6000);
        still.setLayerId(p.getTimeline().createLayerTrack(TrackKind.LAYER, "Layer"));
        p.getTimeline().addTextOverlay(still);
        TextOverlayItem page = new TextOverlayItem("", 0xFFFFFFFF, 0.5f, 0.5f, 0.8f, 0f), dummy = new TextOverlayItem("Stand-in", 0xFFFFFFFF, 0.4f, 0.4f, 0.1f, 0f);
        page.setDocObject(new com.fadcam.ui.faditor.model.DocObject("TEST words.md"));
        page.setName("TEST words");
        dummy.setProxy(true);
        for (TextOverlayItem o : new TextOverlayItem[]{page, dummy}) {
            o.setTimeRange(2500, 6000);
            o.setLayerId(p.getTimeline().createLayerTrack(TrackKind.TEXT, "Text"));
            p.getTimeline().addTextOverlay(o);
        }
        WaveformOverlayInstance bars = new WaveformOverlayInstance("filled_wave");
        p.getTimeline().addWaveformOverlay(bars);
    }

    private void walk(String called, Runnable opens) throws Exception {
        start(called);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            here(sc);
            Root root = () -> { ObjectDrawer o = (ObjectDrawer) get("objectDrawer"); return o != null && o.isShowing() ? o : null; };
            onMain(opens);
            Thread.sleep(1800);
            shot("open");
            for (int tab = 0; tab < 12; tab++) {
                int at = tab;
                if (!opened("tab " + tab, opens, root)) break;   // the tab before may have closed it
                String[] title = {null};
                onMain(() -> {
                    ObjectDrawer o = (ObjectDrawer) get("objectDrawer");
                    if (o == null) return;
                    o.selectTab(at);
                    title[0] = o.activeTabIndex() == at ? o.currentTabTitle() : null;
                });
                if (title[0] == null) break;
                Thread.sleep(600);
                all(sc, title[0], () -> { opens.run(); ((ObjectDrawer) get("objectDrawer")).selectTab(at); }, root);
            }
        }
        end();
    }

    private void end() {
        String name = this.name;
        this.name = name + ".";   // the watch is over
        MotionEmu.log("INFO  " + name + ": " + wrong.size() + " wrong");
        assertTrue(name + ": " + wrong.size() + " wrong: " + wrong, wrong.isEmpty());
    }

    private void here(ActivityScenario<FaditorEditorActivity> sc) throws Exception {
        a = activity(sc);
        Thread.sleep(5000);
        t = (EditorTimelineView) get("editorTimeline");
        d = a.getResources().getDisplayMetrics().density;
        onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, 3500L));
        Thread.sleep(500);
        // An edit from before: no Undo in a drawer may take this one.
        onMain(() -> StudioMessyFilmTest.hand(a).trim(timeline(a).getTextOverlays().get(4).getId(), false, -1, (ms, o, w) -> { }));
        Thread.sleep(600);
    }

    // ── one drawer ──────────────────────────────────────────────────────────

    private void all(ActivityScenario<FaditorEditorActivity> sc, String drawer, Runnable opens, Root root) throws Exception {
        Set<String> done = new HashSet<>();
        for (int k = 0; k < 30; k++) {
            if (!opened(drawer, opens, root)) return;
            View[] v = {null};
            String[] who = {null};
            boolean[] slides = {false};
            onMain(() -> {
                List<View> can = new ArrayList<>();
                collect(root.now(), can);
                for (int i = 0; i < can.size(); i++) {
                    String w = named(can.get(i), i);
                    if (done.contains(w)) continue;
                    v[0] = can.get(i);
                    who[0] = w;
                    slides[0] = v[0] instanceof SeekBar;
                    return;
                }
            });
            if (v[0] == null) return;
            done.add(who[0]);
            Rect r = new Rect();
            onMain(() -> v[0].requestRectangleOnScreen(new Rect(0, 0, v[0].getWidth(), v[0].getHeight()), true));
            Thread.sleep(250);
            boolean[] seen = {false};
            onMain(() -> { int[] at = new int[2]; seen[0] = v[0].getGlobalVisibleRect(r) && r.width() > 20 * d && r.height() >= 10 * d; if (seen[0]) { v[0].getLocationOnScreen(at); r.offsetTo(at[0], Math.max(at[1], r.top)); } });
            if (!seen[0]) { MotionEmu.log("INFO  " + name + ": " + drawer + " / " + who[0] + " is not in sight"); continue; }
            String what = drawer + " / " + who[0];
            if (slides[0]) {
                pull(sc, what, r, turn++ % WAYS);
                if (!opened(drawer, opens, root)) return;
                onMain(() -> { v[0] = null; List<View> can = new ArrayList<>(); collect(root.now(), can); for (int i = 0; i < can.size(); i++) if (who[0].equals(named(can.get(i), i))) v[0] = can.get(i); });
                if (v[0] == null) continue;
                onMain(() -> v[0].requestRectangleOnScreen(new Rect(0, 0, v[0].getWidth(), v[0].getHeight()), true));
                Thread.sleep(250);
                onMain(() -> { int[] at = new int[2]; seen[0] = v[0].getGlobalVisibleRect(r); v[0].getLocationOnScreen(at); r.offsetTo(at[0], Math.max(at[1], r.top)); });
                if (seen[0]) pull(sc, what, r, turn++ % WAYS);
            } else {
                tap(sc, what, v[0]);
            }
        }
    }

    private boolean opened(String drawer, Runnable opens, Root root) throws Exception {
        boolean[] there = {false};
        onMain(() -> { View v = root.now(); there[0] = v != null && v.isShown(); });
        if (there[0]) return true;
        onMain(opens);
        Thread.sleep(1200);
        onMain(() -> { View v = root.now(); there[0] = v != null && v.isShown(); });
        if (!there[0]) MotionEmu.log("INFO  " + name + ": " + drawer + " did not open");
        return there[0];
    }

    private void collect(View v, List<View> out) {
        if (v == null || !v.isShown() || !v.isEnabled()) return;
        if (v instanceof SeekBar) { out.add(v); return; }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collect(((ViewGroup) v).getChildAt(i), out);
        if (!v.hasOnClickListeners() || v.getWidth() < 8 * d || v.getHeight() < 8 * d) return;
        String said = said(v).toLowerCase(java.util.Locale.US);
        if (said.isEmpty()) return;
        for (String s : LEADS_AWAY) if (said.contains(s)) return;
        out.add(v);
    }

    private static String said(View v) {
        CharSequence s = v.getContentDescription();
        if (s == null && v instanceof TextView) s = ((TextView) v).getText();
        if (s == null && v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount() && (s == null || s.length() == 0); i++) s = said(((ViewGroup) v).getChildAt(i));
        }
        return s == null ? "" : s.toString().trim();
    }

    /** The same after it was built anew; its value is not part of its name. */
    private static String named(View v, int i) {
        String s = said(v).replaceAll("[-+]?[0-9.,:%]+", "#");
        return (v instanceof SeekBar ? "slider " : "button ") + (s.isEmpty() ? "" + i : s);
    }

    // ── the hurry ───────────────────────────────────────────────────────────

    private void pull(ActivityScenario<FaditorEditorActivity> sc, String what, Rect r, int way) throws Exception {
        Map<String, String> was = StudioMessyFilmTest.state(a);
        int steps = undos();
        long down = SystemClock.uptimeMillis();
        float y = r.centerY(), x0 = r.left + r.width() * 0.45f, x1 = r.left + r.width() * 0.75f;
        put(down, MotionEvent.ACTION_DOWN, x0, y);
        for (int i = 1; i <= 8; i++) { Thread.sleep(16); put(down, MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 8, y); }
        Thread.sleep(120);
        switch (way) {
            case UNDO: undo(); break;
            case BACK: MotionEmu.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(500); break;
            case OTHER: onMain(() -> t.selectLayerItemById(timeline(a).getTextOverlays().get(4).getId())); Thread.sleep(400); break;
            case HOME: MotionEmu.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME); Thread.sleep(2200); break;
            default: break;
        }
        put(down, MotionEvent.ACTION_MOVE, x1 + 6 * d, y);
        put(down, MotionEvent.ACTION_UP, x1 + 6 * d, y);
        if (way == LIFT_UNDO) {
            int[] n = {0};
            onMain(() -> { n[0] = undos0(); ((View) get("btnUndo")).performClick(); });
            Thread.sleep(700);
            List<String> off = StudioMessyFilmTest.differ(was, StudioMessyFilmTest.state(a));
            check(what, way, off.isEmpty() && undos() == steps, "after the Undo " + (undos() - steps) + " steps, " + StudioMessyFilmTest.few(off));
            back(was, steps);
            return;
        }
        Thread.sleep(700);
        if (way == HOME) {
            List<String> off = StudioMessyFilmTest.differ(StudioMessyFilmTest.state(a), StudioMessyFilmTest.saved(p.getId()));
            check(what + ", what is saved", way, off.isEmpty(), StudioMessyFilmTest.few(off));
            again(sc);
        }
        judge(what, way, was, steps);
    }

    private void tap(ActivityScenario<FaditorEditorActivity> sc, String what, View v) throws Exception {
        Map<String, String> was = StudioMessyFilmTest.state(a);
        int steps = undos();
        onMain(() -> { if (v.isShown()) v.performClick(); });
        onMain(() -> { });
        boolean[] mine = {false};
        onMain(() -> mine[0] = a.hasWindowFocus());
        int made = undos() - steps;
        Thread.sleep(450);
        for (int i = 0; i < 3; i++) {
            onMain(() -> mine[0] = a.hasWindowFocus());
            if (mine[0]) break;
            MotionEmu.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            Thread.sleep(600);
        }
        if (!mine[0]) again(sc);
        judge(what, -1, was, steps);
    }

    /** One step or nothing, and Undo puts back what was there. */
    private void judge(String what, int way, Map<String, String> was, int steps) throws Exception {
        Map<String, String> now = StudioMessyFilmTest.state(a);
        List<String> changed = StudioMessyFilmTest.differ(was, now);
        int made = undos() - steps;
        // A drawer that keeps its changes together writes them down as it closes.
        if (made == 0 && !changed.isEmpty()) {
            onMain(() -> invoke(a, "closeAllTopPanels", new Class<?>[0]));
            onMain(() -> { ObjectDrawer o = (ObjectDrawer) get("objectDrawer"); if (o != null && o.isShowing()) o.hide(); });
            Thread.sleep(700);
            made = undos() - steps;
        }
        check(what, way, made == (changed.isEmpty() ? 0 : 1), made + " steps, " + StudioMessyFilmTest.few(changed));
        back(was, steps);
        List<String> left = StudioMessyFilmTest.differ(was, StudioMessyFilmTest.state(a));
        check(what + ", Undo puts it back", way, left.isEmpty(), StudioMessyFilmTest.few(left));
    }

    private void back(Map<String, String> was, int steps) throws Exception {
        for (int i = 0; i < 6 && undos() > steps; i++) undo();
        for (int i = 0; i < 6 && undos() < steps; i++) { onMain(() -> invoke(a, "performRedo", new Class<?>[0])); Thread.sleep(400); }
    }

    private void undo() throws Exception {
        onMain(() -> ((View) get("btnUndo")).performClick());
        Thread.sleep(500);
    }

    private void again(ActivityScenario<FaditorEditorActivity> sc) throws Exception {
        MotionEmu.ins().getTargetContext().startActivity(new Intent(MotionEmu.ins().getTargetContext(), FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        Thread.sleep(2500);
        a = activity(sc);
        t = (EditorTimelineView) get("editorTimeline");
    }

    private void check(String what, int way, boolean ok, String got) {
        String all = what + (way < 0 ? "" : " (" + WAY[way] + ")");
        MotionEmu.log((ok ? "PASS  " : "FAIL  ") + name + ": " + all + (ok ? "" : " [" + got + "]"));
        if (!ok) { wrong.add(all + " [" + got + "]"); shot("wrong-" + wrong.size()); }
    }

    // ── the hand ────────────────────────────────────────────────────────────

    private TextOverlayItem words() { return timeline(a).getTextOverlays().get(1); }

    private TextOverlayItem aPicture() { return one(TextOverlayItem::isImage); }

    private TextOverlayItem one(java.util.function.Predicate<TextOverlayItem> is) {
        for (TextOverlayItem o : timeline(a).getTextOverlays()) if (is.test(o)) return o;
        throw new AssertionError("it is not there");
    }

    private void film(int i) {
        t.selectLayerItemById(null);
        invoke(a, "selectSegment", new Class<?>[]{int.class}, i);
    }

    private View sheet() {
        for (Fragment f : a.getSupportFragmentManager().getFragments()) {
            if (f instanceof DialogFragment && ((DialogFragment) f).getDialog() != null && ((DialogFragment) f).getDialog().isShowing()) return f.getView();
        }
        return null;
    }

    private Object get(String field) {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField(field);
            f.setAccessible(true);
            return f.get(a);
        } catch (ReflectiveOperationException e) { throw new AssertionError("could not read " + field, e); }
    }

    private int undos0() { return ((UndoManager) get("undoManager")).getUndoCount(); }
    private int undos() { int[] n = {0}; onMain(() -> n[0] = undos0()); return n[0]; }

    private void put(long down, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        MotionEmu.ins().getUiAutomation().injectInputEvent(e, true);
        e.recycle();
    }

    private void shot(String what) {
        try { StudioSoundOnlyTest.shot(p, name + "-" + what); } catch (Exception e) { MotionEmu.log("INFO  no picture: " + e); }
    }
}
