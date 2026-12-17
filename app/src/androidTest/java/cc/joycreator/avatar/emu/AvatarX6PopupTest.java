package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteOverlayView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.studio.CharacterLoader;
import cc.joycreator.avatar.studio.RoomExportSheet;
import cc.joycreator.avatar.ui.StageView;

/**
 * The X6 audit's findings in Studio's performing pop-up, with real taps (tasks/audits/claude/AVA_X6_20261128.md):
 * <ul>
 *   <li>M14: Take back in the pop-up takes the last pass back (before: it only showed a message);</li>
 *   <li>M13: Play after a pass plays (before: the pop-up's own flag could send pause to a paused player);</li>
 *   <li>M1: a pass begun 150 s into the take records and is kept when ended (before: the recorder stopped it unseen on
 *   its first frame and nothing was kept);</li>
 *   <li>F10: going Home closes the pop-up, so its camera and microphone let go (before: it stayed open, holding them).</li>
 * </ul>
 * <p>Safe on a phone with real work: Studio's project is renamed "TEST AVA-x X6 pop-up" and put in the folder's Trash at the end.</p>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarX6PopupTest {

    @Test
    public void thePerformPopupKeepsPassesAndLetsGo() throws Exception {
        StringBuilder log = new StringBuilder("x6 popup\n");
        Intent it = new Intent(Emu.ins().getTargetContext(), FaditorEditorActivity.class)
            .putExtra(RoomExportSheet.EXTRA_DROP_CHARACTER, CharacterLoader.assetRef(CharacterAssets.TOPPS))
            .putExtra(RoomExportSheet.EXTRA_DROP_KEY_COLOUR, 0)
            .putExtra(RoomExportSheet.EXTRA_OPEN_EXPORT, false);
        ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it);
        List<String> failed = new ArrayList<>();
        String[] projectId = {null};
        try {
            SpriteOverlayItem item = waitForCharacter();
            assertNotNull("Studio opened with Topps on the picture", item);
            final FaditorEditorActivity[] ed = new FaditorEditorActivity[1];
            sc.onActivity(a -> ed[0] = a);
            Emu.ins().runOnMainSync(() -> {
                try {
                    Field pf = FaditorEditorActivity.class.getDeclaredField("project");
                    pf.setAccessible(true);
                    com.fadcam.ui.faditor.model.FaditorProject pr = (com.fadcam.ui.faditor.model.FaditorProject) pf.get(ed[0]);
                    if (pr != null) {
                        projectId[0] = pr.getId();
                        pr.setName("TEST AVA-x X6 pop-up");
                    }
                } catch (Exception e) {
                    log.append("(project not named: ").append(e).append(")\n");
                }
            });

            // a longer picture under the character (Studio's own add-a-blank, 55 s more black): the dropped one is only as long
            // as the take (5 s), and a slow device's drag of a hand reached its end mid-pass, which ends the pass by itself
            sc.onActivity(a -> {
                try {
                    Method m = FaditorEditorActivity.class.getDeclaredMethod("insertBlankClipAfterSelected", long.class);
                    m.setAccessible(true);
                    m.invoke(a, 55_000L);
                } catch (Exception e) {
                    throw new AssertionError("FaditorEditorActivity.insertBlankClipAfterSelected(long) is gone; update this test", e);
                }
            });
            Emu.sleep(1500);

            open(sc, item);

            // Studio here holds one 5 s black picture, played on the picture timer, not the video player: "playing" is
            // the whole transport (AVA-x: the old probe asked only the video player, so it never paused, and the
            // picture's end then ended the later passes under the test's taps, which fell out of step)
            // M13: Play, a short pass, then Play again must play
            rewind(ed[0]);
            tapPopup("Play the take");
            Emu.sleep(500);
            boolean firstPlays = playing(ed[0]);
            long headA = playhead(ed[0]);
            Emu.sleep(400);
            boolean headRolls = playhead(ed[0]) > headA;
            tapPopup("Record a pass");
            Emu.sleep(700);
            tapPopup("Record a pass");
            Emu.sleep(800);
            boolean pausedAfterPass = !playing(ed[0]);
            tapPopup("Play the take");
            Emu.sleep(500);
            boolean playsAgain = playing(ed[0]);
            log.append("M13: Play plays ").append(firstPlays).append(" (playhead rolls ").append(headRolls)
                .append("), paused after the pass ").append(pausedAfterPass).append(", Play plays again ").append(playsAgain).append('\n');
            if (!firstPlays || !headRolls || !pausedAfterPass || !playsAgain) failed.add("M13 play");

            // M14: one pass from a still playhead is one undo step, then Take back in the pop-up takes it back
            rewind(ed[0]);
            String before = item.getCharacterTake();
            int stepsPass = undoCount(ed[0]);
            tapPopup("Record a pass");
            Emu.sleep(600);
            dragAHand();
            tapPopup("Record a pass");
            Emu.sleep(1200);
            boolean passed = !String.valueOf(item.getCharacterTake()).equals(before);
            int stepsAfterPass = undoCount(ed[0]);
            tapPopup("Take back the last pass");
            Emu.sleep(1200);
            boolean back = String.valueOf(item.getCharacterTake()).equals(before);
            int stepsAfterBack = undoCount(ed[0]);
            log.append("M14: pass changed the take ").append(passed).append(", undo steps ").append(stepsPass).append(" -> ")
                .append(stepsAfterPass).append(", Take back restored it ").append(back).append(" (steps ").append(stepsAfterBack).append(")\n");
            if (!passed || !back) failed.add("M14 take back");
            if (stepsAfterPass != stepsPass + 1 || stepsAfterBack != stepsPass) failed.add("M14 one pass one step");

            // M1: the item's take starts 150 s in: the recorder (longest take 120 s) ends the pass by itself at once
            rewind(ed[0]);
            Emu.ins().runOnMainSync(() -> item.setCharacterTakeOffsetMs(150_000));
            // (before the fixes the recorder stopped itself at once, unseen, so this second tap began a new pass: no step)
            int stepsBefore = undoCount(ed[0]);
            tapPopup("Record a pass");
            Emu.sleep(2500);
            tapPopup("Record a pass");
            Emu.sleep(1200);
            int stepsAfter = undoCount(ed[0]);
            boolean kept = stepsAfter == stepsBefore + 1;
            log.append("M1: undo steps ").append(stepsBefore).append(" -> ").append(stepsAfter).append(" (\"").append(undoName(ed[0]))
                .append("\"), pass kept ").append(kept).append('\n');
            if (!kept) failed.add("M1 pass kept");
            Emu.ins().runOnMainSync(() -> item.setCharacterTakeOffsetMs(0));

            // F10: Home closes the pop-up (its camera and microphone with it)
            boolean openBefore = popupStage() != null;
            Emu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
            Emu.sleep(2500);
            boolean closed = popupStage() == null;
            log.append("F10: pop-up open before Home ").append(openBefore).append(", closed after ").append(closed).append('\n');
            if (!closed) failed.add("F10 home closes the pop-up");
        } finally {
            Log.i(Emu.TAG, log.toString());
            Emu.closeSoon(sc, 15000);
            if (projectId[0] != null) {                                  // Studio's TEST project to the folder's Trash
                final String id = projectId[0];
                boolean[] gone = {false};
                Thread t = new Thread(() -> gone[0] = new com.fadcam.ui.faditor.project.ProjectStorage(Emu.ins().getTargetContext()).delete(id));
                t.start();
                t.join(60000);
                log.append("TEST project in the Trash: ").append(gone[0]).append('\n');
                Log.i(Emu.TAG, "X6 TEST project in the Trash: " + gone[0]);
            }
        }
        assertTrue("the performing pop-up: " + failed + "\n" + log, failed.isEmpty());
    }

    static SpriteOverlayItem waitForCharacter() throws Exception {
        long end = System.currentTimeMillis() + 40000;
        while (System.currentTimeMillis() < end) {
            Emu.sleep(1000);
            Activity a = Emu.resumed();
            if (a == null) continue;
            for (SpriteOverlayView sv : find(a.getWindow().getDecorView(), SpriteOverlayView.class)) {
                for (SpriteOverlayItem i : items(sv)) if (i.isCharacter()) return i;
            }
        }
        return null;
    }

    static void open(ActivityScenario<FaditorEditorActivity> sc, SpriteOverlayItem item) {
        sc.onActivity(a -> {
            try {
                Method m = FaditorEditorActivity.class.getDeclaredMethod("openCharacterPerform", SpriteOverlayItem.class);
                m.setAccessible(true);
                m.invoke(a, item);
            } catch (Exception e) {
                throw new AssertionError("FaditorEditorActivity.openCharacterPerform(item) is gone; update this test", e);
            }
        });
        Emu.sleep(3000);
    }

    /** A finger lifts the left hand on the pop-up's stage (so the pass writes something). */
    static void dragAHand() {
        StageView st = popupStage();
        if (st == null) return;
        Object[] r = new Object[1];
        Emu.ins().runOnMainSync(() -> r[0] = st.renderer());
        if (!(r[0] instanceof cc.joycreator.avatar.studio.SolvedStageRenderer)) return;
        java.util.Map<String, double[]> tips = ((cc.joycreator.avatar.studio.SolvedStageRenderer) r[0]).tips();
        double[] hand = tips.get("L") != null ? tips.get("L") : tips.get("R");
        if (hand == null) return;
        float[] at = new float[3];
        Emu.ins().runOnMainSync(() -> {
            int[] loc = new int[2];
            st.getLocationOnScreen(loc);
            at[0] = loc[0] + st.viewX() + (float) hand[0] * st.viewScale();
            at[1] = loc[1] + st.viewY() + (float) hand[1] * st.viewScale();
            at[2] = st.viewScale();
        });
        Emu.drag(at[0], at[1], at[0] + 20 * at[2], at[1] - 140 * at[2], 300, 1200);
    }

    /**
     * A finger on the pop-up's button labelled {@code label} (its words or the start of its spoken label), found in the window
     * itself: a real touch, at once. (Emu.tapText searches through accessibility, about 4 s a tap on the emulator, longer than
     * a short pass: the 5 s picture ran out between the taps and the passes fell out of step.)
     */
    private static void tapPopup(String label) {
        View[] hit = {null};
        long end = System.currentTimeMillis() + 5000;
        while (hit[0] == null && System.currentTimeMillis() < end) {
            Emu.ins().runOnMainSync(() -> {
                try {
                    Class<?> g = Class.forName("android.view.WindowManagerGlobal");
                    Object inst = g.getMethod("getInstance").invoke(null);
                    Field f = g.getDeclaredField("mViews");
                    f.setAccessible(true);
                    @SuppressWarnings("unchecked") List<View> v = (List<View>) f.get(inst);
                    for (int i = v.size() - 1; i >= 0 && hit[0] == null; i--)          // (the newest window first: the pop-up)
                        if (v.get(i).isAttachedToWindow() && v.get(i).isShown()) hit[0] = labelled(v.get(i), label);
                } catch (Exception e) {
                    throw new AssertionError("cannot list the windows", e);
                }
            });
            if (hit[0] == null) Emu.sleep(100);
        }
        if (hit[0] == null) throw new AssertionError("the pop-up has no button \"" + label + "\"");
        float[] at = new float[2];
        Emu.ins().runOnMainSync(() -> {
            int[] loc = new int[2];
            hit[0].getLocationOnScreen(loc);
            at[0] = loc[0] + hit[0].getWidth() / 2f;
            at[1] = loc[1] + hit[0].getHeight() / 2f;
        });
        long t = android.os.SystemClock.uptimeMillis();
        Emu.touch(t, t, android.view.MotionEvent.ACTION_DOWN, at[0], at[1]);
        Emu.touch(t, t + 60, android.view.MotionEvent.ACTION_UP, at[0], at[1]);
        Log.i(Emu.TAG, "tapped \"" + label + "\" at " + (int) at[0] + "," + (int) at[1]);
    }

    private static View labelled(View v, String label) {
        if (v.isShown()) {
            CharSequence d = v.getContentDescription();
            if (d != null && d.toString().startsWith(label)) return v;
            if (v instanceof android.widget.TextView && label.contentEquals(((android.widget.TextView) v).getText())) return v;
        }
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = labelled(((ViewGroup) v).getChildAt(i), label);
                if (f != null) return f;
            }
        return null;
    }

    /** Studio's whole transport, as the pop-up itself asks it (a picture on its timer, the video player, the sound tail). */
    private static boolean playing(FaditorEditorActivity a) {
        boolean[] p = new boolean[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Method m = FaditorEditorActivity.class.getDeclaredMethod("puppetTransportRolling");
                m.setAccessible(true);
                p[0] = (Boolean) m.invoke(a);
            } catch (Exception e) {
                throw new AssertionError("cannot read Studio's transport", e);
            }
        });
        return p[0];
    }

    private static long playhead(FaditorEditorActivity a) {
        long[] p = new long[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Field f = FaditorEditorActivity.class.getDeclaredField("lastPlayheadAbsoluteMs");
                f.setAccessible(true);
                p[0] = f.getLong(a);
            } catch (Exception e) {
                throw new AssertionError("cannot read Studio's playhead", e);
            }
        });
        return p[0];
    }

    /** Paused, with the playhead at the start (each check then has the whole 5 s picture before its end). */
    private static void rewind(FaditorEditorActivity a) {
        Emu.ins().runOnMainSync(() -> {
            try {
                Method m = FaditorEditorActivity.class.getDeclaredMethod("seekMarkerPosition", long.class);
                m.setAccessible(true);
                m.invoke(a, 0L);
            } catch (Exception e) {
                throw new AssertionError("cannot rewind Studio", e);
            }
        });
        Emu.sleep(600);
    }

    private static String undoName(FaditorEditorActivity a) {
        String[] n = new String[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Field f = FaditorEditorActivity.class.getDeclaredField("undoManager");
                f.setAccessible(true);
                Object um = f.get(a);
                n[0] = (String) um.getClass().getMethod("peekUndoDescription").invoke(um);
            } catch (Exception e) {
                throw new AssertionError("cannot read Studio's undo", e);
            }
        });
        return n[0];
    }

    static int undoCount(FaditorEditorActivity a) {
        int[] n = new int[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Field f = FaditorEditorActivity.class.getDeclaredField("undoManager");
                f.setAccessible(true);
                Object um = f.get(a);
                n[0] = (Integer) um.getClass().getMethod("getUndoCount").invoke(um);
            } catch (Exception e) {
                throw new AssertionError("cannot read Studio's undo", e);
            }
        });
        return n[0];
    }

    private static StageView popupStage() {
        List<View> roots = new ArrayList<>();
        Emu.ins().runOnMainSync(() -> {
            try {
                Class<?> g = Class.forName("android.view.WindowManagerGlobal");
                Object inst = g.getMethod("getInstance").invoke(null);
                Field f = g.getDeclaredField("mViews");
                f.setAccessible(true);
                @SuppressWarnings("unchecked") List<View> v = (List<View>) f.get(inst);
                for (View x : v) if (x.isAttachedToWindow() && x.getVisibility() == View.VISIBLE) roots.add(x);
            } catch (Exception e) {
                throw new AssertionError("cannot list the windows", e);
            }
        });
        for (View root : roots) for (StageView s : find(root, StageView.class)) return s;
        return null;
    }

    @SuppressWarnings("unchecked")
    static List<SpriteOverlayItem> items(SpriteOverlayView v) throws Exception {
        Field f = SpriteOverlayView.class.getDeclaredField("items");
        f.setAccessible(true);
        Object[] o = new Object[1];
        Emu.ins().runOnMainSync(() -> {
            try { o[0] = new ArrayList<>((List<SpriteOverlayItem>) f.get(v)); } catch (IllegalAccessException e) { throw new RuntimeException(e); }
        });
        return (List<SpriteOverlayItem>) o[0];
    }

    static <T extends View> List<T> find(View root, Class<T> type) {
        List<T> hits = new ArrayList<>();
        Emu.ins().runOnMainSync(() -> walk(root, type, hits));
        return hits;
    }

    private static <T extends View> void walk(View v, Class<T> type, List<T> hits) {
        if (type.isInstance(v)) hits.add(type.cast(v));
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) walk(((ViewGroup) v).getChildAt(i), type, hits);
    }
}
