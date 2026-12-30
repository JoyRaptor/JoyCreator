package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyBanner;
import com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Sprite Lab on a phone that has no app to choose a file with (its Files app switched off): Android answers every ask
 * for a file with "no activity found". Sprite Lab asks as soon as a new sheet opens (from the lobby and from a room's
 * icon on the home screen), for "Relink art" and for "Import .sprite.json". It must not stop; it says in plain words
 * what is missing. The missing picker is played by the test, at the place where Android itself would refuse.
 * Pictures: files/avatar-emu/spritelab-no-picker/*.png.
 */
@RunWith(AndroidJUnit4.class)
public class SpriteLabNoPickerTest {

    /** A phone with no file picker: asking for one fails as it does there. */
    private static final class NoPicker extends Instrumentation.ActivityMonitor {
        final AtomicInteger asked = new AtomicInteger();

        @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
            if (!Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction())) return null;
            asked.incrementAndGet();
            throw new ActivityNotFoundException("No Activity found to handle " + intent);
        }
    }

    private Context app;
    private NoPicker none;
    private String words;
    private File out;
    private final List<String> heard = Collections.synchronizedList(new ArrayList<>());

    @Before public void before() {
        app = Emu.ins().getTargetContext();
        out = Emu.dir("spritelab-no-picker");
        words = app.getString(R.string.studio_no_file_picker);
        none = new NoPicker();
        // a banner says its words aloud once, and a plain toast tells the phone of itself: either way they are heard here
        Emu.ins().getUiAutomation().setOnAccessibilityEventListener(e -> {
            if (e.getEventType() == AccessibilityEvent.TYPE_ANNOUNCEMENT || e.getEventType() == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED)
                heard.add(String.valueOf(e.getText()));
        });
    }

    @After public void after() {
        Emu.ins().removeMonitor(none);
        Emu.ins().getUiAutomation().setOnAccessibilityEventListener(null);
        Emu.ins().runOnMainSync(() -> {
            JoyBanner.cancelShowing();
            for (Activity a : rooms()) a.finish();
        });
        Emu.sleep(1500);
    }

    /** As the lobby's Sprite Lab door and the room's icon on the home screen open it: a new sheet, which asks for a picture at once. */
    @Test public void aNewSheetWithNoPickerSaysSoAndGoesBack() throws Exception {
        Emu.ins().addMonitor(none);
        app.startActivity(new Intent(app, SpriteSheetEditorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(SpriteSheetEditorActivity.EXTRA_NEW_PROJECT, true));
        until("Sprite Lab asked the phone for a picture", 30_000, () -> none.asked.get() > 0);
        said("a new sheet");
        shot("1-new-sheet-no-picker");
        until("the room closed: there is nothing in it to work on", 10_000, () -> onMain(() -> rooms().isEmpty()));
        Emu.sleep(2000);
        assertEquals("asked once, not again and again", 1, none.asked.get());
    }

    /** A sheet that is open already: Relink art and Import .sprite.json ask for a file too. The room stays. */
    @Test public void relinkAndImportWithNoPickerSaySoAndTheRoomStays() throws Exception {
        SpriteSheetEditorActivity a = SpriteLabEdgeTest.newOne(app, picture());
        assertNotNull("a sheet is open", a);
        Emu.ins().runOnMainSync(() -> {     // the room's "Export" page, where both chips are
            try {
                java.lang.reflect.Method m = SpriteSheetEditorActivity.class.getDeclaredMethod("showSection", String.class);
                m.setAccessible(true);
                m.invoke(a, "out");
            } catch (ReflectiveOperationException e) {
                Log.w(Emu.TAG, "the Export page could not be opened", e);
            }
        });
        Emu.sleep(1000);
        Emu.ins().addMonitor(none);
        for (String chip : new String[]{"Relink art", "Import .sprite.json"}) {
            heard.clear();
            Emu.ins().runOnMainSync(JoyBanner::cancelShowing);
            int before = none.asked.get();
            View v = onMain(() -> chip(a.getWindow().getDecorView(), chip));
            assertNotNull("the chip " + chip, v);
            Emu.ins().runOnMainSync(v::performClick);
            until(chip + " asked the phone for a file", 10_000, () -> none.asked.get() == before + 1);
            said(chip);
            shot("2-" + chip.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]+", "-"));
            assertFalse(chip + ": the room stays", onMain(() -> a.isFinishing() || a.isDestroyed()));
            Emu.sleep(4500);                // the words have gone before the next ones are waited for
        }
    }

    // ---- the pieces

    private void said(String where) {
        until(where + ": it says \"" + words + "\"", 15_000, () -> {
            synchronized (heard) {
                for (String h : heard) if (h.contains(words)) return true;
            }
            return onMain(() -> {
                ViewGroup b = JoyBanner.showing();
                return b != null && b.isAttachedToWindow() && chip(b, words) != null;
            });
        });
        Log.i(Emu.TAG, "no picker, " + where + ": said; heard " + heard);
        Emu.sleep(600);                     // on the glass, for the picture
    }

    private static List<Activity> rooms() {
        List<Activity> all = new ArrayList<>();
        for (Stage s : new Stage[]{Stage.PRE_ON_CREATE, Stage.CREATED, Stage.STARTED, Stage.RESUMED, Stage.PAUSED, Stage.STOPPED, Stage.RESTARTED}) {
            for (Activity x : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(s)) {
                if (x instanceof SpriteSheetEditorActivity) all.add(x);
            }
        }
        return all;
    }

    /** The first thing in this tree whose words are exactly these. */
    private static View chip(View v, String says) {
        if (v instanceof TextView && says.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = chip(((ViewGroup) v).getChildAt(i), says);
            if (f != null) return f;
        }
        return null;
    }

    private File picture() throws Exception {
        Bitmap b = Bitmap.createBitmap(192, 96, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.rgb(240, 120, 40));
        c.drawRect(8, 8, 88, 88, p);
        p.setColor(Color.rgb(40, 160, 240));
        c.drawRect(104, 8, 184, 88, p);
        File f = new File(Emu.dir("spritelab-no-picker-in"), "TEST no picker.2x1.sprite.png");
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        b.recycle();
        return f;
    }

    private void shot(String name) {
        try { Emu.save(Emu.screen(), new File(out, name + ".png")); } catch (Exception e) { Log.w(Emu.TAG, "no picture " + name, e); }
    }

    private interface Is { boolean ok(); }

    private interface Gets<T> { T get(); }

    private static void until(String what, long ms, Is is) {
        long end = android.os.SystemClock.uptimeMillis() + ms;
        do {
            if (is.ok()) return;
            Emu.sleep(150);
        } while (android.os.SystemClock.uptimeMillis() < end);
        assertTrue("not reached: " + what, is.ok());
    }

    private static <T> T onMain(Gets<T> g) {
        Object[] r = {null};
        Emu.ins().runOnMainSync(() -> r[0] = g.get());
        @SuppressWarnings("unchecked") T t = (T) r[0];
        return t;
    }
}
