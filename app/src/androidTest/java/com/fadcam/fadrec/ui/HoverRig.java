package com.fadcam.fadrec.ui;

import android.os.Build;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inspector.WindowInspector;
import android.widget.TextView;

import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.R;
import com.fadcam.fadrec.ui.annotation.AnnotationLayer;
import com.fadcam.fadrec.ui.annotation.AnnotationState;
import com.fadcam.fadrec.ui.annotation.objects.AnnotationObject;

import cc.joycreator.fingers.FingerTime;

import java.util.function.BooleanSupplier;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Hands and eyes for the hover widget's contract tests: finds the widget's controls in the app's floating windows, touches them with
 * real finger events through Android's input system, and reads the real screen.
 *
 * <p>The tests speak of controls by what they are for ({@link C}), never by view id. A rebuilt widget answers the same contract by
 * giving its own ids in {@link #id}: the tests do not change.</p>
 */
final class HoverRig {
    /** Every control the contract names. SNAP to BOARD_WHITE live in the drawing-tools section. */
    enum C {
        TAB, MENU, WEBCAM_ROW, WEBCAM_STATE, VIS_ROW, VIS_STATE, COMPACT, RECORD, TAKE_CONTROLS, STOP, PAUSE, PAUSE_WORD, TIMER,
        QUICK, ANNOTATE, HIDE_CANVAS, PROJECT, PROJECT_NAME, PROJECT_ROW, PROJECT_ABOUT, PROJECT_LIST, TOOLS, SNAP, UNDO, UNDO_N, REDO,
        REDO_N, PAGES, PAGES_N, LAYERS, LAYERS_N, CLEAR, SELECT, PEN, ERASER, TEXT, SHAPE, RED, BLUE, GREEN, YELLOW, WHITE, BLACK,
        PALETTE, THIN, MEDIUM, THICK, EXTRA, BOARD_NONE, BOARD_BLACK, BOARD_WHITE, BAR, BAR_TIME, BAR_RECORD, BAR_PAUSE, BAR_WEBCAM,
        BAR_TURN, BAR_FULL
    }

    /** The fan look instead of the classic menu. */
    boolean fan;

    int id(C c) {
        int f = fan ? fanId(c) : 0;
        return f != 0 ? f : classicId(c);
    }

    /** The fan's own ids; 0 for what both looks share (the tab, the small bar). */
    private int fanId(C c) {
        AnnotationView v = firstOf(AnnotationView.class);
        boolean drawing = v != null && v.isEnabled();
        switch (c) {
            case MENU: return R.id.fan_panel;
            case WEBCAM_ROW: case WEBCAM_STATE: return R.id.fan_webcam;
            case VIS_ROW: case VIS_STATE: return R.id.fan_visualiser;
            case COMPACT: return R.id.fan_small_bar;
            case RECORD: return R.id.fan_record;
            case STOP: return R.id.fan_stop;
            case PAUSE: case PAUSE_WORD: return R.id.fan_pause;
            case TIMER: return R.id.fan_time;
            case ANNOTATE: return R.id.fan_draw;
            case HIDE_CANVAS: return drawing ? R.id.fan_hide : R.id.fan_hide_idle;
            case PROJECT_NAME: return R.id.fan_project_name;
            case PROJECT_ABOUT: return R.id.fan_project_about;
            case PROJECT_ROW: return R.id.fan_project_row;
            case PROJECT_LIST: return R.id.fan_project_list;
            case SNAP: return R.id.fan_snap;
            case UNDO: return R.id.fan_undo;
            case UNDO_N: return R.id.fan_undo_n;
            case REDO: return R.id.fan_redo;
            case REDO_N: return R.id.fan_redo_n;
            case PAGES: return drawing ? R.id.fan_pages : R.id.fan_pages_idle;
            case PAGES_N: return drawing ? R.id.fan_pages_n : R.id.fan_pages_idle;
            case LAYERS: return drawing ? R.id.fan_layers : R.id.fan_layers_idle;
            case LAYERS_N: return drawing ? R.id.fan_layers_n : R.id.fan_layers_idle;
            case CLEAR: return R.id.fan_clear;
            case SELECT: return R.id.fan_select;
            case PEN: case RED: return R.id.fan_red;        // a colour picks up the pen
            case ERASER: return R.id.fan_eraser;
            case TEXT: return R.id.fan_text;
            case SHAPE: return R.id.fan_shape;
            case BLUE: return R.id.fan_blue;
            case GREEN: return R.id.fan_green;
            case YELLOW: return R.id.fan_yellow;
            case WHITE: return R.id.fan_white;
            case BLACK: return R.id.fan_black;
            case PALETTE: return R.id.fan_any_colour;
            case THIN: return R.id.fan_thin;
            case MEDIUM: return R.id.fan_medium;
            case THICK: return R.id.fan_thick;
            case EXTRA: return R.id.fan_extra;
            case BOARD_NONE: return R.id.fan_board_none;
            case BOARD_BLACK: return R.id.fan_board_black;
            case BOARD_WHITE: return R.id.fan_board_white;
            default: return 0;
        }
    }

    private static int classicId(C c) {
        switch (c) {
            case TAB: return R.id.btnExpandCollapseContainer;
            case MENU: return R.id.expandableContent;
            case WEBCAM_ROW: return R.id.btnWebcamToggle;
            case WEBCAM_STATE: return R.id.webcamToggleState;
            case VIS_ROW: return R.id.btnVisualiserToggle;
            case VIS_STATE: return R.id.visualiserToggleState;
            case COMPACT: return R.id.btnCompactMode;
            case RECORD: return R.id.btnRecordingCollapsed;
            case TAKE_CONTROLS: return R.id.recordingControlsExpanded;
            case STOP: return R.id.btnStartStopRec;
            case PAUSE: return R.id.btnPauseResumeRec;
            case PAUSE_WORD: return R.id.labelPauseResume;
            case TIMER: return R.id.recordingTimerText;
            case QUICK: return R.id.quickAccessHeader;
            case ANNOTATE: return R.id.btnToggleAnnotation;
            case HIDE_CANVAS: return R.id.btnToggleCanvasVisibility;
            case PROJECT: return R.id.projectHeader;
            case PROJECT_NAME: return R.id.txtCurrentProjectName;
            case PROJECT_ABOUT: return R.id.txtCurrentProjectDesc;
            case PROJECT_ROW: return R.id.btnCurrentProject;
            case PROJECT_LIST: return R.id.btnManageProjects;
            case TOOLS: return R.id.annotationsHeader;
            case SNAP: return R.id.snapGuidesSwitch;
            case UNDO: return R.id.btnUndo;
            case UNDO_N: return R.id.txtUndoCount;
            case REDO: return R.id.btnRedo;
            case REDO_N: return R.id.txtRedoCount;
            case PAGES: return R.id.btnPages;
            case PAGES_N: return R.id.txtPageInfo;
            case LAYERS: return R.id.btnLayers;
            case LAYERS_N: return R.id.txtLayerInfo;
            case CLEAR: return R.id.btnClearAll;
            case SELECT: return R.id.btnSelectTool;
            case PEN: return R.id.btnPenTool;
            case ERASER: return R.id.btnEraserTool;
            case TEXT: return R.id.btnTextTool;
            case SHAPE: return R.id.btnShapeTool;
            case RED: return R.id.btnColorRed;
            case BLUE: return R.id.btnColorBlue;
            case GREEN: return R.id.btnColorGreen;
            case YELLOW: return R.id.btnColorYellow;
            case WHITE: return R.id.btnColorWhite;
            case BLACK: return R.id.btnColorBlack;
            case PALETTE: return R.id.btnColorPicker;
            case THIN: return R.id.btnWidthThin;
            case MEDIUM: return R.id.btnWidthMedium;
            case THICK: return R.id.btnWidthThick;
            case EXTRA: return R.id.btnWidthExtraThick;
            case BOARD_NONE: return R.id.btnBoardNone;
            case BOARD_BLACK: return R.id.btnBoardBlack;
            case BOARD_WHITE: return R.id.btnBoardWhite;
            case BAR: return R.id.compactBar;
            case BAR_TIME: return R.id.compactTimer;
            case BAR_RECORD: return R.id.btnCompactRecord;
            case BAR_PAUSE: return R.id.btnCompactPause;
            case BAR_WEBCAM: return R.id.btnCompactWebcam;
            case BAR_TURN: return R.id.btnCompactRotate;
            case BAR_FULL: return R.id.btnCompactExpand;
            default: throw new AssertionError(c);
        }
    }

    final Context app = ins().getTargetContext();
    final int w, h;
    final float dp;
    private View floor;
    /** Touches that fell through the widget to whatever is below it. */
    volatile int fellThrough;
    static final int FLOOR = 0xFF6A7080;

    HoverRig() {
        DisplayMetrics m = new DisplayMetrics();
        ((WindowManager) app.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(m);
        w = m.widthPixels;
        h = m.heightPixels;
        dp = m.density;
    }

    static Instrumentation ins() { return InstrumentationRegistry.getInstrumentation(); }
    static UiAutomation ui() { return ins().getUiAutomation(); }

    // ---- the phone

    static String shell(String cmd) {
        cmd = cc.joycreator.ScreenSize.filter(cmd, cc.joycreator.ScreenSize.emulator(), HoverRig::raw);
        return cmd == null ? "" : raw(cmd);
    }

    private static String raw(String cmd) {
        try (ParcelFileDescriptor p = ui().executeShellCommand(cmd); InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(p)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toString("UTF-8");
        } catch (Exception e) {
            throw new AssertionError(cmd, e);
        }
    }

    /** A flat window under the widget: stands for "another app", counts the touches that reach it, and gives a known colour. */
    void layFloor() {
        main(() -> {
            floor = new View(app);
            floor.setBackgroundColor(FLOOR);
            floor.setOnTouchListener((v, e) -> {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) fellThrough++;
                return true;
            });
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.OPAQUE);
            p.gravity = Gravity.TOP | Gravity.START;
            ((WindowManager) app.getSystemService(Context.WINDOW_SERVICE)).addView(floor, p);
            return null;
        });
    }

    /** On the main thread. */
    /** A picture instead of the plain colour (StoreFanTest). */
    void floorPicture(android.graphics.drawable.Drawable d) { main(() -> { floor.setBackground(d); return null; }); }

    void floorColour(int colour) { if (floor != null) floor.setBackgroundColor(colour); }

    void liftFloor() {
        main(() -> {
            if (floor != null) ((WindowManager) app.getSystemService(Context.WINDOW_SERVICE)).removeViewImmediate(floor);
            floor = null;
            return null;
        });
    }

    void start() {
        main(() -> { OverlayLauncher.start(app); return null; });
        until("the tab shows after the widget starts", 20_000, () -> shown(C.TAB));
        sleep(1200);
    }

    void stop() {
        main(() -> { OverlayLauncher.stop(app); return null; });
        until("the widget is gone after it is put away", 10_000, () -> !AnnotationService.isRunning && find(C.TAB) == null);
        sleep(300);
    }

    // ---- finding

    static <T> T main(Callable<T> c) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            try { return c.call(); } catch (Exception e) { throw new AssertionError(e.toString(), e); }
        }
        AtomicReference<T> r = new AtomicReference<>();
        AtomicReference<Throwable> bad = new AtomicReference<>();
        ins().runOnMainSync(() -> {
            try { r.set(c.call()); } catch (Throwable t) { bad.set(t); }
        });
        if (bad.get() != null) throw new AssertionError(bad.get().toString(), bad.get());
        return r.get();
    }

    static List<View> windows() { return WindowInspector.getGlobalWindowViews(); }

    /** The control wherever it floats, or null. */
    View find(C c) {
        // the panels reuse two of the menu's ids: the menu's own come first
        if (c != C.TAB) {
            for (View menu : allById(id(C.MENU))) {
                View v = main(() -> menu.getRootView().findViewById(id(c)));
                if (v != null) return v;
            }
        }
        return byId(id(c));
    }

    /** Puts the pretend app out of the way (it floats too, so it would cover a full-screen page of ours), or back. */
    void floorAside(boolean aside) {
        main(() -> { floor.setVisibility(aside ? View.GONE : View.VISIBLE); return null; });
        sleep(300);
    }

    static View byId(int id) {
        List<View> a = allById(id);
        return a.isEmpty() ? null : a.get(a.size() - 1);
    }

    static List<View> allById(int id) {
        return main(() -> {
            List<View> out = new ArrayList<>();
            for (View v : windows()) collect(v, id, out);
            return out;
        });
    }

    private static void collect(View v, int id, List<View> out) {
        if (v.getId() == id) out.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collect(((ViewGroup) v).getChildAt(i), id, out);
    }

    static <T extends View> T firstOf(Class<T> k) {
        return main(() -> {
            for (View v : windows()) {
                T t = firstOf(v, k);
                if (t != null) return t;
            }
            return null;
        });
    }

    private static <T extends View> T firstOf(View v, Class<T> k) {
        if (k.isInstance(v)) return k.cast(v);
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                T t = firstOf(((ViewGroup) v).getChildAt(i), k);
                if (t != null) return t;
            }
        }
        return null;
    }

    static boolean shown(View v) { return v != null && v.isAttachedToWindow() && v.isShown() && v.getWidth() > 0 && opaque(v); }
    boolean shown(C c) { return shown(find(c)); }

    /** The closed menu stays in place at alpha 0: a person cannot see it, so it does not count as shown. */
    private static boolean opaque(View v) {
        for (Object p = v; p instanceof View; p = ((View) p).getParent()) if (((View) p).getAlpha() < 0.05f) return false;
        return true;
    }

    /** All of it can be seen: no edge of it is cut off by what it sits in. */
    static boolean whole(View v) {
        if (!shown(v)) return false;
        return main(() -> {
            Rect r = new Rect();
            return v.getGlobalVisibleRect(r) && r.width() >= v.getWidth() - 1 && r.height() >= v.getHeight() - 1;
        });
    }

    /** What the keyboard covers at the bottom, 0 while it is away. */
    static int keyboard(View v) {
        return main(() -> {
            androidx.core.view.WindowInsetsCompat w = androidx.core.view.ViewCompat.getRootWindowInsets(v);
            return w == null || !w.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) ? 0
                    : w.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime()).bottom;
        });
    }

    /** All of it can be seen and nothing of it is under the keyboard. */
    static boolean aboveKeyboard(View v) {
        int end = main(() -> {
            int[] at = new int[2];
            v.getRootView().getLocationOnScreen(at);
            return at[1] + v.getRootView().getHeight();
        });
        return whole(v) && place(v).bottom <= end - keyboard(v);
    }

    /** A box you type in: with the keyboard up, the line being typed and its button are all there. */
    static void typable(String where, View line, View button) {
        until(where + ": the keyboard comes up", 8000, () -> main(() -> {
            androidx.core.view.WindowInsetsCompat w = androidx.core.view.ViewCompat.getRootWindowInsets(line);
            return w != null && w.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime());
        }));
        sleep(1200);        // it slides in and the box moves out of its way
        until(where + ": what you type can be seen above the keyboard", 5000, () -> whole(line));
        until(where + ": its button can be seen above the keyboard", 5000, () -> whole(button));
    }

    static Rect place(View v) {
        if (v == null) throw new AssertionError("LOST: a control the contract names is not there");
        // Not getLocationOnScreen: for a turned view (the visualiser's resize handle) that is a turned corner, beside the view.
        return main(() -> {
            android.graphics.RectF r = new android.graphics.RectF(0, 0, v.getWidth(), v.getHeight());
            View at = v;
            while (true) {
                at.getMatrix().mapRect(r);
                if (!(at.getParent() instanceof View)) break;
                View up = (View) at.getParent();
                r.offset(at.getLeft() - up.getScrollX(), at.getTop() - up.getScrollY());
                at = up;
            }
            int[] root = new int[2];
            at.getLocationOnScreen(root);
            r.offset(root[0], root[1]);
            Rect out = new Rect();
            r.round(out);
            return out;
        });
    }

    Rect place(C c) {
        View v = find(c);
        if (v == null) throw new AssertionError("LOST: " + c + " is not there");
        return place(v);
    }

    String words(C c) { return words(find(c)); }

    /** What it says; a button of the fan says it in its label ("Webcam: On"). */
    static String words(View v) {
        if (v == null) return null;
        if (v instanceof TextView) return ((TextView) v).getText().toString();
        String s = String.valueOf(v.getContentDescription());
        return s.substring(s.indexOf(": ") < 0 ? 0 : s.indexOf(": ") + 2);
    }

    interface Is { boolean ok() throws Exception; }

    static void until(String what, long ms, Is is) {
        long end = SystemClock.uptimeMillis() + ms;
        Throwable last;
        do {
            last = null;
            try {
                if (is.ok()) return;
            } catch (Throwable t) { last = t; }
            sleep(100);
        } while (SystemClock.uptimeMillis() < end);
        throw new AssertionError("LOST: " + what + (last == null ? "" : " (" + last + ")"));
    }

    static void sleep(long ms) { SystemClock.sleep(ms); }

    // ---- touching

    static void event(long down, int action, float x, float y) { event(down, SystemClock.uptimeMillis(), action, x, y, true); }

    private static void event(long down, long at, int action, float x, float y, boolean wait) {
        MotionEvent e = MotionEvent.obtain(down, at, action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        if (!ui().injectInputEvent(e, wait)) refused++;
        e.recycle();
    }

    /** Touches the phone would not take. */
    static volatile int refused;

    /** Taps; on a real phone that did not answer it says what the phone was doing, and taps once more as the shell does. */
    static void tapTwice(View v, BooleanSupplier answered) {
        tap(v);
        for (int i = 0; i < 20 && !answered.getAsBoolean(); i++) sleep(100);
        if (answered.getAsBoolean() || Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish")) return;
        Rect r = place(v);
        android.util.Log.w("PhoneTouch", name(v) + " at " + r.toShortString() + " did not answer; refused " + refused
                + " | " + shell("dumpsys power").replaceAll("(?s).*?(mWakefulness=\\w+).*", "$1")
                + " | " + shell("dumpsys window").replaceAll("(?s).*?(mCurrentFocus=[^\\n]*).*", "$1"));
        shell("input tap " + r.centerX() + " " + r.centerY());
        sleep(800);
        android.util.Log.w("PhoneTouch", "the shell's tap " + (answered.getAsBoolean() ? "worked" : "did not work either"));
    }

    /** A tap whose finger is already up when a stalled screen gets to it: an emulator drawing 1 picture a second made holds of taps. */
    static void quickTap(float x, float y) {
        long t = SystemClock.uptimeMillis();
        for (int a : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent e = MotionEvent.obtain(t, t + (a == MotionEvent.ACTION_UP ? 40 : 0), a, x, y, 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            ui().injectInputEvent(e, false);
            e.recycle();
        }
        main(() -> null);
        sleep(600);
    }

    /** 50 ms of finger by the touches' own times, not waiting for the app between them: a busy app would make a hold of it. */
    static void tapAt(float x, float y) {
        long t = SystemClock.uptimeMillis();
        event(t, t, MotionEvent.ACTION_DOWN, x, y, false);
        sleep(Math.max(0, t + 50 - SystemClock.uptimeMillis()));
        long sent = SystemClock.uptimeMillis();
        event(t, t + 50, MotionEvent.ACTION_UP, x, y, true);
        FingerTime.line("HoverRig tap", t, t + 50, t, sent, SystemClock.uptimeMillis());
        sleep(350);
    }

    /** Where it is once it has stopped moving: the keyboard slides a box up while a test reaches for its button. */
    static Rect settled(View v) {
        Rect was = place(v);
        for (int same = 0, i = 0; same < 3 && i < 40; i++) {
            sleep(150);
            Rect is = place(v);
            same = is.equals(was) ? same + 1 : 0;
            was = is;
        }
        return was;
    }

    /** A short swipe sent in one go, for a control that may leave while a stalled screen works through a slow one. */
    static void quickDrag(float x0, float y0, float x1, float y1) {
        long t = SystemClock.uptimeMillis();
        for (int i = 0; i <= 5; i++) {
            float k = Math.min(i, 4) / 4f;
            MotionEvent e = MotionEvent.obtain(t, t + i * 40, i == 0 ? MotionEvent.ACTION_DOWN : i == 5 ? MotionEvent.ACTION_UP
                    : MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * k, y0 + (y1 - y0) * k, 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            ui().injectInputEvent(e, false);
            e.recycle();
        }
        main(() -> null);
        sleep(600);
    }

    /**
     * A finger that lifts {@code lifted} ms after it came down, by its own clock, at another place if it moved. With
     * {@code busy} the app's main thread stands still that long between the touch and the lift, as it does under load.
     */
    static void finger(float x0, float y0, float x1, float y1, long lifted, long busy) {
        long t = SystemClock.uptimeMillis();
        event(t, t, MotionEvent.ACTION_DOWN, x0, y0, true);
        if (busy > 0) {
            java.util.concurrent.CountDownLatch stands = new java.util.concurrent.CountDownLatch(1);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> { stands.countDown(); SystemClock.sleep(busy); });
            try { stands.await(); } catch (InterruptedException e) { throw new AssertionError(e); }
        } else {
            sleep(Math.max(0, t + lifted - SystemClock.uptimeMillis()));
        }
        if (x0 != x1 || y0 != y1) event(t, t + lifted / 2, MotionEvent.ACTION_MOVE, x1, y1, false);
        event(t, t + lifted, MotionEvent.ACTION_UP, x1, y1, false);
        sleep(busy);
        main(() -> null);
        sleep(600);
    }

    static void tap(View v) {
        if (v == null) throw new AssertionError("LOST: the control to tap is not there");
        main(() -> v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true));
        sleep(200);
        Rect r = settled(v);
        DisplayMetrics m = new DisplayMetrics();
        ((WindowManager) v.getContext().getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(m);
        if (!shown(v) || !new Rect(0, 0, m.widthPixels, m.heightPixels).contains(r.centerX(), r.centerY())) {
            throw new AssertionError("LOST: " + name(v) + " cannot be reached: " + r.toShortString() + " shown=" + shown(v));
        }
        tapAt(r.centerX(), r.centerY());
    }

    static String name(View v) {
        try { return v.getResources().getResourceEntryName(v.getId()); } catch (Exception e) { return v.getClass().getSimpleName(); }
    }

    static void drag(float x0, float y0, float x1, float y1) { drag(x0, y0, x1, y1, 0); }

    /** A finger down, {@code hold} ms still, then along the line, a short rest, then up. */
    static void drag(float x0, float y0, float x1, float y1, long hold) {
        long t = SystemClock.uptimeMillis();
        event(t, MotionEvent.ACTION_DOWN, x0, y0);
        sleep(hold);
        for (int i = 1; i <= 24; i++) {
            event(t, MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 24f, y0 + (y1 - y0) * i / 24f);
            sleep(12);
        }
        sleep(60);
        event(t, MotionEvent.ACTION_UP, x1, y1);
        sleep(500);
    }

    /** Moves the tab. The fan's tab is held first: a quick pull out of it opens the fan. */
    void dragTab(float x, float y) {
        Rect r = place(C.TAB);
        drag(r.exactCenterX(), r.exactCenterY(), x, y, fan ? 450 : 0);
    }

    // ---- the menu

    boolean menuOpen() { return shown(C.MENU) || shown(C.BAR); }

    void openMenu() {
        if (!menuOpen()) tapTwice(find(C.TAB), this::menuOpen);
        until("a tap on the tab opens the menu", 4000, this::menuOpen);
        sleep(500);
    }

    void closeMenu() {
        if (menuOpen()) tap(find(C.TAB));
        until("a tap on the tab closes the menu", 4000, () -> !menuOpen());
        sleep(400);
    }

    /** Opens the menu and the section the control lives in, then taps it. */
    void press(C c) {
        openMenu();
        open(c);
        tap(find(c));
    }

    void open(C c) {
        if (shown(c)) return;
        if (fan) { openFan(c); return; }
        if (c.ordinal() >= C.SNAP.ordinal() && c.ordinal() <= C.BOARD_WHITE.ordinal()) tap(find(C.TOOLS));
        else if (c == C.PROJECT_NAME || c == C.PROJECT_ROW || c == C.PROJECT_ABOUT || c == C.PROJECT_LIST) tap(find(C.PROJECT));
        until(c + " is in its section", 3000, () -> shown(c));
    }

    /** In the fan a control is on the ring, or on one of its cards. */
    private void openFan(C c) {
        if (!shown(byId(R.id.fan_draw))) {      // a card is up
            closeMenu();
            openMenu();
        }
        if (!shown(c)) {
            boolean drawing = firstOf(AnnotationView.class).isEnabled();
            boolean project = c == C.PROJECT_NAME || c == C.PROJECT_ABOUT || c == C.PROJECT_ROW || c == C.PROJECT_LIST || c == C.COMPACT;
            if (c == C.THIN || c == C.MEDIUM || c == C.THICK || c == C.EXTRA) tap(byId(R.id.fan_width));
            else tap(byId(drawing ? R.id.fan_more : R.id.fan_drawings));
            if (drawing && project) tap(byId(R.id.fan_to_drawings));
        }
        until(c + " is on the ring or on its card", 3000, () -> shown(c));
    }

    void drawingOn() {
        press(C.ANNOTATE);
        until("drawing switches on", 3000, () -> firstOf(AnnotationView.class).isEnabled());
    }

    /** One straight stroke with a finger (fractions of the screen); the menu is closed first so nothing is in the way. */
    void stroke(float x0, float y0, float x1, float y1) {
        closeMenu();
        drag(x0 * w, y0 * h, x1 * w, y1 * h);
    }

    // ---- what is drawn

    AnnotationState state() { return firstOf(AnnotationView.class).getState(); }

    /** What is on the page now (undone and cleared things left out). */
    List<AnnotationObject> things() {
        return main(() -> {
            List<AnnotationObject> out = new ArrayList<>();
            for (AnnotationLayer l : liveLayers()) for (AnnotationObject o : l.getObjects()) if (!o.isDeleted()) out.add(o);
            return out;
        });
    }

    List<AnnotationLayer> liveLayers() {
        List<AnnotationLayer> out = new ArrayList<>();
        AnnotationView v = null;
        for (View win : windows()) if (v == null) v = firstOf(win, AnnotationView.class);
        if (v != null) for (AnnotationLayer l : v.getState().getActivePage().getLayers()) if (!l.isDeleted()) out.add(l);
        return out;
    }

    // ---- looking

    static Bitmap screen() {
        sleep(300);
        return ui().takeScreenshot().copy(Bitmap.Config.ARGB_8888, false);
    }

    /** Is the screen this colour at (fractions of the screen)? */
    boolean colourAt(int want, float fx, float fy) { return near(screen().getPixel((int) (fx * w), (int) (fy * h)), want); }

    static boolean near(int a, int b) {
        return Math.abs(Color.red(a) - Color.red(b)) < 40 && Math.abs(Color.green(a) - Color.green(b)) < 40
                && Math.abs(Color.blue(a) - Color.blue(b)) < 40;
    }

    /**
     * Every line of words in the front window stands out from what is behind it, measured on the screen: the commonest colour
     * in its place is the paper, the one furthest from it the ink, and they must differ by 3 to 1.
     */
    void readable(String where) {
        sleep(900);             // the box has finished arriving
        List<TextView> all = new ArrayList<>();
        main(() -> {         // newest first; a box's own see-through page counts as a window but says nothing
            List<View> w = windows();
            for (int i = w.size() - 1; i >= 0 && all.isEmpty(); i--) words(w.get(i), all);
            return null;
        });
        if (all.isEmpty()) throw new AssertionError(where + ": no words in the front window");
        Bitmap b = null;
        List<Rect> at = null;
        for (int i = 0; i < 12 && b == null; i++) {     // a picture of a box that is not on the move
            List<Rect> was = places(all);
            Bitmap now = screen();
            at = places(all);
            if (at.equals(was)) b = now;
            else sleep(300);
        }
        if (b == null) throw new AssertionError(where + ": the box never came to rest");
        for (int i = 0; i < all.size(); i++) {
            TextView t = all.get(i);
            Rect r = at.get(i);
            if (!r.intersect(0, 0, b.getWidth(), b.getHeight()) || r.width() < 8 || r.height() < 8) continue;
            java.util.Map<Integer, Integer> n = new java.util.HashMap<>();
            for (int y = r.top; y < r.bottom; y += 2) for (int x = r.left; x < r.right; x++) n.merge(b.getPixel(x, y) & 0xFFF8F8F8, 1, Integer::sum);
            int paper = java.util.Collections.max(n.entrySet(), java.util.Map.Entry.comparingByValue()).getKey();
            double best = 0;
            for (java.util.Map.Entry<Integer, Integer> e : n.entrySet()) if (e.getValue() > 3) best = Math.max(best, contrast(e.getKey(), paper));
            if (best < 3) throw new AssertionError(where + ": cannot be read: \"" + t.getText() + "\" " + String.format(java.util.Locale.US, "%.1f", best) + " to 1");
        }
    }

    private static List<Rect> places(List<TextView> all) {
        List<Rect> out = new ArrayList<>();
        for (TextView t : all) out.add(place(t));
        return out;
    }

    private static double contrast(int a, int b) {
        double x = Color.luminance(a), y = Color.luminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static void words(View v, List<TextView> out) {
        if (!v.isShown()) return;
        if (v instanceof TextView && ((TextView) v).getText().length() > 0) out.add((TextView) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) words(((ViewGroup) v).getChildAt(i), out);
    }

    /** How many pixels thick the colour is, straight down through a sideways stroke. */
    int thickness(int want, float fx, float fy) {
        Bitmap b = screen();
        int n = 0, x = (int) (fx * w);
        for (int y = (int) (fy * h) - 80; y < fy * h + 80; y++) if (near(b.getPixel(x, y), want)) n++;
        return n;
    }

    /** The picture goes where avatar-emulator.yml already collects them. */
    void shot(String name) {
        try {
            File d = new File(app.getFilesDir(), "avatar-emu/hover");
            d.mkdirs();
            try (FileOutputStream o = new FileOutputStream(new File(d, name + ".png"))) {
                screen().compress(Bitmap.CompressFormat.PNG, 100, o);
            }
        } catch (Exception e) {
            throw new AssertionError(name, e);
        }
    }
}
