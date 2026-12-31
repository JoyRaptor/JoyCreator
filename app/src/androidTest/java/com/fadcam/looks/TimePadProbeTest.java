package com.fadcam.looks;

import android.graphics.Rect;
import android.text.InputType;
import android.text.method.KeyListener;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** A probe, not to land: what each number pad offers, and what its keys type into a box with our filter and into one without. */
@RunWith(AndroidJUnit4.class)
public final class TimePadProbeTest {
    private static KeyListener ours(int pad) throws Exception {
        java.lang.reflect.Constructor<?> c = Class.forName("com.fadcam.ui.faditor.util.TimeKeys").getDeclaredConstructor(int.class);
        c.setAccessible(true);
        return (KeyListener) c.newInstance(pad);
    }

    private static void told(StringBuilder s, AccessibilityNodeInfo n) {
        if (n == null) return;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        if (n.getText() != null || n.getContentDescription() != null) s.append(n.getText()).append('|').append(n.getContentDescription()).append('@').append(r.centerX()).append(',').append(r.centerY()).append("  ");
        for (int i = 0; i < n.getChildCount(); i++) told(s, n.getChild(i));
    }

    @Test public void pads() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-pads")) {
            h.open(StateWalkMaskHand.film("pads", 3000));
            android.app.UiAutomation ui = Look.ins().getUiAutomation();
            android.accessibilityservice.AccessibilityServiceInfo info = ui.getServiceInfo();
            info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            ui.setServiceInfo(info);
            int[] kinds = {InputType.TYPE_CLASS_DATETIME, InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME,
                    InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, InputType.TYPE_CLASS_PHONE};
            String[] names = {"datetime", "time", "decimal", "phone"};
            for (int k = 0; k < kinds.length; k++) for (boolean ours : new boolean[]{false, true}) {
                String name = names[k] + (ours ? "-ours" : "-androids");
                EditText[] box = {null};
                android.app.Dialog[] d = {null};
                KeyListener keys = ours ? ours(kinds[k]) : null;
                int kind = kinds[k];
                Look.main(() -> {
                    box[0] = new EditText(h.a);
                    box[0].setInputType(kind);
                    if (keys != null) box[0].setKeyListener(keys);
                    d[0] = new android.app.AlertDialog.Builder(h.a).setTitle(name).setView(box[0]).create();
                    d[0].getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
                    d[0].show();
                    box[0].requestFocus();
                });
                Look.sleep(1500);
                h.look.tap(box[0]);
                Look.sleep(3000);
                h.look.shot(name);
                StringBuilder s = new StringBuilder();
                Rect at = new Rect();
                for (AccessibilityWindowInfo w : ui.getWindows()) if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) { w.getBoundsInScreen(at); told(s, w.getRoot()); }
                h.look.info(name + ": the pad stands at " + at + ": " + s);
                // The places of the keys, from the picture of the emulator's pad (1080 x 2280): 1, the key left of 0, 0, 1, the key right of 0, 2.
                float[][] keyAt = {{139, 1661}, {139, 2072}, {406, 2072}, {139, 1661}, {673, 2072}, {406, 1661}};
                for (float[] p : keyAt) {
                    Look.tapAt(p[0], p[1]);
                    Look.sleep(1500);
                    h.look.info(name + ": a tap at " + p[0] + "," + p[1] + " makes it \"" + box[0].getText() + "\"");
                }
                Look.main(() -> box[0].setText("1"));
                Look.sleep(600);
                Look.tapAt(139, 2072);
                Look.sleep(150);
                Look.tapAt(139, 2072);
                Look.sleep(1500);
                h.look.info(name + ": the key left of 0 twice, quickly: \"" + box[0].getText() + "\"");
                h.look.shot(name + "-typed");
                Look.main(() -> d[0].dismiss());
                Look.sleep(1500);
            }
            h.end();
        }
    }
}
