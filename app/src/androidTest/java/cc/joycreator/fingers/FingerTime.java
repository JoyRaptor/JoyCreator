package cc.joycreator.fingers;

import android.app.Activity;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.Window;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/**
 * A test's finger bears the times a real one would have, however late its touches are sent or taken. That would hide a slow app,
 * so each tap leaves one line in the log under {@code FingerTime}: the finger's time, when it was sent, when it came through. Never a red.
 *
 * <p>Where a tap is sent waiting for the app, the rig knows by itself when it came through ({@link #line}). Where nobody waits (two
 * taps), an object of this class stands before the screen in front and notes it; every touch goes on as before.</p>
 */
public final class FingerTime {
    private static final String TAG = "FingerTime";

    private static final class Tap {
        long down, lift, sentDown, sentLift;
        volatile long through;
    }

    private final String rig;
    private final List<Tap> taps = new ArrayList<>();       // guarded by itself
    private Window window;
    private Window.Callback was, mine;

    /** To be made before the finger comes down: it waits for the app once. */
    public FingerTime(String rig) {
        this.rig = rig;
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) window = a.getWindow();
            if (window == null || window.getCallback() == null) { window = null; return; }
            Window.Callback app = was = window.getCallback();
            mine = (Window.Callback) Proxy.newProxyInstance(FingerTime.class.getClassLoader(), new Class<?>[]{Window.Callback.class}, (me, m, with) -> {
                try {
                    return m.invoke(app, with);
                } catch (InvocationTargetException e) {
                    throw e.getCause();
                } finally {
                    if (m.getName().equals("dispatchTouchEvent")) came((MotionEvent) with[0]);
                }
            });
            window.setCallback(mine);
        });
    }

    private void came(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_UP) return;
        synchronized (taps) {
            for (Tap t : taps) if (t.down == e.getDownTime()) t.through = SystemClock.uptimeMillis();
        }
    }

    /** Said right before a press or a lift is sent. */
    public void sending(MotionEvent e) {
        long now = SystemClock.uptimeMillis();
        synchronized (taps) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                Tap t = new Tap();
                t.down = e.getDownTime();
                t.sentDown = now;
                taps.add(t);
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                for (Tap t : taps) if (t.down == e.getDownTime()) { t.lift = e.getEventTime(); t.sentLift = now; }
            }
        }
    }

    /** After the last lift: waits up to five seconds for the taps to come through, writes their lines, and stands aside. */
    public void done() {
        for (int i = 0; i < 250 && window != null && waiting(); i++) SystemClock.sleep(20);
        if (window != null) InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> { if (window.getCallback() == mine) window.setCallback(was); });
        synchronized (taps) {
            for (Tap t : taps) line(rig, t.down, t.lift, t.sentDown, t.sentLift, t.through);
        }
    }

    private boolean waiting() {
        synchronized (taps) {
            for (Tap t : taps) if (t.through == 0) return true;
        }
        return false;
    }

    /** One tap's line; {@code through} is when the app was done with its lift, 0 when that was not seen. */
    public static void line(String rig, long down, long lift, long sentDown, long sentLift, long through) {
        Log.i(TAG, rig + ": finger down at " + down + ", up " + (lift - down) + " ms later; sent " + (sentDown - down) + " and " + (sentLift - lift)
                + " ms late; " + (through == 0 ? "not seen to come through the screen in front" : "through the app " + (through - lift) + " ms after the lift"));
    }
}
