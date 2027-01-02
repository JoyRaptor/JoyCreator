package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.drag;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.tapAt;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static com.fadcam.fadrec.ui.HoverRig.whole;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.service.notification.StatusBarNotification;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;

import androidx.cardview.widget.CardView;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.capture.LensRow;
import com.fadcam.vislab.overlay.VisOverlayService;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;


/** The hover widget's contract: the webcam bubble and the floating visualiser. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class HoverBubbleTest extends HoverCase {

    // ---- the webcam

    private void webcam() {
        rig.app.startForegroundService(new Intent(rig.app, FloatingWebcamService.class));
        until("the bubble comes up", 10_000, () -> shown(byId(R.id.webcamRoot)));
        sleep(2500);
    }

    private Rect bubble() { return place(byId(R.id.webcamRoot)); }

    private SharedPreferences saved() { return rig.app.getSharedPreferences("floating_webcam_prefs", 0); }

    private void buttons() {
        if (shown(byId(R.id.webcamControls))) return;
        Rect b = bubble();
        for (int i = 0; i < 4 && !shown(byId(R.id.webcamControls)); i++) {
            HoverRig.quickTap(b.exactCenterX(), b.top + b.height() * 0.7f);
            for (int w = 0; w < 10 && !shown(byId(R.id.webcamControls)); w++) sleep(200);
        }
        assertTrue("LOST: a tap shows the bubble's buttons", shown(byId(R.id.webcamControls)));
    }

    /** The size handle, there to be taken: a small move of the bubble brings it when it has faded. */
    private Rect handle() {
        if (!shown(byId(R.id.webcamResizeHandle))) {
            Rect b = bubble();
            drag(b.exactCenterX(), b.exactCenterY(), b.exactCenterX() - 20 * rig.dp, b.exactCenterY());
        }
        until("LOST: the size handle shows when it moves", 3000, () -> shown(byId(R.id.webcamResizeHandle)));
        return place(byId(R.id.webcamResizeHandle));
    }

    private void press(int id) {
        buttons();
        tap(byId(id));
    }

    @Test @Covers({"W1", "W2", "W3", "W4", "W12"}) public void bubbleMovesSizesHides() {
        webcam();
        until("live camera pixels", 8000, () -> {
            Bitmap a = main(() -> ((TextureView) byIdHere(R.id.webcamPreview)).getBitmap());
            return a != null && many(a);
        });
        rig.shot("60_webcam");
        Rect r = bubble();
        drag(r.exactCenterX(), r.exactCenterY(), r.exactCenterX() + rig.w * 0.3f, r.exactCenterY() + rig.h * 0.2f);
        Rect m = bubble();
        assertTrue("LOST: the bubble drags: " + r + " > " + m, m.left - r.left > rig.w * 0.2f && m.top - r.top > rig.h * 0.1f);
        assertTrue("LOST: the size handle shows when it moves", shown(byId(R.id.webcamResizeHandle)));
        Rect h;
        Rect s = m;
        // The handle fades a moment after a move: on a slow emulator the finger can come too late, so it is brought back and tried again.
        for (int i = 0; i < 3 && m.width() - s.width() <= 15 * rig.dp; i++) {
            h = handle();
            drag(h.exactCenterX(), h.exactCenterY(), h.exactCenterX() - 30 * rig.dp, h.exactCenterY() - 40 * rig.dp);
            s = bubble();
        }
        assertTrue("LOST: the corner handle sizes it", m.width() - s.width() > 15 * rig.dp);
        h = handle();
        drag(h.exactCenterX(), h.exactCenterY(), h.exactCenterX() - rig.w * 0.8f, h.exactCenterY() - rig.h * 0.5f);
        assertTrue("LOST: never too small to grab: " + bubble(), bubble().width() >= 80 * rig.dp && bubble().height() >= 80 * rig.dp);
        until("the size handle fades", 6000, () -> !shown(byId(R.id.webcamResizeHandle)));
        h = bubble();
        buttons();
        rig.shot("61_webcam_buttons");
        assertTrue("LOST: Close is cut off at the smallest size", whole(byId(R.id.btnWebcamClose)));
        assertTrue("LOST: Minimise is cut off at the smallest size", whole(byId(R.id.btnWebcamMinimize)));
        until("the buttons leave by themselves", 12_000, () -> !shown(byId(R.id.webcamControls)));
        h = bubble();
        drag(h.exactCenterX(), h.exactCenterY(), h.exactCenterX(), h.exactCenterY() + 30 * rig.dp);
        h = place(byId(R.id.webcamResizeHandle));
        drag(h.exactCenterX(), h.exactCenterY(), h.exactCenterX() + 90 * rig.dp, h.exactCenterY() + 90 * rig.dp);
        Rect was = bubble();
        assertTrue("LOST: the corner handle makes it bigger", was.width() >= 150 * rig.dp);
        press(R.id.btnWebcamClose);
        until("Close closes it", 6000, () -> !FloatingWebcamService.isRunning && byId(R.id.webcamRoot) == null);
        webcam();
        Rect again = bubble();
        assertEquals("LOST: it remembers its place", was.left, again.left, 4);
        assertEquals(was.top, again.top, 4);
        assertEquals("LOST: it remembers its size", was.width(), again.width(), 4);
    }

    private static View byIdHere(int id) {
        for (View w : HoverRig.windows()) if (w.findViewById(id) != null) return w.findViewById(id);
        return null;
    }

    private static boolean many(Bitmap b) {
        java.util.Set<Integer> c = new java.util.HashSet<>();
        for (int i = 0; i < 100; i++) c.add(b.getPixel(b.getWidth() * (i % 10) / 10, b.getHeight() * (i / 10) / 10));
        return c.size() > 3;
    }

    @Test @Covers("W5") public void bubbleShrinks() {
        webcam();
        Rect was = bubble();
        press(R.id.btnWebcamMinimize);
        until("it shrinks to a round button", 5000, () -> shown(byId(R.id.webcamBubble)) && bubble().width() < 80 * rig.dp);
        rig.shot("62_webcam_small");
        Rect b = bubble();
        drag(b.exactCenterX(), b.exactCenterY(), b.exactCenterX() + rig.w * 0.3f, b.exactCenterY() + rig.h * 0.2f);
        Rect m = bubble();
        assertTrue("LOST: the small one drags", m.left - b.left > rig.w * 0.2f);
        tapAt(m.exactCenterX(), m.exactCenterY());
        until("a tap opens it again", 6000, () -> !shown(byId(R.id.webcamBubble)) && bubble().width() == was.width());
        until("the camera is back", 8000, () -> many(main(() -> ((TextureView) byIdHere(R.id.webcamPreview)).getBitmap())));
    }

    @Test @Covers({"W6", "W7", "W8", "W9"}) public void bubbleButtons() {
        webcam();
        boolean front = saved().getBoolean("front", true);
        press(R.id.btnWebcamSwitch);
        assertNotEquals("LOST: front / back", front, saved().getBoolean("front", true));
        buttons();
        LensRow lenses = HoverRig.firstOf(LensRow.class);
        assertTrue("LOST: a lens icon for each lens", shown(lenses) && lenses.lenses().size() >= 2);
        android.graphics.Matrix a = main(() -> new android.graphics.Matrix(((TextureView) byIdHere(R.id.webcamPreview)).getTransform(null)));
        press(R.id.btnWebcamRotate);
        assertEquals("LOST: a quarter turn", 90, saved().getInt("userRotation", 0));
        android.graphics.Matrix b = main(() -> new android.graphics.Matrix(((TextureView) byIdHere(R.id.webcamPreview)).getTransform(null)));
        assertNotEquals("LOST: the picture turns", a, b);
        press(R.id.btnWebcamMirrorH);
        android.graphics.Matrix c = main(() -> new android.graphics.Matrix(((TextureView) byIdHere(R.id.webcamPreview)).getTransform(null)));
        assertNotEquals("LOST: mirror sideways", b, c);
        press(R.id.btnWebcamMirrorV);
        android.graphics.Matrix d = main(() -> new android.graphics.Matrix(((TextureView) byIdHere(R.id.webcamPreview)).getTransform(null)));
        assertNotEquals("LOST: mirror upside down", c, d);
        buttons();
        float square = main(() -> ((CardView) byIdHere(R.id.webcamCard)).getRadius());
        Rect s = place(byId(R.id.webcamRoundnessSeek));
        tapAt(s.right - 18 * rig.dp, s.centerY());
        sleep(300);
        float round = main(() -> ((CardView) byIdHere(R.id.webcamCard)).getRadius());
        assertTrue("LOST: roundness: " + square + " > " + round, round > square * 2);
        rig.shot("63_webcam_round");
    }

    @Test @Covers({"W13", "W14"}) public void joybotPlacesIt() {
        webcam();
        boolean own = false;
        String title = rig.app.getString(R.string.webcam_overlay_notification_title);
        for (StatusBarNotification s : ((NotificationManager) rig.app.getSystemService(Context.NOTIFICATION_SERVICE)).getActiveNotifications()) {
            own |= title.contentEquals(String.valueOf(s.getNotification().extras.getCharSequence("android.title")));
        }
        assertTrue("LOST: the bubble has its own notification", own);
        float[][] at = {{0, 0}, {1, 0}, {0, 1}, {1, 1}};
        String[] to = {"top_left", "top_right", "bottom_left", "bottom_right"};
        for (int i = 0; i < 4; i++) {
            send(to[i]);
            Rect b = bubble();
            assertEquals("LOST: Joybot sends it " + to[i] + ": " + b, at[i][0] > 0, b.centerX() > rig.w / 2f);
            assertEquals("LOST: Joybot sends it " + to[i] + ": " + b, at[i][1] > 0, b.centerY() > rig.h / 2f);
        }
        int w = bubble().width();
        send("shrink");
        int small = bubble().width();
        assertTrue("LOST: Joybot shrinks it", small < w);
        send("grow");
        assertTrue("LOST: Joybot grows it", bubble().width() > small);
    }

    /** HOV-tapclock: what a tap is goes by the finger's own time, not by when a busy app gets to it. */
    @Test @Covers({"W1", "W3"}) public void bubbleTapWhileBusy() {
        webcam();
        until("no buttons yet", 12_000, () -> !shown(byId(R.id.webcamControls)));
        Rect b = bubble();
        float x = b.exactCenterX(), y = b.top + b.height() * 0.7f;
        HoverRig.finger(x, y, x, y, 400, 0);
        assertFalse("LOST: a slow press is no tap", shown(byId(R.id.webcamControls)));
        HoverRig.finger(x, y, x, y + rig.h * 0.15f, 80, 400);
        Rect m = bubble();
        assertTrue("LOST: a quick drag moves it: " + b + " > " + m, m.top - b.top > rig.h * 0.1f);
        assertEquals("LOST: a drag keeps its place", main(() -> ((android.view.WindowManager.LayoutParams)
                byIdHere(R.id.webcamRoot).getRootView().getLayoutParams()).y).intValue(), saved().getInt("y", -1));
        assertFalse("LOST: a drag is no tap", shown(byId(R.id.webcamControls)));
        y += m.top - b.top;
        HoverRig.finger(x, y, x, y, 60, 400);
        assertTrue("LOST: a short tap counts while the app is busy", shown(byId(R.id.webcamControls)));
    }

    private void send(String place) {
        rig.app.startService(new Intent(rig.app, FloatingWebcamService.class).setAction(FloatingWebcamService.ACTION_PLACE)
                .putExtra(FloatingWebcamService.EXTRA_PLACE, place));
        sleep(700);
    }

    // ---- the visualiser

    private View says(int res) {
        String want = rig.app.getString(res);
        return main(() -> {
            for (View w : HoverRig.windows()) {
                View v = described(w, want);
                if (v != null) return v;
            }
            return null;
        });
    }

    private static View described(View v, String want) {
        if (v.getContentDescription() != null && want.contentEquals(v.getContentDescription())) return v;
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = described(((ViewGroup) v).getChildAt(i), want);
                if (f != null) return f;
            }
        }
        return null;
    }

    private Rect box() { return place(says(R.string.vl_ov_resize).getRootView()); }

    private void visButtons() {
        if (shown(says(R.string.vl_ov_next))) return;
        Rect b = box();
        for (int i = 0; i < 4 && !shown(says(R.string.vl_ov_next)); i++) {
            HoverRig.quickTap(b.left + 20 * rig.dp, b.centerY());
            for (int w = 0; w < 10 && !shown(says(R.string.vl_ov_next)); w++) sleep(200);
        }
        assertTrue("LOST: a tap shows the visualiser's controls", shown(says(R.string.vl_ov_next)));
    }

    /** The controls, only just shown, so there is time to use them before they leave. */
    private void freshButtons() {
        until("the controls leave by themselves", 20_000, () -> !shown(says(R.string.vl_ov_next)));
        visButtons();
    }

    private void visPress(int label) {
        visButtons();
        visTap(label);
    }

    private void visTap(int label) {
        Rect r = place(says(label));
        HoverRig.quickTap(r.exactCenterX(), r.exactCenterY());
    }

    private void allWhole(String where) {
        for (int label : new int[]{R.string.vl_ov_prev, R.string.vl_ov_pick_look, R.string.vl_ov_next, R.string.vl_ov_phone_on_tip,
                R.string.vl_ov_full_tip, R.string.vl_ov_off}) {
            assertTrue("LOST: cut off in " + where + ": " + rig.app.getString(label), whole(says(label)));
        }
    }

    private String look() { return rig.app.getSharedPreferences("vislab_overlay", 0).getString("look", ""); }

    private void visStarts() {
        rig.app.startForegroundService(new Intent(rig.app, VisOverlayService.class));
        until("the visualiser comes up", 10_000, () -> says(R.string.vl_ov_resize) != null);
        sleep(3000);
    }

    @Test @Covers({"V1", "V3"}) public void boxTapWhileBusy() {
        visStarts();
        until("the controls leave by themselves", 20_000, () -> !shown(says(R.string.vl_ov_next)));
        Rect b = box();
        float x = b.left + 20 * rig.dp, y = b.exactCenterY();
        HoverRig.finger(x, y, x, y, 400, 0);
        assertFalse("LOST: a slow press is no tap", shown(says(R.string.vl_ov_next)));
        HoverRig.finger(x, y, x, y + rig.h * 0.15f, 80, 400);
        Rect m = box();
        assertTrue("LOST: a quick drag moves it: " + b + " > " + m, m.top - b.top > rig.h * 0.1f);
        assertEquals("LOST: a drag keeps its place", main(() -> ((android.view.WindowManager.LayoutParams)
                says(R.string.vl_ov_resize).getRootView().getLayoutParams()).y).intValue(),
                rig.app.getSharedPreferences("vislab_overlay", 0).getInt("y", -1));
        assertFalse("LOST: a drag is no tap", shown(says(R.string.vl_ov_next)));
        y += m.top - b.top;
        HoverRig.finger(x, y, x, y, 60, 400);
        assertTrue("LOST: a short tap counts while the app is busy", shown(says(R.string.vl_ov_next)));
    }

    @Test @Covers("V5") public void dotTapWhileBusy() {
        visStarts();
        visPress(R.string.vl_ov_full_tip);
        until("full screen", 5000, () -> box().width() >= rig.w - 2);
        until("a small dot is left", 10_000, () -> shown(says(R.string.vl_ov_dot)));
        sleep(1500);        // its window has shrunk from the controls to the dot
        Rect d = place(says(R.string.vl_ov_dot));
        HoverRig.finger(d.exactCenterX(), d.exactCenterY(), d.exactCenterX(), d.exactCenterY(), 400, 0);
        assertFalse("LOST: a slow press is no tap", shown(says(R.string.vl_ov_box_tip)));
        HoverRig.finger(d.exactCenterX(), d.exactCenterY(), d.exactCenterX(), d.exactCenterY(), 60, 400);
        assertTrue("LOST: a short tap counts while the app is busy", shown(says(R.string.vl_ov_box_tip)));
    }

    @Test @Covers({"V1", "V2", "V3", "V4", "V5", "V6", "V8"}) public void visualiser() {
        rig.app.startForegroundService(new Intent(rig.app, VisOverlayService.class));
        until("the visualiser comes up", 10_000, () -> says(R.string.vl_ov_resize) != null);
        sleep(3000);
        rig.shot("70_visualiser");
        Rect r = box();
        drag(r.left + 20 * rig.dp, r.exactCenterY(), r.left + 20 * rig.dp, r.exactCenterY() + rig.h * 0.2f);
        Rect m = box();
        assertTrue("LOST: it drags: " + r + " > " + m, Math.abs(m.top - r.top) > rig.h * 0.1f);
        visButtons();
        boolean mic = HoverMenuTest.textShown(rig.app.getString(R.string.vl_ov_hear_mic));
        boolean none = HoverMenuTest.textShown(rig.app.getString(R.string.vl_ov_hear_none));
        assertTrue("LOST: it says what it hears", mic || none);
        freshButtons();
        rig.shot("71_visualiser_controls");
        freshButtons();
        Rect h = place(says(R.string.vl_ov_resize));
        HoverRig.quickDrag(h.exactCenterX(), h.exactCenterY(), h.exactCenterX() - rig.w * 0.2f, h.exactCenterY() + rig.h * 0.05f);
        until("the corner sizes it", 5000, () -> m.width() - box().width() > rig.w * 0.1f);
        int small = box().width();
        freshButtons();
        allWhole("a narrower box");
        Rect least = place(says(R.string.vl_ov_resize));
        HoverRig.quickDrag(least.exactCenterX(), least.exactCenterY(), least.exactCenterX() - rig.w * 0.8f, least.exactCenterY() + rig.h * 0.5f);
        until("as small as it goes", 5000, () -> box().width() < 150 * rig.dp && box().height() < 150 * rig.dp);
        freshButtons();
        rig.shot("74_visualiser_smallest");
        allWhole("the smallest box");
        freshButtons();
        Rect up = place(says(R.string.vl_ov_resize));
        HoverRig.quickDrag(up.exactCenterX(), up.exactCenterY(), up.exactCenterX() + rig.w * 0.5f, up.exactCenterY() - rig.h * 0.15f);
        until("and sizes it up again", 5000, () -> box().width() > small);
        freshButtons();
        visPress(R.string.vl_ov_next);
        String second = look();
        visPress(R.string.vl_ov_next);
        String third = look();
        assertNotEquals("LOST: next look", second, third);
        visPress(R.string.vl_ov_prev);
        assertEquals("LOST: the look before", second, look());
        visPress(R.string.vl_ov_pick_look);
        sleep(700);
        rig.shot("72_visualiser_list");
        until("the controls leave by themselves", 20_000, () -> !shown(says(R.string.vl_ov_next)));
        int width = box().width();
        visPress(R.string.vl_ov_full_tip);
        until("full screen", 5000, () -> box().width() >= rig.w - 2);
        until("a small dot is left", 10_000, () -> shown(says(R.string.vl_ov_dot)));
        rig.shot("73_visualiser_full");
        int fell = rig.fellThrough;
        tapAt(rig.w * 0.5f, rig.h * 0.75f);
        assertEquals("LOST: in full screen the app below gets the touches", fell + 1, rig.fellThrough);
        sleep(1500);        // its window has shrunk from the controls to the dot
        visTap(R.string.vl_ov_dot);
        until("the dot brings the controls", 4000, () -> shown(says(R.string.vl_ov_box_tip)));
        visTap(R.string.vl_ov_box_tip);
        until("back to the box", 5000, () -> Math.abs(box().width() - width) < 6);
        visPress(R.string.vl_ov_off);
        until("Close closes it", 6000, () -> !VisOverlayService.isRunning);
        rig.app.startForegroundService(new Intent(rig.app, VisOverlayService.class));
        until("it comes up again", 10_000, () -> says(R.string.vl_ov_resize) != null);
        sleep(1000);
        assertEquals("LOST: it remembers its look", second, look());
        assertEquals("LOST: it remembers its size", width, box().width(), 6);
    }
}
