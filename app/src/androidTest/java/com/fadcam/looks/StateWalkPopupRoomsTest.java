package com.fadcam.looks;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest;
import com.fadcam.ui.player.PlayerActivity;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.joybrush.android.JoyBrushActivity;

/**
 * STATE walk, a pop-up and a sheet over other rooms (Studio: {@link StateWalkWindowBarsTest}). Where the room fills the screen,
 * Android's clock and buttons stay away; where the room shows them, they stay as they were. The pop-ups are the kit's own, opened here.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPopupRoomsTest {
    private final Look look = new Look("walk-popup-rooms");

    @Test public void theBarsStayAsTheRoomHasThem() throws Exception {
        // FFmpeg's ARM code ends the app on this emulator.
        if (!"arm64-v8a".equals(android.os.Build.SUPPORTED_ABIS[0])) com.fadcam.ui.faditor.audio.LoudnessAnalyzer.disabledForTests = true;
        SharedPreferences app = SharedPreferencesManager.getInstance(Look.app()).sharedPreferences;
        boolean first = app.getBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, false), done = app.getBoolean(Constants.COMPLETED_ONBOARDING_KEY, false);
        File film = new File(Look.app().getCacheDir(), "TEST-walk-popup.mp4");
        try {
            app.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true).putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).commit();
            picker(false);   // else the folder question lies over the main screen
            MotionFootageTransitionTest.film(film, 640, 360, 60);
            look.step("lobby", () -> room("lobby", open(MainActivity.class, new Intent()), true));
            look.step("camera-filling-the-screen", () -> {
                MainActivity a = (MainActivity) open(MainActivity.class, new Intent());
                Look.main(() -> a.setFullPicture(true));
                Look.sleep(1500);
                try { room("camera-full", a, false); } finally { Look.main(() -> a.setFullPicture(false)); }
            });
            look.step("player", () -> room("player", open(PlayerActivity.class, new Intent().setData(Uri.fromFile(film))), false));
            look.step("joybrush", () -> room("joybrush", open(JoyBrushActivity.class, new Intent()), false));
        } finally {
            picker(true);
            app.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, first).putBoolean(Constants.COMPLETED_ONBOARDING_KEY, done).commit();
            film.delete();
        }
        if (look.failures() > 0) throw new AssertionError(look.failures() + " step(s) failed:\n" + look.failedLines());
    }

    private static Activity open(Class<?> what, Intent i) {
        Look.app().startActivity(i.setClass(Look.app(), what).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        long end = SystemClock.uptimeMillis() + 60_000;
        while (SystemClock.uptimeMillis() < end) {
            Activity a = Look.resumed();
            if (what.isInstance(a)) { Look.sleep(6000); return a; }
            Look.sleep(250);
        }
        throw new AssertionError(what.getSimpleName() + " did not come to the front");
    }

    /** {@code bars}: the room shows Android's bars, so its pop-ups must too. Everything is looked at before anything is judged. */
    private void room(String name, Activity a, boolean bars) throws Exception {
        List<String> wrong = new ArrayList<>();
        see(name + "-alone", a, bars, wrong);
        AlertDialog[] d = {null};
        Look.main(() -> d[0] = StudioDialog.builder(a).kind(DialogKind.YES_NO).setTitle("TEST pop-up").setMessage("Only a look at the edges.")
                .setPositiveButton(R.string.studio_ui_close, null).setNegativeButton(R.string.studio_ui_cancel, null).show());
        Look.sleep(2500);
        see(name + "-popup", a, bars, wrong);
        Look.main(() -> d[0].dismiss());
        Look.sleep(2500);
        see(name + "-popup-closed", a, bars, wrong);
        list(name + "-list", a, wrong);
        BottomSheetDialog[] s = {null};
        Look.main(() -> {
            s[0] = new BottomSheetDialog(a, R.style.CustomBottomSheetDialogTheme);
            TextView t = new TextView(a);
            t.setText("TEST sheet\n\nOnly a look at the edges.\n\nLast line");
            t.setTextColor(0xFFFFFFFF);
            t.setPadding(60, 60, 60, 60);
            s[0].setContentView(SheetKit.fitNavBar(t));
            SheetKit.install(s[0], null);
            s[0].show();
        });
        Look.sleep(2500);
        see(name + "-sheet", a, bars, wrong);
        if (!bars) edge(name + "-sheet", s[0], wrong);
        Look.main(() -> s[0].dismiss());
        Look.sleep(2500);
        see(name + "-sheet-closed", a, bars, wrong);
        if (!wrong.isEmpty()) throw new AssertionError(wrong.toString());
    }

    private void see(String name, Activity room, boolean bars, List<String> wrong) throws Exception {
        if (Look.resumed() != room) { look.shot(name + "-covered"); throw new AssertionError(name + ": another screen lies over the room: " + Look.resumed()); }
        boolean[] is = {false, false};
        Look.main(() -> {
            List<View> all = Look.roots();
            for (View r : all) {
                WindowInsets in = r.hasWindowFocus() || all.size() == 1 ? r.getRootWindowInsets() : null;
                if (in == null) continue;
                is[0] = in.isVisible(WindowInsets.Type.statusBars());
                is[1] = in.isVisible(WindowInsets.Type.navigationBars());
            }
        });
        look.info(name + ": clock " + is[0] + ", buttons " + is[1]);
        look.shot(name);
        if (is[0] != bars) wrong.add(name + ": the clock's bar is " + (is[0] ? "up" : "gone"));
        if (is[1] != bars) wrong.add(name + ": the buttons' bar is " + (is[1] ? "up" : "gone"));
    }

    /** A list that opens at the foot of a long pop-up is a window of its own: it must open, and the card under it must not move. */
    private void list(String name, Activity a, List<String> wrong) throws Exception {
        AlertDialog[] d = {null};
        Spinner[] pick = {null};
        Look.main(() -> {
            LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            for (int i = 1; i <= 60; i++) {
                TextView t = new TextView(a);
                t.setText("TEST line " + i);
                t.setTextColor(0xFFFFFFFF);
                col.addView(t);
            }
            pick[0] = com.fadcam.ui.faditor.export.ExportSheetParts.spinner(a, col, "TEST choice", new String[]{"TEST first", "TEST second"}, 0, 20);
            d[0] = StudioDialog.builder(a).kind(DialogKind.YES_NO).setTitle("TEST list").setView(col)
                    .setPositiveButton(R.string.studio_ui_close, null).setNegativeButton(R.string.studio_ui_cancel, null).show();
        });
        Look.sleep(2500);
        Look.main(() -> pick[0].requestRectangleOnScreen(new android.graphics.Rect(0, 0, pick[0].getWidth(), pick[0].getHeight()), true));
        Look.sleep(800);
        int before = Look.placeNow(pick[0]).top;
        android.graphics.Rect at = Look.placeNow(pick[0]);
        Look.tapAt(at.exactCenterX(), at.exactCenterY());
        String[] was = {""}, is = {""};
        long from = SystemClock.uptimeMillis();
        while (SystemClock.uptimeMillis() < from + 2700) {
            Look.main(() -> {
                WindowInsets in = pick[0].getRootWindowInsets();
                android.graphics.Rect seen = new android.graphics.Rect();
                boolean any = pick[0].getGlobalVisibleRect(seen);
                is[0] = "list " + (Look.first(v -> Look.says(v, "TEST second", true)) != null ? "OPEN" : "closed") + ", windows " + Look.roots().size()
                        + ", pop-up in front " + pick[0].hasWindowFocus() + ", row at " + Look.place(pick[0]) + ", seen " + (any ? seen.toShortString() : "none")
                        + ", clock " + in.isVisible(WindowInsets.Type.statusBars()) + ", buttons " + in.isVisible(WindowInsets.Type.navigationBars());
            });
            if (!is[0].equals(was[0])) look.info(name + " +" + (SystemClock.uptimeMillis() - from) + " ms: " + is[0]);
            was[0] = is[0];
            Look.sleep(20);
        }
        int after = Look.placeNow(pick[0]).top;
        View[] second = {null};
        Look.main(() -> second[0] = Look.first(v -> Look.says(v, "TEST second", true)));
        look.info(name + ": the list is " + (second[0] == null ? "not open" : "open") + ", its row was at " + before + " and is at " + after);
        look.shot(name);
        if (second[0] == null) wrong.add(name + ": the list did not open");
        if (Math.abs(after - before) > 2) wrong.add(name + ": the card moved by " + (after - before) + " px under the open list");
        if (second[0] != null) Look.back();
        Look.sleep(1000);
        Look.main(() -> d[0].dismiss());
        Look.sleep(2500);
    }

    /** With the buttons gone nothing of the room may show under the sheet: it stands on the screen's own bottom edge. */
    private void edge(String name, BottomSheetDialog d, List<String> wrong) {
        Look.main(() -> {
            View all = d.getWindow().getDecorView(), floor = d.findViewById(com.google.android.material.R.id.coordinator);
            View sheet = d.findViewById(com.google.android.material.R.id.design_bottom_sheet), frame = (View) floor.getParent();
            WindowInsets in = all.getRootWindowInsets();
            int gap = low(all) - low(sheet);
            look.info(name + ": the sheet ends " + gap + " px above the screen's edge; window " + all.getHeight() + ", frame ends " + low(frame) + " with "
                    + frame.getPaddingBottom() + " kept free, floor ends " + low(floor) + ", sheet ends " + low(sheet) + ", state " + d.getBehavior().getState()
                    + ", asked " + Integer.toHexString(all.getSystemUiVisibility()) + ", buttons " + in.getInsets(WindowInsets.Type.navigationBars()).bottom
                    + ", older way " + in.getSystemWindowInsetBottom());
            if (gap > 2) wrong.add(name + ": the sheet ends " + gap + " px above the screen's edge");
        });
    }

    private static int low(View v) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return at[1] + v.getHeight();
    }

    private static void picker(boolean on) {
        for (String p : new String[]{"com.google.android.documentsui", "com.android.documentsui"}) {
            try (ParcelFileDescriptor out = Look.ins().getUiAutomation().executeShellCommand("pm " + (on ? "enable" : "disable-user") + " --user 0 " + p);
                 FileInputStream in = new FileInputStream(out.getFileDescriptor())) {
                byte[] b = new byte[512];
                while (in.read(b) > 0) { /* until the command is done */ }
            } catch (Exception ignored) { }
        }
    }
}
