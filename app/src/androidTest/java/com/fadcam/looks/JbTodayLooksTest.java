package com.fadcam.looks;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.actions.AppActions;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileInputStream;

import cc.joycreator.joybrush.android.library.DrawingLibrary;

/**
 * JoyBrush's 12-24 board work on a real phone: a board's side buttons beside the tool strip, the strip folded in a short
 * window, painting on a tiled board and a document board. Makes one TEST drawing per step and deletes it; puts the window
 * size back. Writes nothing else to the Joy Creator folder (the document board keeps its own words).
 * Board calls go by reflection: the core's types are not on this module's test path.
 */
@RunWith(AndroidJUnit4.class)
public class JbTodayLooksTest {

    private final Look look = new Look("boards");

    private interface Room { void in(Activity room, View canvas, Rect r) throws Exception; }

    @Test
    public void todaysBoards() {
        look.step("side-buttons-board-by-the-strip", () -> drawing((room, canvas, r) -> {
            lines(canvas, r);
            place(room, "ANIMATION", false, r, .20f, .30f, .66f, .55f);
            look.shot("side-buttons-room-on-the-right");
            columnClearOfStrip(room);
        }));
        look.step("side-buttons-board-too-wide", () -> drawing((room, canvas, r) -> {
            place(room, "ANIMATION", false, r, .20f, .30f, .97f, .55f);
            look.shot("side-buttons-just-past-the-strip");
            columnClearOfStrip(room);
        }));
        look.step("strip-in-a-short-window", () -> drawing((room, canvas, r) -> {
            String before = shell("wm size");
            String override = before.contains("Override size:")
                    ? before.substring(before.indexOf("Override size:") + 14).trim() : null;
            String size = override != null ? override : before.substring(before.indexOf(':') + 1).trim();
            int w = Integer.parseInt(size.split("\\s+")[0].split("x")[0]);
            look.shot("strip-full-window");
            try {
                shell("wm size " + w + "x" + w);
                Look.sleep(6000);
                look.shot("strip-short-window");
                Rect strip = Look.placeNow((View) Look.get(room, "strip"));
                look.info("short window " + w + "x" + w + ", strip " + strip.toShortString());
                if (strip.bottom > w) throw new AssertionError("the strip ends below the short window");
            } finally {
                shell(override != null ? "wm size " + override : "wm size reset");
                Look.sleep(5000);
            }
            look.info("window size after: " + shell("wm size").replace('\n', ' '));
        }));
        look.step("tiled-board-painted", () -> drawing((room, canvas, r) -> {
            place(room, "CANVAS", true, r, .30f, .30f, .75f, .55f);
            line(canvas, r, .36f, .34f, .70f, .50f);
            line(canvas, r, .40f, .52f, .72f, .36f);
            Look.sleep(2500);
            look.shot("tiled-board-lines");
            look.tree("tiled-board");
        }));
        look.step("joybot-undo-names", () -> drawing((room, canvas, r) -> {
            line(canvas, r, .30f, .40f, .70f, .48f);
            Look.sleep(1500);
            try {
                Look.call(Look.get(room, "canvas"), "addLayer");
                Look.sleep(2000);
                String theirs = ask(1, "undo that", "joybrush_undo", new org.json.JSONObject());
                look.info("the person's own step: " + theirs.replace('\n', ' '));
                if (!theirs.contains("new layer")) throw new AssertionError("the person's new layer is not named");
                ask(2, "add a layer", "joybrush_layers",
                        new org.json.JSONObject().put("lines", new org.json.JSONArray().put("add Hair")));
                Look.sleep(2000);
                look.shot("joybot-added-a-layer");
                String his = ask(3, "undo that", "joybrush_undo", new org.json.JSONObject());
                look.info("Joybot's own step: " + his.replace('\n', ' '));
                Look.sleep(2000);
                look.shot("joybot-took-it-back");
                if (!his.contains("Hair")) throw new AssertionError("Joybot's own step is not named");
            } finally {
                AIChatState.liveWriteRequest = "";
                AIChatState.liveWriteLabel = "Joybot";
                AIChatState.liveAsk = "";
                AIChatState.liveReplyBefore = "";
            }
        }));
        look.step("document-board", () -> drawing((room, canvas, r) -> {
            Object boards = Look.get(room, "boardController");
            Class<?> rect = Class.forName("cc.joycreator.joybrush.core.doc.RectPx");
            Object where = rect.getConstructor(int.class, int.class, int.class, int.class)
                    .newInstance((int) (r.width() * .2f), (int) (r.height() * .2f),
                            (int) (r.width() * .65f), (int) (r.height() * .45f));
            java.lang.reflect.Method make =
                    boards.getClass().getDeclaredMethod("createDocumentBoard", rect, String.class, String.class);
            make.setAccessible(true);
            Look.main(() -> {
                try {
                    make.invoke(boards, where, "TEST-jbchecks.md",
                            "# TEST page\n\n- one line\n- another line\n\nSome words under them.\n");
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(e);
                }
            });
            Look.sleep(5000);
            look.shot("document-board");
            line(canvas, r, .28f, .50f, .70f, .58f);
            Look.sleep(2000);
            look.shot("document-board-painted-over");
        }));
    }

