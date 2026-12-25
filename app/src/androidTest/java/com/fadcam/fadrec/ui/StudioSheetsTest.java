package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.fragment.app.DialogFragment;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.AddAssetBottomSheet;
import com.fadcam.ui.faditor.CanvasPickerBottomSheet;
import com.fadcam.ui.faditor.FlipPickerBottomSheet;
import com.fadcam.ui.faditor.SpeedSliderBottomSheet;
import com.fadcam.ui.faditor.VolumeControlBottomSheet;
import com.fadcam.ui.faditor.crop.CropOverlayView;
import com.google.android.material.slider.Slider;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Studio's small sheets under a real finger: canvas, flip, volume, speed and add. What each answers, what it shows, and
 * that it opens on whatever a clip can be set to. The odd values come last: FadCam's sheets took the app down with them.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class StudioSheetsTest extends CameraRoomCase {
    private final List<String> said = new ArrayList<>();
    private DialogFragment sheet;

    private void open(DialogFragment s) {
        sheet = s;
        main(() -> {
            s.showNow(activity().getSupportFragmentManager(), "sheet");
            return null;
        });
        until("the sheet opens", 8000, () -> top() != null && top().hasWindowFocus() && top().getHeight() > 0);
        sleep(900);
    }

    private View top() {
        return sheet.getDialog() == null ? null : sheet.getDialog().getWindow().getDecorView();
    }

    private void gone() {
        until("the sheet closes", 5000, () -> !sheet.isAdded());
        sleep(500);
    }

    private void close() {
        main(() -> {
            sheet.dismiss();
            return null;
        });
        gone();
    }

    private static void gather(View v, List<View> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        out.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) gather(((ViewGroup) v).getChildAt(i), out);
    }

    /** The words now on the sheet that read exactly so, or null. */
    private TextView words(String text) {
        return main(() -> {
            List<View> all = new ArrayList<>();
            gather(top(), all);
            for (View v : all) if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return (TextView) v;
            return null;
        });
    }

    private String word(int id) {
        return rig.app.getString(id);
    }

    private void press(String text) {
        TextView t = words(text);
        assertNotNull("no \"" + text + "\" on the sheet", t);
        main(() -> t.requestRectangleOnScreen(new Rect(0, 0, t.getWidth(), t.getHeight()), true));
        sleep(400);
        tap(t);
        sleep(600);
    }

    private Slider slider() {
        return main(() -> {
            List<View> all = new ArrayList<>();
            gather(top(), all);
            for (View v : all) if (v instanceof Slider) return (Slider) v;
            return null;
        });
    }

    private void slideTo(float part) {
        Rect r = place(slider());
        HoverRig.drag(r.exactCenterX(), r.exactCenterY(), r.left + r.width() * part, r.exactCenterY());
        sleep(500);
    }

    private String last() {
        return said.isEmpty() ? "nothing" : said.get(said.size() - 1);
    }

    @Test public void a_canvas() {
        room();
        CanvasPickerBottomSheet s = CanvasPickerBottomSheet.newInstance("16_9", 1440, 1080);
        s.setCallback(said::add);
        open(s);
        rig.shot("studio_canvas");
        for (int id : new int[]{R.string.studio_film_shape_first_clip, R.string.studio_sheet_canvas_16_9, R.string.studio_sheet_canvas_9_16,
                R.string.studio_sheet_canvas_1_1, R.string.studio_sheet_canvas_4_3, R.string.studio_sheet_canvas_3_4,
                R.string.studio_sheet_canvas_4_5, R.string.studio_sheet_canvas_21_9}) {
            assertNotNull(word(id), words(word(id)));
        }
        // STU-g1: each shape says the pixels it gives THIS film, by the shorter side raised to a standard step.
        assertNotNull("the film's size now", words(rig.app.getString(R.string.studio_film_shape_now, "1920 \u00d7 1080  Full HD")));
        assertNotNull("upright", words("1080 \u00d7 1920  Full HD"));
        assertNotNull("as the first clip", words("1440 \u00d7 1080"));
        press(word(R.string.studio_sheet_canvas_9_16));
        gone();
        assertEquals(Arrays.asList("9_16"), said);

        CanvasPickerBottomSheet own = CanvasPickerBottomSheet.newInstance("custom_640_480");
        own.setCallback(said::add);
        open(own);
        rig.shot("studio_canvas_own");
        press("640 \u00d7 480");
        List<EditText> boxes = new ArrayList<>();
        until("two boxes", 5000, () -> {
            boxes.clear();
            for (View w : HoverRig.windows()) {
                List<View> all = new ArrayList<>();
                gather(w, all);
                for (View v : all) if (v instanceof EditText) boxes.add((EditText) v);
            }
            return boxes.size() == 2;
        });
        assertEquals("640", main(() -> boxes.get(0).getText().toString()));
        main(() -> {
            boxes.get(0).setText("1081");
            boxes.get(1).setText("1921");
            return null;
        });
        sleep(500);
        rig.shot("studio_canvas_size");
        View ok = main(() -> {
            List<View> all = new ArrayList<>();
            gather(boxes.get(0).getRootView(), all);
            for (View v : all) if (v instanceof TextView && word(android.R.string.ok).contentEquals(((TextView) v).getText())) return v;
            return null;
        });
        tap(ok);
        gone();
        assertEquals("sizes come out even", "custom_1080_1920", last());
        assertEquals("9:16", CanvasPickerBottomSheet.displayLabel(rig.app, "9_16"));
        assertEquals("1080×1920", CanvasPickerBottomSheet.displayLabel(rig.app, "custom_1080_1920"));
    }

    private void flip(boolean h, boolean v) {
        FlipPickerBottomSheet s = FlipPickerBottomSheet.newInstance(h, v);
        s.setCallback((a, b) -> said.add(a + " " + b));
        open(s);
    }

    @Test public void b_flip() {
        room();
        flip(false, false);
        assertNull("nothing to put back", words(word(R.string.studio_sheet_reset)));
        press(word(R.string.studio_sheet_flip_horizontal));
        gone();
        assertEquals("true false", last());
        flip(true, false);
        rig.shot("studio_flip");
        press(word(R.string.studio_sheet_flip_vertical));
        gone();
        assertEquals("true true", last());
        flip(true, true);
        press(word(R.string.studio_sheet_reset));
        gone();
        assertEquals("false false", last());
    }

    private void volume(float v, boolean muted) {
        VolumeControlBottomSheet s = VolumeControlBottomSheet.newInstance(v, muted);
        s.setCallback((to, quiet) -> said.add(Math.round(to * 100) + " " + quiet));
        open(s);
    }

    @Test public void c_volume() {
        room();
        volume(1f, false);
        rig.shot("studio_volume");
        assertNotNull(words("100%"));
        assertNull("nothing to put back", words(word(R.string.studio_sheet_reset)));
        press(word(R.string.faditor_volume_mute));
        assertEquals("100 true", last());
        rig.shot("studio_volume_muted");
        assertNotNull(words(word(R.string.faditor_tool_muted)));
        assertEquals(0f, main(() -> slider().getValue()), 0f);
        press(word(R.string.faditor_volume_unmute));
        assertEquals("100 false", last());
        assertEquals(100f, main(() -> slider().getValue()), 0f);
        slideTo(0.9f);
        int at = Math.round(main(() -> slider().getValue()));
        assertTrue("past 100: " + at, at > 150);
        assertEquals(at + " false", last());
        assertNotNull(words(at + "%"));
        assertNotNull("it warns", words(word(R.string.faditor_volume_warning)));
        rig.shot("studio_volume_loud");
        press(word(R.string.studio_sheet_reset));
        assertEquals("100 false", last());
        assertNull(words(word(R.string.faditor_volume_warning)));
        assertNull(words(word(R.string.studio_sheet_reset)));
        close();
        volume(0.8f, true);
        slideTo(0.5f);
        assertTrue("sliding up lets it sound again: " + last(), last().endsWith("false"));
        assertNotNull(words(word(R.string.faditor_volume_mute)));
        close();
    }

    private void speed(SpeedSliderBottomSheet s) {
        s.setCallback(new SpeedSliderBottomSheet.Callback() {
            @Override public void onSpeedChanged(float to) { said.add("to " + Math.round(to * 100)); }
            @Override public void onPitchCompensationChanged(boolean on) { said.add("pitch " + on); }
            @Override public void onSpeedCommitted() { said.add("done"); }
        });
        open(s);
    }

    @Test public void d_speed() {
        room();
        speed(SpeedSliderBottomSheet.newInstance(1f, true));
        rig.shot("studio_speed");
        assertNull("nothing to put back", words(word(R.string.studio_sheet_reset)));
        press("2x");
        assertEquals("to 200", last());
        assertEquals(200f, main(() -> slider().getValue()), 0f);
        rig.shot("studio_speed_2x");
        press(word(R.string.studio_speed_maintain_pitch));
        assertEquals("pitch false", last());
        slideTo(0.6f);
        assertEquals("to " + Math.round(main(() -> slider().getValue())), last());
        press(word(R.string.studio_sheet_reset));
        assertEquals("to 100", last());
        assertFalse("the heavy work waits", said.contains("done"));
        close();
        said.remove(said.size() - 1);
        assertFalse("and is done once", said.contains("done"));
        speed(SpeedSliderBottomSheet.newInstanceForSound(2f));
        assertNull("a sound keeps its pitch, so there is no tick", words(word(R.string.studio_speed_maintain_pitch)));
        close();
    }

    @Test public void e_add() {
        room();
        AddAssetBottomSheet s = AddAssetBottomSheet.newInstance();
        s.setCallback(new AddAssetBottomSheet.Callback() {
            @Override public void onAssetTypeSelected(boolean picture) { said.add("asset " + picture); }
            @Override public void onAudioSelected() { said.add("music"); }
        });
        open(s);
        rig.shot("studio_add");
        for (int id : new int[]{R.string.add_tile_video, R.string.add_tile_image, R.string.add_tile_black, R.string.add_tile_colour,
                R.string.add_tile_sprite, R.string.add_tile_character, R.string.add_tile_tone, R.string.add_tile_record,
                R.string.add_tile_text_voice, R.string.add_tile_document, R.string.add_tile_slide, R.string.add_tile_fx, R.string.add_tile_image_clip}) {
            assertNotNull(word(id), words(word(id)));
        }
        press(word(R.string.add_tile_music));
        gone();
        assertEquals(Arrays.asList("music"), said);
    }

    /** Android builds the room again (a turned or unfolded phone): the sheet comes back with nobody listening, and goes. */
    @Test public void f_nobodyListens() {
        room();
        flip(true, false);
        androidx.fragment.app.FragmentActivity was = activity();
        main(() -> {
            was.recreate();
            return null;
        });
        sleep(4000);
        until("no sheet is left", 8000, () -> activity() != was && activity().getSupportFragmentManager().findFragmentByTag("sheet") == null);
    }

    @Test public void x_anySpeedOpens() {
        room();
        for (float v : new float[]{1.25f, 1.33f, 0.1f, 9.99f}) {
            speed(SpeedSliderBottomSheet.newInstance(v));
            String says = v == 1.25f ? "1.25x" : v == 1.33f ? "1.33x" : v == 0.1f ? "0.1x" : "9.99x";
            assertNotNull("says " + says, words(says));
            if (v == 1.33f) rig.shot("studio_speed_odd");
            assertTrue("opening changes nothing: " + said, said.isEmpty());
            close();
            said.clear();
        }
    }

    @Test public void y_anyVolumeOpens() {
        room();
        for (float v : new float[]{0.333f, 1.005f, 1.9999f}) {
            volume(v, false);
            assertNotNull("says " + Math.round(v * 100), words(Math.round(v * 100) + "%"));
            assertTrue("opening changes nothing: " + said, said.isEmpty());
            close();
        }
    }

    private static boolean touch(View v, int action, float x, float y) {
        return main(() -> {
            long t = SystemClock.uptimeMillis();
            MotionEvent e = MotionEvent.obtain(t, t, action, x, y, 0);
            boolean took = v.onTouchEvent(e);
            e.recycle();
            return took;
        });
    }

    /** A fingertip is wider than 40 of a phone's dots. */
    @Test public void z_cropCornersFitAFinger() {
        float d = rig.app.getResources().getDisplayMetrics().density;
        CropOverlayView v = main(() -> new CropOverlayView(rig.app));
        main(() -> {
            v.setVideoContentRect(new RectF(100, 100, 1100, 1100));
            v.activate(0.2f, 0.2f, 0.8f, 0.8f);
            return null;
        });
        float off = 20 * d;
        assertTrue("a finger just outside the corner holds it", touch(v, MotionEvent.ACTION_DOWN, 300 - off, 300));
        touch(v, MotionEvent.ACTION_MOVE, 200 - off, 200);
        touch(v, MotionEvent.ACTION_UP, 200 - off, 200);
        assertArrayEquals(new float[]{0.1f, 0.1f, 0.8f, 0.8f}, main(v::getNormalisedCropBounds), 0.001f);
        main(() -> {
            v.activate(0.4f, 0.4f, 0.52f, 0.52f);
            return null;
        });
        assertTrue(touch(v, MotionEvent.ACTION_DOWN, 560, 560));
        touch(v, MotionEvent.ACTION_MOVE, 660, 560);
        touch(v, MotionEvent.ACTION_UP, 660, 560);
        assertArrayEquals("a small crop can still be moved", new float[]{0.5f, 0.4f, 0.62f, 0.52f}, main(v::getNormalisedCropBounds), 0.001f);
    }
}
