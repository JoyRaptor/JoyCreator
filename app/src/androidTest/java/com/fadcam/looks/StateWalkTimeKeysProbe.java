package com.fadcam.looks;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.Handler;
import android.os.SystemClock;
import android.text.InputType;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashMap;
import java.util.Map;

/** Scratch, not to land: does the time box put fast keys in the wrong order, or does a plain box do the same? */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTimeKeysProbe {
    private static final String KEYS = "0:01.2";
    private static final int ROUNDS = 10;
    private StateWalkMaskHand h;

    private static void find(AccessibilityNodeInfo n, Map<Character, Rect> to) {
        if (n == null) return;
        String says = String.valueOf(n.getContentDescription());
        char c = says.equals("Colon") ? ':' : says.length() == 1 ? says.charAt(0) : 0;
        if (c != 0 && KEYS.indexOf(c) >= 0) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            if (!r.isEmpty()) to.put(c, r);
        }
        for (int i = 0; i < n.getChildCount(); i++) find(n.getChild(i), to);
    }

    private Map<Character, Rect> pad() {
        for (int i = 0; i < 60; i++) {
            Map<Character, Rect> at = new HashMap<>();
            for (AccessibilityWindowInfo w : Look.ins().getUiAutomation().getWindows()) {
                if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) find(w.getRoot(), at);
            }
            if (at.size() == 5) return at;
            Look.sleep(300);
        }
        throw new AssertionError("no number pad");
    }

    private EditText ours() {
        String says = Look.app().getString(R.string.studio_ui_m_ss);
        return (EditText) h.look.waitFor("the box", v -> v instanceof EditText && v.isShown() && says.contentEquals(String.valueOf(((EditText) v).getHint())), 8000);
    }

    /** One way of typing, ten times. {@code held}: the app's main thread is kept busy this long at a time, as on a slow machine. */
    private void rounds(String name, EditText e, Map<Character, Rect> pad, boolean over, long wait, long held) {
        Handler main = new Handler(android.os.Looper.getMainLooper());
        int right = 0, swapped = 0, other = 0;
        StringBuilder wrong = new StringBuilder();
        for (int r = 0; r < ROUNDS; r++) {
            Look.main(() -> {
                e.setText(over ? "0:03" : "");
                e.requestFocus();
                if (over) e.selectAll();
            });
            Look.sleep(500);
            boolean[] on = {held > 0};
            if (held > 0) main.post(new Runnable() {
                @Override public void run() {
                    if (!on[0]) return;
                    SystemClock.sleep(held);
                    main.postDelayed(this, 20);
                }
            });
            for (char c : KEYS.toCharArray()) {
                Rect k = pad.get(c);
                Look.tapAt(k.exactCenterX(), k.exactCenterY());
                if (wait > 0) Look.sleep(wait);
            }
            String is = "";
            for (int i = 0; i < 25 && !KEYS.equals(is); i++) { Look.sleep(200); is = e.getText().toString(); }
            on[0] = false;
            Look.main(() -> { });
            if (KEYS.equals(is)) { right++; continue; }
            char[] a = is.toCharArray(), b = KEYS.toCharArray();
            java.util.Arrays.sort(a);
            java.util.Arrays.sort(b);
            if (java.util.Arrays.equals(a, b)) swapped++; else other++;
            wrong.append(" \"").append(is).append('"');
        }
        h.look.info("PROBE " + name + (over ? ", typed over" : ", cleared") + ", " + wait + " ms between, main held " + held + " ms: right " + right
                + ", wrong order " + swapped + ", otherwise wrong " + other + wrong);
    }

    private void all(String name, boolean plain, boolean over) throws Exception {
        UiAutomation ui = Look.ins().getUiAutomation();
        AccessibilityServiceInfo info = ui.getServiceInfo();
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        ui.setServiceInfo(info);
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-time-keys-" + name)) {
            h = hand;
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            h.open(StateWalkShapeHand.films("time keys", "A4000 B2000"));
            h.letGo();
            h.playhead(3000);
            h.look.tap((android.view.View) Look.get(h.a, "timeCurrent"));
            EditText[] box = {ours()};
            if (plain) Look.main(() -> {
                ViewGroup wrap = (ViewGroup) box[0].getParent();
                EditText p = new EditText(h.a);
                p.setRawInputType(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);   // the same pad, Android's own listener for any text
                wrap.removeAllViews();
                wrap.addView(p);
                box[0] = p;
            });
            Look.sleep(1000);
            h.look.tap(box[0]);
            Look.sleep(2000);
            Map<Character, Rect> pad = pad();
            Look.sleep(1500);
            pad.putAll(pad());
            h.look.info("PROBE " + name + ": listener " + box[0].getKeyListener().getClass().getSimpleName());
            rounds(name, box[0], pad, over, 0, 0);
            rounds(name, box[0], pad, over, 150, 0);
            rounds(name, box[0], pad, over, 150, 700);
            h.look.shot("end");
            for (int i = 0; i < 4 && box[0].isShown(); i++) { Look.back(); Look.sleep(1200); }
            h.end();
        }
    }

    @Test public void oursCleared() throws Exception { all("ours-cleared", false, false); }
    @Test public void plainCleared() throws Exception { all("plain-cleared", true, false); }
    @Test public void oursTypedOver() throws Exception { all("ours-over", false, true); }
    @Test public void plainTypedOver() throws Exception { all("plain-over", true, true); }
}