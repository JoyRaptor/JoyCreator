package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.fragment.app.Fragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.studio.NewProjectFlow;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STU-newpic: "Start new project" from pictures alone, as someone holding only a photo would: its sheet, its Browse row
 * and the phone's file list (answered here), up to the film in the editor.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioNewFromPictureTest {

    /** Any screen's part that starts projects, as the Library's is. */
    public static final class Host extends Fragment {
        NewProjectFlow flow;

        @Override public void onCreate(Bundle b) {
            super.onCreate(b);
            flow = new NewProjectFlow(this, null);
        }
    }

    /** The phone's file list, answered with {@code files}. */
    private static final class Files extends Instrumentation.ActivityMonitor {
        final Uri[] files;
        volatile Intent asked;

        Files(Uri... files) {
            this.files = files;
        }

        @Override public Instrumentation.ActivityResult onStartActivity(Intent i) {
            if (!Intent.ACTION_OPEN_DOCUMENT.equals(i.getAction())) return null;
            asked = i;
            // It greys out what it was not asked for: nothing comes back.
            if (!takes(i, "image/png")) return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
            Intent back = new Intent();
            if (files.length == 1) {
                back.setData(files[0]);
            } else {
                ClipData c = ClipData.newRawUri("", files[0]);
                for (int k = 1; k < files.length; k++) c.addItem(new ClipData.Item(files[k]));
                back.setClipData(c);
            }
            return new Instrumentation.ActivityResult(Activity.RESULT_OK, back);
        }
    }

    @Test public void onePhotoStartsAFilm() throws Exception {
        starts("one", false, picture("TEST-newpic-red.png", Color.RED));
    }

    @Test public void aPhotoAndAClipStartOneFilm() throws Exception {
        File film = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST-newpic-film.mp4");
        MotionFootageTransitionTest.film(film);
        starts("two", true, picture("TEST-newpic-red.png", Color.RED), film);
    }

    private static File picture(String name, int colour) throws Exception {
        File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), name);
        MotionOrderParityTest.solid(f, colour, 640, 360);
        return f;
    }

    private void starts(String name, boolean asksName, File... files) throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        Uri[] uris = new Uri[files.length];
        for (int i = 0; i < files.length; i++) uris[i] = Uri.fromFile(files[i]);
        Files list = new Files(uris);
        FaditorEditorActivity made = null;
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(
                new Intent(app, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_START_BLANK_AUDIO, true))) {
            AtomicReference<FaditorEditorActivity> on = new AtomicReference<>();
            sc.onActivity(on::set);
            Thread.sleep(3000);
            Host host = new Host();
            MotionEmu.ins().runOnMainSync(() -> {
                on.get().getSupportFragmentManager().beginTransaction().add(host, "newpic").commitNow();
                host.flow.start();
            });
            Thread.sleep(2000);
            Fragment sheet = host.getChildFragmentManager().findFragmentByTag("video_source");
            assertNotNull("the sheet is up", sheet);
            MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(), new File(MotionEmu.dir("new-from-picture"), name + "-sheet.png"));
            MotionEmu.ins().addMonitor(list);
            try {
                MotionEmu.ins().runOnMainSync(() -> press(sheet.requireView(), app.getString(R.string.faditor_browse_device)));
                for (int i = 0; i < 50 && list.asked == null; i++) Thread.sleep(100);
                assertNotNull("the phone's file list is asked", list.asked);
                assertTrue("photos can be picked in it", takes(list.asked, "image/jpeg"));
                assertTrue("films still can", takes(list.asked, "video/mp4"));
                if (asksName) {
                    Thread.sleep(2000);
                    android.view.accessibility.AccessibilityNodeInfo root = MotionEmu.ins().getUiAutomation().getRootInActiveWindow();
                    java.util.List<android.view.accessibility.AccessibilityNodeInfo> create =
                            root.findAccessibilityNodeInfosByText(app.getString(R.string.faditor_create));
                    boolean pressed = false;
                    for (int i = create.size() - 1; i >= 0 && !pressed; i--) {
                        android.view.accessibility.AccessibilityNodeInfo n = create.get(i);
                        while (n != null && !n.isClickable()) n = n.getParent();
                        pressed = n != null && n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
                    }
                    assertTrue("a name is asked, and Create pressed", pressed);
                }
                for (int i = 0; i < 75 && made == null; i++) {
                    Thread.sleep(200);
                    made = editorOtherThan(on.get());
                }
            } finally {
                MotionEmu.ins().removeMonitor(list);
            }
            assertNotNull("the editor opens", made);
            Thread.sleep(5000);
            Field f = FaditorEditorActivity.class.getDeclaredField("project");
            f.setAccessible(true);
            FaditorProject p = (FaditorProject) f.get(made);
            assertNotNull("with a project", p);
            assertEquals("a piece for each file", files.length, p.getTimeline().getClipCount());
            Clip first = p.getTimeline().getClip(0);
            assertTrue("the photo is a picture on the strip", first.isImageClip());
            assertTrue("the project keeps its own copy", String.valueOf(first.getSourceUri().getPath())
                    .startsWith(new ProjectStorage(app).projectDir(p.getId()).getPath()));
            assertTrue("it is held for a while", first.getOutPointMs() - first.getInPointMs() >= 1000);
            assertNotNull("it is saved", new ProjectStorage(app).load(p.getId()));
            Bitmap seen = MotionEmu.ins().getUiAutomation().takeScreenshot();
            MotionEmu.save(seen, new File(MotionEmu.dir("new-from-picture"), name + "-film.png"));
            int[] mid = new int[2];
            View stage = made.findViewById(R.id.player_container);
            MotionEmu.ins().runOnMainSync(() -> {
                stage.getLocationOnScreen(mid);
                mid[0] += stage.getWidth() / 2;
                mid[1] += stage.getHeight() / 2;
            });
            int c = seen.getPixel(mid[0], mid[1]);
            assertTrue("the photo shows: " + Integer.toHexString(c), Color.red(c) > 180 && Color.green(c) < 70 && Color.blue(c) < 70);
            MotionEmu.log("NEWPIC " + name + " ok: " + p.getName() + ", " + p.getTimeline().getClipCount() + " pieces");
        } finally {
            if (made != null) {
                final FaditorEditorActivity m = made;
                MotionEmu.ins().runOnMainSync(m::finish);
            }
        }
    }

    /** The editor in front, once it is not {@code first}. */
    private static FaditorEditorActivity editorOtherThan(Activity first) {
        AtomicReference<FaditorEditorActivity> r = new AtomicReference<>();
        MotionEmu.ins().runOnMainSync(() -> {
            for (Activity a : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)) {
                if (a != first && a instanceof FaditorEditorActivity) r.set((FaditorEditorActivity) a);
            }
        });
        return r.get();
    }

    private static boolean takes(Intent i, String mime) {
        String[] many = i.getStringArrayExtra(Intent.EXTRA_MIME_TYPES);
        for (String t : many != null ? Arrays.asList(many) : java.util.Collections.singletonList(i.getType())) {
            if (android.content.ClipDescription.compareMimeTypes(mime, t)) return true;
        }
        return false;
    }

    /** Presses the row that says {@code text}. */
    private static void press(View root, String text) {
        View v = find(root, text);
        assertNotNull("the row " + text, v);
        while (!v.hasOnClickListeners()) v = (View) v.getParent();
        v.performClick();
    }

    private static View find(View v, String text) {
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View found = find(((ViewGroup) v).getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
