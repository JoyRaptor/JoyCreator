package cc.joycreator.rooms;

import static cc.joycreator.rooms.RoomRig.LONG;
import static cc.joycreator.rooms.RoomRig.main;
import static cc.joycreator.rooms.RoomRig.press;
import static cc.joycreator.rooms.RoomRig.until;
import static cc.joycreator.rooms.RoomRig.words;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.joyfolder.studio.JoyFolderSetupActivity;
import com.fadcam.launch.LaunchGate;
import com.fadcam.shortcuts.HomeShortcut;
import com.fadcam.shortcuts.ShortcutsManager;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.library.LibraryFragment;
import com.fadcam.ui.livepage.HomePageFragment;
import com.fadcam.ui.livestrip.LiveJobs;
import com.fadcam.ui.livestrip.LiveStrip;

import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.intro.IntroScreen;

/** A room's own icon on the home screen: into the room and out again, never through the lobby, never two of one editor. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class RoomIconsTest {
    private final RoomRig rig = new RoomRig();
    private final List<String> projects = new ArrayList<>();
    private List<HomeRoom> picks;

    @Before public void start() {
        rig.start();
        picks = RoomPicks.read(rig.app);
    }

    @After public void end() {
        if (picks == null) return;                  // not an emulator: nothing was touched
        for (HomeRoom r : HomeRoom.values()) RoomPicks.set(rig.app, r, picks.contains(r));
        rig.end();
        for (String id : projects) new ProjectStorage(rig.app).delete(id);
    }

    private void tap(HomeRoom r) { rig.tap(r); }

    private String project(String name) {
        FaditorProject p = new FaditorProject(name);
        assertTrue(new ProjectStorage(rig.app).save(p));
        projects.add(p.getId());
        return p.getId();
    }

    private static boolean lobbyThere(MainActivity m) {
        return main(() -> m.getCurrentFragmentPosition() == MainActivity.TAB_LOBBY);
    }

    private List<Activity> editors() {
        List<Activity> out = new ArrayList<>();
        for (Activity a : rig.alive) if (a instanceof FaditorEditorActivity && !a.isFinishing()) out.add(a);
        return out;
    }

    // ── in and out ──────────────────────────────────────────────────────────

    @Test public void a1_studioOpensTheNewestProject() {
        String id = project("TEST room icon");
        tap(HomeRoom.STUDIO);
        assertEquals("the project", id, rig.waitFor(FaditorEditorActivity.class).getIntent().getStringExtra(FaditorEditorActivity.EXTRA_PROJECT_ID));
        rig.clear();
        rig.inAndOut(HomeRoom.STUDIO);
    }

    /** With no sheet yet the room asks for a picture at once, as from the lobby: this answers for the phone's picker. */
    @Test public void a2_sprites() throws Exception {
        File sheet = new File(rig.app.getCacheDir(), "TEST sheet.png");
        Bitmap b = Bitmap.createBitmap(256, 64, Bitmap.Config.ARGB_8888);
        for (int i = 0; i < 4; i++) new Canvas(b).drawCircle(32 + 64 * i, 32, 10 + 5 * i, cyan());
        try (FileOutputStream o = new FileOutputStream(sheet)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        Instrumentation.ActivityMonitor picker = new Instrumentation.ActivityMonitor() {
            @Override public Instrumentation.ActivityResult onStartActivity(Intent i) {
                return Intent.ACTION_OPEN_DOCUMENT.equals(i.getAction())
                        ? new Instrumentation.ActivityResult(Activity.RESULT_OK, new Intent().setData(Uri.fromFile(sheet))) : null;
            }
        };
        RoomRig.ins().addMonitor(picker);
        try {
            rig.inAndOut(HomeRoom.SPRITES);
        } finally {
            RoomRig.ins().removeMonitor(picker);
        }
    }

    private static Paint cyan() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.CYAN);
        return p;
    }

    @Test public void a3_avatar() { rig.inAndOut(HomeRoom.AVATAR); }

    @Test public void a7_capture() {
        tap(HomeRoom.CAPTURE);
        MainActivity m = rig.waitFor(MainActivity.class);
        assertEquals("Capture at once", RoomPage.CAPTURE, (int) main(m::getCurrentFragmentPosition));
        SystemClock.sleep(3000);
        rig.shot("room_capture");
        rig.back();
        until("one Back leaves", 8000, () -> rig.front == null);
        until("and closes it", 10_000, m::isDestroyed);
    }

    @Test public void a8_studioWithNoProject() {
        ProjectStorage s = new ProjectStorage(rig.app);
        for (ProjectStorage.ProjectSummary p : s.listProjects()) s.delete(p.id);       // an emulator's own leftovers
        tap(HomeRoom.STUDIO);
        MainActivity m = rig.waitFor(MainActivity.class);
        until("the Library over it", 8000, () -> main(() -> m.getSupportFragmentManager()
                .findFragmentById(R.id.overlay_fragment_container) instanceof LibraryFragment));
        SystemClock.sleep(2000);
        rig.shot("room_studio_no_project");
        rig.backUntilGone(4);
        assertTrue("left, not shown the lobby", m.isFinishing() || m.isDestroyed());
    }

    // ── while a take runs ───────────────────────────────────────────────────

    /** The two rooms that are pages of the main screen begin under its "Recording" pill, by an icon too. The other rooms carry none. */
    @Test public void a9_underTheRecordingPill() {
        ProjectStorage s = new ProjectStorage(rig.app);
        for (ProjectStorage.ProjectSummary p : s.listProjects()) s.delete(p.id);
        LiveStrip.JOBS.start(LiveJobs.Kind.RECORDING, SystemClock.elapsedRealtime());
        try {
            for (HomeRoom r : new HomeRoom[]{HomeRoom.CAPTURE, HomeRoom.STUDIO}) {
                tap(r);
                MainActivity m = rig.waitFor(MainActivity.class);
                until(r + ": the pill", 10_000, () -> main(() -> pill(m) != null));
                SystemClock.sleep(3000);
                rig.shot("take_running_" + r.id);
                List<String> under = main(() -> {
                    List<String> out = new ArrayList<>();
                    Rect p = new Rect();
                    pill(m).getGlobalVisibleRect(p);
                    View over = m.findViewById(R.id.overlay_fragment_container);
                    wordsUnder(over.isShown() ? over : m.findViewById(R.id.fragment_container), p, out);
                    return out;
                });
                assertTrue(r + ", under the pill: " + under, under.isEmpty());
                rig.clear();
            }
        } finally {
            LiveStrip.JOBS.dismiss(LiveJobs.Kind.RECORDING);
        }
    }

    /** It lies in a holder of its own over the main window. */
    private static View pill(MainActivity m) {
        ViewGroup all = m.findViewById(android.R.id.content);
        for (int i = all.getChildCount() - 1; i > 0; i--) {
            View v = all.getChildAt(i);
            if (v instanceof ViewGroup && ((ViewGroup) v).getChildCount() == 1 && ((ViewGroup) v).getChildAt(0) instanceof TextView
                    && ((ViewGroup) v).getChildAt(0).isShown()) return ((ViewGroup) v).getChildAt(0);
        }
        return null;
    }

    /** Every word shown in {@code v} that lies under {@code pill}. */
    private static void wordsUnder(View v, Rect pill, List<String> out) {
        if (!v.isShown() || v.getAlpha() < 0.05f) return;
        Rect r = new Rect();
        if (v instanceof TextView && ((TextView) v).length() > 0 && v.getGlobalVisibleRect(r) && Rect.intersects(r, pill)) {
            out.add("\"" + ((TextView) v).getText() + "\" " + r.toShortString() + ", the pill " + pill.toShortString());
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) wordsUnder(((ViewGroup) v).getChildAt(i), pill, out);
    }

    // ── one of each ─────────────────────────────────────────────────────────

    @Test public void b1_iconThenLobbyIsOneEditor() {
        String id = project("TEST one editor");
        tap(HomeRoom.STUDIO);
        Activity byIcon = rig.waitFor(FaditorEditorActivity.class);
        rig.home();
        rig.appIcon();
        MainActivity lobby = rig.waitFor(MainActivity.class);
        assertTrue("the app's own icon still opens the lobby", lobbyThere(lobby));
        // As the lobby's Carry on does.
        main(() -> { lobby.startActivity(new Intent(lobby, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, id)); return null; });
        until("the lobby's editor", LONG, () -> rig.infront(FaditorEditorActivity.class) != null && rig.front != byIcon);
        SystemClock.sleep(2500);
        assertEquals("live editors on one project: " + editors(), 1, editors().size());
        assertNotSame("the one in front stays", byIcon, editors().get(0));
        until("the other is gone", 10_000, byIcon::isDestroyed);
    }

    @Test public void b2_lobbyThenIconIsTheSameEditor() {
        String id = project("TEST same editor");
        rig.appIcon();
        MainActivity lobby = rig.waitFor(MainActivity.class);
        main(() -> { lobby.startActivity(new Intent(lobby, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, id)); return null; });
        Activity inApp = rig.waitFor(FaditorEditorActivity.class);
        rig.home();
        tap(HomeRoom.STUDIO);
        assertSame("the very editor that was open", inApp, rig.waitFor(FaditorEditorActivity.class));
        assertEquals("live editors: " + editors(), 1, editors().size());
        rig.backUntilGone(4);
        assertFalse("the app itself stays as it was", lobby.isFinishing() || lobby.isDestroyed());
        rig.appIcon();
        assertSame("the lobby is where it was", lobby, rig.waitFor(MainActivity.class));
    }

    @Test public void b3_iconTwiceIsTheSameEditor() {
        project("TEST twice");
        tap(HomeRoom.STUDIO);
        Activity first = rig.waitFor(FaditorEditorActivity.class);
        rig.home();
        tap(HomeRoom.STUDIO);
        assertSame(first, rig.waitFor(FaditorEditorActivity.class));
        rig.home();
        tap(HomeRoom.STUDIO);               // two taps in a row
        tap(HomeRoom.STUDIO);
        rig.waitFor(FaditorEditorActivity.class);
        SystemClock.sleep(3000);
        assertEquals("live editors: " + editors(), 1, editors().size());
    }

    // ── the first time ──────────────────────────────────────────────────────

    @Test public void c1_theFirstStepsOnceThenTheRoom() {
        rig.introDone(false);
        rig.folderStep(true);
        tap(HomeRoom.AVATAR);
        rig.waitFor(IntroScreen.class);
        rig.home();
        tap(HomeRoom.AVATAR);              // away and back in the middle of it
        FirstStepsTest.through(rig);
        FirstStepsTest.folder(rig);
        rig.waitFor(AvatarRoomActivity.class);
        assertEquals("the intro", 1, rig.times(IntroScreen.class));
        assertEquals("the folder step", 1, rig.times(JoyFolderSetupActivity.class));
        assertEquals("the app's main screen", 0, rig.times(MainActivity.class));

        rig.clear();
        rig.appIcon();
        assertTrue(lobbyThere(rig.waitFor(MainActivity.class)));
        rig.home();
        tap(HomeRoom.AVATAR);
        rig.waitFor(AvatarRoomActivity.class);
        assertEquals("nothing is asked again, by either icon: " + rig.made, 0,
                rig.times(IntroScreen.class) + rig.times(JoyFolderSetupActivity.class));
    }

    @Test public void c2_backFromTheFolderStepLeaves() {
        rig.folderStep(true);
        tap(HomeRoom.AVATAR);
        rig.waitFor(JoyFolderSetupActivity.class);
        rig.back();
        until("left", 8000, () -> rig.front == null);
        until("nothing stays open", 8000, () -> rig.alive.isEmpty());
    }

    // ── a room that is gone ─────────────────────────────────────────────────

    @Test public void d_aRoomThatIsGoneDoesNoHarm() throws Exception {
        Intent old = new Intent(Intent.ACTION_VIEW, Uri.parse("joycreator-room:nothing")).setClass(rig.app, RoomIconActivity.class);
        rig.app.startActivity(old.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertTrue("the lobby", lobbyThere(rig.waitFor(MainActivity.class)));
        rig.shot("room_gone");
        rig.clear();

        LaunchGate.hiddenKeys(rig.app);
        Field list = LaunchGate.class.getDeclaredField("hidden");
        list.setAccessible(true);
        Object was = list.get(null);
        try {
            list.set(null, Collections.singleton(HomeRoom.VIZ.key));
            assertFalse(HomeRoom.all(rig.app).contains(HomeRoom.VIZ));
            tap(HomeRoom.VIZ);
            assertTrue("the lobby", lobbyThere(rig.waitFor(MainActivity.class)));
            assertEquals(0, rig.times(HomeRoom.VIZ.screen));
        } finally {
            list.set(null, was);
        }
    }

    // ── the list, the widget, the page ──────────────────────────────────────

    private List<String> held() {
        List<ShortcutInfoCompat> all = new ArrayList<>(ShortcutManagerCompat.getDynamicShortcuts(rig.app));
        all.sort(Comparator.comparingInt(ShortcutInfoCompat::getRank));
        List<String> ids = new ArrayList<>();
        for (ShortcutInfoCompat s : all) ids.add(s.getId());
        return ids;
    }

    private void pick(HomeRoom... rooms) {
        for (HomeRoom r : HomeRoom.values()) RoomPicks.set(rig.app, r, Arrays.asList(rooms).contains(r));
    }

    @Test public void e_theListOfTheAppsIcon() {
        pick(HomeRoom.JOYBRUSH, HomeRoom.STUDIO);
        assertEquals(Arrays.asList("room_studio", "room_joybrush", ShortcutsManager.ID_TORCH, ShortcutsManager.ID_START, ShortcutsManager.ID_STOP), held());
        rig.appIcon();
        rig.waitFor(MainActivity.class);
        SystemClock.sleep(5000);            // the app sets the list itself, a moment after it opens
        assertEquals("the app keeps them", Arrays.asList("room_studio", "room_joybrush"), held().subList(0, 2));
    }

    private static void icons(View v, List<View> out) {
        if (v.getId() == R.id.rooms_widget_cell && v.getVisibility() == View.VISIBLE) out.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) icons(((ViewGroup) v).getChildAt(i), out);
    }

    /** The widget as a home screen lays it out, over a wallpaper. */
    private List<View> widget(String name, int w, int h) {
        float d = rig.app.getResources().getDisplayMetrics().density;
        return main(() -> {
            FrameLayout paper = new FrameLayout(rig.app);
            paper.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF2A3F63, 0xFF4B3A66, 0xFF7A4A5C}));
            View v = RoomsWidget.look(rig.app, w, h).apply(rig.app, paper);
            paper.addView(v);
            int pw = Math.round(w * d), ph = Math.round(h * d);
            paper.measure(View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY));
            paper.layout(0, 0, pw, ph);
            Bitmap b = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
            b.eraseColor(Color.BLACK);
            paper.draw(new Canvas(b));
            rig.keep(name, b);
            List<View> cells = new ArrayList<>();
            icons(v, cells);
            for (View c : cells) {
                TextView t = c.findViewById(R.id.rooms_widget_name);
                assertTrue(name + ": the name has its height", t.getVisibility() != View.VISIBLE || t.getBottom() <= c.getHeight() && t.getTop() >= 0);
                assertNotNull(name + ": it is named for those who cannot see it", c.getContentDescription());
            }
            return cells;
        });
    }

    @Test public void f_theWidgetAtItsSizes() {
        pick(HomeRoom.STUDIO, HomeRoom.CAPTURE, HomeRoom.JOYBRUSH);
        assertEquals(3, widget("widget_three_wide", 200, 80).size());
        assertEquals(1, widget("widget_one", 60, 60).size());
        assertEquals("a place two wide and two high", 3, widget("widget_two_by_two", 130, 160).size());
        pick(HomeRoom.values());
        assertEquals("all seven", 7, widget("widget_all", 270, 160).size());
        assertEquals("as many as there is room for", 4, widget("widget_all_in_one_row", 270, 60).size());
        List<View> cells = widget("widget_all_big", 340, 260);
        assertEquals(7, cells.size());
        main(() -> cells.get(3).performClick());
        rig.waitFor(AvatarRoomActivity.class);
        rig.clear();
        pick();
        assertEquals(0, widget("widget_none", 200, 80).size());
    }

    @Test public void g_theShortcutsPage() {
        rig.appIcon();
        MainActivity m = rig.waitFor(MainActivity.class);
        SystemClock.sleep(3000);
        main(() -> { OverlayNavUtil.show(m, new HomePageFragment(), "test"); return null; });
        until("the page", 8000, () -> main(() -> m.findViewById(R.id.home_page_look) != null && m.findViewById(R.id.home_page_look).isShown()));
        for (HomeShortcut s : HomeShortcut.all()) {
            if (s.room == null) continue;
            main(() -> {                    // as a finger brings it into sight
                View b = m.findViewById(R.id.home_page_look).findViewWithTag(s);
                b.requestRectangleOnScreen(new Rect(0, 0, b.getWidth(), b.getHeight()), true);
                return null;
            });
            SystemClock.sleep(300);
            main(() -> {
                View b = m.findViewById(R.id.home_page_look).findViewWithTag(s);
                Rect seen = new Rect();
                assertTrue(s + " can be reached", b.getGlobalVisibleRect(seen) && seen.height() == b.getHeight());
                return null;
            });
        }
        main(() -> m.findViewById(R.id.home_page_look).findViewWithTag(HomeShortcut.ROOM_JOYBRUSH).performClick());
        SystemClock.sleep(1200);
        rig.shot("page_room");
        main(() -> {
            TextView does = m.findViewById(R.id.home_page_does);
            assertTrue("all of " + does.getText(), does.getLayout().getHeight() <= does.getHeight());
            return null;
        });
        assertTrue(main(() -> m.findViewById(R.id.home_page_rooms).isShown()));
        main(() -> m.findViewById(R.id.home_page_rooms).performClick());
        SystemClock.sleep(1200);
        rig.shot("page_rooms_open");
        assertTrue(main(() -> m.findViewById(R.id.home_page_rooms_put).isShown()));
    }

    /** What this emulator's own home screen makes of it. Pictures first: another home screen asks in its own way. */
    @Test public void h_onARealHomeScreen() {
        rig.appIcon();
        MainActivity m = rig.waitFor(MainActivity.class);
        ShortcutsManager phone = new ShortcutsManager(rig.app);
        assertTrue("this home screen takes icons", phone.isPinSupported());
        HomeShortcut s = HomeShortcut.ROOM_AVATAR;
        String name = rig.app.getString(s.name);
        main(() -> { phone.requestPin(phone.buildShortcutForPin(s.id, s.intent(m), s.picture, name)); return null; });
        SystemClock.sleep(4000);
        rig.shot("home_question");
        boolean put = press(words("Add automatically", "ADD AUTOMATICALLY", "Add to home screen", "Add"));
        SystemClock.sleep(3000);
        rig.home();
        SystemClock.sleep(1500);
        rig.shot("home_icon");
        android.util.Log.i("RoomIcons", "put on the home screen: " + put);
        if (!put || words(name) == null) return;        // said in the pictures
        assertTrue(press(words(name)));
        rig.waitFor(AvatarRoomActivity.class);
        assertEquals("with the lobby under nothing", 1, rig.times(MainActivity.class));
        rig.backUntilGone(4);
        rig.shot("home_again");
    }
}
