package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.C;
import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.drag;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.tapAt;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.view.ViewGroup;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.fadrec.ui.overlay.TextEditorActivity;
import com.fadcam.vislab.overlay.VisOverlayService;

import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.util.ArrayList;
import java.util.List;

/** The hover widget's contract (tasks/HOVER_WIDGET_CONTRACT.md): start and stop, the tab, the menu, the compact bar, recording. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class HoverMenuTest extends HoverCase {

    @After public void settingsBack() {
        SharedPreferencesManager s = SharedPreferencesManager.getInstance(rig.app);
        s.setMenuAutoPauseEnabled(true);
        s.setFloatingButtonTintEnabled(true);
        shell("appops set " + rig.app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
    }

    // ---- start, stop, notification

    @Test @Covers({"S1", "S4"}) public void startsAndStops() {
        rig.stop();
        main(() -> OverlayLauncher.toggle(rig.app, null));     // what the lobby's pill and the classic switch call
        until("the pill puts the widget up", 10_000, () -> rig.shown(C.TAB));
        assertTrue(SharedPreferencesManager.getInstance(rig.app).isFloatingControlsEnabled());
        shell("input keyevent 3");
        sleep(800);
        assertTrue("LOST: it stays up over the home screen", rig.shown(C.TAB));
        main(() -> OverlayLauncher.toggle(rig.app, null));
        until("the pill takes the widget down", 10_000, () -> rig.find(C.TAB) == null);
    }

    @Test @Covers("S2") public void explainsAndAsks() {
        rig.stop();
        assertEquals(OverlayLauncher.Step.ASK_PERMISSION, OverlayLauncher.decide(false, false));
        TextEditorActivity host = (TextEditorActivity) HoverRig.ins().startActivitySync(
                new Intent(rig.app, TextEditorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        main(() -> { OverlayLauncher.explainThenAsk(host, null); return null; });
        String why = rig.app.getString(R.string.floating_controls_permission_message);
        until("it explains why before asking", 5000, () -> textShown(why));
        rig.shot("90_permission_explained");
        main(() -> { host.finish(); return null; });
        assertTrue("LOST: it starts by itself after a yes", main(() -> OverlayLauncher.onPermissionResult(rig.app)));
        until("the widget comes up after a yes", 10_000, () -> rig.shown(C.TAB));
    }

    @Test @Covers({"S5", "S6", "S7"}) public void notification() throws Exception {
        Notification n = note(AnnotationService.class);
        assertTrue("LOST: the notification stays", (n.flags & Notification.FLAG_ONGOING_EVENT) != 0);
        assertNotNull("LOST: tapping the notification opens the app", n.contentIntent);
        String project = rig.app.getSharedPreferences("fadrec_prefs", 0).getString("current_project", "?");
        assertTrue("LOST: it names the project: " + words(n), words(n).contains(project));
        String off = words(n);
        rig.drawingOn();
        until("it says whether drawing is on", 4000, () -> !words(note(AnnotationService.class)).equals(off));
        shell("cmd statusbar expand-notifications");
        sleep(1500);
        rig.shot("91_notification");
        shell("cmd statusbar collapse");
        sleep(800);

        note(AnnotationService.class).actions[0].actionIntent.send();
        until("Hide takes the tab and menu away", 5000, () -> !rig.shown(C.TAB) && !rig.menuOpen());
        note(AnnotationService.class).actions[0].actionIntent.send();
        until("Show brings the tab back", 5000, () -> rig.shown(C.TAB));
        note(AnnotationService.class).actions[1].actionIntent.send();
        until("the other button closes the widget", 8000, () -> !AnnotationService.isRunning && rig.find(C.TAB) == null);
    }

    // ---- the tab

    @Test @Covers({"T1", "T5", "T8"}) public void tabOpensTheMenu() {
        Rect r = rig.place(C.TAB);
        assertTrue("LOST: the tab starts on the right edge: " + r, r.right >= rig.w - 4 * rig.dp);
        assertEquals("LOST: the tab starts halfway down", rig.h / 2f, r.centerY(), rig.h * 0.1f);
        assertFalse("the menu starts closed", rig.menuOpen());
        rig.shot("01_tab_on_the_right_edge");
        int was = rig.fellThrough;
        tapAt(rig.w * 0.4f, r.centerY());
        assertEquals("LOST: with the menu closed the app below gets the touches", was + 1, rig.fellThrough);
        rig.openMenu();
        rig.shot("02_menu");
        onScreen();
        rig.closeMenu();
    }

    @Test @Covers({"T2", "T3", "T5", "T7"}) public void tabSnapsToEveryEdge() {
        String[] name = {"left", "top", "bottom", "right"};
        float[][] to = {{0.02f, 0.45f}, {0.5f, 0.05f}, {0.5f, 0.96f}, {0.98f, 0.5f}};
        List<Integer> arrows = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Rect r = rig.place(C.TAB);
            drag(r.exactCenterX(), r.exactCenterY(), to[i][0] * rig.w, to[i][1] * rig.h);
            sleep(500);
            r = rig.place(C.TAB);
            boolean at = i == 0 ? r.left <= 4 * rig.dp : i == 1 ? r.top <= 40 * rig.dp : i == 2 ? r.bottom >= rig.h - 60 * rig.dp
                    : r.right >= rig.w - 4 * rig.dp;
            assertTrue("LOST: it snaps to the " + name[i] + " edge: " + r, at);
            boolean lying = r.width() > r.height();
            assertEquals("LOST: upright at the sides, lying at top and bottom (" + name[i] + ")", i == 1 || i == 2, lying);
            arrows.add(print(HoverRig.screen(), r));
            rig.openMenu();
            rig.shot("03_menu_from_the_" + name[i] + "_edge");
            onScreen();
            rig.closeMenu();
        }
        assertFalse("LOST: the arrow points the other way at the other side", arrows.get(0).equals(arrows.get(3)));
    }

    @Test @Covers("T4") public void tabStaysInTheMiddle() {
        Rect r = rig.place(C.TAB);
        drag(r.exactCenterX(), r.exactCenterY(), rig.w * 0.5f, rig.h * 0.4f);
        r = rig.place(C.TAB);
        assertEquals("LOST: it stays where it is let go", rig.w * 0.5f, r.exactCenterX(), 30 * rig.dp);
        assertEquals(rig.h * 0.4f, r.exactCenterY(), 40 * rig.dp);
        rig.openMenu();
        rig.shot("04_tab_in_the_middle");
        onScreen();
    }

    // ---- the menu

    @Test @Covers({"M4", "M6"}) public void sectionsAndLabels() {
        rig.openMenu();
        assertTrue("LOST: Quick access is open at first", rig.shown(C.ANNOTATE) && rig.shown(C.HIDE_CANVAS));
        assertFalse(rig.shown(C.PROJECT_ROW));
        assertFalse(rig.shown(C.PEN));
        tap(rig.find(C.PROJECT));
        until("Project unfolds", 3000, () -> rig.shown(C.PROJECT_ROW) && rig.shown(C.PROJECT_LIST));
        rig.shot("05_project_section");
        tap(rig.find(C.PROJECT));
        until("Project folds", 3000, () -> !rig.shown(C.PROJECT_ROW));
        tap(rig.find(C.QUICK));
        until("Quick access folds", 3000, () -> !rig.shown(C.ANNOTATE));
        tap(rig.find(C.TOOLS));
        until("Drawing tools unfold", 3000, () -> rig.shown(C.PEN));
        rig.shot("06_drawing_tools_off");
        for (C c : new C[]{C.COMPACT, C.SELECT, C.PEN, C.ERASER, C.TEXT, C.SHAPE, C.RED, C.BLUE, C.GREEN, C.YELLOW, C.WHITE, C.BLACK,
                C.PALETTE, C.THIN, C.MEDIUM, C.THICK, C.EXTRA, C.BOARD_NONE, C.BOARD_BLACK, C.BOARD_WHITE, C.BAR_RECORD, C.BAR_PAUSE,
                C.BAR_WEBCAM, C.BAR_TURN, C.BAR_FULL}) {
            assertTrue("LOST: " + c + " has a hover label", labelled(rig.find(c)));
        }
    }

    @Test @Covers({"M5", "T2"}) public void menuDrags() {
        rig.openMenu();
        Rect tab = rig.place(C.TAB), menu = rig.place(C.MENU);
        // by the heading of the menu, where there is no button
        drag(menu.left + menu.width() * 0.4f, menu.top + 6 * rig.dp, menu.left + menu.width() * 0.4f, menu.top + 6 * rig.dp + rig.h * 0.15f);
        sleep(400);
        Rect tab2 = rig.place(C.TAB);
        assertTrue("LOST: the menu drags by its body and the tab goes along: " + tab + " > " + tab2, tab2.top - tab.top > rig.h * 0.05f);
    }

    @Test @Covers("M1") public void webcamRow() {
        rig.openMenu();
        String off = rig.words(C.WEBCAM_STATE);
        tap(rig.find(C.WEBCAM_ROW));
        until("the webcam comes up", 8000, () -> FloatingWebcamService.isRunning && byId(R.id.webcamRoot) != null);
        until("the row says On", 4000, () -> !rig.words(C.WEBCAM_STATE).equals(off));
        rig.shot("07_menu_webcam_on");
        tap(rig.find(C.WEBCAM_ROW));
        until("the webcam goes", 8000, () -> !FloatingWebcamService.isRunning);
        until("the row says Off", 4000, () -> rig.words(C.WEBCAM_STATE).equals(off));
    }

    @Test @Covers("M2") public void visualiserRow() {
        rig.openMenu();
        String off = rig.words(C.VIS_STATE);
        tap(rig.find(C.VIS_ROW));
        until("the visualiser comes up", 8000, () -> VisOverlayService.isRunning);
        until("the row says On", 4000, () -> !rig.words(C.VIS_STATE).equals(off));
        rig.app.stopService(new Intent(rig.app, VisOverlayService.class));
        until("the row follows when it is closed elsewhere", 5000, () -> rig.words(C.VIS_STATE).equals(off));
        tap(rig.find(C.VIS_ROW));
        until("it comes up again", 8000, () -> VisOverlayService.isRunning);
        tap(rig.find(C.VIS_ROW));
        until("the row takes it down", 8000, () -> !VisOverlayService.isRunning);
    }

    // ---- the compact bar

    @Test @Covers({"M3", "B1", "B2", "B3"}) public void compactBar() {
        rig.press(C.COMPACT);
        until("the menu shrinks to the bar", 4000, () -> rig.shown(C.BAR) && !rig.shown(C.MENU));
        rig.shot("08_compact_lying");
        assertTrue("LOST: the bar has record, webcam, turn and full", rig.shown(C.BAR_RECORD) && rig.shown(C.BAR_WEBCAM)
                && rig.shown(C.BAR_TURN) && rig.shown(C.BAR_FULL));
        assertTrue(rig.place(C.BAR).width() > rig.place(C.BAR).height());
        tap(rig.find(C.BAR_TURN));
        until("the bar stands up", 4000, () -> rig.place(C.BAR).height() > rig.place(C.BAR).width());
        rig.shot("09_compact_standing");
        onScreen();
        tap(rig.find(C.BAR_WEBCAM));
        until("the bar starts the webcam", 8000, () -> FloatingWebcamService.isRunning);
        tap(rig.find(C.BAR_WEBCAM));
        until("the bar stops the webcam", 8000, () -> !FloatingWebcamService.isRunning);
        rig.stop();
        rig.start();
        rig.openMenu();
        assertTrue("LOST: it remembers the bar", rig.shown(C.BAR));
        assertTrue("LOST: it remembers standing up", rig.place(C.BAR).height() > rig.place(C.BAR).width());
        tap(rig.find(C.BAR_FULL));
        until("the bar goes back to the full menu", 4000, () -> rig.shown(C.MENU) && !rig.shown(C.BAR));
    }

    // ---- recording (the states a take goes through, as the recorder announces them)

    @Test @Covers({"R3", "R4", "R6", "T6", "B4"}) public void takeControls() {
        Rect t = rig.place(C.TAB);
        Bitmap plain = HoverRig.screen();
        rig.openMenu();
        assertTrue("LOST: Record is there before a take", rig.shown(C.RECORD));
        assertFalse(rig.shown(C.STOP));
        say("IN_PROGRESS");
        until("Stop, Pause and the time show during a take", 4000, () -> rig.shown(C.STOP) && rig.shown(C.PAUSE) && rig.shown(C.TIMER));
        String pause = rig.words(C.PAUSE_WORD);
        String first = rig.words(C.TIMER);
        until("the time runs", 5000, () -> !rig.words(C.TIMER).equals(first));
        rig.shot("10_menu_recording");
        rig.closeMenu();
        assertTrue("LOST: the tab is red during a take", redder(HoverRig.screen(), plain, t));
        rig.shot("11_tab_recording");
        rig.openMenu();
        say("PAUSED");
        until("Pause becomes Resume", 4000, () -> !rig.words(C.PAUSE_WORD).equals(pause));
        String held = rig.words(C.TIMER);
        sleep(2500);
        assertEquals("LOST: the time stands still while paused", held, rig.words(C.TIMER));
        rig.shot("12_menu_paused");
        rig.closeMenu();
        rig.shot("13_tab_paused");
        rig.press(C.COMPACT);
        until("the bar", 4000, () -> rig.shown(C.BAR));
        say("IN_PROGRESS");
        until("the bar has the time, stop and pause during a take", 4000,
                () -> rig.shown(C.BAR_TIME) && rig.shown(C.BAR_RECORD) && rig.shown(C.BAR_PAUSE));
        rig.shot("14_compact_recording");
        tap(rig.find(C.BAR_FULL));
        say("NONE");
        until("ready to record again", 4000, () -> rig.shown(C.RECORD) && !rig.shown(C.STOP));
    }

    @Test @Covers("G2") public void tintCanBeOff() {
        SharedPreferencesManager.getInstance(rig.app).setFloatingButtonTintEnabled(false);
        Rect t = rig.place(C.TAB);
        Bitmap plain = HoverRig.screen();
        say("IN_PROGRESS");
        sleep(600);
        assertFalse("LOST: the tab's colour can be switched off", redder(HoverRig.screen(), plain, t));
        say("NONE");
    }

    /** Its page in the recorder's settings: every row is there, and the two switches of the widget switch. */
    @Test @Covers({"G1", "G2", "G3"}) public void settingsPage() {
        TextEditorActivity host = (TextEditorActivity) HoverRig.ins().startActivitySync(
                new Intent(rig.app, TextEditorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        ScreenRecordingSettingsFragment page = new ScreenRecordingSettingsFragment();
        main(() -> {
            host.setTheme(R.style.Base_Theme_FadCam);
            host.getSupportFragmentManager().beginTransaction().add(android.R.id.content, page).commitNow();
            return null;
        });
        View v = page.requireView();
        for (int id : new int[]{R.id.row_resolution, R.id.row_framerate, R.id.row_bitrate, R.id.row_orientation, R.id.row_audio_source,
                R.id.row_video_splitting, R.id.row_dual_stream, R.id.row_menu_auto_pause, R.id.row_button_state_tint}) {
            assertTrue("LOST: a setting: " + rig.app.getResources().getResourceEntryName(id),
                    v.findViewById(id) != null && v.findViewById(id).hasOnClickListeners());
        }
        SharedPreferencesManager s = SharedPreferencesManager.getInstance(rig.app);
        main(() -> v.findViewById(R.id.row_menu_auto_pause).performClick());
        assertFalse("LOST: pausing for the menu switches off", s.isMenuAutoPauseEnabled());
        main(() -> v.findViewById(R.id.row_button_state_tint).performClick());
        assertFalse("LOST: the tab's colour switches off", s.isFloatingButtonTintEnabled());
        main(() -> { host.finish(); return null; });
    }

    /** A real take on the emulator: Android's yes is given beforehand (PROJECT_MEDIA), so no system screen is tapped. */
    @Test @Covers({"R1", "R5", "R7", "R8", "G1"}) public void realTake() throws Exception {
        rig.openMenu();
        tap(rig.find(C.RECORD));
        until("Record closes the menu first", 3000, () -> !rig.menuOpen());
        until("the take starts", 20_000, () -> state().equals("IN_PROGRESS"));
        assertTrue("LOST: the recording's notification has Stop and Pause", note(ScreenRecordingService.class).actions.length >= 2);
        sleep(2500);
        rig.openMenu();
        until("opening the menu pauses the take", 5000, () -> state().equals("PAUSED"));
        rig.closeMenu();
        until("closing the menu goes on", 5000, () -> state().equals("IN_PROGRESS"));

        note(ScreenRecordingService.class).actions[1].actionIntent.send();
        until("the notification pauses", 5000, () -> state().equals("PAUSED"));
        rig.openMenu();
        rig.closeMenu();
        sleep(1200);
        assertEquals("LOST: a pause you made yourself is not undone by the menu", "PAUSED", state());
        note(ScreenRecordingService.class).actions[1].actionIntent.send();
        until("the notification resumes", 5000, () -> state().equals("IN_PROGRESS"));

        SharedPreferencesManager.getInstance(rig.app).setMenuAutoPauseEnabled(false);
        rig.openMenu();
        sleep(1200);
        assertEquals("LOST: pausing for the menu can be switched off", "IN_PROGRESS", state());
        tap(rig.find(C.PAUSE));
        until("Pause pauses", 5000, () -> state().equals("PAUSED"));
        tap(rig.find(C.PAUSE));
        until("Resume resumes", 5000, () -> state().equals("IN_PROGRESS"));
        tap(rig.find(C.STOP));
        until("Stop stops", 15_000, () -> state().equals("NONE"));
    }

    // ---- helpers

    private String last = "NONE";
    private android.content.BroadcastReceiver ear;

    /** The recorder's state, asked the way the app asks it. */
    private String state() {
        if (ear == null) {
            ear = new android.content.BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    if (i.getStringExtra("recordingState") != null) last = i.getStringExtra("recordingState");
                }
            };
            main(() -> {
                LocalBroadcastManager.getInstance(rig.app).registerReceiver(ear,
                        new android.content.IntentFilter(Constants.BROADCAST_ON_SCREEN_RECORDING_STATE_CALLBACK));
                return null;
            });
        }
        main(() -> rig.app.startService(new Intent(rig.app, ScreenRecordingService.class)
                .setAction(Constants.INTENT_ACTION_QUERY_SCREEN_RECORDING_STATE)));
        sleep(200);
        return last;
    }

    private void say(String state) {
        if (state.equals("IN_PROGRESS")) {
            SharedPreferencesManager.getInstance(rig.app).sharedPreferences.edit()
                    .putLong("screen_recording_start_time", System.currentTimeMillis()).commit();
        }
        LocalBroadcastManager.getInstance(rig.app).sendBroadcast(
                new Intent(Constants.BROADCAST_ON_SCREEN_RECORDING_STATE_CALLBACK).putExtra("recordingState", state));
        sleep(400);
    }

    private void onScreen() {
        Rect m = rig.place(rig.shown(C.BAR) ? C.BAR : C.MENU);
        assertTrue("LOST: the menu opens on the screen: " + m, m.left >= 0 && m.right <= rig.w && m.top >= 0 && m.top < rig.h * 0.9f);
        Rect t = rig.place(C.TAB);
        assertFalse("LOST: the menu does not cover its tab: " + m + " " + t, Rect.intersects(m, t) && m.contains(t.centerX(), t.centerY()));
    }

    /** The widget's or the recorder's notification, told apart by who its buttons talk to. */
    private Notification note(Class<?> service) {
        int[] n = {-1};
        List<Notification> out = new ArrayList<>();
        until("the notification of " + service.getSimpleName(), 6000, () -> {
            for (StatusBarNotification s : ((NotificationManager) rig.app.getSystemService(Context.NOTIFICATION_SERVICE)).getActiveNotifications()) {
                Notification x = s.getNotification();
                boolean widget = words(x).contains(rig.app.getSharedPreferences("fadrec_prefs", 0).getString("current_project", "?"));
                boolean recorder = rig.app.getString(R.string.screen_recording_notif_title)
                        .contentEquals(String.valueOf(x.extras.getCharSequence(Notification.EXTRA_TITLE)));
                if (service == AnnotationService.class ? widget : recorder) { out.clear(); out.add(x); }
            }
            n[0] = out.size();
            return n[0] > 0;
        });
        return out.get(0);
    }

    private static String words(Notification n) {
        return n.extras.getCharSequence(Notification.EXTRA_TITLE) + " / " + n.extras.getCharSequence(Notification.EXTRA_TEXT);
    }

    private static boolean labelled(View v) {
        if (v == null) return false;
        if (v.getContentDescription() != null || v.getTooltipText() != null) return true;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (labelled(((ViewGroup) v).getChildAt(i))) return true;
        return false;
    }

    static boolean textShown(String text) {
        return main(() -> {
            for (View w : HoverRig.windows()) if (hasText(w, text)) return true;
            return false;
        });
    }

    private static boolean hasText(View v, String text) {
        if (v instanceof android.widget.TextView && text.contentEquals(((android.widget.TextView) v).getText())) return v.isShown();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (hasText(((ViewGroup) v).getChildAt(i), text)) return true;
        return false;
    }

    /** The tab's look as a number (its arrow's shape and side). */
    private static int print(Bitmap b, Rect r) {
        int h = 7;
        for (int y = Math.max(0, r.top); y < Math.min(b.getHeight(), r.bottom); y += 2) {
            for (int x = Math.max(0, r.left); x < Math.min(b.getWidth(), r.right); x += 2) h = h * 31 + (Color.green(b.getPixel(x, y)) > 128 ? 1 : 0);
        }
        return h;
    }

    private static boolean redder(Bitmap now, Bitmap before, Rect r) { return red(now, r) - red(before, r) > 15; }

    private static float red(Bitmap b, Rect r) {
        float s = 0;
        int n = 0;
        for (int y = r.top; y < r.bottom; y += 2) {
            for (int x = Math.max(0, r.left); x < Math.min(b.getWidth(), r.right); x += 2) {
                int p = b.getPixel(x, y);
                s += Color.red(p) - (Color.green(p) + Color.blue(p)) / 2f;
                n++;
            }
        }
        return n == 0 ? 0 : s / n;
    }
}
