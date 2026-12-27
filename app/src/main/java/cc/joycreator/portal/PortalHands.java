package cc.joycreator.portal;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.Path;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.util.ArrayList;
import java.util.List;

/**
 * The hands of the owner's computer on this phone: taps, drags, the wheel, a few keys and typing. The owner turns it on
 * in Android's own accessibility settings. It works only while the screen is shown ({@link PortalShow#hand}). It reads
 * nothing but the field it types into, and keeps and logs nothing of that.
 */
public final class PortalHands extends AccessibilityService {

    // The same numbers as `hand` in portal/crates/android/src/show.rs.
    static final int TO = 0;
    static final int MOVE = 1;
    static final int BUTTON = 2;
    static final int SCROLL = 3;
    static final int KEY = 4;
    static final int TEXT = 5;
    static final int LET_GO = 6;

    @Nullable private static volatile PortalHands live;

    private final Handler main = new Handler(Looper.getMainLooper());
    // All of these: the main thread's own.
    private float x;
    private float y;
    /** The finger: wanted down, really down, and a piece of its way under way. */
    private boolean down;
    private boolean touching;
    private boolean busy;
    private float atX;
    private float atY;
    private long pieceFrom;
    private final List<float[]> way = new ArrayList<>();
    /** A tap that came while the one before still ran. */
    private final List<float[]> taps = new ArrayList<>();
    @Nullable private GestureDescription.StrokeDescription stroke;
    private float wheelX;
    private float wheelY;
    private boolean ctrl;
    private int secretField;
    private final StringBuilder secret = new StringBuilder();

    @Nullable static PortalHands live() {
        return live;
    }

    @Override protected void onServiceConnected() {
        live = this;
        PortalShowService.look(this);
    }