    /** Joybot's tool called as the chat calls it, for a request of the person's. */
    private static String ask(int request, String words, String tool, org.json.JSONObject args) {
        AIChatState.liveWriteRequest = "test-jbchecks-" + request;
        AIChatState.liveAsk = words;
        AIChatState.liveReplyBefore = "";
        AIChatState.liveWriteLabel = "Joybot: " + words;
        return AppActions.execute(Look.app(), null, tool, args);
    }

    /** A new TEST drawing, opened; left and deleted afterwards, and "Carry on" given back the drawing it offered. */
    private void drawing(Room room) throws Exception {
        String before = DrawingLibrary.lastOpened(Look.app());
        String file = DrawingLibrary.create(Look.app());
        if (file == null) throw new AssertionError("no new drawing");
        String name = "TEST boards " + System.currentTimeMillis();
        try {
            if (!DrawingLibrary.rename(Look.app(), file, name)) throw new AssertionError("could not name it TEST");
            Look.app().startActivity(DrawingLibrary.openIntent(Look.app(), file).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            look.wantPart("Joybot — ask it", 30_000);
            Look.sleep(5000);
            Activity a = Look.resumed();
            if (a == null || !a.getClass().getName().endsWith("JoyBrushActivity")) throw new AssertionError("not in JoyBrush");
            View canvas = (View) Look.get(a, "canvas");
            room.in(a, canvas, Look.placeNow(canvas));
        } finally {
            Activity a = Look.resumed();
            if (a != null && a.getClass().getName().endsWith("JoyBrushActivity")) {
                Look.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
                Look.sleep(3000);
                Look.main(a::finish);
                Look.sleep(3000);
            }
            String why = DrawingLibrary.delete(Look.app(), file);
            if (why != null) look.info("TEST drawing '" + name + "' left in the list: " + why);
            if (before != null) DrawingLibrary.fileToOpen(Look.app(), DrawingLibrary.openIntent(Look.app(), before));
        }
    }

    /** Tools → Boards' own call, then the rectangle dragged out with a finger and confirmed. */
    private void place(Activity room, String kind, boolean tile, Rect r, float fx0, float fy0, float fx1, float fy1)
            throws Exception {
        Object boards = Look.get(room, "boardController");
        int before = boardCount(boards);
        Class<?> kinds = Class.forName("cc.joycreator.joybrush.core.doc.BoardKind");
        Object found = null;
        for (Object c : kinds.getEnumConstants()) if (c.toString().equals(kind)) found = c;
        Object which = found;
        java.lang.reflect.Method start = boards.getClass().getMethod("startPlacing", kinds, boolean.class);
        Look.main(() -> {
            try {
                start.invoke(boards, which, tile);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        });
        Look.sleep(1500);
        shell("input swipe " + (int) (r.left + r.width() * fx0) + " " + (int) (r.top + r.height() * fy0) + " "
                + (int) (r.left + r.width() * fx1) + " " + (int) (r.top + r.height() * fy1) + " 600");
        Look.sleep(2500);
        View[] apply = new View[1];
        Look.main(() -> apply[0] = Look.first(v -> Look.says(v, "Apply", true)));
        if (apply[0] != null) look.tap(apply[0]);
        Look.sleep(2500);
        int after = boardCount(boards);
        if (after != before + 1) throw new AssertionError("placing took the boards from " + before + " to " + after);
    }

    /** A new drawing already has one board, its page, which is there before the boards are first read. */
    private static int boardCount(Object boards) throws Exception {
        Object doc = Look.get(boards, "doc");
        return doc == null ? 1 : ((java.util.List<?>) doc.getClass().getMethod("getBoards").invoke(doc)).size();
    }

    private void columnClearOfStrip(Activity room) throws Exception {
        Rect strip = Look.placeNow((View) Look.get(room, "strip"));
        View lock = look.waitFor("the board's lock button",
                v -> Look.says(v, "Locked in place", false) || Look.says(v, "Unlocked:", false), 8000);
        Rect at = Look.placeNow(lock);
        look.tree("side-buttons");
        look.info("strip " + strip.toShortString() + ", lock button " + at.toShortString());
        if (Rect.intersects(strip, at)) throw new AssertionError("the lock button is under the tool strip");
    }

    private static void lines(View canvas, Rect r) {
        for (int i = 0; i < 4; i++) line(canvas, r, .25f, .22f + i * .14f, .85f, .26f + i * .14f);
        Look.sleep(1000);
    }

    /** A pen line handed to the canvas itself (an injected stylus never reaches the screen on the Note 9). */
    private static void line(View canvas, Rect r, float fx0, float fy0, float fx1, float fy1) {
        int[] at = new int[2];
        Look.main(() -> canvas.getLocationOnScreen(at));
        float x0 = r.left + r.width() * fx0 - at[0], y0 = r.top + r.height() * fy0 - at[1];
        float x1 = r.left + r.width() * fx1 - at[0], y1 = r.top + r.height() * fy1 - at[1];
        long t = SystemClock.uptimeMillis();
        event(canvas, t, MotionEvent.ACTION_DOWN, x0, y0);
        for (int i = 1; i <= 30; i++) {
            Look.sleep(8);
            event(canvas, t, MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 30, y0 + (y1 - y0) * i / 30);
        }
        event(canvas, t, MotionEvent.ACTION_UP, x1, y1);
        Look.sleep(500);
    }

    private static void event(View canvas, long downAt, int action, float x, float y) {
        MotionEvent.PointerProperties p = new MotionEvent.PointerProperties();
        p.id = 0;
        p.toolType = MotionEvent.TOOL_TYPE_STYLUS;
        MotionEvent.PointerCoords c = new MotionEvent.PointerCoords();
        c.x = x;
        c.y = y;
        c.pressure = .7f;
        c.size = .1f;
        MotionEvent e = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, 1,
                new MotionEvent.PointerProperties[]{p}, new MotionEvent.PointerCoords[]{c}, 0, 0, 1f, 1f, 0, 0,
                InputDevice.SOURCE_STYLUS | InputDevice.SOURCE_TOUCHSCREEN, 0);
        Look.main(() -> canvas.dispatchTouchEvent(e));
        e.recycle();
    }

    private static String shell(String command) throws Exception {
        try (ParcelFileDescriptor out = Look.ins().getUiAutomation().executeShellCommand(command);
             FileInputStream in = new FileInputStream(out.getFileDescriptor())) {
            StringBuilder s = new StringBuilder();
            byte[] b = new byte[512];
            for (int n; (n = in.read(b)) > 0; ) s.append(new String(b, 0, n));
            return s.toString().trim();
        }
    }
}