    @Override public boolean onUnbind(android.content.Intent intent) {
        live = null;
        PortalShowService.look(this);
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        live = null;
        super.onDestroy();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override public void onInterrupt() { }

    /** Any thread; in order. */
    void hand(int kind, int a, int b, String text) {
        main.post(() -> {
            try {
                one(kind, a, b, text);
            } catch (RuntimeException e) {
                FLog.w("Portal", "a touch was not made: " + e.getClass().getSimpleName());
            }
        });
    }

    private void one(int kind, int a, int b, String text) {
        switch (kind) {
            case TO: go(a, b); break;
            case MOVE: go(x + a, y + b); break;
            case BUTTON: button(a, b != 0); break;
            case SCROLL: wheel(a, b); break;
            case KEY: key(a, b != 0); break;
            case TEXT: type(text); break;
            case LET_GO:
                ctrl = false;
                if (down) button(1, false);
                break;
            default: break;
        }
    }

    private void go(float toX, float toY) {
        int[] s = PortalShowCam.screen((DisplayManager) getSystemService(Context.DISPLAY_SERVICE));
        x = Math.max(0, Math.min(s[0] - 1, toX));
        y = Math.max(0, Math.min(s[1] - 1, toY));
        if (down) {
            way.add(new float[] {x, y});
            piece();
        }
    }

    private void button(int which, boolean press) {
        if (which == 1) {
            if (press == down) return;
            down = press;
            if (press && (touching || busy)) taps.add(new float[] {x, y});
            else if (press) {
                way.clear();
                atX = x;
                atY = y;
            }
            piece();
        } else if (press && (which == 2 || which == 4)) {
            performGlobalAction(GLOBAL_ACTION_BACK);
        } else if (press && which == 3) {
            performGlobalAction(GLOBAL_ACTION_HOME);
        }
    }

    /** The next piece of the finger's way, so that a drag is followed while it is made. */
    private void piece() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || busy) return;
        boolean up = !down || !taps.isEmpty();
        if (!touching) {
            if (!taps.isEmpty()) {
                float[] t = taps.remove(0);
                atX = t[0];
                atY = t[1];
                way.clear();
                // It has been let go already if the button is up now.
                begin(!down && taps.isEmpty() || !taps.isEmpty());
            } else if (down) {
                begin(false);
            }
            return;
        }
        if (up || !way.isEmpty()) carryOn(up);
    }

    @TargetApi(Build.VERSION_CODES.O)
    private void begin(boolean whole) {
        Path p = new Path();
        p.moveTo(atX, atY);
        stroke = new GestureDescription.StrokeDescription(p, 0, whole ? 40 : 10, !whole);
        send(!whole);
    }

    @TargetApi(Build.VERSION_CODES.O)
    private void carryOn(boolean up) {
        Path p = new Path();
        p.moveTo(atX, atY);
        for (float[] q : way) {
            p.lineTo(q[0], q[1]);
            atX = q[0];
            atY = q[1];
        }
        way.clear();
        if (stroke == null) return;
        long took = SystemClock.uptimeMillis() - pieceFrom;
        stroke = stroke.continueStroke(p, 0, Math.max(10, Math.min(40, took)), !up);
        send(!up);
    }

    @TargetApi(Build.VERSION_CODES.O)
    private void send(boolean stays) {
        busy = true;
        pieceFrom = SystemClock.uptimeMillis();
        boolean sent = dispatchGesture(new GestureDescription.Builder().addStroke(stroke).build(),
                new GestureResultCallback() {
                    @Override public void onCompleted(GestureDescription g) {
                        busy = false;
                        touching = stays;
                        after();
                    }

                    @Override public void onCancelled(GestureDescription g) {
                        // The owner's own finger came down: his counts.
                        lost();
                    }
                }, main);
        if (!sent) lost();
    }

    private void lost() {
        busy = false;
        touching = false;
        down = false;
        way.clear();
        taps.clear();
    }

    private void after() {
        piece();
        if (!busy && !touching) roll();
    }

    /** 120 is one notch; the finger goes a sixth of an inch and a bit for it. */
    private void wheel(int dx, int dy) {
        float notch = getResources().getDisplayMetrics().density * 72;
        wheelX -= dx / 120f * notch;
        wheelY += dy / 120f * notch;
        roll();
    }

    private void roll() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || busy || touching || down) return;
        boolean across = Math.abs(wheelX) > Math.abs(wheelY);
        float by = across ? wheelX : wheelY;
        if (Math.abs(by) < 8) return;
        int[] s = PortalShowCam.screen((DisplayManager) getSystemService(Context.DISPLAY_SERVICE));
        float[] q = PortalShowRules.swipe(across ? x : y, by, across ? s[0] : s[1]);
        if (across) wheelX = 0;
        else wheelY = 0;
        Path p = new Path();
        p.moveTo(across ? q[0] : x, across ? y : q[0]);
        p.lineTo(across ? q[1] : x, across ? y : q[1]);
        stroke = new GestureDescription.StrokeDescription(p, 0, 90);
        send(false);
    }

    /** By USB number. */
    private void key(int usage, boolean press) {
        if (usage == 224 || usage == 228) {
            ctrl = press;
            return;
        }
        if (!press) return;
        switch (usage) {
            case 41: performGlobalAction(GLOBAL_ACTION_BACK); return;
            case 227: case 231: performGlobalAction(GLOBAL_ACTION_HOME); return;
            case 101: performGlobalAction(GLOBAL_ACTION_RECENTS); return;
            case 42: erase(false); return;
            case 76: erase(true); return;
            case 40: case 88: enter(); return;
            case 80: step(false); return;
            case 79: step(true); return;
            default: break;
        }
        if (!ctrl) return;
        AccessibilityNodeInfo f = field();
        if (f == null) return;
        if (usage == 25) f.performAction(AccessibilityNodeInfo.ACTION_PASTE);
        if (usage == 6) f.performAction(AccessibilityNodeInfo.ACTION_COPY);
        if (usage == 27) f.performAction(AccessibilityNodeInfo.ACTION_CUT);
        if (usage == 4) select(f, 0, text(f).length());
    }

    @Nullable private AccessibilityNodeInfo field() {
        AccessibilityNodeInfo f = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        return f != null && f.isEditable() ? f : null;
    }

    private static String text(AccessibilityNodeInfo f) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && f.isShowingHintText()) return "";
        return f.getText() == null ? "" : f.getText().toString();
    }

    private static void select(AccessibilityNodeInfo f, int from, int to) {
        Bundle b = new Bundle();
        b.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, from);
        b.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, to);
        f.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, b);
    }

    private static void put(AccessibilityNodeInfo f, String text) {
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
    }

    /** A secret field shows only dots: what was typed since it was entered is all that can be known. */
    private StringBuilder secretOf(AccessibilityNodeInfo f) {
        if (secretField != f.hashCode() || text(f).isEmpty()) secret.setLength(0);
        secretField = f.hashCode();
        return secret;
    }

    private void type(String more) {
        AccessibilityNodeInfo f = field();
        if (f == null || more.isEmpty()) return;
        if (f.isPassword()) {
            put(f, secretOf(f).append(more).toString());
            return;
        }
        int[] cursor = new int[1];
        put(f, PortalShowRules.typed(text(f), f.getTextSelectionStart(), f.getTextSelectionEnd(), more, cursor));
        select(f, cursor[0], cursor[0]);
    }

    private void erase(boolean forward) {
        AccessibilityNodeInfo f = field();
        if (f == null) return;
        if (f.isPassword()) {
            StringBuilder s = secretOf(f);
            if (s.length() > 0) s.setLength(s.length() - 1);
            put(f, s.toString());
            return;
        }
        int[] cursor = new int[1];
        put(f, PortalShowRules.erased(text(f), f.getTextSelectionStart(), f.getTextSelectionEnd(), forward, cursor));
        select(f, cursor[0], cursor[0]);
    }

    private void step(boolean right) {
        AccessibilityNodeInfo f = field();
        if (f == null) return;
        String t = text(f);
        int at = f.getTextSelectionEnd();
        if (at < 0 || at > t.length()) at = t.length();
        int to = right ? at < t.length() ? t.offsetByCodePoints(at, 1) : at : at > 0 ? t.offsetByCodePoints(at, -1) : at;
        select(f, to, to);
    }

    private void enter() {
        AccessibilityNodeInfo f = field();
        if (f == null) return;
        if (f.isMultiLine()) type("\n");
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            f.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
        }
    }
}
